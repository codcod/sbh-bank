# Lesson 7b: Testcontainers

⏱ ~30 min · tag `lesson-07b` · next: [Lesson 8, Integration tests](lesson-08.md)

## Why this lesson

In lesson 7a, the Spring tests used the database from Compose.  You had to
start it before the tests, and the tests left rows in it.  In this lesson,
each test context gets **its own temporary Postgres** from Testcontainers.
`@ServiceConnection` connects Spring to it.  The test of the adapter becomes
a `@DataJpaTest` slice.  The production code does not change.

## What you will build

| File | Change |
| --- | --- |
| `pom.xml` | `+ spring-boot-starter-data-jpa-test`, `spring-boot-testcontainers`, `testcontainers-postgresql`, all in the test scope |
| `mvn` | Mounts the Docker socket and sets `TESTCONTAINERS_HOST_OVERRIDE`.  The temporary solution with the Compose network is removed |
| `test/.../TestcontainersConfiguration.java` | **New**: a `@TestConfiguration` with a Postgres container bean that has `@ServiceConnection` |
| `test/.../adapter/out/persistence/AccountPersistenceAdapterTests.java` | `@SpringBootTest` changes to `@DataJpaTest`.  `+` a Flyway test and a `CHECK` test.  The round trip calls `flush()` and `clear()` |
| `test/.../BankApplicationTests.java`, `UseCaseWiringTests.java`, `BankPropertiesTests.java`, `BankPropertiesDevProfileTests.java` | `+ @Import(TestcontainersConfiguration.class)` |

## Run it

```bash
git checkout lesson-07b
docker compose down                          # Optional. The tests do not need the database from Compose now.
./mvn verify                                 # Run the 59 tests (approximately 16 s).
docker ps -a --filter label=org.testcontainers   # Some seconds after the build, the list is empty.
```

The log shows that Testcontainers finds Docker through the socket.  Then it
starts one Postgres container for each test context:

```text
Testcontainers version: 2.0.5
Docker host IP address is host.docker.internal
Ryuk started - will monitor and terminate Testcontainers containers on JVM exit
Creating container for image: postgres:18
Container postgres:18 started in PT0.919425043S
Migrating schema "public" to version "1 - accounts"
Migrating schema "public" to version "2 - transactions"
...
Tests run: 59, Failures: 0, Errors: 0, Skipped: 0
```

The first run also downloads the image `testcontainers/ryuk`.  The
application continues to use the database from Compose, as in lesson 7a.

## Key ideas

### 1. Testcontainers in the Maven container

`./mvn` runs Maven in a container.  For this reason, Testcontainers also runs
in a container.  It needs these options:

```sh
exec docker run --rm $TTY \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  --add-host=host.docker.internal:host-gateway \
  ...
```

```text
your computer ─ Docker ─┬─ maven container (./mvn, Testcontainers) ──► host.docker.internal:63964
                        ├─ postgres:18     (port 5432 published as 63964)
                        └─ testcontainers/ryuk
```

- **The socket.**  Testcontainers uses the socket to send commands to the
  Docker of your computer.  For this reason, the Postgres container is
  a **sibling** of the Maven container.  It is not a container in
  a container.
- **The host override.**  Testcontainers publishes the port of Postgres on
  a random port of the host.  Then it connects to `<host>:<port>`.  In
  a container, it uses the gateway of the bridge network, `172.17.0.1`.
  Docker Desktop does not publish the ports at that address.  For this
  reason, `./mvn` sets `host.docker.internal`.
- **`--add-host`.**  Docker Desktop knows the name `host.docker.internal`.
  Docker Engine on Linux does not know it.  The value `host-gateway` adds
  the name.

### 2. `@ServiceConnection`: the test does not contain a URL

```java
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18");
    }
}
```

The container is a bean.  Spring starts it before the `DataSource`, and stops
it when the context closes.  With `@ServiceConnection`, Spring Boot gets the
URL, the user and the password **from the container**.  It uses them instead
of `spring.datasource.*`:

```text
Container is started (JDBC URL: jdbc:postgresql://host.docker.internal:63964/test?loggerLevel=OFF)
Database: jdbc:postgresql://host.docker.internal:63964/test?loggerLevel=OFF (PostgreSQL 18.6)
```

The database is `test`, and the user is `test`.  `application.yml` still
contains `bank`, and no test property changes it.  Each `@SpringBootTest` now
has `@Import(TestcontainersConfiguration.class)`.  Without it, the test uses
`localhost:5432` from `application.yml`.

### 3. `@DataJpaTest`: only the persistence slice

```java
@DataJpaTest
@Import({TestcontainersConfiguration.class, AccountPersistenceAdapter.class})
class AccountPersistenceAdapterTests {
```

