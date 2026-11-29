# Lesson 7a: Persistence adapter

⏱ ~45 min · tag `lesson-07a` · next: [Lesson 7b, Testcontainers](lesson-07b.md)

## Why this lesson

Until now, the accounts were in a `HashMap`, and a restart removed them.  In
this lesson, the accounts go into the Postgres database from Compose.  A new
**outbound adapter** does this with JPA entities and a Spring Data
repository.  It implements the same ports: `LoadAccountPort` and
`SaveAccountPort`.  Flyway controls the schema.  `@Version` prevents lost
updates.  The `@Transactional` annotations from lesson 4 now have an effect.
The services, the controllers and the domain rules do not change.

## What you will build

| File | Change |
| --- | --- |
| `pom.xml` | `+ spring-boot-starter-data-jpa`, `spring-boot-starter-flyway`, `flyway-database-postgresql`, `postgresql`.  `- spring-tx` |
| `application.yml` | The datasource, `ddl-auto: validate` and `open-in-view: false` |
| `compose.yaml` | The `app` service gets `SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/bank` |
| `mvn` | Connects to the Compose network if it exists.  Then the tests can use `db` (until lesson 7b) |
| `db/migration/V1__accounts.sql`, `V2__transactions.sql` | **New**: the schema |
| `adapter/out/persistence/AccountEntity.java` | **New**: the `@Entity`, with `@Version` and the conversion to and from `Account` |
| `adapter/out/persistence/TransactionRow.java` | **New**: an `@Embeddable` record, one row for each line of the history |
| `adapter/out/persistence/AccountJpaRepository.java` | **New**: `JpaRepository<AccountEntity, UUID>` |
| `adapter/out/persistence/AccountPersistenceAdapter.java` | **New**: implements the two outbound ports |
| `adapter/out/inmemory/InMemoryAccountAdapter.java` | **Removed** |
| `domain/Account.java` | `+ Account.restore(...)` |
| `adapter/in/web/ApiExceptionHandler.java` | `+` 409 for `OptimisticLockingFailureException` |
| `test/.../adapter/out/persistence/AccountPersistenceAdapterTests.java` | **New**: a round trip and a stale write |
| `test/.../UseCaseWiringTests.java` | The proxy test changes to `isTrue()` |
| `test/.../AccountTest.java`, `ApiErrorTests.java` | One new test in each |

## Run it

```bash
git checkout lesson-07a
docker compose up -d db                      # The Spring tests need Postgres now. Lesson 7b removes this step.
./mvn verify                                 # Run the 57 tests.
docker compose up -d app
docker compose logs -f app                   # Wait for "Started BankApplication", then Ctrl-C.
J='Content-Type: application/json'
curl -s -X POST localhost:8080/accounts -H "$J" -d '{"owner":"alice","currency":"EUR"}'
curl -s -X POST localhost:8080/accounts -H "$J" -d '{"owner":"bob","currency":"EUR"}'
curl -s -X POST localhost:8080/accounts/<alice>/deposits -H "$J" -d '{"amount":100,"currency":"EUR"}'
curl -s -X POST localhost:8080/transfers -H "$J" -d '{"from":"<alice>","to":"<bob>","amount":40,"currency":"EUR"}'
docker compose restart app                   # The data stays after the restart.
curl -s localhost:8080/accounts/<alice>
docker compose exec db psql -U bank -d bank -c 'select owner, currency, balance, version from accounts'
docker compose down
```

After the restart, the account of alice is still there:

```json
{"id":"b1544c7b-...","owner":"alice","currency":"EUR","balance":60.00,
 "transactions":[{"type":"DEPOSIT","amount":100.00,"balanceAfter":100.00,"at":"2026-11-21T16:44:54.997957Z"},
                 {"type":"TRANSFER_OUT","amount":40.00,"balanceAfter":60.00,"at":"2026-11-21T16:44:55.036944Z"}]}
```

This is the data in the database (`docker compose exec db psql -U bank -d bank`):

```sql
select owner, currency, balance, version from accounts;
select t.seq, a.owner, t.type, t.amount, t.balance_after
  from transactions t join accounts a on a.id = t.account_id
  order by a.owner, t.seq;
```

```text
 owner | currency | balance | version
-------+----------+---------+---------
 alice | EUR      | 60.0000 |       2
 bob   | EUR      | 40.0000 |       1

 seq | owner |     type     |  amount  | balance_after
-----+-------+--------------+----------+---------------
   0 | alice | DEPOSIT      | 100.0000 |      100.0000
   1 | alice | TRANSFER_OUT |  40.0000 |       60.0000
   0 | bob   | TRANSFER_IN  |  40.0000 |       40.0000
```

