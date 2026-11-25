package com.example.bank;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Currency;

import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.example.bank.application.port.in.DepositUseCase;
import com.example.bank.application.port.in.GetAccountQuery;
import com.example.bank.application.port.in.OpenAccountUseCase;
import com.example.bank.application.port.in.TransferMoneyUseCase;
import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

// One check that Spring connects ports, services and the adapter, against a Postgres container. The test knows only the port interfaces.
// Spring decides which class implements them and which adapter stores the data.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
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

        deposit.deposit(new DepositUseCase.Command(alice, Money.of("100", "EUR"), "alice"));
        transfer.transfer(new TransferMoneyUseCase.Command(alice, bob, Money.of("40", "EUR"), "alice"));

        assertThat(getAccount.getAccount(alice, "alice").balance()).isEqualTo(Money.of("60", "EUR"));
        assertThat(getAccount.getAccount(bob, "bob").balance()).isEqualTo(Money.of("40", "EUR"));
    }

    @Test
    void servicesAreTransactionalProxies() {
        // The JPA starter brings a TransactionManager, so Boot wraps each @Transactional service in a proxy.
        // In lessons 4 to 6 there was no TransactionManager, and this was false.
        assertThat(AopUtils.isAopProxy(transfer)).isTrue();
    }
}
