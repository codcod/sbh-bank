# Lesson 6: Validation and error handling

⏱ ~30 min · tag `lesson-06` · next: [Lesson 7a, Persistence adapter](lesson-07a.md)

## Why this lesson

At the end of lesson 5, a table showed incorrect statuses.  Each domain
error gave a 500 without information.  In this lesson, **Bean Validation**
stops incorrect input at the edge of the application.  A central handler
changes each exception into the correct status, with an **RFC 9457
`ProblemDetail`** body.  The application also validates the `bank.*`
configuration.  If a value is not correct, the application does not start.

## What you will build

| File | Change |
| --- | --- |
| `pom.xml` | `+ spring-boot-starter-validation`, `+ spring-boot-starter-validation-test` (test) |
| `adapter/in/web/AccountController.java` | `@NotBlank`, `@NotNull` and `@Positive` on the request records, and `@Valid` on each `@RequestBody` |
| `adapter/in/web/TransferController.java` | The same changes |
| `adapter/in/web/ApiExceptionHandler.java` | **New**: `@RestControllerAdvice extends ResponseEntityExceptionHandler` |
| `config/BankProperties.java` | `@Validated` and constraints |
| `test/.../adapter/in/web/ApiErrorTests.java` | **New**: 9 tests, one for each type of error |
| `test/.../config/BankPropertiesValidationTest.java` | **New**: 3 tests with `ApplicationContextRunner` |

## Run it

```bash
git checkout lesson-06
./mvn verify                                 # Run the 53 tests.
./mvn test -Dtest=ApiErrorTests              # Run only the 9 error tests.
docker compose up -d app
docker compose logs -f app                   # Wait for "Started BankApplication", then Ctrl-C.
J='Content-Type: application/json'
curl -s -w '\n%{http_code} %{content_type}\n' -X POST localhost:8080/accounts -H "$J" -d '{}'
docker compose down
```

The request with an empty body gives this result:

```text
{"detail":"Invalid request content.","instance":"/accounts","status":400,"title":"Bad Request",
 "errors":[{"field":"currency","message":"must not be null"},{"field":"owner","message":"must not be blank"}]}
400 application/problem+json
```

This table shows the requests from lesson 5 again.  The results come from the
application:

| Request | Lesson 5 | Lesson 6 |
| --- | --- | --- |
| Withdraw 1000 from 60 EUR | 500 | **422** `Account … has 60.00 EUR, cannot take 1000.00 EUR` |
| `GET` an account that does not exist | 500 | **404** `Account 00000000-… not found` |
| Open an account in `CHF` | 500 | **422** `Currency CHF is not supported; supported: [EUR, USD]` |
| Open an account without `owner` | 500 (a `NullPointerException`) | **400** `errors: [{field: owner, message: must not be blank}]` |
| `GET /accounts/nope` | 400 (the error JSON of Spring Boot) | **400** `Failed to convert 'id' with value: 'nope'` |
| `{"amount":"abc", ...}` | 400 | **400** `Failed to read request` |
| Deposit `10.005` EUR | 500 | **400** `Too many decimals for EUR: 10.005` |
| Transfer to the same account | 500 | **400** `Cannot transfer to the same account: …` |

All these responses have the content type `application/problem+json`.

## Key ideas

### 1. Two types of validation in two locations

| | Edge (web adapter) | Domain |
| --- | --- | --- |
| Question | Is the request **complete and in the correct format**? | Is the operation **permitted**? |
| Examples | The owner is there.  The amount is there and more than 0.  The currency is a real ISO code. | The balance is sufficient.  The currencies are the same.  The amount is in the limit. |
| Tool | Bean Validation annotations on the request records.  Jackson converts the currency | Code in `Money`, `Account` and `MoneyTransfer` |
| Status | 400 | 422 |
| When | Before the controller calls the port | In the use case |

The domain also finds some incorrect input, for example a wrong scale for the
currency.  It throws `IllegalArgumentException`, and the status is 400
(key idea 4).

