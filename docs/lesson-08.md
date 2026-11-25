# Lesson 8: Integration tests

⏱ ~30 min · tag `lesson-08` · next: Lesson 9, Architecture tests

## Why this lesson

Each test until now stops at a boundary.  Examples are the domain alone,
a fake store, MockMvc without a server, and JPA without the web layer.  In
this lesson, the test starts **the full application on a real port**, with
a Postgres container from Testcontainers.  It sends HTTP requests to the
application.  Then it sends 40 transfers at the same time.  That test found
a real bug: a **deadlock** that gave a 500.  One line of configuration
corrects it.

## What you will build

| File | Change |
| --- | --- |
| `pom.xml` | `+ spring-boot-resttestclient` (test scope) |
| `application.yml` | `+ spring.jpa.properties.hibernate.order_updates: true` |
| `test/.../BankApiIntegrationTests.java` | **New**: `RANDOM_PORT` and `RestTestClient`.  One flow, one 404 and one test with parallel transfers |

## Run it

```bash
git checkout lesson-08
./mvn verify                                   # Run tests (approximately 18 s).
./mvn test -Dtest=BankApiIntegrationTests      # Run only the end-to-end tests.
```

```text
Tomcat started on port 38677 (http) with context path '/'
Started BankApiIntegrationTests in 1.541 seconds (process running for 10.489)
Parallel transfers: 6 done, 34 conflicts
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
```

The numbers of done transfers and conflicts depend on the speed of the
threads.  The test examines the rules that must always be true, not these
numbers.

## Key ideas

### 1. A real server and a real client

```java
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class BankApiIntegrationTests {

    @Autowired RestTestClient client;
```

- `RANDOM_PORT` starts Tomcat on a free port.  The default value of
  `webEnvironment` is `MOCK`.  `MOCK` makes a mock servlet environment and
  does not start a server.
- `RestTestClient` is new in Spring Framework 7.  It has the style of
  `WebTestClient`, for servlet applications.  `@AutoConfigureRestTestClient`
  connects it to the random port.  In Spring Boot 4, it is in its own
  module, `spring-boot-resttestclient`.
- `TestcontainersConfiguration` is the class from lesson 7b.  It does not
  change.

A request goes through all parts of the application.  These are Tomcat,
JSON, validation, the controller, the service and its transaction, JPA,
Postgres and the error handler.

```java
client.get().uri("/accounts/{id}", alice).exchange()
        .expectStatus().isOk()
        .expectBody()
        .jsonPath("$.balance").isEqualTo(60.0)
        .jsonPath("$.transactions[1].type").isEqualTo("TRANSFER_OUT");
```

### 2. Test the JSON, not the DTO

`AccountResponse` is package-private in `adapter.in.web`.  This is correct,
because the client gets JSON, not a Java class.  The test has its own small
record.  The record contains only the fields that the test reads:

```java
record AccountJson(UUID id, BigDecimal balance, List<Map<String, Object>> transactions) {
}
```

If a developer changes the name `balance` in `AccountResponse`, the code
still compiles.  But this test fails.  This is the change of the API
contract that the test must find.

### 3. Many transfers at the same time

```java
// 40 transfers of 1 EUR on 8 threads, half in each direction.
try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
    for (Future<HttpStatusCode> result : pool.invokeAll(calls)) {
        statuses.add(result.get());
    }
}

assertThat(statuses).allMatch(s -> s == HttpStatus.NO_CONTENT || s == HttpStatus.CONFLICT);
assertThat(a.balance().add(b.balance())).isEqualByComparingTo("200");
assertThat(a.transactions()).hasSize(1 + (int) done);
```

The test examines three rules:

1. Each transfer is done (204) or rejected as a conflict (409).
2. The total of the two balances does not change.
3. Each done transfer adds one line to the history of each account.

In Java 21, `ExecutorService` is `AutoCloseable`.  For this reason, the end
of the `try` block waits for all tasks.

### 4. The bug: a deadlock that gave a 500

The first run failed:

```text
Expecting all elements of:
  [204 NO_CONTENT, 409 CONFLICT, 409 CONFLICT, 500 INTERNAL_SERVER_ERROR, 500 INTERNAL_SERVER_ERROR, ...
```

The log shows the cause:

