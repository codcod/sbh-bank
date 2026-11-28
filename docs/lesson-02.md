# Lesson 2: Configuration

⏱ ~30 min · tag `lesson-02` · next: [Lesson 3, Domain core](lesson-03.md)

## Why this lesson

A real service has settings that are different in each environment, for
example limits, log levels and URLs.  In this lesson, you move the
configuration to YAML and bind it to a typed record.  You add the profiles
`dev` and `prod`.  You also find which source Spring Boot uses when two sources
set the same key.

## What you will build

| File | Change |
| --- | --- |
| `src/main/resources/application.properties` | **Removed**.  YAML replaces it |
| `src/main/resources/application.yml` | The default values for all profiles: the application name and `bank.*` |
| `src/main/resources/application-dev.yml` | The `dev` profile: debug logs for `com.example.bank` and a high transfer limit |
| `src/main/resources/application-prod.yml` | The `prod` profile: no banner and JSON logs |
| `src/main/java/com/example/bank/config/BankProperties.java` | A record with `@ConfigurationProperties("bank")` |
| `src/main/java/com/example/bank/BankApplication.java` | Added `@ConfigurationPropertiesScan` |
| `src/main/java/com/example/bank/HelloController.java` | Added `GET /config`.  It returns the bound `BankProperties` as JSON.  This is a temporary demo |
| `src/test/java/com/example/bank/config/BankPropertiesTests.java` | Tests for the binding and for a property that the test sets |
| `src/test/java/com/example/bank/config/BankPropertiesDevProfileTests.java` | Tests for the `dev` profile: the override and the default value |
| `pom.xml` | `spring-boot-configuration-processor` as an annotation processor |
| `compose.yaml` | The `app` service sets `SPRING_PROFILES_ACTIVE: dev` |

These are the properties and the record that contains them:

```yaml
# application.yml
bank:
  transfer:
    max-amount: 10000
  supported-currencies: [EUR, USD]
```

```java
@ConfigurationProperties("bank")
public record BankProperties(Transfer transfer, List<Currency> supportedCurrencies) {
    public record Transfer(BigDecimal maxAmount) {}
}
```

## Run it

```bash
git checkout lesson-02
./mvn verify                   # Run the 5 tests.
docker compose up -d           # Start db and app. The app uses the dev profile.
docker compose logs -f app     # Wait for "Started BankApplication", then Ctrl-C.
curl localhost:8080/config     # The output is: {"transfer":{"maxAmount":1000000},"supportedCurrencies":["EUR","USD"]}
docker compose down
```

## Key ideas

### 1. `@ConfigurationProperties` and `@Value`

`@Value("${bank.transfer.max-amount}")` injects one value into one location.
`@ConfigurationProperties` binds all keys under a **prefix** to one typed
object:

- **Type conversion.**  Boot changes `"10000"` to a `BigDecimal`, and
  `[EUR, USD]` to a `List<Currency>`.
- **No changes after startup.**  A record gets its values through its
  constructor.  It has no setters, so no code can change the configuration
  at runtime.
- **One bean.**  A service injects `BankProperties`.  It does not inject ten
  separate strings.
- **Relaxed names.**  `max-amount`, `maxAmount` and `MAX_AMOUNT` all bind to
  `maxAmount`.

Use `@Value` for one value.  Use `@ConfigurationProperties` for the
configuration of your application.  `@ConfigurationPropertiesScan` on the main
class registers each `@ConfigurationProperties` class in the package tree as a
bean.

### 2. Errors stop the application at startup

If a value is not correct, the application does not start.  The message tells
you the cause.  The error does not occur later, during a request:

```bash
docker compose run --rm -e BANK_SUPPORTEDCURRENCIES=EUR,XYZ app
```

```text
APPLICATION FAILED TO START
...
Failed to bind properties under 'bank.supported-currencies' to java.util.List<java.util.Currency>:

    Property: bank.supported-currencies
    Value: "EUR,XYZ"
    Origin: System Environment Property "BANK_SUPPORTEDCURRENCIES"
    Reason: failed to convert java.lang.String to java.util.Currency (caused by java.lang.IllegalArgumentException: The input currency code: "XYZ" is not a valid ISO 4217 code)
```

