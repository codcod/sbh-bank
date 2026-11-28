# Lesson 4: Ports and use cases

⏱ ~30 min · tag `lesson-04` · next: [Lesson 5, Web adapter](lesson-05.md)

## Why this lesson

The domain from lesson 3 contains the rules.  But no code can call the domain
yet, and no code stores the accounts.  This lesson adds the application layer
around the domain:

- **Inbound ports** show what the application can do.
- **Outbound ports** show what the application needs from the outside world.
- **Services** connect the two.

Spring connects the parts.  The tests do not need Spring.

## What you will build

```text
com.example.bank
├── BankApplication.java            + @Bean Clock
├── domain/…                        (lesson 3, no change)
├── application/
│   ├── AccountNotFoundException.java
│   ├── UnsupportedCurrencyException.java
│   ├── port/in/   OpenAccountUseCase, DepositUseCase, WithdrawUseCase, TransferMoneyUseCase, GetAccountQuery
│   ├── port/out/  LoadAccountPort, SaveAccountPort
│   └── service/   AccountService, TransferMoneyService
└── adapter/out/inmemory/InMemoryAccountAdapter.java   (temporary, lesson 7a replaces it with JPA)
```

| File | Change |
| --- | --- |
| `pom.xml` | Added `org.springframework:spring-tx` for `@Transactional`.  The version comes from the BOM |
| `src/test/.../application/service/FakeAccountStore.java` | A fake for the two outbound ports.  You write it yourself |
| `src/test/.../application/service/AccountServiceTest.java` | 5 plain unit tests |
| `src/test/.../application/service/TransferMoneyServiceTest.java` | 3 plain unit tests |
| `src/test/.../UseCaseWiringTests.java` | 2 tests with `@SpringBootTest`: the connections, and the proof that `@Transactional` has no effect yet |

## Run it

```bash
git checkout lesson-04
./mvn verify                         # Run the 35 tests.
./mvn test -Dtest='*ServiceTest'     # Run only the 8 service tests.
```

This lesson has no new HTTP endpoint.  Lesson 5 adds the REST controllers.
At this time, `UseCaseWiringTests` calls the use cases.

## Key ideas

### 1. Ports: which part calls which part

```text
   driving side                                           driven side
 (calls the app)                                      (called by the app)

 [REST, lesson 5] ──► port/in ──► service ──► domain
                     (UseCase)      │
                                    └──► port/out ◄── [InMemoryAccountAdapter]
                                       (Load/Save)    [JPA adapter, lesson 7a]
```

- **An inbound (driving) port** is an interface that the outside world
  calls.  A controller uses `TransferMoneyUseCase`.  It never uses
  `TransferMoneyService`.
- **An outbound (driven) port** is an interface that the application calls.
  An adapter implements it.  Because the application owns this interface,
  the interface uses domain types, for example
  `Optional<Account> load(AccountId)`.  It does not use JPA types.
- **All arrows point inward.**  The adapter depends on the port.  The port
  does not know about the adapter.  This is dependency inversion.  It is the
  central idea of hexagonal architecture.

`LoadAccountPort` and `SaveAccountPort` are two separate interfaces, so
a use case that only reads data needs only `LoadAccountPort`.  One adapter
implements the two interfaces.

### 2. One interface for each use case, with a command record

```java
public interface TransferMoneyUseCase {
    void transfer(Command command);

    record Command(AccountId from, AccountId to, Money amount) {
        public Command { Objects.requireNonNull(from, "from"); ... }
    }
}
```

- **One use case has one interface.**  A caller sees only the operations that
  it needs.  For example, the controller for transfers cannot open accounts.
- **The command is a record in the port.**  The method has one typed
  parameter.  If you add a field, the method signature does not change.  The
  command uses domain types (`AccountId`, `Money`).  This is why the adapter
  must convert the raw input before it calls the port.
- **The command examines the structure.  The domain examines the rules.**
  A command refuses `null`.  The domain decides if a withdrawal is permitted.
- The name of a port that only reads data ends in `Query`, for example
  `GetAccountQuery`.  The name shows that the operation changes nothing.

One service can implement more than one port.  For example,
`AccountService` implements `OpenAccountUseCase`, `DepositUseCase`,
`WithdrawUseCase` and `GetAccountQuery`.  Because the callers do not know
this, you can divide the service later without a change to the callers.

### 3. The service coordinates, the domain decides

Each service method has the same three steps: load, let the domain do the
work, save.

```java
@Transactional
public void transfer(Command command) {
    Account from = load(command.from());                                           // 1. load through the outbound port
    Account to = load(command.to());
    Money limit = new Money(bankProperties.transfer().maxAmount(), command.amount().currency());
    MoneyTransfer.transfer(from, to, command.amount(), limit, Instant.now(clock)); // 2. the domain decides
    saveAccountPort.save(from);                                                    // 3. save through the outbound port
    saveAccountPort.save(to);
}
```

