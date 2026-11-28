package com.example.bank;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import javax.crypto.spec.SecretKeySpec;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.client.RestTestClient;

// The whole application on a random port, with a Postgres container. The requests go through real HTTP:
// JSON, validation, the services, JPA, the database and back. Each request has a real signed JWT.
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class BankApiIntegrationTests {

    // The test reads only the fields that it needs.
    record AccountJson(UUID id, BigDecimal balance, List<Map<String, Object>> transactions) {
    }

    @Autowired RestTestClient client;
    @Autowired MeterRegistry registry;

    @Value("${bank.jwt.secret}") String secret;

    @Test
    void openDepositTransferAndRead() {
        UUID alice = open("alice");
        UUID bob = open("bob");
        deposit("alice", alice, "100");

        assertThat(transfer("alice", alice, bob, "40")).isEqualTo(HttpStatus.NO_CONTENT);

        client.get().uri("/accounts/{id}", alice).headers(asUser("alice")).exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.balance").isEqualTo(60.0)
                .jsonPath("$.transactions[1].type").isEqualTo("TRANSFER_OUT");
        assertThat(account("bob", bob).balance()).isEqualByComparingTo("40");
    }

    @Test
    void unknownAccountIsA404Problem() {
        client.get().uri("/accounts/{id}", UUID.randomUUID()).headers(asUser("alice")).exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.title").isEqualTo("Not Found");
    }

    @Test
    void withoutAValidTokenIs401() {
        UUID alice = open("alice");

        client.get().uri("/accounts/{id}", alice).exchange()
                .expectStatus().isUnauthorized();
        String forged = token("alice", "a-different-secret-with-32-characters-or-more");
        client.get().uri("/accounts/{id}", alice).headers(headers -> headers.setBearerAuth(forged)).exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().value(HttpHeaders.WWW_AUTHENTICATE, value -> assertThat(value).contains("invalid_token"));
    }

    @Test
    void theAccountOfADifferentUserIsA404() {
        UUID alice = open("alice");
        UUID bob = open("bob");
        deposit("alice", alice, "100");

        client.get().uri("/accounts/{id}", alice).headers(asUser("bob")).exchange()
                .expectStatus().isNotFound();
        assertThat(transfer("bob", alice, bob, "50")).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(account("alice", alice).balance()).isEqualByComparingTo("100");
    }

    @Test
    void devTokenEndpointDoesNotExistOutsideTheDevProfile() {
        client.post().uri("/dev/token?sub=alice").exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void healthIsPublicTheOtherEndpointsNeedAToken() {
        // Without a token: only the status. With a token: also the details of each component (show-details: when-authorized).
        client.get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.components").doesNotExist();
        client.get().uri("/actuator/health").headers(asUser("alice")).exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.components.db.status").isEqualTo("UP");
        client.get().uri("/actuator/health/readiness").exchange()
                .expectStatus().isOk();
        client.get().uri("/actuator/metrics").exchange()
                .expectStatus().isUnauthorized();
        client.get().uri("/actuator/info").exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void parallelTransfersKeepTheTotal() throws Exception {
        UUID alice = open("alice");
        UUID bob = open("bob");
        deposit("alice", alice, "100");
        deposit("bob", bob, "100");

        // 40 transfers of 1 EUR on 8 threads, half in each direction. Many of them touch the same rows at the same time.
        List<Callable<HttpStatusCode>> calls = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            boolean aliceToBob = i % 2 == 0;
            calls.add(() -> aliceToBob ? transfer("alice", alice, bob, "1") : transfer("bob", bob, alice, "1"));
        }
        long before = registry.summary("bank.transfers", "currency", "EUR").count();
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

        AccountJson a = account("alice", alice);
        AccountJson b = account("bob", bob);
        assertThat(a.balance().add(b.balance())).isEqualByComparingTo("200");
        // One deposit, plus one history line for each transfer that happened, in both accounts.
        assertThat(a.transactions()).hasSize(1 + (int) done);
        assertThat(b.transactions()).hasSize(1 + (int) done);
        // The metric counts only the transfers that were committed, not the 409 conflicts.
        assertThat(registry.summary("bank.transfers", "currency", "EUR").count() - before).isEqualTo(done);
    }

    // Signs a token with the secret from application.yml. An identity provider does the same for a real client.
    private String token(String user, String secret) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(user).issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        return NimbusJwtEncoder.withSecretKey(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .build().encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private Consumer<HttpHeaders> asUser(String user) {
        String token = token(user, secret);
        return headers -> headers.setBearerAuth(token);
    }

    private UUID open(String owner) {
        return client.post().uri("/accounts").headers(asUser(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("currency", "EUR"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(AccountJson.class).returnResult().getResponseBody().id();
    }

    private void deposit(String user, UUID account, String amount) {
        client.post().uri("/accounts/{id}/deposits", account).headers(asUser(user))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", amount, "currency", "EUR"))
                .exchange()
                .expectStatus().isOk();
    }

    private HttpStatusCode transfer(String user, UUID from, UUID to, String amount) {
        return client.post().uri("/transfers").headers(asUser(user))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("from", from, "to", to, "amount", amount, "currency", "EUR"))
                .exchange()
                .returnResult().getStatus();
    }

    private AccountJson account(String user, UUID id) {
        return client.get().uri("/accounts/{id}", id).headers(asUser(user)).exchange()
                .expectStatus().isOk()
                .expectBody(AccountJson.class).returnResult().getResponseBody();
    }
}
