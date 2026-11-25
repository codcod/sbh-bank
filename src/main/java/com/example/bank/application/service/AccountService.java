package com.example.bank.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.bank.application.AccountNotFoundException;
import com.example.bank.application.UnsupportedCurrencyException;
import com.example.bank.application.port.in.DepositUseCase;
import com.example.bank.application.port.in.GetAccountQuery;
import com.example.bank.application.port.in.OpenAccountUseCase;
import com.example.bank.application.port.in.WithdrawUseCase;
import com.example.bank.application.port.out.LoadAccountPort;
import com.example.bank.application.port.out.SaveAccountPort;
import com.example.bank.config.BankProperties;
import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;

// Application service: it coordinates, the domain decides. Every method has the same shape:
// load, let the domain do the work, save. The business rules live in the domain package.
@Service
class AccountService implements OpenAccountUseCase, DepositUseCase, WithdrawUseCase, GetAccountQuery {

    private final LoadAccountPort loadAccountPort;
    private final SaveAccountPort saveAccountPort;
    private final BankProperties bankProperties;
    private final Clock clock;

    AccountService(LoadAccountPort loadAccountPort, SaveAccountPort saveAccountPort,
                   BankProperties bankProperties, Clock clock) {
        this.loadAccountPort = loadAccountPort;
        this.saveAccountPort = saveAccountPort;
        this.bankProperties = bankProperties;
        this.clock = clock;
    }

    @Override
    @Transactional
    public AccountId open(OpenAccountUseCase.Command command) {
        if (!bankProperties.supportedCurrencies().contains(command.currency())) {
            throw new UnsupportedCurrencyException(command.currency(), bankProperties.supportedCurrencies());
        }
        Account account = Account.open(command.owner(), command.currency());
        saveAccountPort.save(account);
        return account.id();
    }

    @Override
    @Transactional
    public void deposit(DepositUseCase.Command command) {
        Account account = load(command.accountId(), command.caller());
        account.deposit(command.amount(), Instant.now(clock));
        saveAccountPort.save(account);
    }

    @Override
    @Transactional
    public void withdraw(WithdrawUseCase.Command command) {
        Account account = load(command.accountId(), command.caller());
        account.withdraw(command.amount(), Instant.now(clock));
        saveAccountPort.save(account);
    }

    @Override
    @Transactional(readOnly = true)
    public Account getAccount(AccountId id, String caller) {
        return load(id, caller);
    }

    // The account of a different user looks the same as no account: a 404, not a 403.
    // So a caller cannot find out which account ids exist.
    private Account load(AccountId id, String caller) {
        return loadAccountPort.load(id)
                .filter(account -> account.owner().equals(caller))
                .orElseThrow(() -> new AccountNotFoundException(id));
    }
}