The `version` of alice is 2: one insert and two updates.

## Key ideas

### 1. Two models: the domain `Account` and the JPA `AccountEntity`

```text
application ──► LoadAccountPort / SaveAccountPort ◄── AccountPersistenceAdapter ──► AccountJpaRepository ──► Postgres
                    (Account, domain)                  (Account ⇄ AccountEntity)       (AccountEntity)
```

JPA needs some things that the domain must not have.  Examples are
a constructor without arguments, fields that can change, a `version` field
and annotations.  For this reason, the adapter has **its own model**, and it
converts at the boundary:

- `AccountEntity` is the `@Entity`.  It is one row in `accounts`.  It never
  goes out of the `persistence` package.
- `TransactionRow` is an `@Embeddable` **record**.  It is one row in
  `transactions`.  Hibernate can use records as embeddables.
- `AccountEntity.toDomain()` and `AccountEntity.update(Account)` do the
  conversion.  This is the same approach as `AccountResponse.from(Account)`
  in the web adapter.
- The `domain` package still does not import Jakarta or Spring.  In lesson 9,
  an ArchUnit test makes sure of this.

The history is an `@ElementCollection` with `@OrderColumn(name = "seq")`.
It is a list of **values**, not of entities.  A transaction has no identity
of its own.  For this reason, it has no `@Id` and no repository.

### 2. `Account.restore`: make an account again without the rules

In lesson 3, `Account` got only `open()`, which always makes an empty
account.  To load an account, the adapter needs a different method:

```java
public static Account restore(AccountId id, String owner, Currency currency, Money balance, List<Transaction> transactions)
```

This method **does not repeat the history** through `deposit()` and
`withdraw()`.  The rows come from our own database.  When the application
wrote them, they obeyed these rules.  The method does only the simple
checks: the owner is not blank, and the balance has the currency of the
account.

This decision has a cost.  If a person changes a row manually, the result can
be an account that `deposit()` cannot make.  The constraint
`CHECK (balance >= 0)` in the schema gives a second protection.

### 3. Flyway controls the schema, and Hibernate only examines it

```sql
-- V1__accounts.sql
CREATE TABLE accounts (
    id       uuid           PRIMARY KEY,
    owner    varchar(100)   NOT NULL,
    currency varchar(3)     NOT NULL,
    balance  numeric(19, 4) NOT NULL CHECK (balance >= 0),
    version  bigint         NOT NULL
);
```

At the start of the application, Flyway runs each migration in
`db/migration` that the database does not have.  The first start writes
this log:

```text
Migrating schema "public" to version "1 - accounts"
Migrating schema "public" to version "2 - transactions"
Successfully applied 2 migrations to schema "public", now at version v2 (execution time 00:00.011s)
```

Flyway records each migration with a checksum in the table
`flyway_schema_history`.  Then Hibernate starts with `ddl-auto: validate`.
It compares the entities with the tables.  If they are different, the
application does not start.  Hibernate never changes the schema.  If you add
a field to `AccountEntity` without a migration, you get this error:
`Schema validation: missing column [nickname] in table [accounts]`.

**Spring Boot 4:** the auto-configuration for Flyway is in its own module.
For this reason, you need `spring-boot-starter-flyway`.  The library
`flyway-core` alone is not sufficient.  The support for Postgres is also in
a separate library: `flyway-database-postgresql`.

### 4. The adapter, and the SQL that it runs

```java
public Optional<Account> load(AccountId id) {
    return repository.findById(id.value()).map(AccountEntity::toDomain);
}

public void save(Account account) {
    AccountEntity entity = repository.findById(account.id().value())
            .orElseGet(() -> new AccountEntity(account.id().value()));
    entity.update(account);   // copies the balance, adds only the new lines of the history
    repository.save(entity);
}
```

This is the SQL for one deposit, with `SPRING_JPA_SHOW_SQL=true`:

```text
select ... from accounts ae1_0 left join transactions t1_0 on ae1_0.id=t1_0.account_id where ae1_0.id=?   -- load()
update accounts set balance=?,currency=?,owner=?,version=? where id=? and version=?                      -- save(), at commit
insert into transactions (account_id,seq,type,amount,balance_after,at) values (?,?,?,?,?,?)                -- only the new line
select ... where ae1_0.id=?                                                                               -- getAccount of the controller
```

The `findById` in `save()` **does not run a query**.  The use case has one
transaction.  In it, the entity from `load()` is already in the persistence
context.  The last `select` is the known problem from lesson 5: the
controller loads the account again to return it.

### 5. Optimistic locking with `@Version`

```java
@Version
private Long version;
```

