package com.example.bank.adapter.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.example.bank.domain.Account;
import com.example.bank.domain.Transaction;

// The JSON shape of an account. A web DTO, separate from the domain Account: the API contract and the
// domain model can change independently, and the methods that change an Account stay inside the domain.
record AccountResponse(UUID id, String owner, String currency, BigDecimal balance, List<TransactionResponse> transactions) {

    record TransactionResponse(Transaction.Type type, BigDecimal amount, BigDecimal balanceAfter, Instant at) {
    }

    static AccountResponse from(Account account) {
        return new AccountResponse(
                account.id().value(),
                account.owner(),
                account.currency().getCurrencyCode(),
                account.balance().amount(),
                account.transactions().stream()
                        .map(t -> new TransactionResponse(t.type(), t.amount().amount(), t.balanceAfter().amount(), t.at()))
                        .toList());
    }
}
