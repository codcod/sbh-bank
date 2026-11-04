package com.example.bank.config;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

// All properties under bank.*, bound once at startup.
@ConfigurationProperties("bank")
public record BankProperties(Transfer transfer, List<Currency> supportedCurrencies) {

    // The largest amount that one transfer can move.
    public record Transfer(BigDecimal maxAmount) {
    }
}
