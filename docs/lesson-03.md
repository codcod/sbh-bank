# Lesson 3: Domain core

⏱ ~30 min · tag `lesson-03` · next: [Lesson 4, Ports and use cases](lesson-04.md)

## Why this lesson

The domain is the center of the hexagon.  It contains the business rules in
plain Java, without Spring, HTTP or SQL.  In this lesson, you write money,
accounts and transfers.  You test them with plain JUnit, and the tests take
milliseconds.  You also learn the three building blocks of a domain: **value
objects**, **entities** and **domain services**.

## What you will build

All files are in `src/main/java/com/example/bank/domain/`:

| File | Type | Rules that the file keeps |
| --- | --- | --- |
| `Money.java` | Value object (record) | The amount is never negative.  The currency sets the scale.  No silent round operation.  Two currencies never mix |
| `AccountId.java` | Value object (record) | A typed UUID.  You cannot use it in place of a different id |
| `Transaction.java` | Value object (record) | One line of the history: type, amount, balance after the change, time |
| `Account.java` | Entity | The balance is 0 or more.  Only the currency of the account.  The history is read-only.  The id is the identity |
| `MoneyTransfer.java` | Domain service | The same currency on the two sides, a limit, no transfer to the same account.  **All checks occur before a change** |
| `DomainException.java` | Base exception | A business rule refused the operation.  Lesson 6 connects it to HTTP |
| `InsufficientFundsException.java`, `CurrencyMismatchException.java`, `TransferLimitExceededException.java` | Domain exceptions | |

The tests are in `src/test/java/com/example/bank/domain/`: `MoneyTest` (6
tests), `AccountTest` (9 tests) and `MoneyTransferTest` (5 tests).

## Run it

```bash
git checkout lesson-03
./mvn verify                         # Run the 25 tests. 20 tests are for the domain.
./mvn test -Dtest='*Test'            # Run only the plain unit tests. The @SpringBootTest classes end in *Tests.
```

This lesson has no new HTTP endpoint.  The domain does not know about HTTP.
Lesson 5 adds the web adapter.

## Key ideas

### 1. The domain imports nothing from the outside world

This list shows all imports in the `domain` package:

```java
java.math.BigDecimal
java.math.RoundingMode
java.time.Instant
java.util.ArrayList
java.util.Currency
java.util.List
java.util.Objects
java.util.UUID
```

The list has no Spring, Jakarta or JPA classes.  This gives these advantages:

- **All rules are in one location.**  You do not have to find them in
  controllers and SQL.
- **The tests are fast** (refer to key idea 6).
- **You can change the outside world without a change to the rules.**  For
  example, you can replace REST with messages, or Postgres with a different
  database.

Lesson 9 adds an ArchUnit test for this rule.  If a class in `domain` imports
a framework, the build fails.

### 2. Value object: `Money`

A value object has **no identity**.  Two `Money(10.00 EUR)` objects are the
same value.  `Money` follows these rules:

- **It does not change.**  `plus` and `minus` return a new `Money`.  A record
  gives you this behavior.  A record also gives you `equals` and `hashCode`
  for all fields.
- **The constructor examines the input.**  As a result, an incorrect `Money`
  cannot exist, and other code does not have to examine it again.  The compact
  constructor of the record does the checks:

  ```java
  public Money {
      if (amount.signum() < 0) throw new IllegalArgumentException(...);
      amount = amount.setScale(Math.max(0, currency.getDefaultFractionDigits()), RoundingMode.UNNECESSARY);
  }
  ```

- **It solves the `BigDecimal` problem from lesson 2.**  The currency sets the
  scale: EUR has 2 decimals, JPY has 0 decimals.  For this reason,
  `Money.of("10","EUR").equals(Money.of("10.00","EUR"))` is `true`.  `Money`
  refuses `Money.of("1.5","JPY")`.
- **`RoundingMode.UNNECESSARY` throws an exception.  It does not round.**  The
  value `10.005 EUR` shows an error in a different part of the code.  A silent
  round operation hides that error.

`AccountId` is also a value object.  It contains a `UUID`.  If a method has an
`AccountId` parameter, the compiler stops you when you give a different type
of id.

### 3. Entity: `Account`

An entity **has an identity**, and its state changes over time.  Two accounts
with the same owner and the same balance are two different accounts:

