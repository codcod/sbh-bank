# Lesson 11: Observability

⏱ ~30 min · tag `lesson-11` · next: [Lesson 12, Packaging](lesson-12.md)

## Why this lesson

The application works, but from the outside you cannot see its state.  Is it
alive?  Is it ready for traffic?  Which commit does it run?  How much money
does it move?  The actuator answers the first three questions for load
balancers, Kubernetes and dashboards.  One custom Micrometer metric answers
the last question.  You will also see why a metric inside a transaction can
give incorrect numbers.

## What you will build

| File | Change |
| --- | --- |
| `pom.xml` | `+ spring-boot-starter-actuator`, the `build-info` goal of the Spring Boot plugin, and `git-commit-id-maven-plugin` |
| `application.yml` | `management.*`: health, info and metrics are exposed.  Details only with a token.  The probes, and `db` in the readiness group |
| `application-dev.yml` | All endpoints are exposed.  The health details are always visible |
| `adapter/in/web/SecurityConfig.java` | `GET /actuator/health/**` is public.  All other actuator endpoints need a token |
| `application/TransferCompleted.java` | **New**: the event of a completed transfer |
| `TransferMoneyService` | Publishes `TransferCompleted` |
| `adapter/out/metrics/TransferMetrics.java` | **New**: a listener after the commit.  It records the metric `bank.transfers` |
| Tests | The service test examines the event.  `BankApiIntegrationTests`: health is public, the other endpoints give 401, and the metric counts only committed transfers |

## Run it

```bash
git checkout lesson-11
./mvn verify                          # Run the 72 tests (approximately 20 s).
docker compose up -d                  # Start the application with the dev profile.
docker compose logs -f app            # Wait for "Started BankApplication", then Ctrl-C.
```

The health endpoint is public.  Info and metrics need a token:

```bash
curl -s localhost:8080/actuator/health/liveness
curl -s localhost:8080/actuator/health/readiness
curl -s -o /dev/null -w '%{http_code}\n' localhost:8080/actuator/info
```

```text
{"status":"UP"}
{"components":{"db":{"details":{"database":"PostgreSQL","validationQuery":"isValid()"},"status":"UP"},"readinessState":{"status":"UP"}},"status":"UP"}
401
```

With a token, `/actuator/info` shows the build and the commit:

```bash
T=$(curl -s -X POST 'localhost:8080/dev/token?sub=alice'); A="Authorization: Bearer $T"
curl -s localhost:8080/actuator/info -H "$A"
```

```text
{"git":{"branch":"main","commit":{"id":"937237b","time":"2026-11-25T12:03:26Z"}},"build":{"artifact":"bank","name":"bank","time":"2026-11-25T12:09:18.771Z","version":"0.0.1-SNAPSHOT","group":"com.example"}}
```

Your values are different.  The tag `lesson-11` is a different commit, and
a checked-out tag has no branch.

Do these steps with the commands from lesson 10:

1. Open one account for alice and one account for bob.
2. Deposit 100 EUR into the account of alice.
3. Transfer 40 EUR and 25 EUR to bob.  Each answer is 204.
4. Transfer 500 EUR to bob.  The answer is 422, because the balance is too low.

Then read the metric:

```bash
curl -s localhost:8080/actuator/metrics/bank.transfers -H "$A"
```

```text
{"availableTags":[{"tag":"currency","values":["EUR"]}],"description":"Completed transfers and their amounts",
 "measurements":[{"statistic":"COUNT","value":2.0},{"statistic":"TOTAL","value":65.0},{"statistic":"MAX","value":40.0}],"name":"bank.transfers"}
```

The metric has two transfers and 65 EUR in total.  The rejected transfer is
not in the metric.  When you are done, run `docker compose down`.

## Key ideas

### 1. An exposed endpoint is not always a public endpoint

The actuator has many endpoints.  Two settings control who can see them:

| Setting | Controls | This application |
| --- | --- | --- |
| `management.endpoints.web.exposure.include` | Which endpoints exist over HTTP | `health, info, metrics`, and `*` in dev |
| The `SecurityFilterChain` | Who can call them | Only `GET /actuator/health/**` is `permitAll` |

