package com.example.bank.domain;

import java.time.Instant;

// A domain service: the rule involves two accounts, so it belongs to neither of them.
// All checks run before any account changes. If a rule fails, both accounts stay as they were.
// Saving both accounts atomically is a different problem: the transaction in lesson 4.
public final class MoneyTransfer {

    private MoneyTransfer() {
    }

    // The limit comes from configuration, but the domain only sees a Money.
    public static void transfer(Account from, Account to, Money amount, Money limit, Instant at) {
        if (from.equals(to)) {
            throw new IllegalArgumentException("Cannot transfer to the same account: " + from.id());
        }
        if (!from.currency().equals(amount.currency())) {
            throw new CurrencyMismatchException(from.currency(), amount.currency());
        }
        if (!to.currency().equals(amount.currency())) {
            throw new CurrencyMismatchException(to.currency(), amount.currency());
        }
        if (amount.isGreaterThan(limit)) {
            throw new TransferLimitExceededException(amount, limit);
        }
        from.debit(amount, Transaction.Type.TRANSFER_OUT, at); // may throw InsufficientFunds, nothing has changed yet
        to.credit(amount, Transaction.Type.TRANSFER_IN, at);   // cannot fail now: currency checked, amount positive
    }
}