```java
public boolean equals(Object o) { return o instanceof Account other && id.equals(other.id); }
```

An entity **protects its invariants**.  An invariant is a rule that is always
true for the entity:

- `Account` has no setters.  Only `deposit` and `withdraw` change the balance.
  These methods examine the rules first.
- **An operation that fails changes nothing.**  If the balance is 50.00,
  `withdraw(50.01)` throws `InsufficientFundsException`.  The balance and the
  history do not change.  A test examines this.
- `transactions()` returns `List.copyOf(...)`.  A caller cannot change the
  history.

When `Account` refuses an operation, it throws one of two types of exception:

- A `DomainException` subclass, for example `InsufficientFundsException`.
  A business rule refused the operation.  The client can correct the
  request.  Lesson 6 returns a 4xx status for it.
- An `IllegalArgumentException`.  The input is not valid, for example null,
  an amount of zero or a blank owner.  Earlier code must find this input.

The two types are unchecked.

### 4. Domain service: `MoneyTransfer`

A transfer has rules for two accounts.  The two accounts must be different.
Both accounts must use the currency of the amount.  The amount must not be
more than the limit.  These rules do not belong to one account.  For this
reason, they are in a domain service, a class without state.
`MoneyTransfer` does all checks first.  Then it changes the accounts.

```java
if (from.equals(to)) ...                   // check
if (!from.currency().equals(...)) ...      // check
if (!to.currency().equals(...)) ...        // check
if (amount.isGreaterThan(limit)) ...       // check
from.debit(...);   // may throw InsufficientFunds, but nothing has changed yet
to.credit(...);    // cannot fail any more
```

The tests guard this rule.  To see this, do these steps:

1. Move `from.debit(...)` to the start of the method.
2. Run `./mvn test -Dtest=MoneyTransferTest`.
3. Undo the change.

The output of step 2:

```text
Tests run: 5, Failures: 2
MoneyTransferTest.targetInOtherCurrencyIsRejectedBeforeAnythingMoves
expected: 500.00 EUR
 but was: 490.00 EUR                         <- alice lost 10 EUR on a rejected transfer
MoneyTransferTest.limitIsInclusive
Expecting actual throwable to be an instance of:
  com.example.bank.domain.TransferLimitExceededException
but was:
  com.example.bank.domain.InsufficientFundsException: ...    <- the wrong rule refused the transfer
```

The methods `debit` and `credit` are **package-private**.  Only code in the
`domain` package can book `TRANSFER_IN` and `TRANSFER_OUT`.  At this time, that
code is `MoneyTransfer`.  All other code must use `deposit`, `withdraw` or
`MoneyTransfer.transfer`.

This rule gives consistency **in memory**.  The database must also save the
two accounts together, or save no account.  Lesson 4 does this with
`@Transactional`.

### 5. Time and configuration are parameters

- `deposit(Money, Instant at)`: the domain does not call `Instant.now()`.  The
  caller gives the time.  The tests use the fixed time
  `Instant.parse("2026-11-01T10:00:00Z")`, so that each test run gives the
  same result.  Lesson 4 adds a `Clock` bean for the application.
- `transfer(..., Money limit, ...)`: the limit comes from
  `bank.transfer.max-amount` (lesson 2).  The domain gets only a `Money`.  It
  knows that a limit exists.  It does not know the source of the limit.

### 6. Plain JUnit tests without Spring

These times come from `./mvn verify`:

| Test class | Type | Tests | Time |
| --- | --- | --- | --- |
| `MoneyTest` | Plain JUnit | 6 | 0.007 s |
| `AccountTest` | Plain JUnit | 9 | 0.013 s |
| `MoneyTransferTest` | Plain JUnit | 5 | 0.022 s |
| `BankPropertiesTests` | `@SpringBootTest` | 2 | 0.184 s |
| `BankPropertiesDevProfileTests` | `@SpringBootTest` | 2 | 1.758 s |

The 20 domain tests take approximately 0.04 seconds in total.  Most tests of
a good codebase are like these tests.  This is possible only because the
domain does not need Spring.

The tests use this style:

- Each test examines one behavior.  The name of the test is a sentence, for
  example `insufficientFundsLeavesBothAccountsUntouched`.
- Each test has three parts: arrange, act and assert.  A blank line separates
  the parts.
