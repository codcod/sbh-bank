# Lesson 5: Web adapter

⏱ ~30 min · tag `lesson-05` · next: [Lesson 6, Validation and error handling](lesson-06.md)

## Why this lesson

The use cases from lesson 4 work, but only a test can call them.  This lesson
makes them available through REST with Spring MVC.  The REST controllers are
an **inbound adapter**.  The adapter changes HTTP requests into port calls,
and domain objects into JSON.  It contains no business logic.  You test it
with a `@WebMvcTest` slice and mock ports.

## What you will build

| File | Change |
| --- | --- |
| `adapter/in/web/AccountController.java` | `POST /accounts`, `GET /accounts/{id}`, `POST /accounts/{id}/deposits`, `POST /accounts/{id}/withdrawals` |
| `adapter/in/web/TransferController.java` | `POST /transfers` |
| `adapter/in/web/AccountResponse.java` | The response DTO, with the mapper `from(Account)` |
| `HelloController.java` | **Removed**.  The endpoints `/hello` and `/config` do not exist any more |
| `test/.../adapter/in/web/AccountControllerTests.java` | 5 slice tests |
| `test/.../adapter/in/web/TransferControllerTests.java` | 1 slice test |

This is the API:

| Method and path | Body | Result if the request is correct |
| --- | --- | --- |
| `POST /accounts` | `{"owner":"alice","currency":"EUR"}` | **201**, `Location: /accounts/{id}` and the account |
| `GET /accounts/{id}` | | 200 and the account |
| `POST /accounts/{id}/deposits` | `{"amount":100,"currency":"EUR"}` | 200 and the changed account |
| `POST /accounts/{id}/withdrawals` | `{"amount":30,"currency":"EUR"}` | 200 and the changed account |
| `POST /transfers` | `{"from":"<id>","to":"<id>","amount":40,"currency":"EUR"}` | **204** No Content |

## Run it

```bash
git checkout lesson-05
./mvn verify                                 # Run the 41 tests.
docker compose up -d app                     # The data is in memory. A restart removes it.
docker compose logs -f app                   # Wait for "Started BankApplication", then Ctrl-C.
J='Content-Type: application/json'
curl -si -X POST localhost:8080/accounts -H "$J" -d '{"owner":"alice","currency":"EUR"}'   # 201 and Location
curl -s  -X POST localhost:8080/accounts -H "$J" -d '{"owner":"bob","currency":"EUR"}'
curl -s  -X POST localhost:8080/accounts/<alice>/deposits -H "$J" -d '{"amount":100,"currency":"EUR"}'
curl -s  -X POST localhost:8080/transfers -H "$J" -w '%{http_code}\n' \
  -d '{"from":"<alice>","to":"<bob>","amount":40,"currency":"EUR"}'                       # 204
curl -s  localhost:8080/accounts/<bob>
docker compose down
```

The last call gives this result:

```json
{"id":"7e8257f0-...","owner":"bob","currency":"EUR","balance":40.00,
 "transactions":[{"type":"TRANSFER_IN","amount":40.00,"balanceAfter":40.00,"at":"2026-11-07T11:18:43.568013586Z"}]}
```

## Key ideas

### 1. The controller translates

```java
@PostMapping("/{id}/deposits")
AccountResponse deposit(@PathVariable UUID id, @RequestBody MoneyRequest request) {
    AccountId accountId = new AccountId(id);                                    // HTTP → domain types
    deposit.deposit(new DepositUseCase.Command(accountId, request.toMoney()));  // call the port
    return AccountResponse.from(getAccount.getAccount(accountId));              // domain → DTO
}
```

Each method has three steps:

1. Convert the input to domain types.
2. Call the port.
3. Convert the result to a DTO.

If a controller has an `if` for balances or limits, that code is in the
wrong location.  The controller uses only **port interfaces**
(`DepositUseCase`, `GetAccountQuery`).  It never uses `AccountService`.  Like
the services, the controller is package-private.

A transfer is a **resource of its own** (`/transfers`).  It is not
`/accounts/{id}/transfers`, because the two accounts are equally important.

### 2. DTOs: why the controller does not return `Account`

`AccountResponse` is a record.  The controller makes it from the domain
`Account`.  This gives these advantages:

- **The API and the domain can change separately.**  If you rename a field in
  the domain, the clients continue to work.
- **The domain stays inside the application.**  Jackson does not see
  `deposit()` or `withdraw()`.  This solves the problem from lesson 4: the
  query returns an entity that the caller can change.
- **The format is correct for the client.**  `currency` becomes `"EUR"`, and
  `balance` becomes a number.  The domain keeps its own types.