```text
ERROR: deadlock detected
  Detail: Process 82 waits for ShareLock on transaction 767; blocked by process 81.
Process 81 waits for ShareLock on transaction 768; blocked by process 84.
Process 84 waits for ExclusiveLock on tuple (0,8) of relation 16402 of database 16384; blocked by process 82.
  Where: while updating tuple (0,8) in relation "accounts"
org.springframework.dao.CannotAcquireLockException: could not execute statement [ERROR: deadlock detected
```

`@Version` does not lock rows while the use case runs.  But each `UPDATE`
keeps a lock on its row until the commit.  The service saves `from` first,
and then `to`:

```text
alice → bob:  UPDATE alice ✔   …   UPDATE bob   ⏳ waits for the other transaction
bob → alice:  UPDATE bob   ✔   …   UPDATE alice ⏳ waits for the first one       → deadlock
```

After `deadlock_timeout` (1 s), Postgres finds the deadlock and stops one
transaction.  Spring throws `CannotAcquireLockException`.  The error
handler does not know this exception, so the result is a 500.

**The correction:** all transactions must lock the rows in the same
sequence.

```yaml
spring:
  jpa:
    properties:
      hibernate.order_updates: true
```

With this option, Hibernate sorts the `UPDATE` statements of one flush by
entity and ID.  The two transactions update the smaller ID first.  For this
reason, the second transaction waits, and no deadlock occurs.  When the first
transaction commits, the condition `where version = ?` of the second
transaction finds 0 rows.  The result is an
`OptimisticLockingFailureException`, which is a 409.  We ran the test
three times, and no deadlock occurred.  Each run gave `6 done, 34 conflicts`.

### 5. The function of each protection

The same test shows what occurs if you remove a protection.  Exercises 1 and
2 show this.

| Without | Result |
| --- | --- |
| `hibernate.order_updates` | Deadlocks, and some 500 responses |
| `@Version` | 500 responses with `Key (account_id, seq)=(…, 1) already exists`.  The primary key of the history stops the lost update (lesson 7a, exercise 3) |
| `@Transactional` on `transfer` | The test fails with `expected: 200 but was: 201.00`.  The application made money |

### 6. The test pyramid of this project

| Level | Tests | Classes | Time |
| --- | --- | --- | --- |
| The domain, plain Java | 21 | `MoneyTest`, `AccountTest`, `MoneyTransferTest` | Approximately 0.03 s |
| The application with a fake store, and the configuration with `ApplicationContextRunner` | 11 | `AccountServiceTest`, `TransferMoneyServiceTest`, `BankPropertiesValidationTest` | Approximately 0.1 s |
| Slices: `@WebMvcTest` and `@DataJpaTest` | 20 | `*ControllerTests`, `ApiErrorTests`, `AccountPersistenceAdapterTests` | Approximately 3 s |
| The full context: `@SpringBootTest` | 10 | `BankApiIntegrationTests`, `UseCaseWiringTests`, `BankApplicationTests`, `BankProperties*Tests` | Approximately 10 s |

The tests at the bottom examine most of the rules, and each test takes some
milliseconds.  The tests at the top examine that the parts work together.
They also find the problems that occur only with a real server, real threads
and a real database, such as the deadlock.

The class names help.  The classes that start Spring end with `Tests`.  The
other classes end with `Test`.  `./mvn test -Dtest='*Test'` runs only the
fast tests: 32 tests, no containers, approximately 2 s.

## Known problems

- **`RANDOM_PORT` tests do not roll back.**  The server handles each request
  on its own thread, in its own transaction.  `@Transactional` on the test
  method has no effect on that transaction.  The rows stay in the container,
  so each test opens new accounts.
- **Each build now starts 5 containers.**  `RANDOM_PORT` is one more context
  configuration, so it gets one more container.
- **A 409 is the usual response when many requests change the same
  account.**  The application rejected 34 of 40 transfers.  A real client
  must send the request again.  The server does not do this.
- **Examine rules, not numbers.**  The number of done transfers depends on
  the speed of the threads.  A test that expects exactly 6 fails at random.
- **A deadlock costs 1 s.**  Postgres waits for `deadlock_timeout` before it
  looks for deadlocks.  The failed test took 11 s.  When the tests pass, the
  full class takes approximately 2 s.
- **Other code can still cause deadlocks.**  `order_updates` sorts the
  statements of one flush.  If a use case flushes, and then updates more
  rows, it needs a different solution.

## Try it yourself