Each `UPDATE` adds `where version = ?` and increases the value.  If
a different transaction committed between the read and the write, no row
agrees with the condition.  Then Hibernate throws an exception.  Spring
changes it into `OptimisticLockingFailureException`.  The web adapter
changes that into a **409**:

```json
{"detail":"The account was changed by a different request. Try again.","status":409,"title":"Conflict", ...}
```

**The domain does not know the version.**  `save()` changes the *managed*
entity that `load()` read.  This entity still has the version from that
read.  `AccountPersistenceAdapterTests.staleWriteIsRejected` shows this:

1. An outer transaction loads the account.
2. An inner transaction (`REQUIRES_NEW`) makes a deposit and commits.
3. The outer transaction tries to save, and it fails.
4. The balance shows only the deposit of the inner transaction.

"Optimistic" means that no row is locked while the use case runs.  The
problem becomes visible at the commit, and the client sends the request
again.  This is a good fit for a bank API.  Two changes to the same account
at the same time do not occur frequently.

### 6. `@Transactional` has an effect now

The JPA starter adds a `TransactionManager`.  For this reason, Spring Boot
puts a proxy around each service.  The test in `UseCaseWiringTests` changes:

```java
assertThat(AopUtils.isAopProxy(transfer)).isTrue();   // false in lessons 4 to 6
```

The debug-report command from lesson 4 now finds `transaction` 29 times.  In
lesson 4, the result was 0.  It finds `DataSource` 58 times.  These are some
of the positive matches:

```text
DataSourceAutoConfiguration matched
FlywayAutoConfiguration matched
HibernateJpaAutoConfiguration matched
JpaBaseConfiguration#transactionManager matched:
   - @ConditionalOnMissingBean (types: org.springframework.transaction.TransactionManager; ...) did not find any beans
TransactionAutoConfiguration matched
```

In the negative matches, the JDBC transaction manager does not apply.  This
is the pattern from lesson 1:

```text
DataSourceTransactionManagerAutoConfiguration.JdbcTransactionManagerConfiguration#transactionManager:
   Did not match:
      - @ConditionalOnMissingBean (types: org.springframework.transaction.TransactionManager; ...) found beans ... transactionManager
```

The POM does not contain `spring-tx` any more.  The JPA starter brings it.

### 7. Configuration: one URL from your computer, a different URL in Compose

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/bank   # from your computer
    username: bank
    password: bank
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
```

In Compose, `localhost` is the container of the application.  For this
reason, `compose.yaml` sets
`SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/bank`.  This is the
environment override from lesson 2.

`open-in-view: false` disables a default of Spring Boot.  With the default,
the database session stays open while Jackson writes the JSON.  This hides
errors with lazy loading.  It also keeps a connection for the full request.

### 8. The tests need a database (until lesson 7b)

Each `@SpringBootTest` now starts JPA and Flyway.  For this reason, it needs
Postgres.  `./mvn` runs Maven in a container.  In that container,
`localhost` is not your computer.  This is the temporary solution in
`./mvn`:

```sh
NET="$(basename "$PWD" | tr 'A-Z' 'a-z')_default"
if docker network inspect "$NET" >/dev/null 2>&1; then
  DB="--network $NET -e SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/bank"
