package com.example.bank.domain;

public class InsufficientFundsException extends DomainException {

    public InsufficientFundsException(AccountId accountId, Money balance, Money requested) {
        super("Account " + accountId + " has " + balance + ", cannot take " + requested);
    }
}
