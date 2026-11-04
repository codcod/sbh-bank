package com.example.bank.domain;

import java.time.Instant;

// One line of an account's history. Immutable.
public record Transaction(Type type, Money amount, Money balanceAfter, Instant at) {

    public enum Type { DEPOSIT, WITHDRAWAL, TRANSFER_IN, TRANSFER_OUT }
}
