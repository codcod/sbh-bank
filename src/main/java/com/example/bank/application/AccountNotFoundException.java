package com.example.bank.application;

import com.example.bank.domain.AccountId;

// Not a domain rule: "the account does not exist" is a lookup result, so it lives in the application layer.
public class AccountNotFoundException extends RuntimeException {

    public AccountNotFoundException(AccountId id) {
        super("Account " + id + " not found");
    }
}
