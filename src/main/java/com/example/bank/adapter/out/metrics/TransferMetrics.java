package com.example.bank.adapter.out.metrics;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import com.example.bank.application.TransferCompleted;

// Outbound adapter: turns TransferCompleted events into the metric bank.transfers.
// The metric has the count, the total and the maximum of the amounts, with one series per currency.
@Component
class TransferMetrics {

    private final MeterRegistry registry;

    TransferMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    // Runs after the commit, so a transfer that is rolled back (for example a 409 conflict) is not counted.
    @TransactionalEventListener
    void on(TransferCompleted event) {
        DistributionSummary.builder("bank.transfers")
                .description("Completed transfers and their amounts")
                .tag("currency", event.amount().currency().getCurrencyCode())
                .register(registry)   // gives the existing meter after the first call
                .record(event.amount().amount().doubleValue());
    }
}