```java
.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
.anyRequest().authenticated())
```

With `*`, the dev profile also exposes `beans`, `conditions`, `configprops`,
`env`, `loggers`, `mappings`, `threaddump` and more.  The `conditions`
endpoint gives the conditions report of lesson 1 while the application
runs.  All these endpoints need a token.  The `env` endpoint hides
the values, for example `bank.jwt.secret` shows `"value":"******"`.

With `show-details: when-authorized`, a request without a token gets only
`{"status":"UP",...}`.  A request with a token also gets the components,
for example `db` and `diskSpace`.  The dev profile sets `always`.

### 2. Liveness and readiness are different questions

```yaml
management:
  endpoint:
    health:
      probes:
        enabled: true                     # Spring Boot sets this automatically only on Kubernetes.
      group:
        readiness:
          include: readinessState, db
```

- **Liveness**: is the process broken?  If the answer is yes, the platform
  restarts the process.
- **Readiness**: can the process accept requests now?  If the answer is no,
  the platform sends no traffic to it.  It does not restart the process.

Stop the database, and then send the two requests:

```bash
docker compose stop db
curl -s -w '  -> %{http_code} in %{time_total}s\n' localhost:8080/actuator/health/readiness
curl -s -w '  -> %{http_code} in %{time_total}s\n' localhost:8080/actuator/health/liveness
docker compose start db
```

```text
{"components":{"db":{"details":{"error":"org.springframework.jdbc.CannotGetJdbcConnectionException: Failed to obtain JDBC Connection"},"status":"DOWN"},"readinessState":{"status":"UP"}},"status":"DOWN"}  -> 503 in 30.025072s
{"status":"UP"}  -> 200 in 0.006667s
```

The application is not ready (503), but it is alive (200).  A restart does
not repair the database.  For this reason, the liveness group does not
include `db`.

### 3. The build makes the build data and the git data

```xml
<plugin>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-maven-plugin</artifactId>
    <executions><execution><goals><goal>build-info</goal></goals></execution></executions>
</plugin>
<plugin>
    <groupId>io.github.git-commit-id</groupId>
    <artifactId>git-commit-id-maven-plugin</artifactId>
    <configuration><failOnNoGitDirectory>false</failOnNoGitDirectory></configuration>
</plugin>
```

The two plugins write `META-INF/build-info.properties` and `git.properties`
into `target/classes`.  Spring Boot finds the files and adds the `build`
section and the `git` section to `/actuator/info`.  The Spring Boot parent
sets the version and the execution of the git plugin.  For this reason,
these lines are sufficient.

`failOnNoGitDirectory=false` is necessary for a copy without `.git`, for
example a ZIP download or the Docker build of lesson 12.  Such a copy
builds, but `/actuator/info` shows an empty `"git":{}` section.

### 4. The HTTP metrics are already available

Spring Boot measures each request in `http.server.requests`, with tags.  You
can filter by tag:

```bash
curl -s 'localhost:8080/actuator/metrics/http.server.requests?tag=uri:/transfers' -H "$A"
curl -s 'localhost:8080/actuator/metrics/http.server.requests?tag=uri:/transfers&tag=status:422' -H "$A"
```

```text
{"availableTags":[{"tag":"exception","values":["none"]},{"tag":"method","values":["POST"]},{"tag":"error","values":["none"]},
 {"tag":"outcome","values":["CLIENT_ERROR","SUCCESS"]},{"tag":"status","values":["422","204"]}],"baseUnit":"seconds",
 "measurements":[{"statistic":"COUNT","value":3.0},{"statistic":"TOTAL_TIME","value":0.031362042},{"statistic":"MAX","value":0.014416416}],"name":"http.server.requests"}
{..."measurements":[{"statistic":"COUNT","value":1.0},...],"name":"http.server.requests"}
```

The `uri` tag contains the pattern (`/accounts/{id}`), not the real path.
As a result, the number of time series stays small.  The rate, the duration
and the errors of each endpoint need no code.  A custom metric is
necessary only for data that HTTP does not know, here the money.

### 5. A business metric after the commit

The first idea is a `MeterRegistry` in `TransferMoneyService`.  The service
records the metric after the two saves.  The parallel test of lesson 8
shows the problem:

