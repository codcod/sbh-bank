package com.example.bank.domain;

import java.util.Objects;
import java.util.UUID;

// A typed id: the compiler stops you from passing some other UUID where an AccountId is expected.
public record AccountId(UUID value) {

    public AccountId {
        Objects.requireNonNull(value, "value");
    }

    public static AccountId newId() {
        return new AccountId(UUID.randomUUID());
    }

    public static AccountId of(String value) {
        return new AccountId(UUID.fromString(value));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