The **Origin** line shows the source of the value.  Spring Boot records the
source of each value.  Lesson 6 adds validation rules, for example `@Positive`.

### 3. Profiles

When a profile is active, Spring Boot loads `application-<profile>.yml`
**after** `application.yml`.  The values in the profile file replace the
default values.  If the profile file does not set a key, Spring Boot uses the
default value.  The second test for the `dev` profile examines this behavior.

You can activate a profile in these ways:

- The environment variable `SPRING_PROFILES_ACTIVE=dev`.  Compose uses this
  method.
- The command-line argument `--spring.profiles.active=dev`.
- The annotation `@ActiveProfiles("dev")` in a test.

To activate two profiles, use a list: `dev,local`.

This is the same log line with two different profiles:

```text
dev:  INFO ... com.example.bank.BankApplication : The following 1 profile is active: "dev"
prod: {"@timestamp":"...","log":{"level":"INFO","logger":"com.example.bank.BankApplication"},...,"message":"The following 1 profile is active: \"prod\"",...}
```

The `prod` line uses **structured logging**
(`logging.structured.format.console: ecs`).  This function is part of Spring
Boot.  Each line is one JSON object.

### 4. The sequence of the sources

This list shows the sources in this lesson.  The weakest source is first:

```text
application.yml  <  application-{profile}.yml  <  environment variables  <  command-line arguments
```

In a test, `@SpringBootTest(properties = ...)` replaces the values from the
YAML files.  The calls to `GET /config` gave these results:

| Run | Result |
| --- | --- |
| `SPRING_PROFILES_ACTIVE=dev` | `{"transfer":{"maxAmount":1000000},"supportedCurrencies":["EUR","USD"]}` |
| `prod`, `BANK_TRANSFER_MAX_AMOUNT=500` and `BANK_SUPPORTEDCURRENCIES=CHF` | `{"transfer":{"maxAmount":500},"supportedCurrencies":["CHF"]}` |
| The same, and `--bank.transfer.max-amount=7` | `{"transfer":{"maxAmount":7},"supportedCurrencies":["CHF"]}` |

```bash
docker compose run --rm --service-ports \
  -e SPRING_PROFILES_ACTIVE=prod -e BANK_TRANSFER_MAX_AMOUNT=500 -e BANK_SUPPORTEDCURRENCIES=CHF app
docker compose run --rm --service-ports app \
  mvn -q spring-boot:run -Dspring-boot.run.arguments=--bank.transfer.max-amount=7
```

For this reason, containers get their configuration from environment
variables.  The same image runs in all environments.  Only the environment
changes.

### 5. Names of environment variables

To get the name of the environment variable for `bank.transfer.max-amount`,
do these steps:

1. Change all letters to uppercase.
2. Replace each `.` with `_`.
3. Remove each `-`.

The result is `BANK_TRANSFER_MAX_AMOUNT`.  For `bank.supported-currencies`,
the result is `BANK_SUPPORTEDCURRENCIES`.  For a list, separate the values
with commas: `EUR,USD`.

### 6. The configuration processor

When Maven compiles the code, the processor writes the file
`target/classes/META-INF/spring-configuration-metadata.json`:

```json
{
  "name": "bank.transfer.max-amount",
  "type": "java.math.BigDecimal",
  "sourceType": "com.example.bank.config.BankProperties$Transfer"
}
```

An IDE uses this file for autocompletion and type checks in
`application.yml`.  The file has no effect at runtime.

### 7. The location of `BankProperties`

`BankProperties` is in `com.example.bank.config`.  This package is part of the
infrastructure.  The **domain does not import it**.  From lesson 4, the
application layer reads the limit.  It then gives the limit to the domain as
a plain value.  In this way the domain knows that a maximum exists, it does not
know about a YAML file.

## Known problems

- **`BigDecimal.equals`.**  `new BigDecimal("42").equals(new
  BigDecimal("42.0"))` is `false`.  For this reason, the tests use
  `isEqualByComparingTo`.  This is important for `Money` in lesson 3.
