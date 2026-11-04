package com.example.bank.domain;

public class TransferLimitExceededException extends DomainException {

    public TransferLimitExceededException(Money amount, Money limit) {
        super("Transfer of " + amount + " exceeds the limit of " + limit);
    }
}
