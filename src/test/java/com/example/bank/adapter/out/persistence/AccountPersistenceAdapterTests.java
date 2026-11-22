package com.example.bank.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Currency;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.bank.domain.Account;
import com.example.bank.domain.Money;

// Runs against the Compose Postgres until lesson 7b. Each test makes new accounts with random ids,
// so the tests do not depend on the rows that are already there.
@SpringBootTest
class AccountPersistenceAdapterTests {

    static final Currency EUR = Currency.getInstance("EUR");
    static final Instant AT = Instant.parse("2026-11-01T10:00:00Z");

    @Autowired AccountPersistenceAdapter adapter;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void savedAccountComesBackWithBalanceAndHistory() {
        Account account = Account.open("alice", EUR);
        account.deposit(Money.of("100", "EUR"), AT);
        account.withdraw(Money.of("30", "EUR"), AT);

        adapter.save(account);
        Account loaded = adapter.load(account.id()).orElseThrow();

        assertThat(loaded.owner()).isEqualTo("alice");
        assertThat(loaded.balance()).isEqualTo(Money.of("70", "EUR"));
        assertThat(loaded.transactions()).isEqualTo(account.transactions());
    }

    @Test
    void staleWriteIsRejected() {
        Account account = Account.open("bob", EUR);
        adapter.save(account);
        TransactionTemplate outer = new TransactionTemplate(transactionManager);
        TransactionTemplate inner = new TransactionTemplate(transactionManager);
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> outer.executeWithoutResult(status -> {
            Account mine = adapter.load(account.id()).orElseThrow();       // reads version 0

            inner.executeWithoutResult(s -> {                              // a different request commits first
                Account theirs = adapter.load(account.id()).orElseThrow();
                theirs.deposit(Money.of("10", "EUR"), AT);
                adapter.save(theirs);                                      // version 0 -> 1
            });

            mine.deposit(Money.of("20", "EUR"), AT);
            adapter.save(mine);                                            // UPDATE ... WHERE version = 0
        })).isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(adapter.load(account.id()).orElseThrow().balance()).isEqualTo(Money.of("10", "EUR"));
    }
}