The request DTOs (`OpenAccountRequest`, `MoneyRequest`, `TransferRequest`) are
**records inside the controller** that uses them.  They do not have their
own files, because only the web adapter needs them.

### 3. Spring and Jackson convert the types

- `@PathVariable UUID id`: Spring converts the text to a `UUID`.  For
  `/accounts/nope`, the result is **400**, and your code does not run.  The
  test examines this with `verifyNoInteractions(getAccount)`.
- `Currency currency` in a request record: Jackson converts `"EUR"` to
  a `Currency`.  For `"XYZ"`, the result is **400**.
- `BigDecimal amount`: the JSON value `25.5` arrives without a change.  Do not
  use `double` for money.
- Jackson 3 makes records directly from JSON.  A record needs no setters and
  no default constructor.
- Jackson 3 writes an `Instant` as an ISO-8601 text, for example
  `"2026-11-01T10:00:00Z"`.  The Going deeper section explains why.
- A `BigDecimal` keeps its scale in the JSON: `"balance":100.00`.  A test
  examines the raw text of the body to prove this.

### 4. `@WebMvcTest`: a slice test

```java
@WebMvcTest(AccountController.class)
class AccountControllerTests {
    @Autowired MockMvcTester mvc;
    @MockitoBean OpenAccountUseCase openAccount;
    @MockitoBean DepositUseCase deposit;
    ...
```

- `@WebMvcTest` starts **only the web layer**: the controller in the
  annotation, Jackson, the MVC configuration and MockMvc.  It does not start
  services, adapters or a real HTTP server.  This is why the test must supply
  the dependencies of the controller.  In this course, these are `@MockitoBean`
  mocks of the ports.
- **`MockMvcTester`** is a MockMvc with AssertJ assertions:

  ```java
  MvcTestResult result = mvc.post().uri("/accounts").contentType(APPLICATION_JSON).content("""{...}""").exchange();
  assertThat(result).hasStatus(HttpStatus.CREATED).hasHeader("Location", "/accounts/" + id);
  assertThat(result).bodyJson().extractingPath("$.owner").isEqualTo("alice");
  assertThat(result).bodyJson().isLenientlyEqualTo("""{"owner":"alice", ...}""");   // only the listed fields
  ```

  The older style `mockMvc.perform(...).andExpect(status().isCreated())`
  also works.
- **Spring Boot 4 moved some classes.**  `@WebMvcTest` is in the package
  `org.springframework.boot.webmvc.test.autoconfigure`.  `@MockitoBean` is in
  `org.springframework.test.context.bean.override.mockito`.  It replaces the
  old `@MockBean` of Spring Boot.

### 5. Mocks in this lesson, fakes in lesson 4

The controller test asks this question: **"Did the HTTP request become the
correct port call?"**  This question is about a call, so a mock is
correct:

```java
verify(deposit).deposit(new DepositUseCase.Command(alice.id(), Money.of("25.50", "EUR")));
```

This line examines the UUID, the amount, the currency and the scale of the
`Money`.  It works because **the commands are records**.  Two records with the
same values are equal, so the test does not need an `ArgumentCaptor`.

In lesson 4, the question was: "Did the service store the correct result?"
This question is about the state, so a fake was correct.

This table shows the test pyramid at this time.  The times come from
`./mvn verify`:

| Layer | Type | Tests | Time |
| --- | --- | --- | --- |
| Domain | Plain JUnit | 20 | approximately 0.03 s |
| Application | Plain JUnit with fakes | 8 | approximately 0.01 s |
| Web adapter | `@WebMvcTest` slice | 6 | 0.5 to 0.8 s for each class |
| Connections | `@SpringBootTest` | 2 | approximately 1.8 s |
| Configuration and startup | `@SpringBootTest` | 5 | 0.01 to 0.3 s for each class |

### 6. The error responses are not correct yet

These are real responses from the application:

| Request | Status at this time | Correct status |
| --- | --- | --- |
| Withdraw 1000 from 60 EUR | **500** | 422, "insufficient funds" |
| `GET` an account that does not exist | **500** | 404 |
| Open an account in `CHF` | **500** | 422, "currency not supported" |
| Open an account without `owner` | **500** (a `NullPointerException` in the command) | 400, "owner is required" |
| `GET /accounts/nope` | 400 | 400, with a useful message |

The domain and application exceptions go out of the controller.  The default
error handler of Spring Boot changes each unknown exception into a 500:

```json
{"timestamp":"2026-11-07T11:18:43.601Z","status":500,"error":"Internal Server Error","path":"/accounts/eea7b820-.../withdrawals"}
```

The server log shows the real cause:
`InsufficientFundsException: Account ... has 60.00 EUR, cannot take 1000.00 EUR`.
The client does not get this information.  Lesson 6 adds validation.  It also
connects each exception to the correct status, with an RFC 9457
`ProblemDetail` body.