```text
Parallel transfers: 6 done, 34 conflicts
BankApiIntegrationTests.parallelTransfersKeepTheTotal:138
expected: 6L
 but was: 40L
```

The 409 conflicts occur at the **commit**, after the service method
returns.  The metric counted 34 transfers that were rolled back.  For this
reason, the service only tells what occurred, and an adapter records the
metric after the commit:

```java
// TransferMoneyService, after the two saves
events.publishEvent(new TransferCompleted(from.id(), to.id(), command.amount()));
```

```java
@Component
class TransferMetrics {                                   // adapter/out/metrics

    @TransactionalEventListener                           // The default phase is AFTER_COMMIT.
    void on(TransferCompleted event) {
        DistributionSummary.builder("bank.transfers")
                .description("Completed transfers and their amounts")
                .tag("currency", event.amount().currency().getCurrencyCode())
                .register(registry)
                .record(event.amount().amount().doubleValue());
    }
}
```

- A `DistributionSummary` gives the count, the total and the maximum in one
  meter.  It has one series for each currency, because a sum of EUR and USD
  has no meaning.
- `ApplicationEventPublisher` has one abstract method.  For this reason, the
  service test gives `events::add` and examines the list.  The unit test
  needs no Spring and no Micrometer.
- `BankApiIntegrationTests` examines that the metric increases by the
  number of 204 answers, not more.
- The domain stays plain Java.  The application knows the event publisher
  of Spring, as it already knows `@Transactional`.  Only the adapter knows
  Micrometer.

## Known problems

- **Readiness takes 30 s when the database is stopped.**  The `db` check
  waits for a connection from Hikari, and the default `connection-timeout`
  is 30 s.  A Kubernetes probe stops after 1 s, so the probe fails.  But the
  slow checks stay open in the application (exercise 2).
- **The `exception` tag is `none` for handled errors.**  `ApiExceptionHandler`
  changes the exception into a 422, so the tag is empty.  Filter by `status`
  or by `outcome`.
- **`permitAll` does not ignore the token.**  `/actuator/health` with a bad
  token gives 401, not 200.  A probe must send no `Authorization` header.
- **Do not tag by user or by account id.**  Each value of a tag makes a new
  time series, so the memory increases with the number of users.  Use small,
  fixed sets of values, for example currency, status and outcome.
- **Without a transaction, `@TransactionalEventListener` ignores the event.**
  No error occurs, and the metric does not change.  If the publisher can
  run outside a transaction, set `fallbackExecution = true`.
- **`*` in dev exposes `threaddump`, `env` and `loggers`.**  `loggers` can
  also change the log levels.  These endpoints need a token, but in dev each
  user name gets a token.  Do not use `*` in prod.

## Try it yourself

1. In `TransferMetrics`, replace `@TransactionalEventListener` with
   `@EventListener`.  Run `BankApiIntegrationTests`.  Which test fails, and
   which numbers does it show?
   <details><summary>Hint</summary>When does an
   <code>@EventListener</code> run: before the commit or after the commit?
   Where does the 409 come from?  Compare the result with the output in key
   idea 5.</details>
2. Make `/actuator/health/readiness` answer in approximately 2 s when the
   database is stopped.
   <details><summary>Hint</summary>The time comes from the connection pool,
   not from the actuator.  Find a <code>spring.datasource.hikari.*</code>
   property.  Set it with an environment variable in
   <code>compose.yaml</code>, or in <code>application.yml</code>.  What does
   a short value do to normal requests under a high load?</details>
3. Activate the SQL log through `/actuator/loggers` while the application
   runs, without a restart.  Then deactivate it again.
   <details><summary>Hint</summary><code>GET
   /actuator/loggers/org.hibernate.SQL</code> shows the level.  A
   <code>POST</code> to the same URL with
   <code>{"configuredLevel":"DEBUG"}</code> changes it (204).  The value
   <code>null</code> resets it.  Watch the output of <code>docker compose
   logs -f app</code>.</details>

## Summary

- The actuator gives health, info and metrics.  The exposure controls which
  endpoints exist over HTTP.  The filter chain controls who can call them.
  Here, only health is public.
