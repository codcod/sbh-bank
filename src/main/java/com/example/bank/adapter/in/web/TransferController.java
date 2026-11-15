package com.example.bank.adapter.in.web;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.bank.application.port.in.TransferMoneyUseCase;
import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

// A transfer uses two accounts, so it is a resource of its own, not a sub-resource of one account.
@RestController
class TransferController {

    record TransferRequest(UUID from, UUID to, BigDecimal amount, Currency currency) {
    }

    private final TransferMoneyUseCase transferMoney;

    TransferController(TransferMoneyUseCase transferMoney) {
        this.transferMoney = transferMoney;
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void transfer(@RequestBody TransferRequest request) {
        transferMoney.transfer(new TransferMoneyUseCase.Command(
                new AccountId(request.from()),
                new AccountId(request.to()),
                new Money(request.amount(), request.currency())));
    }
}