Some rules are in the two locations.  `@Positive` on `amount` repeats the
domain rule "the amount must be positive".  But it gives an error message for
the field.  **The domain continues to make the final decision.**  If
a different adapter does not use the annotations, the domain still refuses
the operation.  An example is a command-line interface or a message consumer.

The edge must **not** examine business rules, for example the balance or the
limit.  These rules need the state of the domain.

### 2. Bean Validation on records

```java
record MoneyRequest(@NotNull @Positive BigDecimal amount, @NotNull Currency currency) { ... }

AccountResponse deposit(@PathVariable UUID id, @Valid @RequestBody MoneyRequest request)
```

- The annotations on the record components also apply to the fields and the
  accessors.  This is why Hibernate Validator finds them.
- **`@Valid` starts the validation.**  Without `@Valid`, the annotations do
  nothing.  Exercise 1 shows the result.
- If the validation fails, Spring throws `MethodArgumentNotValidException`.
  This occurs before the method runs.  `ApiErrorTests` examines this with
  `verifyNoInteractions(openAccount)`.
- `@NotBlank` means: not null, and not only spaces.  Other frequent
  constraints are `@NotNull`, `@NotEmpty`, `@Positive`, `@Size`, `@Min`,
  `@Max`, `@Pattern` and `@Email`.
- `@Valid` on a field also validates the object in that field.
  `BankProperties` uses this for `transfer`.

### 3. `ProblemDetail` (RFC 9457)

RFC 9457 defines one JSON format for all HTTP errors.  The format has the
fields `type`, `title`, `status`, `detail` and `instance`.  You can add your
own fields, for example `errors`.  With one format, a client can process
all errors in the same way.  Spring has this format:

```java
ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
problem.setTitle("Business rule violated");
problem.setProperty("errors", List.of(...));
```

Spring sets `instance` to the request path.  It also sets the content type
`application/problem+json`.  The default value of `type` is `about:blank`.
Jackson does not write this default value.

### 4. One handler for all controllers

```java
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    @ExceptionHandler(AccountNotFoundException.class)
    ProblemDetail notFound(AccountNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }
    ...
```

- **`@ExceptionHandler(X.class)`** catches X and its subclasses.  If two
  handlers apply, the handler with the most specific type wins.  As
  a result, `Exception.class` applies only if no other handler applies.
- **`ResponseEntityExceptionHandler`** gives a `ProblemDetail` body to the
  errors of Spring MVC too.  Examples are JSON that Jackson cannot read, an
  incorrect type, validation, 405 and 415.  Each error has a `handleXxx`
  method that you can override.  This lesson overrides
  `handleMethodArgumentNotValid` to add the `errors` list.
  `DELETE /accounts/{id}` gives a 405 problem:
  `Method 'DELETE' is not supported.`
- There is an alternative: `spring.mvc.problemdetails.enabled=true`.  Then
  Spring Boot adds a handler of this type.  If you define your own handler,
  Spring Boot does not add its handler (`@ConditionalOnMissingBean`, lesson
  1).

This table shows the mapping:

| Exception | Layer | Status | Reason |
| --- | --- | --- | --- |
| `AccountNotFoundException` | Application | **404** | The resource does not exist |
| `DomainException` (balance, currency, limit) | Domain | **422** | The request is correct, but a rule refuses it |
| `UnsupportedCurrencyException` | Application | **422** | The same reason |
| `IllegalArgumentException` (10.005 EUR, transfer to the same account) | Domain | **400** | Incorrect input that only the domain can find |
| Validation, a body that Jackson cannot read, an incorrect path type | Spring MVC | **400** | The request is not correct |
| All other exceptions | | **500** | The log shows the stack trace.  The client gets only `"Unexpected error"` |

**The mapping is in the web adapter.**  Status codes are HTTP knowledge.
The domain throws `InsufficientFundsException`, and it does not know the
status 422.  A messaging adapter can change the same exception into
a different reply.

**`DomainException` and `UnsupportedCurrencyException` have no shared base
class.**  One annotation can list the two classes:
`@ExceptionHandler({DomainException.class, UnsupportedCurrencyException.class})`.
Add a base class when the list becomes long.