fi
```

If the Compose network of this folder exists, the Maven container connects
to it.  Then the tests use `db:5432`.  If you do not start the database, 9
tests fail with `Connection to localhost:5432 refused`.  The 48 tests that do
not need a database continue to pass.  Lesson 7b replaces this solution with
Testcontainers, which starts a temporary Postgres for each test run.

## Known problems

- **The tests write to your development database.**  Each test uses new
  random IDs, so the tests do not interfere.  But the number of rows
  increases.  Lesson 7b corrects this.
- **The network name comes from the folder name.**  `./mvn` expects the
  default project name of Compose.  If you set `COMPOSE_PROJECT_NAME`, or
  `name:` in `compose.yaml`, the tests do not find the database.
- **Do not change a migration after it ran.**  Flyway keeps a checksum.  At
  the next start, you get
  `Migration checksum mismatch for migration version 1`.  Write a new
  `V3__...` file.
- **Each load reads the full history.**  The collection is `EAGER`, because
  `toDomain()` needs all of it.  This is satisfactory while the history is
  short.  It is the same known problem as "no pagination" in lesson 5.
- **The type of `balance` is `numeric(19, 4)`.**  psql shows `60.0000`.
  `Money` sets the scale of the currency again, so the API shows `60.00`.
- **The application does not send a 409 request again.**  The client must do
  this.  A retry on the server must make sure that it does not apply the
  request two times.
- **`LOGGING_LEVEL_ORG_HIBERNATE_SQL=debug` does not log anything.**  The
  environment variable becomes the logger `org.hibernate.sql` in lower case.
  Logger names are case-sensitive.  Use `SPRING_JPA_SHOW_SQL=true`, or set
  the level in a YAML file.

## Try it yourself

1. Add `private String nickname;` to `AccountEntity`, and start the
   application.  Then correct the problem.  Do not change the old
   migrations.
   <details><summary>Hint</summary>Read the line that starts with
   <code>Schema validation</code>.  Which file name does Flyway use next?
   Do the rows that exist need a default value for the new
   column?</details>
2. In `V1__accounts.sql`, change `varchar(100)` to `varchar(200)`.  Start the
   application with a database that already ran V1.  What does Flyway tell
   you?  Why is this important?
   <details><summary>Hint</summary>Examine the column <code>checksum</code>
   in <code>flyway_schema_history</code>.  If Flyway permitted this change,
   what would the database of a different developer look like?</details>
3. In `AccountEntity`, remove `@Version` and write
   `private Long version = 0L;`.  Run
   `./mvn test -Dtest=AccountPersistenceAdapterTests`.  The database still
   rejects the stale write, but with a different exception.  Which constraint
   stopped it?
   <details><summary>Hint</summary>Read the part <code>but was:</code> of
   the failure.  The two transactions added a line to the history with the
   same <code>seq</code>.  Does this protection also work for a change that
   adds no line to the history?</details>

## Summary

- The persistence adapter implements the same outbound ports with JPA.  The
  services, the controllers and the domain do not change.
- The JPA entity is a separate model.  It converts to and from `Account`.
  `Account.restore` makes an account again without the business rules.
- Flyway controls the schema with SQL files that have a version.  With
  `ddl-auto: validate`, Hibernate examines the schema and never changes it.
- `@Version` gives optimistic locking, and the domain does not know about
  it.  A lost update becomes a 409.
- The JPA starter adds a `TransactionManager`.  Now `@Transactional` has an
  effect, and the debug report shows the new auto-configuration.
- Until lesson 7b, the Spring tests use the database from Compose through
  a temporary solution in `./mvn`.

## Going deeper (optional)

<details>
<summary>Why not use the JPA entity as the domain model?</summary>

Many applications put `@Entity` on the domain class.  This saves the
conversion code.  But then JPA controls the domain class.  The class needs
a constructor without arguments, and its fields cannot be `final`.
Hibernate also changes the fields directly, without the rules of
`deposit()`.  In a hexagonal application, the domain does not know the
database.  The cost is two classes and the conversion between them.  The
advantage is that you can change the schema and the domain separately.
</details>

<details>
<summary>What occurs if code calls <code>save()</code> outside
a transaction?</summary>

Then `findById` in `save()` runs a new `SELECT`.  The entity gets the
version that is in the database at that time.  The update then succeeds,
also if a different request changed the account after the `load()`.  The
optimistic lock protects only the time inside one transaction.  For this
reason, the transaction boundary is on the use case, as lesson 4 explains.
The services are the only callers of the ports, and each service method is
`@Transactional`.
</details>

<details>
<summary>Why does the primary key of <code>transactions</code> also stop
a lost update?</summary>

The primary key is `(account_id, seq)`.  Two transactions that read the
same account also read the same length of the history.  If the two add
a line, the two lines get the same `seq`.  The second insert breaks the
primary key.  This protection applies only to changes that add a line to
the history.  In this application, each change of the balance adds a line.
But `@Version` is the general protection, and it does not depend on this
fact.
</details>

<details>
<summary>What is pessimistic locking, and when is it better?</summary>

Pessimistic locking locks the row when the use case reads it.  The SQL is
`SELECT ... FOR UPDATE`.  In Spring Data, you put
`@Lock(LockModeType.PESSIMISTIC_WRITE)` on a repository method.  Other
requests that want the same row must wait.  This is better when conflicts
occur frequently, because no request must start again.  The cost is waiting
time, and a risk of deadlocks when two transactions lock rows in
a different sequence.
</details>

<details>
<summary>Why <code>@ElementCollection</code> and not
<code>@OneToMany</code>?</summary>

`@OneToMany` connects to a different entity.  That entity needs an `@Id`,
and often a repository.  A line of the history has no identity.  It is
a value, like the domain record `Transaction`.  An `@ElementCollection` of
an `@Embeddable` expresses this.  The lines exist only as part of the
account.  With `@OrderColumn`, Hibernate keeps the sequence in the column
`seq`.  When the list gets a new line at the end, Hibernate writes only one
`INSERT`.
</details>