The service has no `if (balance < amount)`.  A business rule in a service is
a sign of a problem.  The rule belongs in the domain.  The service is
responsible for these items:

- **Lookups.**  "The account does not exist" is the result of a lookup.  It
  is not a business rule.  For this reason, `AccountNotFoundException` is in
  the `application` package.
- **Rules from the configuration.**  `open()` examines
  `bank.supported-currencies`.  If the currency is not in the list, it throws
  `UnsupportedCurrencyException`.
- **The conversion of configuration values to domain values.**  The service
  makes `Money limit` from `BigDecimal maxAmount` and the currency.
- **The current time.**  `BankApplication` declares a `Clock` bean
  (`Clock.systemUTC()`).  The services call `Instant.now(clock)`.  The tests
  use `Clock.fixed(...)`.
- **The transaction boundary** (refer to key idea 4).

The services are **package-private** (`class AccountService`).  Code outside
`application.service` cannot use them.  It can use only the port interfaces.
Spring can create package-private beans.

### 4. `@Transactional`: the correct location, and why it has no effect yet

**The location.**  Put `@Transactional` on the service method.  This is the
boundary of the use case.  One use case is one transaction.  A transfer saves
two accounts.  With a real database, the two rows change together, or no row
changes.  The controller is not a good location, because a transaction there
contains too much.  The adapter is not a good location, because each save
then gets its own transaction.

**At this time, `@Transactional` has no effect.**  To see this, start the
application with the conditions report from lesson 1:

```bash
./mvn -q spring-boot:run -Dspring-boot.run.arguments="--debug --spring.main.web-application-type=none" | grep -ci transaction
0
```

In Spring Boot 4, the auto-configuration for transactions is part of the JDBC
and JPA modules.  The project does not have these modules yet.  Without
a `TransactionManager`, Spring does not put a proxy around the services.
`UseCaseWiringTests` examines this:

```java
assertThat(AopUtils.isAopProxy(transfer)).isFalse();   // becomes isTrue() in lesson 7a
```

The project needs `spring-tx` only to compile the annotation.  In lesson 7a,
the JPA starter adds it.

### 5. Test the services with fakes

```java
FakeAccountStore store = new FakeAccountStore();               // implements both outbound ports
AccountService service = new AccountService(store, store, props, Clock.fixed(NOW, ZoneOffset.UTC));
```

- **The tests use no Spring and no Mockito.**  The ports are small interfaces.
  In this way, the fake has approximately 20 lines, and it works like a real
  store.
- **The fake records each `save()`.**  In this way, the tests examine the
  important result.  For example, `failedWithdrawalIsNotSaved` examines that
  `store.saved` is empty.
- `given(...)` puts data in the store.  It does not count as a save.
- `TransferMoneyServiceTest` uses a **low limit of 100 EUR**.  This proves
  that the service uses the configured value, and not a fixed value in the
  code.

A mock examines the calls, for example "the service called `save` one time with
X".  That way, the test depends on the implementation.  A fake examines the
results, for example "the store contains the account with the balance 60". Use
fakes for outbound ports.  Lesson 5 uses mocks, because the controller test
examines only which port the controller called.

### 6. One Spring test for the connections

`UseCaseWiringTests` injects **only port interfaces**.  It does these steps
through the real services and the in-memory adapter: open, deposit,
transfer, get.  One such test is sufficient.  The fast tests examine the
logic.

| Test class | Type | Tests | Time |
| --- | --- | --- | --- |
| `AccountServiceTest` | Plain JUnit with a fake | 5 | 0.012 s |
| `TransferMoneyServiceTest` | Plain JUnit with a fake | 3 | 0.007 s |
| `UseCaseWiringTests` | `@SpringBootTest` | 2 | 1.812 s |

## Known problems

- **`@Transactional` uses a proxy.**  If a method calls a different
  `@Transactional` method in the same class, the call does not go through the
  proxy.  In consequence, Spring ignores the `@Transactional` settings of the
  called method.
- **By default, only unchecked exceptions cause a rollback.**  A checked
  exception commits the transaction.  The domain exceptions are unchecked.
  So, this is not a problem here.
- **The in-memory adapter and the fake store the real `Account` objects.**
  `load()` returns the object in the map, not a copy.  As a result, a change
  to a loaded account is visible in the store immediately, also without
  `save()`.  A database returns a new object.  There, a change without
  `save()` is lost.  This means that the balance in the fake cannot show if
  the service called `save()`.  For this reason, the fake records each call to
  `save()` in the list `saved`, and the tests examine this list.
- **The in-memory adapter has no locks.**  Two concurrent requests can
  change the same `Account` object.  Lesson 7a adds optimistic locks.
- **`GetAccountQuery` returns the domain `Account`.**  The caller can call the
  methods that change it.  In lesson 5, the controller converts it to
  a response DTO immediately.