1. Remove `hibernate.order_updates: true` from `application.yml`.  Run
   `./mvn test -Dtest=BankApiIntegrationTests` some times.  Find the
   deadlock in the log.
   <details><summary>Hint</summary>Search for <code>deadlock
   detected</code>, and read the <code>Detail</code> lines.  Use a transfer
   from alice to bob and a transfer from bob to alice.  Write down the first
   <code>UPDATE</code> of each transaction.</details>
2. Add `hibernate.order_updates` again.  Remove `@Transactional` from
   `TransferMoneyService.transfer`, and run the parallel test.  Why can the
   application make money?
   <details><summary>Hint</summary>Without the transaction of the service,
   <code>load()</code> and <code>save()</code> each get their own persistence
   context.  Which version does the <code>findById</code> in
   <code>save()</code> read?  The Going deeper section of lesson 7a explains
   <code>save()</code> outside a transaction.</details>
3. Write a test with an account that contains 100 EUR, and 10 parallel
   withdrawals of 30 EUR.  The balance must never go below 0.  The balance
   must agree with the number of withdrawals that passed.
   <details><summary>Hint</summary>Copy the code with the pool from
   <code>parallelTransfersKeepTheTotal</code>.  A withdrawal returns 200, not
   204.  Which other statuses are correct: 409, and which other status?
   What does <code>InsufficientFundsException</code> become?</details>

## Summary

- `@SpringBootTest(webEnvironment = RANDOM_PORT)` with `RestTestClient`
  tests the application through real HTTP, with a real database.
- The test reads the JSON into its own records.  It examines the API
  contract, not the DTO classes.
- A test for concurrent requests examines rules: each transfer is complete
  or does not occur, the total does not change, and the history agrees.
- The test found a deadlock between opposite transfers.
  `hibernate.order_updates` locks the rows in one sequence, so the second
  transaction gets a 409.
- Most tests stay at the bottom of the pyramid.  Some full tests find the
  problems that only the full system shows.

## Going deeper (optional)

<details>
<summary>When do you use MockMvc, and when a real server?</summary>

MockMvc calls the `DispatcherServlet` directly, in the thread of the test.
There is no Tomcat, no network and no HTTP serialization.  It is fast, and
a `@Transactional` test can roll back the work of the controller.
A real server tests the full path, with the threads and the transactions of
the server.  Problems with concurrent requests, with the Tomcat
configuration or with servlet filters are visible only there.
`RestTestClient` can also use MockMvc.  The test code is then the same, and
only the setup changes.
</details>

<details>
<summary>Why is <code>hibernate.order_updates</code> not the default?</summary>

Hibernate must sort the statements before each flush.  This has a small
cost, and most applications do not need it.  The Hibernate documentation
gives two advantages: more statements can go into one JDBC batch, and fewer
deadlocks occur when many transactions run at the same time.  The option
sorts only the `UPDATE` statements.  `hibernate.order_inserts` does the same
for `INSERT` statements.
</details>

<details>
<summary>Can the server send a request again after a 409?</summary>

Yes.  Spring Framework 7 has `@Retryable` in
`org.springframework.resilience.annotation`, with
`@EnableResilientMethods`.  The retry must be outside the transaction.
Each new attempt must start a new transaction and load the account again.
A retry in the same transaction uses the same old version again.  Also make
sure that a retry does not apply the request two times.  For a transfer,
this is satisfactory, because a failed attempt changed nothing.
</details>

<details>
<summary>How does pessimistic locking prevent the deadlock?</summary>

With `SELECT ... FOR UPDATE`, the transaction locks the rows when it reads
them.  The other transaction waits before it reads, so no 409 occurs.  But
a deadlock can occur in the same way, if two transactions lock the two
accounts in opposite sequence.  The solution is the same: lock the accounts
in a fixed sequence, for example by ID.  The service must then load the two
accounts in that sequence, not in the sequence `from`, `to`.
</details>

<details>
<summary>What do the Maven Failsafe plugin and <code>*IT</code> classes
do?</summary>

Many projects put slow tests in classes whose names end with `IT`.  The
Surefire plugin runs the unit tests in the `test` phase.  The Failsafe plugin
runs the `*IT` classes in the `integration-test` phase.  A failure then
stops the build in the `verify` phase, after the cleanup.  This course uses
only Surefire and the `Test` / `Tests` names, because the full build takes
less than 20 s.
</details>