- After a failure, the test also examines the **state**, not only the
  exception.
- The assertions use AssertJ: `assertThatThrownBy(...).isInstanceOf(...)` and
  `extracting(Transaction::type, Transaction::balanceAfter).containsExactly(tuple(...), ...)`.

## Known problems

- **You cannot rebuild a stored `Account` at this time.**  `open()` always
  makes a new, empty account.  Lesson 7a adds the factory `restore(...)`.

## Try it yourself

1. Add `Money.times(int factor)` and a test.  What is the result of
   `Money.of("0.01","EUR").times(3)`?  What occurs with a negative factor?

   <details><summary>Hint</summary><code>BigDecimal.multiply(BigDecimal.valueOf(factor))</code>
   keeps the scale.  Let the constructor do the checks.</details>

2. Write a test that shows that `Money.of("10","EUR")` and
   `Money.of("10","USD")` are **not** equal.  Why does the test not throw
   a `CurrencyMismatchException`?

   <details><summary>Hint</summary>Which method does <code>isEqualTo</code>
   call?  Who wrote that method?  Compare it with <code>plus</code>.</details>

3. Refuse a withdrawal of more than 1,000 EUR at one time.  Where does this
   rule go: in `Account`, in `MoneyTransfer`, or in a different location?
   <details><summary>Hint</summary>Is it a rule of the account, or a rule of
   a channel, for example an ATM?  A rule of a channel is not a property of
   the account.</details>

## Summary

- The domain is plain Java without framework imports, so its tests take
  milliseconds.
- Value objects (`Money`, `AccountId`) do not change.  The constructor
  examines them.  Two value objects with the same values are equal.
- An entity (`Account`) has an identity and no setters.  It protects its
  invariants.  An operation that fails changes nothing.
- A domain service (`MoneyTransfer`) contains a rule for more than one entity.
  It does all checks first, then it makes the changes.
- The time and the configuration values are parameters.  In this way, the
  domain gives the same result each time, and it does not know about Spring.

## Going deeper (optional)

<details>
<summary>Why is <code>Money</code> a record, but <code>Account</code> is a
class?</summary>

A record is a good fit for a value object.  Its fields are final, and its
`equals` uses all fields.  An entity needs the opposite: fields that change,
and an `equals` that uses only the id.  You can override `equals` in a record,
but the fields stay final.  In this way, a record cannot be an entity that
changes.
</details>

<details>
<summary>Why is <code>MoneyTransfer</code> a static method and not a Spring
bean?</summary>

`MoneyTransfer` has no state and no dependencies.  So there is nothing to
inject.  A static method keeps the domain free of Spring.  If a domain service
needs a dependency later, use a plain class with a constructor.  The
application layer then makes the object, or declares it as a bean in
a `@Configuration` class.  The domain class itself does not get an
annotation.
</details>

<details>
<summary>Why not put all rules in a service class, and keep
<code>Account</code> as fields with getters and setters?</summary>

That design is an "anemic domain model".  The data is in one class, and the
rules are in a different class.  With setters, any code can set a negative
balance.  Each service must then repeat the checks.  When `Account` protects
its own invariants, one class contains the rules, and no caller can skip
them.  Use a domain service only for a rule that spans more than one entity.
</details>

<details>
<summary>Why are the exceptions unchecked?</summary>

A checked exception must be in the signature of each method between the
domain and the controller.  The domain exceptions then become a part of each
port and each service.  An unchecked exception moves up without a change to
the signatures.  Lesson 6 catches all `DomainException` subclasses in one
location, and returns an HTTP error.
</details>

<details>
<summary>Why does <code>Transaction</code> not contain the other account of
a transfer?</summary>

At this time, no use case needs it.  The history shows `TRANSFER_OUT 200`.
It does not show the receiver.  If the API must show the receiver, add
a field to `Transaction` at that time.  A field that no code reads makes the
model more difficult to understand.
</details>

<details>
<summary>Why is <code>AccountId</code> a UUID and not a number from the
database?</summary>

The domain makes a UUID itself, in `AccountId.newId()`.  In this way, an
account has its id before the database saves it.  With a number from a database
sequence, a new `Account` has no id until it is saved.  Then `equals` on the id
does not work for new accounts.  A UUID also does not show how many accounts
exist.
</details>
