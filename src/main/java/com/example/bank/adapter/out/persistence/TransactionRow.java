package com.example.bank.adapter.out.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import com.example.bank.domain.Money;
import com.example.bank.domain.Transaction;

// One row in "transactions". Hibernate can use a record as an embeddable.
@Embeddable
record TransactionRow(@Enumerated(EnumType.STRING) Transaction.Type type, BigDecimal amount,
                      BigDecimal balanceAfter, Instant at) {

    static TransactionRow from(Transaction t) {
        return new TransactionRow(t.type(), t.amount().amount(), t.balanceAfter().amount(), t.at());
    }

    Transaction toDomain(Currency currency) {
        return new Transaction(type, new Money(amount, currency), new Money(balanceAfter, currency), at);
    }
}
