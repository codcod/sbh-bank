package com.example.bank;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

// The whole application on a random port, with a Postgres container. The requests go through real HTTP:
// JSON, validation, the services, JPA, the database and back.
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class BankApiIntegrationTests {

    // The test reads only the fields that it needs.
    record AccountJson(UUID id, BigDecimal balance, List<Map<String, Object>> transactions) {
    }

    @Autowired RestTestClient client;

    @Test
    void openDepositTransferAndRead() {
        UUID alice = open("alice");
        UUID bob = open("bob");
        deposit(alice, "100");

        assertThat(transfer(alice, bob, "40")).isEqualTo(HttpStatus.NO_CONTENT);

        client.get().uri("/accounts/{id}", alice).exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.balance").isEqualTo(60.0)
                .jsonPath("$.transactions[1].type").isEqualTo("TRANSFER_OUT");
        assertThat(account(bob).balance()).isEqualByComparingTo("40");
    }

    @Test
    void unknownAccountIsA404Problem() {
        client.get().uri("/accounts/{id}", UUID.randomUUID()).exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.title").isEqualTo("Not Found");
    }

    @Test
    void parallelTransfersKeepTheTotal() throws Exception {
        UUID alice = open("alice");
        UUID bob = open("bob");
        deposit(alice, "100");
        deposit(bob, "100");

        // 40 transfers of 1 EUR on 8 threads, half in each direction. Many of them touch the same rows at the same time.
        List<Callable<HttpStatusCode>> calls = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            boolean aliceToBob = i % 2 == 0;
            calls.add(() -> aliceToBob ? transfer(alice, bob, "1") : transfer(bob, alice, "1"));
        }
        List<HttpStatusCode> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            for (Future<HttpStatusCode> result : pool.invokeAll(calls)) {
                statuses.add(result.get());
            }
        }

        // Each transfer either happens completely (204) or is rejected as a conflict (409). Nothing else.
        assertThat(statuses).allMatch(s -> s == HttpStatus.NO_CONTENT || s == HttpStatus.CONFLICT);
        long done = statuses.stream().filter(s -> s == HttpStatus.NO_CONTENT).count();
        System.out.printf("Parallel transfers: %d done, %d conflicts%n", done, statuses.size() - done);

        AccountJson a = account(alice);
        AccountJson b = account(bob);
        assertThat(a.balance().add(b.balance())).isEqualByComparingTo("200");
        // One deposit, plus one history line for each transfer that happened, in both accounts.
        assertThat(a.transactions()).hasSize(1 + (int) done);
        assertThat(b.transactions()).hasSize(1 + (int) done);
    }

    private UUID open(String owner) {
        return client.post().uri("/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("owner", owner, "currency", "EUR"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(AccountJson.class).returnResult().getResponseBody().id();
    }

    private void deposit(UUID account, String amount) {
        client.post().uri("/accounts/{id}/deposits", account)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", amount, "currency", "EUR"))
                .exchange()
                .expectStatus().isOk();
    }

    private HttpStatusCode transfer(UUID from, UUID to, String amount) {
        return client.post().uri("/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("from", from, "to", to, "amount", amount, "currency", "EUR"))
                .exchange()
                .returnResult().getStatus();
    }

    private AccountJson account(UUID id) {
        return client.get().uri("/accounts/{id}", id).exchange()
                .expectStatus().isOk()
                .expectBody(AccountJson.class).returnResult().getResponseBody();
    }
}