### 5. 400 or 422?

- **400 Bad Request**: the request has a problem in its format.  Examples are
  JSON that is not correct, a missing field or an incorrect type.
- **422 Unprocessable Content**: the format of the request is correct, but
  the server refuses its meaning.  In Spring 7, the constant is
  `HttpStatus.UNPROCESSABLE_CONTENT`.  This is the name from RFC 9110.  The
  old name is `UNPROCESSABLE_ENTITY`.

Some APIs use 409 Conflict for an insufficient balance.  The two statuses are
correct.  It is more important to use one status in all of the API.

### 6. A 500 response does not show internal information

```java
@ExceptionHandler(Exception.class)
ProblemDetail unexpected(Exception e) {
    log.error("Unexpected error", e);                                                         // all details in the log
    return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");  // no details for the client
}
```

In `ApiErrorTests`, the message of an exception contains a password for the
test.  The test makes sure that the response does not contain it:
`bodyText().doesNotContain("hunter2")`.

### 7. Validate the configuration too

In lesson 2, a missing property became `null`, and no error occurred.  Now
the record has constraints:

```java
@ConfigurationProperties("bank")
@Validated
public record BankProperties(@NotNull @Valid Transfer transfer, @NotEmpty List<Currency> supportedCurrencies) {
    public record Transfer(@NotNull @Positive BigDecimal maxAmount) {}
}
```

Start the application with `--bank.transfer.max-amount=-1`:

```text
APPLICATION FAILED TO START

Binding to target com.example.bank.config.BankProperties failed:

    Property: bank.transfer.maxAmount
    Value: "-1"
    Reason: must be greater than 0
```

In lesson 2, an incorrect currency stopped the start of the application.
Now, missing values and values out of range also stop it.

### 8. Test the configuration with `ApplicationContextRunner`

```java
new ApplicationContextRunner().withUserConfiguration(Config.class)
        .withPropertyValues("bank.transfer.max-amount=-1", "bank.supported-currencies=EUR")
        .run(context -> assertThat(context).hasFailed()
                .getFailure().rootCause().hasMessageContaining("must be greater than 0"));
```

- It starts a **very small** context.  The context contains only the
  configuration that you give.  In this test, that is
  `@EnableConfigurationProperties(BankProperties.class)`.
- If the start fails, the test can make an assertion about the failure.  The
  test does not stop with an error.
- Spring Boot uses this tool to test its own auto-configuration.

### 9. `@WebMvcTest` loads the handler

`ApiErrorTests` does not name `ApiExceptionHandler`, but the handler is
active.  The web slice loads the controllers, the `@ControllerAdvice` beans,
the converters and the filters.
`@WebMvcTest({AccountController.class, TransferController.class})` puts the
two controllers in one slice, so that one test class can examine the errors
of all endpoints.

The test pyramid has two new fast classes.  `UseCaseWiringTests` from lesson 4
is in the table for comparison:

| Test class | Type | Tests | Time |
| --- | --- | --- | --- |
| `ApiErrorTests` | `@WebMvcTest` slice | 9 | 0.98 s |
| `BankPropertiesValidationTest` | `ApplicationContextRunner` | 3 | 0.08 s |
| `UseCaseWiringTests` | `@SpringBootTest` | 2 | 1.85 s |

## Known problems

- **Each `IllegalArgumentException` becomes a 400.**  The handler has
  a `Shortcut:` comment for this.  If a real bug throws this exception, the
  error looks like an error of the client.  To correct this, add a special
  exception type for incorrect input.
- **The value of `type` is always `about:blank`.**  A URI for each type of
  error gives the client a stable code.  An example is
  `https://bank.example/problems/insufficient-funds`.  Add these URIs when
  a client must make a decision from the type of error.
- **The `detail` is the message of the exception.**  This is satisfactory for
  an API in English only.  Many real APIs send message codes, and the client
  translates them.
