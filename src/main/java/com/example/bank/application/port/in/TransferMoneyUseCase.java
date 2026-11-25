package com.example.bank.application.port.in;

import java.util.Objects;

import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

public interface TransferMoneyUseCase {

    void transfer(Command command);

    // caller: the user who sends the request. It must own the from account. The to account can belong to anyone.
    record Command(AccountId from, AccountId to, Money amount, String caller) {
        public Command {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
            Objects.requireNonNull(amount, "amount");
            Objects.requireNonNull(caller, "caller");
        }
    }
}