## Known problems

- **The request body contains `owner`.**  It means that any person can open an
  account for a different person.  Lesson 10 takes the owner from the JWT.
- **Deposits and withdrawals return the changed account.**  The use case
  returns nothing, so the controller calls `getAccount` after the
  change.  This is a second load and a second transaction.  Between the two
  calls, a different request can change the account.  A 204 response
  without a body is also correct.  Then the client sends a `GET` when it
  needs the balance.
- **The mapper is a method of the DTO** (`AccountResponse.from(Account)`).
  A separate mapper class, or MapStruct, is useful only when there are many
  DTOs.
- **The transactions have no pagination.**  This is not a problem while the
  history is short.
- **The `Location` header is relative** (`/accounts/{id}`).  HTTP permits
  this.  If a client needs an absolute URL, use `ServletUriComponentsBuilder`.

## Try it yourself

1. Add `GET /accounts/{id}/balance`.  It returns only
   `{"balance": ..., "currency": ...}`.  Which port does it use?  Do you need
   a new port?
   <details><summary>Hint</summary>Examine the return value of
   <code>GetAccountQuery</code>.  A new endpoint does not always need a new
   use case.</details>
2. Send `{"amount": "abc", "currency": "EUR"}` to the deposits endpoint.
   Which status do you get?  Which part of the application made this
   response?
   <details><summary>Hint</summary>Add a log line in the controller.  Does
   the request arrive there?  Find
   <code>HttpMessageNotReadableException</code> in the log.</details>
3. In `AccountControllerTests`, remove one `@MockitoBean`.  Run the test.
   What does the error tell you about the parts that `@WebMvcTest` starts?
   <details><summary>Hint</summary>Read the line "Parameter N of constructor
   in ... required a bean of type ...".  Why is no real service
   available?</details>

## Summary

- The web adapter translates.  It changes HTTP requests into commands and
  port calls, and domain objects into response DTOs.  It contains no
  business logic.
- Response DTOs keep the API contract separate from the domain model.
  Request DTOs are records inside the controller.
- Spring MVC converts the path variables, and Jackson converts the body.  If the
  input is not correct, the result is a 400 before your code runs.
- `@WebMvcTest` starts only the web layer.  `@MockitoBean` replaces the
  ports.  `MockMvcTester` gives AssertJ assertions.
- Use a mock if the question is about a call.  Use a fake if the question is
  about the state.
- Domain errors still give a 500.  Lesson 6 corrects this.

## Going deeper (optional)

<details>
<summary>Why are there two controllers and not one?</summary>

Each controller serves one resource: `/accounts` or `/transfers`.  This is
the same decision as for the services in lesson 4: group the code that
belongs together.  One controller for all endpoints is also correct for
a small API.  Because the clients see only the URLs, you can merge or
divide the controllers later.
</details>

<details>
<summary>Why does the controller not use <code>AccountResponse</code> as the
return type of the use case?</summary>

The ports belong to the application.  A DTO belongs to the web adapter.  If
a port returns a web DTO, the application depends on the adapter.  This
breaks the rule that all dependencies point inward.  A different adapter, for
example a message consumer, also needs a different format.  For this
reason, each adapter makes its own DTO from the domain object.
</details>

<details>
<summary>What is the difference between <code>@WebMvcTest</code> and
<code>@SpringBootTest</code> with MockMvc?</summary>

`@SpringBootTest` starts the full application context: all services, all
adapters and all auto-configuration.  `@AutoConfigureMockMvc` then adds
MockMvc.  `@WebMvcTest` starts only the beans for the web layer.  The test
starts faster, and a failure points to the web layer.  Lesson 8 uses
`@SpringBootTest` with a real HTTP server for tests from end to end.
</details>

<details>
<summary>Why does Jackson 3 write an <code>Instant</code> as text?</summary>

Spring Boot 4 uses Jackson 3.  In Jackson 3, the default value of
`WRITE_DATES_AS_TIMESTAMPS` is `false`, so Jackson writes dates and times
as ISO-8601 text.  With Jackson 2, Spring Boot set this value to `false`
itself.  Jackson 2 without Spring Boot wrote a number.  Also, the package
names changed from `com.fasterxml.jackson` to `tools.jackson`.  The
annotations stay in `com.fasterxml.jackson.annotation`.
</details>

<details>
<summary>Why is the HTTP status of a deposit 200 and not 201?</summary>

A deposit does not make a new resource that the client can get with its own
URL.  It changes the account, so 201 Created is not correct.  If the API
had `GET /accounts/{id}/deposits/{depositId}`, then 201 with a `Location`
header would be correct.
</details>
