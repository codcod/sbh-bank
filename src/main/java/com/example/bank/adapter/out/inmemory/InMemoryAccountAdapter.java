package com.example.bank.adapter.out.inmemory;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.example.bank.application.port.out.LoadAccountPort;
import com.example.bank.application.port.out.SaveAccountPort;
import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;

// Temporary outbound adapter, so the app runs before there is a database. Lesson 7a replaces it with JPA.
// Shortcut: it stores live object references, so a loaded Account changes in the map even without save(),
// and there are no transactions or locking. The JPA adapter fixes all of this.
@Component
class InMemoryAccountAdapter implements LoadAccountPort, SaveAccountPort {

    private final Map<AccountId, Account> accounts = new ConcurrentHashMap<>();

    @Override
    public Optional<Account> load(AccountId id) {
        return Optional.ofNullable(accounts.get(id));
    }

    @Override
    public void save(Account account) {
        accounts.put(account.id(), account);
    }
}
