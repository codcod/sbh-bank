package com.example.bank.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.bank.application.AccountNotFoundException;
import com.example.bank.application.UnsupportedCurrencyException;
import com.example.bank.application.port.in.DepositUseCase;
import com.example.bank.application.port.in.OpenAccountUseCase;
import com.example.bank.application.port.in.WithdrawUseCase;
import com.example.bank.config.BankProperties;
import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;
import com.example.bank.domain.InsufficientFundsException;
import com.example.bank.domain.Money;

// Plain unit test: the service is built with new, the ports are fakes. No Spring context.
class AccountServiceTest {

    static final Currency EUR = Currency.getInstance("EUR");
    static final Instant NOW = Instant.parse("2026-11-01T10:00:00Z");

    FakeAccountStore store = new FakeAccountStore();
    BankProperties props = new BankProperties(new BankProperties.Transfer(new BigDecimal("1000")), List.of(EUR));
    AccountService service = new AccountService(store, store, props, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void openSavesANewEmptyAccount() {
        AccountId id = service.open(new OpenAccountUseCase.Command("alice", EUR));

        assertThat(store.saved).containsExactly(id);
        assertThat(service.getAccount(id, "alice").balance()).isEqualTo(Money.zero(EUR));
    }

    @Test
    void openRejectsCurrencyNotInConfig() {
        assertThatThrownBy(() -> service.open(new OpenAccountUseCase.Command("alice", Currency.getInstance("CHF"))))
                .isInstanceOf(UnsupportedCurrencyException.class);

        assertThat(store.saved).isEmpty();
    }

    @Test
    void depositLoadsChangesAndSaves() {
        Account account = store.given(Account.open("alice", EUR));

        service.deposit(new DepositUseCase.Command(account.id(), Money.of("100", "EUR"), "alice"));

        assertThat(store.saved).containsExactly(account.id());
        assertThat(account.balance()).isEqualTo(Money.of("100", "EUR"));
        assertThat(account.transactions().getFirst().at()).isEqualTo(NOW); // time came from the injected Clock
    }

    @Test
    void failedWithdrawalIsNotSaved() {
        Account account = store.given(Account.open("alice", EUR));

        assertThatThrownBy(() -> service.withdraw(new WithdrawUseCase.Command(account.id(), Money.of("1", "EUR"), "alice")))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(store.saved).isEmpty();
    }

    @Test
    void unknownAccount() {
        AccountId unknown = AccountId.newId();

        assertThatThrownBy(() -> service.getAccount(unknown, "alice"))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessageContaining(unknown.toString());
    }

    @Test
    void accountOfADifferentUserIsNotFound() {
        Account account = store.given(Account.open("alice", EUR));

        // The same exception as for an unknown id, so the web adapter answers 404 in both cases.
        assertThatThrownBy(() -> service.getAccount(account.id(), "mallory"))
                .isInstanceOf(AccountNotFoundException.class);
        assertThatThrownBy(() -> service.deposit(new DepositUseCase.Command(account.id(), Money.of("1", "EUR"), "mallory")))
                .isInstanceOf(AccountNotFoundException.class);
        assertThat(store.saved).isEmpty();
    }
}
