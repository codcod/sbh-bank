package com.example.bank.application.port.in;

import java.util.Objects;

import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

public interface WithdrawUseCase {

    void withdraw(Command command);

    // caller: the user who sends the request. Only the owner of the account can use it.
    record Command(AccountId accountId, Money amount, String caller) {
        public Command {
            Objects.requireNonNull(accountId, "accountId");
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(caller, "caller");
        }
    }
}
