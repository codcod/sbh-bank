package com.example.bank.application.port.in;

import java.util.Currency;
import java.util.Objects;

import com.example.bank.domain.AccountId;

// Inbound port: what the outside world (REST, CLI, messaging) can ask the application to do.
public interface OpenAccountUseCase {

    AccountId open(Command command);

    record Command(String owner, Currency currency) {
        public Command {
            Objects.requireNonNull(owner, "owner");
            Objects.requireNonNull(currency, "currency");
        }
    }
}
