package com.example.bank.application.port.in;

import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;

// The read side. Named *Query instead of *UseCase because it changes nothing.
public interface GetAccountQuery {

    // Only the owner can read an account. For all other callers, it does not exist.
    Account getAccount(AccountId id, String caller);
}
