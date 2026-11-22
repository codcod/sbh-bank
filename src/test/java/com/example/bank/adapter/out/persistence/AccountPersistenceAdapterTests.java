package com.example.bank.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.bank.TestcontainersConfiguration;
import com.example.bank.domain.Account;
import com.example.bank.domain.Money;

// @DataJpaTest starts only JPA, Flyway and the DataSource. The adapter is a plain @Component, so the test imports it.
// Each test runs in a transaction that Spring rolls back at the end.
@DataJpaTest
@Import({TestcontainersConfiguration.class, AccountPersistenceAdapter.class})
class AccountPersistenceAdapterTests {

    static final Currency EUR = Currency.getInstance("EUR");
    static final Instant AT = Instant.parse("2026-11-01T10:00:00Z");

    @Autowired AccountPersistenceAdapter adapter;
    @Autowired TestEntityManager em;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void flywayCreatedTheSchema() {
        Integer applied = jdbc.queryForObject(
                "select count(*) from flyway_schema_history where success", Integer.class);
        assertThat(applied).isEqualTo(2);
    }

    @Test
    void savedAccountComesBackWithBalanceAndHistory() {
        Account account = Account.open("alice", EUR);
        account.deposit(Money.of("100", "EUR"), AT);
        account.withdraw(Money.of("30", "EUR"), AT);

        adapter.save(account);
        em.flush();   // Write the INSERTs now. Without it, they wait for a commit that never comes.
        em.clear();   // Forget the entity, so that load() reads the rows from Postgres.
        Account loaded = adapter.load(account.id()).orElseThrow();

        assertThat(loaded.owner()).isEqualTo("alice");
        assertThat(loaded.balance()).isEqualTo(Money.of("70", "EUR"));
        assertThat(loaded.transactions()).isEqualTo(account.transactions());
    }

    @Test
    void databaseRejectsNegativeBalance() {
        // The domain never makes a negative balance. The CHECK constraint in V1 also stops other writers.
        assertThatThrownBy(() -> jdbc.update(
                "insert into accounts (id, owner, currency, balance, version) values (?, 'carol', 'EUR', -1, 0)",
                UUID.randomUUID()))
                .hasMessageContaining("accounts_balance_check");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED) // Two transactions must commit, so no test transaction.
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
