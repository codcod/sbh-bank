package com.example.bank.application.port.in;

import java.util.Objects;

import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

public interface WithdrawUseCase {

    void withdraw(Command command);

    record Command(AccountId accountId, Money amount) {
        public Command {
            Objects.requireNonNull(accountId, "accountId");
            Objects.requireNonNull(amount, "amount");
        }
    }
}
