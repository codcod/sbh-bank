package com.example.bank.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.bank.application.AccountNotFoundException;
import com.example.bank.application.TransferCompleted;
import com.example.bank.application.port.in.TransferMoneyUseCase;
import com.example.bank.application.port.out.LoadAccountPort;
import com.example.bank.application.port.out.SaveAccountPort;
import com.example.bank.config.BankProperties;
import com.example.bank.domain.Account;
import com.example.bank.domain.Money;
import com.example.bank.domain.MoneyTransfer;

@Service
class TransferMoneyService implements TransferMoneyUseCase {

    private final LoadAccountPort loadAccountPort;
    private final SaveAccountPort saveAccountPort;
    private final BankProperties bankProperties;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    TransferMoneyService(LoadAccountPort loadAccountPort, SaveAccountPort saveAccountPort,
                         BankProperties bankProperties, Clock clock, ApplicationEventPublisher events) {
        this.loadAccountPort = loadAccountPort;
        this.saveAccountPort = saveAccountPort;
        this.bankProperties = bankProperties;
        this.clock = clock;
        this.events = events;
    }

    // One transaction for both saves: with a real database, both accounts change or neither does.
    @Override
    @Transactional
    public void transfer(Command command) {
        Account from = loadAccountPort.load(command.from())
                .filter(account -> account.owner().equals(command.caller())) // only from your own account
                .orElseThrow(() -> new AccountNotFoundException(command.from()));
        Account to = loadAccountPort.load(command.to()).orElseThrow(() -> new AccountNotFoundException(command.to()));
        // Configuration becomes a plain domain value. The domain never sees BankProperties.
        Money limit = new Money(bankProperties.transfer().maxAmount(), command.amount().currency());

        MoneyTransfer.transfer(from, to, command.amount(), limit, Instant.now(clock));

        saveAccountPort.save(from);
        saveAccountPort.save(to);
        // The commit happens after this method. A listener with @TransactionalEventListener sees the event only then.
        events.publishEvent(new TransferCompleted(from.id(), to.id(), command.amount()));
    }
}
