package com.example.bank.adapter.in.web;

import java.math.BigDecimal;
import java.net.URI;
import java.util.Currency;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.bank.application.port.in.DepositUseCase;
import com.example.bank.application.port.in.GetAccountQuery;
import com.example.bank.application.port.in.OpenAccountUseCase;
import com.example.bank.application.port.in.WithdrawUseCase;
import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

// Inbound (driving) adapter: HTTP request to command, command to port call, result to response DTO.
// No business logic here. It depends only on port interfaces, never on the services behind them.
@RestController
@RequestMapping("/accounts")
class AccountController {

    // The owner is a plain field until lesson 10. Then it comes from the JWT.
    record OpenAccountRequest(@NotBlank String owner, @NotNull Currency currency) {
    }

    record MoneyRequest(@NotNull @Positive BigDecimal amount, @NotNull Currency currency) {
        Money toMoney() {
            return new Money(amount, currency);
        }
    }

    private final OpenAccountUseCase openAccount;
    private final DepositUseCase deposit;
    private final WithdrawUseCase withdraw;
    private final GetAccountQuery getAccount;

    AccountController(OpenAccountUseCase openAccount, DepositUseCase deposit,
                      WithdrawUseCase withdraw, GetAccountQuery getAccount) {
        this.openAccount = openAccount;
        this.deposit = deposit;
        this.withdraw = withdraw;
        this.getAccount = getAccount;
    }

    // 201 Created, with a Location header that points to the new resource.
    @PostMapping
    ResponseEntity<AccountResponse> open(@Valid @RequestBody OpenAccountRequest request) {
        AccountId id = openAccount.open(new OpenAccountUseCase.Command(request.owner(), request.currency()));
        return ResponseEntity.created(URI.create("/accounts/" + id)).body(AccountResponse.from(getAccount.getAccount(id)));
    }

    @GetMapping("/{id}")
    AccountResponse get(@PathVariable UUID id) {
        return AccountResponse.from(getAccount.getAccount(new AccountId(id)));
    }

    @PostMapping("/{id}/deposits")
    AccountResponse deposit(@PathVariable UUID id, @Valid @RequestBody MoneyRequest request) {
        AccountId accountId = new AccountId(id);
        deposit.deposit(new DepositUseCase.Command(accountId, request.toMoney()));
        return AccountResponse.from(getAccount.getAccount(accountId));
    }

    @PostMapping("/{id}/withdrawals")
    AccountResponse withdraw(@PathVariable UUID id, @Valid @RequestBody MoneyRequest request) {
        AccountId accountId = new AccountId(id);
        withdraw.withdraw(new WithdrawUseCase.Command(accountId, request.toMoney()));
        return AccountResponse.from(getAccount.getAccount(accountId));
    }
}
