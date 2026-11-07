package com.example.bank.application.port.out;

import java.util.Optional;

import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;

// Outbound port: what the application needs from the outside world, in domain terms.
// The application owns this interface. An adapter implements it (in memory now, JPA in lesson 7a).
public interface LoadAccountPort {

    Optional<Account> load(AccountId id);
}
