package com.example.bank.config;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

// All properties under bank.*, bound once at startup.
// @Validated: a missing or invalid value stops the app at startup. It does not bind to null.
@ConfigurationProperties("bank")
@Validated
public record BankProperties(@NotNull @Valid Transfer transfer, @NotEmpty List<Currency> supportedCurrencies) {

    // The largest amount that one transfer can move.
    public record Transfer(@NotNull @Positive BigDecimal maxAmount) {
    }
}