- **`application` imports `config.BankProperties`.**  This record has one
  Spring annotation.  This is a practical exception.  The ArchUnit rules in
  lesson 9 permit it.

## Try it yourself

1. Remove `@Component` from `InMemoryAccountAdapter`.  Run `./mvn verify`.
   Which bean is missing?  Which class needs it?
   <details><summary>Hint</summary>Find <code>APPLICATION FAILED TO
   START</code> and the line "Parameter 0 of constructor in ...".  The answer
   is a port, not an adapter.</details>
2. Add a `CloseAccountUseCase`.  You can close an account only if its balance
   is zero.  Where does this rule go: in the service or in the domain?
   <details><summary>Hint</summary>A different use case can also change the
   account.  Is the rule then still true?  A rule that protects an entity
   belongs in the entity.</details>
3. In `TransferMoneyServiceTest`, replace the fake with Mockito
   (`mock(LoadAccountPort.class)`, `when(...).thenReturn(...)`).  Compare the
   two versions of the test.
   <details><summary>Hint</summary>The test starter already contains
   Mockito.  How do you examine "the service saved nothing" with
   a mock?</details>

## Summary

- An inbound port is an interface for one use case.  Its command record uses
  domain types.  The callers use only the port.
- An outbound port belongs to the application and uses domain types.  An
  adapter implements it.
- A service loads the data, lets the domain decide, and saves the data.  It
  is responsible for lookups, rules from the configuration, the clock and the
  transaction.
- `@Transactional` goes on the service method.  It has no effect until lesson
  7a adds a `TransactionManager`.
- Fakes keep the service tests fast, and the tests examine results.  One
  `@SpringBootTest` examines the connections.

## Going deeper (optional)

<details>
<summary>Why is <code>TransferMoneyService</code> separate from
<code>AccountService</code>?</summary>

No strict rule requires this.  It is a decision about how to group the
services.  You can change it easily, because the callers see only the port
interfaces.  These are the reasons for the separate class:

- **A transfer uses two accounts.**  Open, deposit, withdraw and get each use
  one account.  A transfer uses two accounts and the domain service
  `MoneyTransfer`.
- **The transfer has the most important transaction.**  Two saves must occur
  together.  A separate class makes this boundary easy to see and to test.
  Lesson 7a (optimistic locks) and lesson 8 (concurrent transfers) also
  examine this class.
- **The transfer will probably grow.**  Transfer rules often get daily
  limits, fees or fraud checks.  A separate class keeps `AccountService`
  small.

At this time, the two services have the same four dependencies.  With only
five use cases, one service for all use cases is also correct.  These are
the three usual styles:

| Style | Example | Result |
| --- | --- | --- |
| One service for all use cases | `AccountService` implements all 5 ports | The simplest style.  The class becomes too large when the number of use cases increases |
| Groups of related use cases (this course) | Operations on one account, and the transfer | You must decide which use cases belong together |
| One service for each use case | `DepositService`, `WithdrawService`, … | Each class is small.  There are more files, and some lookup code is repeated |

Hexagonal architecture does not require one of these styles.  It requires
only that the callers use the **ports**.  If you merge or divide services
later, you change only `application/service/` and its tests.
</details>

<details>
<summary>How does the transaction proxy work?</summary>

When a `TransactionManager` exists, Spring puts a proxy around each bean with
`@Transactional`.  Other beans get the proxy, not the real object.  For each
call, the proxy does these steps:

1. It starts a transaction.
2. It calls your method.
3. If the method throws a `RuntimeException`, it does a rollback.
   Otherwise, it commits.

A call inside the same object does not go through the proxy.  This is the
reason for the first known problem.  To change the rollback rules, use
`@Transactional(rollbackFor = ...)`.
</details>

<details>
<summary>Why <code>spring-tx</code> and not a starter?</summary>

At this time, the project needs only the annotation.  A starter, for example
`spring-boot-starter-data-jpa`, also adds a `DataSource` and its
auto-configuration.  Then the application needs a database to start.  Lesson
7a adds the JPA starter.  Then you can remove the separate `spring-tx`
dependency.
</details>

<details>
<summary>What does <code>@Transactional(readOnly = true)</code> do on
<code>getAccount</code>?</summary>

It tells the transaction manager that the method changes nothing.  With JPA,
Hibernate then does not examine the loaded entities for changes at the end.
Some databases and connection pools also use this information.  At this
time, it has no effect, because no transaction manager exists.
</details>

<details>
<summary>Why does <code>AccountNotFoundException</code> not extend
<code>DomainException</code>?</summary>

The domain does not know about storage.  For the domain, an account always
exists, because the caller gives it an `Account` object.  Only the
application layer can find that an id has no account.  Lesson 6 decides how
the two types of exception become HTTP responses.
</details>
