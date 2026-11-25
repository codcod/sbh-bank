package com.example.bank.application.port.in;

import java.util.Currency;
import java.util.Objects;

import com.example.bank.domain.AccountId;

// Inbound port: what the outside world (REST, CLI, messaging) can ask the application to do.
public interface OpenAccountUseCase {

    AccountId open(Command command);

    // owner: the user who sends the request. The web adapter takes it from the token, never from the body.
    record Command(String owner, Currency currency) {
        public Command {
            Objects.requireNonNull(owner, "owner");
            Objects.requireNonNull(currency, "currency");
        }
    }
}
