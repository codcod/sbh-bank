package com.example.bank.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Currency;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MoneyTransferTest {

    static final Currency EUR = Currency.getInstance("EUR");
    static final Instant NOW = Instant.parse("2026-11-01T10:00:00Z");
    static final Money LIMIT = Money.of("1000", "EUR");

    Account alice;
    Account bob;

    @BeforeEach
    void setUp() {
        alice = Account.open("alice", EUR);
        bob = Account.open("bob", EUR);
        alice.deposit(Money.of("500", "EUR"), NOW);
    }

    @Test
    void movesMoneyAndBooksBothSides() {
        MoneyTransfer.transfer(alice, bob, Money.of("200", "EUR"), LIMIT, NOW);

        assertThat(alice.balance()).isEqualTo(Money.of("300", "EUR"));
        assertThat(bob.balance()).isEqualTo(Money.of("200", "EUR"));
        assertThat(alice.transactions().getLast().type()).isEqualTo(Transaction.Type.TRANSFER_OUT);
        assertThat(bob.transactions().getLast().type()).isEqualTo(Transaction.Type.TRANSFER_IN);
    }

    @Test
    void insufficientFundsLeavesBothAccountsUntouched() {
        assertThatThrownBy(() -> MoneyTransfer.transfer(alice, bob, Money.of("501", "EUR"), LIMIT, NOW))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(alice.balance()).isEqualTo(Money.of("500", "EUR"));
        assertThat(bob.balance()).isEqualTo(Money.zero(EUR));
        assertThat(bob.transactions()).isEmpty();
    }

    @Test
    void limitIsInclusive() {
        alice.deposit(Money.of("1000", "EUR"), NOW);

        MoneyTransfer.transfer(alice, bob, Money.of("1000", "EUR"), LIMIT, NOW);

        assertThatThrownBy(() -> MoneyTransfer.transfer(alice, bob, Money.of("1000.01", "EUR"), LIMIT, NOW))
                .isInstanceOf(TransferLimitExceededException.class);
    }

    @Test
    void targetInOtherCurrencyIsRejectedBeforeAnythingMoves() {
        Account dollars = Account.open("carol", Currency.getInstance("USD"));

        assertThatThrownBy(() -> MoneyTransfer.transfer(alice, dollars, Money.of("10", "EUR"), LIMIT, NOW))
                .isInstanceOf(CurrencyMismatchException.class);

        assertThat(alice.balance()).isEqualTo(Money.of("500", "EUR"));
    }

    @Test
    void cannotTransferToSelf() {
        assertThatThrownBy(() -> MoneyTransfer.transfer(alice, alice, Money.of("10", "EUR"), LIMIT, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
