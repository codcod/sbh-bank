package com.example.bank.application.port.in;

import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;

// The read side. Named *Query instead of *UseCase because it changes nothing.
public interface GetAccountQuery {

    Account getAccount(AccountId id);
}
