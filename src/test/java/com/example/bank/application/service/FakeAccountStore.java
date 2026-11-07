package com.example.bank.application.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.example.bank.application.port.out.LoadAccountPort;
import com.example.bank.application.port.out.SaveAccountPort;
import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;

// A hand-written fake for both outbound ports, without Mockito. This is easy because the ports are small
// interfaces in domain terms. It records every save(), so tests can check what the service stored.
class FakeAccountStore implements LoadAccountPort, SaveAccountPort {

    private final Map<AccountId, Account> accounts = new HashMap<>();
    final List<AccountId> saved = new ArrayList<>();

    // Arrange helper: puts an account in the store without counting it as a save by the service.
    Account given(Account account) {
        accounts.put(account.id(), account);
        return account;
    }

    @Override
    public Optional<Account> load(AccountId id) {
        return Optional.ofNullable(accounts.get(id));
    }

    @Override
    public void save(Account account) {
        accounts.put(account.id(), account);
        saved.add(account.id());
    }
}