`@DataJpaTest` starts the `DataSource`, Flyway, JPA and the repositories.  It
does not start the web layer or the services, and it does not scan for
`@Component` classes.  The adapter is a `@Component`, so the test imports it.
Each test runs in a transaction, and Spring rolls it back at the end.

`@DataJpaTest` also contains `@AutoConfigureTestDatabase`.  This annotation
can replace the `DataSource` with an embedded database.  Its default is
`Replace.NON_TEST`.  A `DataSource` from `@ServiceConnection` is a test
database, so Spring Boot keeps it.  Older tutorials add
`@AutoConfigureTestDatabase(replace = NONE)`.  Spring Boot 4 does not need it.
In this slice, `show-sql` is on by default, so the SQL is in the test log.

The four tests examine the adapter and the schema:

| Test | What it examines |
| --- | --- |
| `flywayCreatedTheSchema` | The two migrations are in `flyway_schema_history`.  The start of the context already showed that `ddl-auto: validate` is satisfied |
| `savedAccountComesBackWithBalanceAndHistory` | The conversion to rows and back |
| `databaseRejectsNegativeBalance` | The constraint `CHECK (balance >= 0)` from `V1`, with an `INSERT` through JDBC |
| `staleWriteIsRejected` | The `@Version` conflict from lesson 7a |

### 4. The round trip did not use the database

In lesson 7a, the round trip test passed.  But the SQL log had **no
`INSERT`** for it.  `save()` put the entity into the persistence context.
`load()` found the same object there, and did not send a query to Postgres.
The test compared an object with itself.

```java
adapter.save(account);
em.flush();   // Write the INSERTs now. Without it, they wait for a commit that never comes.
em.clear();   // Forget the entity, so that load() reads the rows from Postgres.
Account loaded = adapter.load(account.id()).orElseThrow();
```

`em` is the `TestEntityManager` from `@DataJpaTest`.  Now the log shows
`insert into accounts`, two `insert into transactions` and a `select`.  Use
this procedure in each JPA test that writes and then reads in one
transaction.

### 5. A test transaction can hide the behavior that you test

`staleWriteIsRejected` needs two transactions, and the two must commit.  In
the test transaction, the account is not committed.  For this reason, the
inner `REQUIRES_NEW` transaction cannot find it.  This test does not use
a test transaction:

```java
@Test
@Transactional(propagation = Propagation.NOT_SUPPORTED) // Two transactions must commit, so no test transaction.
void staleWriteIsRejected() {
```

The rows of this test stay in the container.  This is not a problem.  The
IDs are random, and Testcontainers removes the container after the run.

### 6. Why a real Postgres and not H2?

- The migrations are written for Postgres.  With H2, they run on a different
  database in a compatibility mode, or you keep a second set of migrations.
- The names of constraints, the error messages, the precision of types and
  the locks come from the real database.  `accounts_balance_check` is the
  name that Postgres gives to the constraint.
- The image tag is the same as in `compose.yaml`.  The tests use the same
  database as the application.

The cost is the start of one container for each context.  Here, it is
approximately 1 s.  The first run also downloads the image.

## Known problems

- **Each test context gets its own container.**  The run starts 4
  containers: one for `@DataJpaTest`, one for `@SpringBootTest`, one for
  `properties = ...` and one for `@ActiveProfiles("dev")`.  Each different
  configuration makes a new context.  Fewer different test configurations
  give fewer containers.
- **The Docker socket gives full control of Docker on the host.**  All code in
  the Maven container can start each container.  For your own build, this is
  satisfactory.  In CI, do not mount the socket for code that you do not
  trust.
- **The socket can be in a different location.**  Rootless Docker, Colima
  and Podman put the socket in a different directory.  Change the source of
  `-v` in `./mvn`.  If necessary, also set `DOCKER_HOST`.  We tested this
  setup with Docker Desktop.
- **Without the socket,** the error is
  `Could not find a valid Docker environment`.  **Without the host
  override,** Docker Desktop shows `Docker host IP address is 172.17.0.1`.
  After 30 s, the error is `Could not connect to Ryuk at 172.17.0.1:...`.
- **`ApplicationContext failure threshold (1) exceeded`.**  If a context
  fails, Spring does not try it again for the next test class.  The first
  failure, higher in the log, shows the cause.
- **Ryuk stays for some seconds.**  After the JVM stops, Ryuk removes the
  containers, and then it stops.  Immediately after the build, `docker ps`
  can still show it.
- **Testcontainers 2.0** (with Spring Boot 4) changed some names.  The
  artifact is `testcontainers-postgresql` (before: `postgresql`).  The class
  is `org.testcontainers.postgresql.PostgreSQLContainer` (before: in
  `org.testcontainers.containers`).  The class has no generic parameter.

