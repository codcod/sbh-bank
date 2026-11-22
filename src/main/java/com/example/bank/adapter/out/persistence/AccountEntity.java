package com.example.bank.adapter.out.persistence;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.example.bank.domain.Account;
import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

// The JPA view of an account: one row in "accounts", plus its rows in "transactions".
// It is not the domain Account. JPA needs a no-argument constructor, mutable fields and a version column,
// and the domain needs none of these. The two methods at the end convert between them.
@Entity
@Table(name = "accounts")
class AccountEntity {

    @Id
    private UUID id;
    private String owner;
    private Currency currency;
    private BigDecimal balance;

    // Optimistic locking: each UPDATE checks and increments this value.
    @Version
    private Long version;

    // A list of values, not of entities: a transaction has no identity of its own.
    // EAGER, because toDomain() always needs the whole history. Then a load outside a transaction works too.
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "transactions", joinColumns = @JoinColumn(name = "account_id"))
    @OrderColumn(name = "seq")
    private List<TransactionRow> transactions = new ArrayList<>();

    protected AccountEntity() {
        // for JPA
    }

    AccountEntity(UUID id) {
        this.id = id;
    }

    Account toDomain() {
        return Account.restore(new AccountId(id), owner, currency, new Money(balance, currency),
                transactions.stream().map(row -> row.toDomain(currency)).toList());
    }

    // Copies the state of the domain account into this entity.
    // The history only grows, so only the new transactions are added.
    void update(Account account) {
        owner = account.owner();
        currency = account.currency();
        balance = account.balance().amount();
        account.transactions().stream()
                .skip(transactions.size())
                .map(TransactionRow::from)
                .forEach(transactions::add);
    }
}
