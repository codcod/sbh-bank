package com.example.bank.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.Currency;
import java.util.List;

import org.junit.jupiter.api.Test;

class AccountTest {

    static final Currency EUR = Currency.getInstance("EUR");
    static final Instant NOW = Instant.parse("2026-11-01T10:00:00Z"); // fixed time → deterministic tests

    @Test
    void newAccountIsEmpty() {
        Account account = Account.open("alice", EUR);

        assertThat(account.balance()).isEqualTo(Money.zero(EUR));
        assertThat(account.transactions()).isEmpty();
    }

    @Test
    void restoredAccountKeepsItsStateAndFollowsTheRules() {
        AccountId id = AccountId.newId();
        Transaction earlier = new Transaction(Transaction.Type.DEPOSIT, Money.of("50", "EUR"), Money.of("50", "EUR"), NOW);

        Account account = Account.restore(id, "alice", EUR, Money.of("50", "EUR"), List.of(earlier));

        assertThat(account.id()).isEqualTo(id);
        assertThat(account.balance()).isEqualTo(Money.of("50", "EUR"));
        assertThat(account.transactions()).containsExactly(earlier);
        assertThatThrownBy(() -> account.withdraw(Money.of("50.01", "EUR"), NOW))
                .isInstanceOf(InsufficientFundsException.class);
    }

    @Test
    void depositAndWithdrawUpdateBalanceAndHistory() {
        Account account = Account.open("alice", EUR);

        account.deposit(Money.of("100", "EUR"), NOW);
        account.withdraw(Money.of("30", "EUR"), NOW);

        assertThat(account.balance()).isEqualTo(Money.of("70", "EUR"));
        assertThat(account.transactions())
                .extracting(Transaction::type, Transaction::balanceAfter)
                .containsExactly(
                        tuple(Transaction.Type.DEPOSIT, Money.of("100", "EUR")),
                        tuple(Transaction.Type.WITHDRAWAL, Money.of("70", "EUR")));
    }

    @Test
    void noOverdraftAndFailedWithdrawalChangesNothing() {
        Account account = Account.open("alice", EUR);
        account.deposit(Money.of("50", "EUR"), NOW);

        assertThatThrownBy(() -> account.withdraw(Money.of("50.01", "EUR"), NOW))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(account.balance()).isEqualTo(Money.of("50", "EUR"));
        assertThat(account.transactions()).hasSize(1);
    }

    @Test
    void canWithdrawEverything() {
        Account account = Account.open("alice", EUR);
        account.deposit(Money.of("50", "EUR"), NOW);

        account.withdraw(Money.of("50", "EUR"), NOW);

        assertThat(account.balance()).isEqualTo(Money.zero(EUR));
    }

    @Test
    void amountsMustBePositive() {
        Account account = Account.open("alice", EUR);

        assertThatThrownBy(() -> account.deposit(Money.zero(EUR), NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsForeignCurrency() {
        Account account = Account.open("alice", EUR);

        assertThatThrownBy(() -> account.deposit(Money.of("10", "USD"), NOW))
                .isInstanceOf(CurrencyMismatchException.class);
    }

    @Test
    void historyIsReadOnly() {
        Account account = Account.open("alice", EUR);

        assertThatThrownBy(() -> account.transactions().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void ownerIsRequired() {
        assertThatThrownBy(() -> Account.open(" ", EUR)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void identityIsTheId() {
        Account a = Account.open("alice", EUR);
        Account b = Account.open("alice", EUR);

        assertThat(a).isEqualTo(a).isNotEqualTo(b); // same owner, same balance, different accounts
    }
}