## Try it yourself

1. In `savedAccountComesBackWithBalanceAndHistory`, replace the first `AT`
   with `Instant.now()`.  Run
   `./mvn test -Dtest=AccountPersistenceAdapterTests`.  Then remove
   `em.flush()` and `em.clear()`, and run the test again.
   <details><summary>Hint</summary>Count the digits after the seconds in
   <code>expected</code> and in <code>but was</code>.  What is the precision
   of <code>timestamptz</code>?  In the second run, where did the loaded
   value come from?</details>
2. Remove the line with `TESTCONTAINERS_HOST_OVERRIDE` from `./mvn`.  Run the
   persistence tests.  Which address does Testcontainers use?  Why can it
   not connect?
   <details><summary>Hint</summary>Find the line <code>Docker host IP
   address is</code>.  Run <code>docker network inspect bridge</code>, and
   examine <code>Gateway</code>.  Where does Docker Desktop publish the ports
   of containers?</details>
3. Remove `@Transactional(propagation = Propagation.NOT_SUPPORTED)` from
   `staleWriteIsRejected`, and run the test.  Explain the exception.
   <details><summary>Hint</summary>The test fails with
   <code>NoSuchElementException</code>, not with a lock error.  Which
   transaction saved the account?  Did it commit before the inner
   <code>REQUIRES_NEW</code> transaction calls <code>load()</code>?</details>

## Summary

- Testcontainers gives each test context a temporary Postgres.  The tests do
  not need the database from Compose, and they do not change it.
- In `./mvn`, the Docker socket and `TESTCONTAINERS_HOST_OVERRIDE` are
  necessary.  With them, Testcontainers starts sibling containers and
  connects to their ports.
- `@ServiceConnection` on a container bean gives the connection data.  The
  test configuration does not contain a URL.
- `@DataJpaTest` starts only the persistence slice.  It keeps a database from
  `@ServiceConnection`, and it rolls back each test.
- In a JPA test, call `flush()` and `clear()` before you read the data
  again.  If you do not, you test the persistence context and not the
  database.
- A real Postgres tests the real migrations, constraints and types.  H2 is
  a different database.

## Going deeper (optional)

<details>
<summary>What does Ryuk do?</summary>

Ryuk is a small container that Testcontainers starts first.  The JVM keeps
a connection to it.  When the connection closes, Ryuk waits some seconds.
Then it removes all containers, networks and volumes with the labels of
that test run.  For this reason, the containers go away also if the JVM
crashes, or if you stop the build with Ctrl+C.  Without Ryuk, only the
normal shutdown of the Spring context stops the containers.
</details>

<details>
<summary>Why not Docker in Docker?</summary>

With Docker in Docker, a Docker daemon runs in the Maven container.  The
test containers are then children of the Maven container.  This needs
a privileged container, a second daemon and a second image cache.  With
the socket, there is only one daemon.  The test containers use the image
cache of your computer, so `postgres:18` from Compose is already there.
The cost is that the Maven container controls the Docker of your computer.
</details>

<details>
<summary>How can different test contexts share one container?</summary>

Put the container in a `static` field, and start it one time for the JVM.
Then put `@ServiceConnection` on the field, and use the class with
`@ImportTestcontainers`.  All contexts then connect to the same container.
The tests must then not depend on an empty database.  The tests in this
course use random IDs, so that is possible.  Testcontainers also has
a "reuse" mode that keeps a container after the run.  You enable it in the
file `~/.testcontainers.properties`.  This course keeps one container
for each context, because it is the simplest procedure.
</details>

<details>
<summary>Why is <code>@DataJpaTest</code> faster than
<code>@SpringBootTest</code>?</summary>

`@DataJpaTest` replaces `@EnableAutoConfiguration` with a short list of
auto-configurations.  The list contains the `DataSource`, Flyway, JPA,
transactions and Spring Data.  The component scan includes only entities
and repositories.  Fewer beans start, and a failure in a controller cannot
stop a persistence test.  The other slices, such as `@WebMvcTest` from
lesson 5, use the same mechanism.  In this course, the container start
takes most of the time, so the difference is small.
</details>

<details>
<summary>Why is <code>proxyBeanMethods = false</code> on the test
configuration?</summary>

With `proxyBeanMethods = true`, Spring makes a CGLIB subclass of the
configuration class.  A call from one `@Bean` method to a different one
then returns the bean from the context.  `TestcontainersConfiguration` has
only one `@Bean` method, so it does not need the subclass.  Without the
subclass, the context starts a little faster.  Spring Boot uses the same
setting for its own auto-configurations.
</details>
