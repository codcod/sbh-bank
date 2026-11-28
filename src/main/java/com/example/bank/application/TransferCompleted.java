package com.example.bank.application;

import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

// The application publishes this event when a transfer is done. Listeners in adapters react to it,
// so the application does not need to know about metrics, audit logs or notifications.
public record TransferCompleted(AccountId from, AccountId to, Money amount) {
}
