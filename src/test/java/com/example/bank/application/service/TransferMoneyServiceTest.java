package com.example.bank.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.bank.application.AccountNotFoundException;
import com.example.bank.application.TransferCompleted;
import com.example.bank.application.port.in.TransferMoneyUseCase.Command;
import com.example.bank.config.BankProperties;
import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;
import com.example.bank.domain.TransferLimitExceededException;

class TransferMoneyServiceTest {

    static final Currency EUR = Currency.getInstance("EUR");
    static final Instant NOW = Instant.parse("2026-11-01T10:00:00Z");

    FakeAccountStore store = new FakeAccountStore();
    // A low limit of 100 EUR proves that the service uses the configured value.
    BankProperties props = new BankProperties(new BankProperties.Transfer(new BigDecimal("100")), List.of(EUR));
    // ApplicationEventPublisher has one abstract method, so a list can collect the published events.
    List<Object> events = new ArrayList<>();
    TransferMoneyService service = new TransferMoneyService(store, store, props, Clock.fixed(NOW, ZoneOffset.UTC), events::add);

    Account alice;
    Account bob;

    @BeforeEach
    void setUp() {
        alice = store.given(Account.open("alice", EUR));
        bob = store.given(Account.open("bob", EUR));
        alice.deposit(Money.of("500", "EUR"), NOW);
    }

    @Test
    void transfersAndSavesBothAccounts() {
        service.transfer(new Command(alice.id(), bob.id(), Money.of("60", "EUR"), "alice"));

        assertThat(store.saved).containsExactly(alice.id(), bob.id());
        assertThat(alice.balance()).isEqualTo(Money.of("440", "EUR"));
        assertThat(bob.balance()).isEqualTo(Money.of("60", "EUR"));
        assertThat(events).containsExactly(new TransferCompleted(alice.id(), bob.id(), Money.of("60", "EUR")));
    }

    @Test
    void configuredLimitIsApplied() {
        assertThatThrownBy(() -> service.transfer(new Command(alice.id(), bob.id(), Money.of("100.01", "EUR"), "alice")))
                .isInstanceOf(TransferLimitExceededException.class)
                .hasMessageContaining("100.00 EUR");

        assertThat(store.saved).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void unknownTargetSavesNothing() {
        AccountId unknown = AccountId.newId();

        assertThatThrownBy(() -> service.transfer(new Command(alice.id(), unknown, Money.of("10", "EUR"), "alice")))
                .isInstanceOf(AccountNotFoundException.class);

        assertThat(store.saved).isEmpty();
        assertThat(alice.balance()).isEqualTo(Money.of("500", "EUR"));
    }

    @Test
    void onlyTheOwnerCanTransferFromAnAccount() {
        // bob asks to move money from the account of alice to his own account.
        assertThatThrownBy(() -> service.transfer(new Command(alice.id(), bob.id(), Money.of("10", "EUR"), "bob")))
                .isInstanceOf(AccountNotFoundException.class);

        assertThat(store.saved).isEmpty();
        assertThat(alice.balance()).isEqualTo(Money.of("500", "EUR"));
    }
}
