package com.example.bank.application.port.in;

import java.util.Objects;

import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

public interface TransferMoneyUseCase {

    void transfer(Command command);

    record Command(AccountId from, AccountId to, Money amount) {
        public Command {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
            Objects.requireNonNull(amount, "amount");
        }
    }
}