- Liveness asks "must the platform restart me?".  Readiness asks "can I get
  traffic?".  The database is a part of readiness only.
- `build-info` and `git-commit-id-maven-plugin` tell you which build and
  which commit run.
- `http.server.requests` gives the rate, the duration and the errors of each
  endpoint without code.  Add custom metrics only for business data.
- Record a business metric after the commit.  The service publishes an
  event, and an adapter changes it into a metric.  A metric inside the
  transaction also counts the work that was rolled back.

## Going deeper (optional)

<details>
<summary>Which layer of the hexagon owns the metrics?</summary>

| Location | Advantage | Problem |
| --- | --- | --- |
| `MeterRegistry` in the service | One line, and all adapters are measured | Counts work that is rolled back.  Micrometer in the application |
| An outbound port, for example `TransferMetricsPort` | No Micrometer in the application, and a fake in the tests | Also inside the transaction, so it has the same problem |
| An event and a listener after the commit (this course) | Correct numbers.  Other listeners can use the same event, for example an audit log | Spring events in the application, and one more class |
| The web adapter, or only `http.server.requests` | No code in the core | A different adapter, for example a message listener, is not measured.  HTTP does not know the amount |
| `@Observed` on the service | No code in the method | Needs `spring-boot-starter-aspectj`.  It measures the method call, and the commit can occur outside that measurement |

Many teams put Micrometer directly in the service.  Micrometer is a facade,
as SLF4J is for logs, and few teams put logs behind a port.  This is a
correct choice for counters of attempts.  For numbers of completed business
operations, the moment of the commit is important.
</details>

<details>
<summary>Why does the liveness group not include the database?</summary>

If the database stops and liveness includes `db`, each copy of the
application fails liveness at the same time.  Kubernetes then restarts all
copies.  The restarts do not repair the database, but they add load: each
new copy opens connections and runs the Flyway check.  When the database
is available again, all copies start at the same time.

Liveness must fail only when a restart can help, for example after a
deadlock in the application.  The application can set the state itself with
`AvailabilityChangeEvent.publish(context, LivenessState.BROKEN)`.
</details>

<details>
<summary>How do you send the metrics to Prometheus?</summary>

1. Add `io.micrometer:micrometer-registry-prometheus`.  The BOM of Spring
   Boot manages its version.
2. Add `prometheus` to `management.endpoints.web.exposure.include`.
3. Configure Prometheus to read `/actuator/prometheus`.

Prometheus usually has no JWT.  You have two options:

- Permit `/actuator/prometheus` in the filter chain, and block it in the
  network.
- Move the actuator to a second port with `management.server.port: 9090`.
  Only the internal network can reach that port.

The names change in the Prometheus format: `bank.transfers` becomes
`bank_transfers_count`, `bank_transfers_sum` and `bank_transfers_max`.
</details>

<details>
<summary>What about traces?</summary>

Metrics give numbers, and logs give single events.  A trace shows one request
through all services, with the duration of each step.  Micrometer
Observation is the API of Spring for metrics and traces together.  Spring
MVC and the HTTP clients of Spring already use it.

For traces, Spring Boot 4 has `spring-boot-starter-opentelemetry`.  It sends
the traces with OTLP, for example to Jaeger or Grafana Tempo.  The trace id
and the span id then also appear in the log lines.  This application has
only one service, so a trace adds little here.
</details>

<details>
<summary>What changed from Spring Boot 3?</summary>

- The starter has the same name: `spring-boot-starter-actuator`.  Inside, it
  is split into modules, for example `spring-boot-health`,
  `spring-boot-micrometer-metrics` and `spring-boot-micrometer-observation`.
- Tests: `@AutoConfigureObservability` does not exist any more.  Use
  `@AutoConfigureMetrics` or `@AutoConfigureTracing`.  Without them, a test
  has only an in-memory `MeterRegistry`.  This is sufficient for the
  integration test of this lesson.
- Since Spring Boot 3.4, `management.endpoint.<id>.access` (`none`,
  `read-only`, `unrestricted`) controls an endpoint.  It replaces
  `management.endpoint.<id>.enabled`.

</details>
