package com.example.bank.adapter.out.persistence;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.example.bank.application.port.out.LoadAccountPort;
import com.example.bank.application.port.out.SaveAccountPort;
import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;

// Outbound (driven) adapter: implements the ports of the application with JPA.
// The application sees only domain objects. AccountEntity never leaves this package.
@Component
class AccountPersistenceAdapter implements LoadAccountPort, SaveAccountPort {

    private final AccountJpaRepository repository;

    AccountPersistenceAdapter(AccountJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<Account> load(AccountId id) {
        return repository.findById(id.value()).map(AccountEntity::toDomain);
    }

    // In a use case, load() already read this entity in the same transaction, so findById() gets it from the
    // persistence context with no new SELECT. It still has the version from that read. If a different
    // transaction changed the row in between, the UPDATE at commit fails with an optimistic locking error.
    @Override
    public void save(Account account) {
        AccountEntity entity = repository.findById(account.id().value())
                .orElseGet(() -> new AccountEntity(account.id().value()));
        entity.update(account);
        repository.save(entity);
    }
}
