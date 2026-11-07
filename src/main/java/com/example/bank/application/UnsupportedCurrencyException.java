package com.example.bank.application;

import java.util.Currency;
import java.util.List;

// A rule that comes from configuration (bank.supported-currencies), so it lives in the application layer.
public class UnsupportedCurrencyException extends RuntimeException {

    public UnsupportedCurrencyException(Currency currency, List<Currency> supported) {
        super("Currency " + currency + " is not supported; supported: " + supported);
    }
}