- **An unknown currency (`"XYZ"`) gives only `Failed to read request`.**
  The response has no `errors` list, because Jackson fails before the
  validation starts.  If clients need the field name, override
  `handleHttpMessageNotReadable`.

## Try it yourself

1. Remove `@Valid` from `open(...)` in `AccountController`.  Run
   `./mvn test -Dtest=ApiErrorTests`.  Which test fails?  What is the
   response now?
   <details><summary>Hint</summary>Read the status in the failure and the
   line <code>Body =</code>.  Which handler made this response?  What does
   <code>OpenAccountUseCase.Command</code> do with an owner that is
   null?</details>
2. Add `@Size(max = 50)` to `owner`.  Send a name with 60 characters.  What
   does `errors` contain?
   <details><summary>Hint</summary>Bean Validation has a default message for
   each constraint.  The message uses the values from the
   annotation.</details>
3. Give the error "insufficient funds" its own `type`:
   `problem.setType(URI.create("https://bank.example/problems/insufficient-funds"))`.
   Do you put this in the shared 422 handler?  Or do you add
   `@ExceptionHandler(InsufficientFundsException.class)`?
   <details><summary>Hint</summary>Which handler wins if two handlers apply?
   Is a list of <code>instanceof</code> tests in one handler easier to
   read?</details>

## Summary

- The edge examines the format with Bean Validation (400).  The domain
  examines the rules (422), and it makes the final decision.
- `@Valid` on the `@RequestBody` starts the validation.  Without it, the
  annotations do nothing.
- One `@RestControllerAdvice` that extends `ResponseEntityExceptionHandler`
  gives an RFC 9457 `ProblemDetail` body to all errors.  This includes the
  errors of the application and the errors of Spring.
- The status codes are in the web adapter.  The domain does not know HTTP.
- The log shows all details of a 500.  The client gets only
  `"Unexpected error"`.
- `@Validated` on `BankProperties` stops the start if the configuration is
  not correct.  `ApplicationContextRunner` tests this in milliseconds.

## Going deeper (optional)

<details>
<summary>Why does a domain <code>IllegalArgumentException</code> give 400,
but a <code>DomainException</code> gives 422?</summary>

Lesson 3 made two types of exception.  A `DomainException` means that
a business rule refuses a correct request.  An `IllegalArgumentException`
means that the input is not correct, and an earlier check did not find the
problem.  An example is 10.005 EUR: the JSON is correct, and the amount is
positive.  Only `Money` knows that EUR has two decimals.  But the problem
is still in the request, and the status is 400.
</details>

<details>
<summary>Why does the test use <code>rootCause()</code>?</summary>

The start of the context fails with a chain of exceptions.  The outer
exception says that Spring cannot make the bean.  The next exception says
that the binding failed.  The validation error with the message "must be
greater than 0" is the last exception in the chain.  `rootCause()` goes to
that exception.  Then the test does not depend on the exceptions between.
</details>

<details>
<summary>Why not make an error record for the application, and not use
<code>ProblemDetail</code>?</summary>

You can do that.  But then each client must learn your format.  RFC 9457 is
a standard.  Many HTTP clients and API tools know it.  Spring MVC also uses
it for its own errors.  If you use your own format, you must also change all
the errors of Spring MVC into that format.
</details>

<details>
<summary>Why does the validation of <code>owner</code> occur in the web
adapter, and also in the command?</summary>

The two checks have different functions.  `@NotBlank` gives the client
a 400 with the field name.  `Objects.requireNonNull` in the command protects
the use case from all callers, not only from the web adapter.  A test or
a different adapter can call the use case directly.  The command check is
the safety net.  The annotation gives the good error message.
</details>

<details>
<summary>Can an <code>@ExceptionHandler</code> be in the controller?</summary>

Yes.  An `@ExceptionHandler` method in a controller applies only to that
controller.  It has priority over the handlers in a `@RestControllerAdvice`.
This is useful when one controller needs a different response.  Because
all controllers in this course use the same rules, one central class is
easier to maintain.
</details>
