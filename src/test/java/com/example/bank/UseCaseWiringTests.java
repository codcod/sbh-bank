package com.example.bank;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Currency;

import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.example.bank.application.port.in.DepositUseCase;
import com.example.bank.application.port.in.GetAccountQuery;
import com.example.bank.application.port.in.OpenAccountUseCase;
import com.example.bank.application.port.in.TransferMoneyUseCase;
import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

// One check that Spring connects ports, services and the adapter. The test knows only the port interfaces.
// Spring decides which class implements them and which adapter stores the data.
@SpringBootTest
class UseCaseWiringTests {

    @Autowired OpenAccountUseCase openAccount;
    @Autowired DepositUseCase deposit;
    @Autowired TransferMoneyUseCase transfer;
    @Autowired GetAccountQuery getAccount;

    @Test
    void openDepositTransfer() {
        Currency eur = Currency.getInstance("EUR");
        AccountId alice = openAccount.open(new OpenAccountUseCase.Command("alice", eur));
        AccountId bob = openAccount.open(new OpenAccountUseCase.Command("bob", eur));

        deposit.deposit(new DepositUseCase.Command(alice, Money.of("100", "EUR")));
        transfer.transfer(new TransferMoneyUseCase.Command(alice, bob, Money.of("40", "EUR")));

        assertThat(getAccount.getAccount(alice).balance()).isEqualTo(Money.of("60", "EUR"));
        assertThat(getAccount.getAccount(bob).balance()).isEqualTo(Money.of("40", "EUR"));
    }

    @Test
    void transactionalIsInertWithoutATransactionManager() {
        // No TransactionManager bean yet, so Boot does not wrap the services in transaction proxies.
        // Lesson 7a adds JPA, which brings a TransactionManager. Then this becomes isTrue().
        assertThat(AopUtils.isAopProxy(transfer)).isFalse();
    }
}
