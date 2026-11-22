package com.example.bank.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Objects;

// An entity: it has an identity (the id) and state that changes (balance, history).
// Invariants: the balance is never negative, and only money in the account's currency gets in.
// There are no setters. State changes only through methods that check these rules.
public class Account {

    private final AccountId id;
    private final String owner;
    private final Currency currency;
    private Money balance;
    private final List<Transaction> transactions = new ArrayList<>();

    private Account(AccountId id, String owner, Currency currency) {
        this.id = Objects.requireNonNull(id, "id");
        this.currency = Objects.requireNonNull(currency, "currency");
        if (owner == null || owner.isBlank()) {
            throw new IllegalArgumentException("owner must not be blank");
        }
        this.owner = owner;
        this.balance = Money.zero(currency);
    }

    public static Account open(String owner, Currency currency) {
        return new Account(AccountId.newId(), owner, currency);
    }

    // Rebuilds an account that was stored before. Only the persistence adapter calls this.
    // It does not replay the history through deposit() and withdraw(), because the data comes from our own
    // database and passed those rules when it was written. It checks only that the parts fit together.
    public static Account restore(AccountId id, String owner, Currency currency, Money balance,
                                  List<Transaction> transactions) {
        Account account = new Account(id, owner, currency);
        if (!balance.currency().equals(currency)) {
            throw new IllegalArgumentException("Balance " + balance + " is not in " + currency);
        }
        account.balance = balance;
        account.transactions.addAll(transactions);
        return account;
    }

    public void deposit(Money amount, Instant at) {
        credit(amount, Transaction.Type.DEPOSIT, at);
    }

    public void withdraw(Money amount, Instant at) {
        debit(amount, Transaction.Type.WITHDRAWAL, at);
    }

    // Package-private: only MoneyTransfer (same package) books transfers.
    void credit(Money amount, Transaction.Type type, Instant at) {
        requirePositive(amount);
        balance = balance.plus(amount); // plus() rejects a foreign currency
        transactions.add(new Transaction(type, amount, balance, at));
    }

    void debit(Money amount, Transaction.Type type, Instant at) {
        requirePositive(amount);
        if (balance.isLessThan(amount)) {
            throw new InsufficientFundsException(id, balance, amount);
        }
        balance = balance.minus(amount);
        transactions.add(new Transaction(type, amount, balance, at));
    }

    private static void requirePositive(Money amount) {
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("Amount must be positive: " + amount);
        }
    }

    public AccountId id() {
        return id;
    }

    public String owner() {
        return owner;
    }

    public Currency currency() {
        return currency;
    }

    public Money balance() {
        return balance;
    }

    // An immutable copy, so callers cannot change the history.
    public List<Transaction> transactions() {
        return List.copyOf(transactions);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Account other && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Account[" + id + ", " + owner + ", " + balance + "]";
    }
}
