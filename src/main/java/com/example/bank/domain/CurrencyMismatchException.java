package com.example.bank.domain;

import java.util.Currency;

public class CurrencyMismatchException extends DomainException {

    public CurrencyMismatchException(Currency expected, Currency actual) {
        super("Expected " + expected + " but got " + actual);
    }
}