- **Arguments for `spring-boot:run`.**  Give the arguments with
  `-Dspring-boot.run.arguments=...`.  With `java -jar`, put the arguments
  after the jar.
- **A missing key.**  If no source sets a key, the value is `null`.  The
  application starts without an error.  To prevent this, use `@DefaultValue`
  on the record component, or use validation (lesson 6).
- **Test speed.**  Spring keeps one application context for each different
  test configuration.  The 3 test classes in this lesson start 3 contexts.  If
  you use many different test configurations, it may affect the speed of tests.

## Try it yourself

1. Remove `max-amount` from `application.yml`.  Call `/config` without
   a profile.  What is the result?  Then add `@DefaultValue("10000")` to
   `maxAmount`, and do the test again.
   <details><summary>Hint</summary>To start without the profile from
   Compose, use <code>docker compose run --rm --service-ports -e
   SPRING_PROFILES_ACTIVE= app</code>.  The package of
   <code>@DefaultValue</code> is
   <code>org.springframework.boot.context.properties.bind</code>.</details>
2. Make the file `application-local.yml` with `bank.supported-currencies:
   [GBP]`.  Start the application with `SPRING_PROFILES_ACTIVE=dev,local`.
   Then start it with `local,dev`.  Which file does Spring Boot use when the
   two files set the same key?
   <details><summary>Hint</summary>To see a difference, the two files must set
   the same key.  Add <code>supported-currencies</code> to
   <code>application-dev.yml</code> also.  The sequence in the list is
   important.</details>
3. In `application.yml`, change the key to `bank.transfer.maxAmount`
   (camelCase).  Does the binding work?  Why?
   <details><summary>Hint</summary>"Relaxed names."</details>

## Summary

- `@ConfigurationProperties` on a record gives typed configuration in one
  bean.  Spring Boot examines it at startup.
- Spring Boot loads a profile file after `application.yml`.  If the profile
  file does not set a key, the default value is used.
- The sequence of the sources is: YAML, profile YAML, environment variables,
  command line.  The last source has priority.  Containers use environment
  variables.
- `BANK_TRANSFER_MAX_AMOUNT` is the environment variable for
  `bank.transfer.max-amount`.
- The configuration is part of the infrastructure.  The domain gets plain
  values.

## Going deeper (optional)

<details>
<summary>Is there a different way to register <code>BankProperties</code>
as a bean?</summary>

Yes.  Put `@EnableConfigurationProperties(BankProperties.class)` on
a `@Configuration` class.  This annotation registers only the classes in its
list.  `@ConfigurationPropertiesScan` finds all classes in the package tree.
Use the list if you want to see all property classes in one location.
</details>

<details>
<summary>Can all profiles be in one YAML file?</summary>

Yes.  Separate the documents in `application.yml` with `---`.  Start each
profile document with `spring.config.activate.on-profile`:

```yaml
bank:
  transfer:
    max-amount: 10000
---
spring:
  config:
    activate:
      on-profile: dev
bank:
  transfer:
    max-amount: 1000000
```

This course uses separate files.  Separate files are easier to read and to
compare.
</details>

<details>
<summary>What is the full sequence of the property sources?</summary>

Spring Boot supports more than 15 sources, like:

- Files outside the jar, for example `./config/application.yml`.  These files
  replace the files inside the jar.
- `SPRING_APPLICATION_JSON`.  This variable contains properties as one JSON
  object.
- Test annotations, for example `@TestPropertySource` and
  `@DynamicPropertySource`.

To find the source of a value at runtime, you can use the Actuator endpoint
`/env`.  Lesson 11 adds Actuator.  The `/env` endpoint is not available
by default.
</details>

<details>
<summary>How do I set one item of a list with an environment variable?</summary>

Use an index in the name: `BANK_SUPPORTEDCURRENCIES_0_=EUR` and
`BANK_SUPPORTEDCURRENCIES_1_=USD`.  A comma-separated value is easier for
a list of simple values.  An index is necessary for a list of objects.
</details>

<details>
<summary>Why is there no <code>test</code> profile?</summary>

At this time, no test needs one.  A profile that has no function makes the
configuration more difficult to read.  Lesson 7b adds the test configuration
for the database.
</details>
