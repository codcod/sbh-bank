# Lesson 10: Security

⏱ ~30 min · tag `lesson-10` · next: [Lesson 11, Observability](lesson-11.md)

## Why this lesson

Until now, each client can read and move the money of all accounts.  The
client also selects the `owner` in the request body.  In this lesson, each
request needs a **JWT**.  The `sub` claim of the token is the user.  An
account belongs to the user who opened it, and only that user can use it.
There is no external identity provider.  An HMAC secret signs the tokens,
and in the `dev` profile the application issues the tokens itself.

## What you will build

| File | Change |
| --- | --- |
| `pom.xml` | `+ spring-boot-starter-security-oauth2-resource-server`, `+ ...-resource-server-test` (test scope) |
| `application.yml`, `application-prod.yml` | `bank.jwt.secret`: a secret for dev and tests, and `${BANK_JWT_SECRET}` for prod |
| `adapter/in/web/SecurityConfig.java` | **New**: the `SecurityFilterChain` (stateless, JWT) and a `JwtDecoder` with the HMAC key |
| `adapter/in/web/JwtProperties.java` | **New**: the secret, with validation.  It has at least 32 characters.  It is in the web adapter, not in `config`, because only the security of the web adapter uses it |
| `adapter/in/web/DevTokenController.java` | **New**, `@Profile("dev")`: `POST /dev/token?sub=alice` |
| `AccountController`, `TransferController` | The user comes from the token (`Principal`).  The body has no `owner` |
| `application/port/in/*` | `+ caller` in the commands and in `GetAccountQuery` |
| `AccountService`, `TransferMoneyService` | The account of a different user → `AccountNotFoundException` |
| Tests | `jwt()` and `@Import(SecurityConfig.class)` in the web slices.  Real signed tokens in `BankApiIntegrationTests`.  6 new tests |

## Run it

```bash
git checkout lesson-10
./mvn verify                          # Run the 71 tests (approximately 20 s).
docker compose up -d                  # Start the application with the dev profile.
docker compose logs -f app            # Wait for "Started BankApplication", then Ctrl-C.
```

Send a request without a token:

```bash
curl -si localhost:8080/accounts/3f2a7c1e-0000-0000-0000-000000000000
```

```text
HTTP/1.1 401
WWW-Authenticate: Bearer resource_metadata="http://localhost:8080/.well-known/oauth-protected-resource"
```

Get tokens for two users, and open one account for each user.  The body
has no `owner` now:

```bash
ALICE=$(curl -s -X POST 'localhost:8080/dev/token?sub=alice')
BOB=$(curl -s -X POST 'localhost:8080/dev/token?sub=bob')
J='Content-Type: application/json'

curl -s -X POST localhost:8080/accounts -H "Authorization: Bearer $ALICE" -H "$J" -d '{"currency":"EUR"}'   # The owner is alice.
curl -s -X POST localhost:8080/accounts -H "Authorization: Bearer $BOB" -H "$J" -d '{"currency":"EUR"}'     # The owner is bob.
curl -s -X POST localhost:8080/accounts/<alice>/deposits -H "Authorization: Bearer $ALICE" -H "$J" -d '{"amount":100,"currency":"EUR"}'
curl -s -X POST localhost:8080/transfers -H "Authorization: Bearer $ALICE" -H "$J" -w '%{http_code}\n' \
  -d '{"from":"<alice>","to":"<bob>","amount":40,"currency":"EUR"}'
```

The deposit and the transfer give this output:

```text
{"id":"819810bf-1e74-428f-b1a8-ba799cf227a7","owner":"alice","currency":"EUR","balance":100.00,"transactions":[...]}
204
```

Then bob tries to use the account of alice:

```bash
curl -s localhost:8080/accounts/<alice> -H "Authorization: Bearer $BOB"
curl -s -X POST localhost:8080/transfers -H "Authorization: Bearer $BOB" -H "$J" \
  -d '{"from":"<alice>","to":"<bob>","amount":50,"currency":"EUR"}'
```

```text
{"detail":"Account 819810bf-1e74-428f-b1a8-ba799cf227a7 not found","instance":"/accounts/819810bf-...","status":404,"title":"Not Found"}
{"detail":"Account 819810bf-1e74-428f-b1a8-ba799cf227a7 not found","instance":"/transfers","status":404,"title":"Not Found"}
```

The two answers are the same as for an id that does not exist.  When you
are done, run `docker compose down`.

## Key ideas

### 1. The application is a resource server

```java
@Bean
SecurityFilterChain api(HttpSecurity http) throws Exception {
    return http
            .authorizeHttpRequests(requests -> requests
                    .requestMatchers(HttpMethod.POST, "/dev/token").permitAll() // 404 outside the dev profile
                    .anyRequest().authenticated())
            .oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(AbstractHttpConfigurer::disable)
            .build();
}

@Bean
JwtDecoder jwtDecoder(JwtProperties properties) {
    return NimbusJwtDecoder.withSecretKey(key(properties.secret())).build();
}
```

- `oauth2ResourceServer(...jwt...)` reads `Authorization: Bearer <token>`.
  The `JwtDecoder` examines the signature and `exp`, and then Spring
  Security knows the user.  For a bad token, the answer is 401 with
  `error="invalid_token"` in `WWW-Authenticate`.
- **Stateless**: there is no HTTP session and no `JSESSIONID`.  Each
  request sends its token again.
- **No CSRF protection**: a CSRF attack needs a credential that the browser
  sends automatically, for example a cookie.  The browser never sends a
  bearer token automatically.  Only the code of the client puts it in the
  header.
- A resource server **examines** tokens.  An identity provider issues them.
  In this course, the dev profile does the work of the identity provider.

### 2. A token endpoint for dev only, and a secret with validation

```java
@Profile("dev")
@RestController
class DevTokenController {
    ...
    @PostMapping("/dev/token")
    String token(@RequestParam String sub) {
        Instant now = Instant.now(clock);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(sub).issuedAt(now).expiresAt(now.plus(Duration.ofHours(1))).build();
        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }
}
```

`NimbusJwtEncoder.withSecretKey(key).build()` (Spring Security 7) signs
with HS256.  A token has three parts in base64url: the header, the payload
and the signature.  Each person who has the token can read the first two
parts:

```text
{"kid":"PZLDodbgulql36UKnY65wSzp2Yy5LdpwZkWfDxLoRHA","typ":"JWT","alg":"HS256"}
{"exp":1795602083,"sub":"alice","iat":1795598483}
```

The secret is a `@ConfigurationProperties` record with
`@NotBlank @Size(min = 32)`.  HS256 needs a key of at least 256 bits.
`application.yml` has a secret for dev and tests.  `application-prod.yml`
reads the secret from the environment:

```yaml
bank:
  jwt:
    secret: ${BANK_JWT_SECRET}
```

```text
Binding to target com.example.bank.adapter.in.web.JwtProperties failed:

    Property: bank.jwt.secret
    Value: "too-short"
    Origin: System Environment Property "BANK_JWT_SECRET"
    Reason: size must be between 32 and 2147483647
```

A bad secret stops the application at the start.  The message gives the
property and the source of its value.

### 3. The user comes from the token, not from the body

```java
@PostMapping
ResponseEntity<AccountResponse> open(@Valid @RequestBody OpenAccountRequest request, Principal user) {
    AccountId id = openAccount.open(new OpenAccountUseCase.Command(user.getName(), request.currency()));
```

`Principal` is `java.security.Principal` from Java SE.  Spring MVC gets it
from `HttpServletRequest.getUserPrincipal()`.  For a JWT, `getName()` gives
the `sub` claim.  `@AuthenticationPrincipal Jwt jwt` gives all claims, but then
the controller depends on Spring Security.

The controller gives the user to each command as `caller`.  The application
layer knows nothing about HTTP or JWTs.  It knows only the name of a user.

### 4. Where is the ownership check?

```java
// The account of a different user looks the same as no account: a 404, not a 403.
private Account load(AccountId id, String caller) {
    return loadAccountPort.load(id)
            .filter(account -> account.owner().equals(caller))
            .orElseThrow(() -> new AccountNotFoundException(id));
}
```

| | In the use case (this course) | `@PreAuthorize` on the controller |
| --- | --- | --- |
| Protected adapters | All adapters: REST now, and later a CLI or a message listener | Only that HTTP endpoint |
| Test | Plain JUnit with the fake store (`accountOfADifferentUserIsNotFound`) | A Spring context with method security |
| Reads of the account | One read, in the same transaction | Two reads: one for the check and one in the use case |
| Spring Security in the application | No | No, but SpEL text in the web adapter |

The question "who can change this account" is a business rule.  For this
reason, the check is a part of the use case.  The URL rules in the filter
chain ("authenticated", and later possibly "admin only") stay in the
adapter.

**404, not 403:** a 403 tells the client that the account exists, but that
it belongs to a different user.  The ids are random UUIDs, so the leak is
small.  But the 404 costs nothing and needs no new exception.  For a
transfer, only the `from` account must be yours.  The `to` account can
belong to any user.

### 5. Two procedures for authentication in tests

The **web slices** use the `jwt()` post-processor of `spring-security-test`:

```java
@WebMvcTest(AccountController.class)
@Import(SecurityConfig.class)
class AccountControllerTests {

    static JwtRequestPostProcessor asAlice() {
        return jwt().jwt(token -> token.subject("alice"));
    }

    mvc.post().uri("/accounts").with(asAlice())...
```

`jwt()` puts an authenticated `JwtAuthenticationToken` directly into the
request.  There is no token text, no signature and no decoder.

**`BankApiIntegrationTests`** sends real tokens.  The test signs them with
the secret from `application.yml`, as an identity provider does for a real
client.  These tests examine the decoder:

- A request without a token gets 401.
- A token with a false signature gets 401.
- bob gets 404 for the account of alice.
- `/dev/token` gives 404 outside the dev profile.

## Known problems

- **`@WebMvcTest` does not load `SecurityConfig`.**  It is a
  `@Configuration` class, and the slice loads only web components.  Without
  `@Import(SecurityConfig.class)`, the default security of Spring Boot
  applies: `WWW-Authenticate: Basic realm="Realm"`.  The slice also ignores
  `@ConfigurationPropertiesScan`.  For this reason, `SecurityConfig`
  registers `JwtProperties` with `@EnableConfigurationProperties`.
- **`jwt()` hides the filter chain.**  It sets the user directly and calls
  `CsrfFilter.skipRequest(...)`.  As a result, tests with `jwt()` pass with
  each filter chain, also with the default chain that has CSRF protection.
  Only a test **without** a token shows the active chain (exercise 1).
- **If `BANK_JWT_SECRET` is not set, the placeholder does not fail.**  The
  value stays the text `${BANK_JWT_SECRET}`, which has 18 characters.  Only
  `@Size(min = 32)` stops the application.  A default value of 32
  characters in the file starts the application with a secret from Git.
- **`resource_metadata` in `WWW-Authenticate`.**  Spring Security 7
  publishes `/.well-known/oauth-protected-resource` (RFC 9728), and the
  header refers to it.  In a test, examine that the header starts with
  `Bearer`.  Do not examine that the header is equal to `Bearer`.
- **A JWT is signed, but not encrypted.**  Do not put secret data in
  claims.  Each person who has the HMAC secret can sign a token for each
  user.  For this reason, keep the secret as safe as a database password.
- **There is no logout.**  A token stays valid until `exp`, here 1 hour.
  To stop access earlier, use short tokens with refresh tokens, or a list
  of blocked tokens.
- **`/dev/token` is `permitAll` in all profiles.**  Outside the dev profile
  there is no controller, so the answer is 404.  A test examines this.  If
  a developer removes `@Profile("dev")`, each client can get tokens.

## Try it yourself

1. Remove `@Import(SecurityConfig.class)` from `AccountControllerTests` and
   run the class.  Only one test fails.  Why do the POST tests pass with the
   default security of Spring Boot, which has CSRF protection?
   <details><summary>Hint</summary>Read the <code>WWW-Authenticate</code>
   header in the failure message.  Then open
   <code>SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor</code>
   in your IDE.  Does the request go through the authentication of the
   filter chain?  What does its first line do with CSRF?</details>
2. Get a token for bob from `/dev/token`.  Decode the payload, and change
   `"sub":"bob"` to `"sub":"alice"`.  Encode the payload again, and send it
   with the old signature.  What is the answer of the application?
   <details><summary>Hint</summary>Split the token at the dots.  The
   payload is base64url.  Before <code>base64 -d</code>, replace
   <code>-_</code> with <code>+/</code>.  After you encode, do the reverse
   and remove the <code>=</code> characters.  Which parts does the
   signature protect?</details>
3. Change the answer for the account of a different user from 404 to 403.
   Which layers change, and which tests?
   <details><summary>Hint</summary>The application needs its own
   exception.  Why not the <code>AccessDeniedException</code> of Spring
   Security?  Think about the ArchUnit rules and about lesson 4.  Then
   <code>ApiExceptionHandler</code> needs a new handler.  Three tests expect
   the 404 now: one in each service test class, and one in
   <code>BankApiIntegrationTests</code>.</details>

## Summary

- The application is an OAuth2 resource server.  The filter chain examines
  a JWT in each request, without sessions and without CSRF protection.
- The `sub` claim is the user.  The controllers give it to the commands,
  so the client cannot select an owner.
- The ownership check is a part of the use case, so it protects all
  adapters.  The account of a different user gives 404.
- The application validates the HMAC secret at the start.  In prod, the
  secret comes from the environment.  Only the dev profile issues tokens.
- Slice tests use `jwt()` and must import `SecurityConfig`.  The
  integration tests use real signed tokens and examine the decoder.

## Going deeper (optional)

<details>
<summary>How do you connect a real identity provider?</summary>

Examples of identity providers are Keycloak, Auth0, Okta and Microsoft
Entra ID.  The identity provider signs the tokens with a private key, for
example with RS256.  The application gets only the public keys.  Make
these changes:

1. Remove `DevTokenController`, `JwtProperties` and the `JwtDecoder` bean.
2. Remove `/dev/token` from the filter chain.
3. Set the issuer in `application.yml`:

   ```yaml
   spring:
     security:
       oauth2:
         resourceserver:
           jwt:
             issuer-uri: https://login.example.com/realms/bank
   ```

Spring Boot then makes the `JwtDecoder`.  The decoder reads the public keys
from the identity provider and examines the `iss` claim of each token.  The
controllers, the use cases and the ownership check do not change, because
they use only the name of the user.
</details>

<details>
<summary>Why is an HMAC secret a shortcut?</summary>

HMAC is symmetric.  The same secret signs and examines a token.  As a
result, each service that examines the tokens can also make tokens for each
user.  If ten services share the secret, a leak in one service is a leak in
all services.

With RS256 or ES256, only the identity provider has the private key.  The
services have the public key, and a public key cannot sign a token.  The
identity provider can also change its keys without a change in the
services, because the services read the current keys from the provider.
</details>

<details>
<summary>How do roles and scopes work?</summary>

Spring Security makes authorities from the `scope` claim (or the `scp`
claim) of the token, with the prefix `SCOPE_`.  A token with
`"scope": "accounts:read"` has the authority `SCOPE_accounts:read`.  In the
filter chain you can then write
`.requestMatchers(HttpMethod.GET, "/accounts/**").hasAuthority("SCOPE_accounts:read")`.

The names and the claims of roles are different for each identity
provider.  To read a different claim, configure the
`JwtGrantedAuthoritiesConverter` of the `JwtAuthenticationConverter`.
Roles are rules for URLs and operations.  Ownership is a rule for data, so
it stays in the use case.
</details>

<details>
<summary>What is /.well-known/oauth-protected-resource?</summary>

RFC 9728 defines metadata for a protected resource.  A client reads it to
find out how to get a token for the resource.  Spring Security 7 publishes
it without authentication:

```text
{"resource":"http://localhost:8080","bearer_methods_supported":["header"],"tls_client_certificate_bound_access_tokens":true}
```

The 401 answer refers to this URL in `resource_metadata`.
</details>

<details>
<summary>What changed from Spring Boot 3?</summary>

- The starter has a new name:
  `spring-boot-starter-security-oauth2-resource-server`.  The BOM of Spring
  Boot 4.1 also contains the old name,
  `spring-boot-starter-oauth2-resource-server`.
- The test support has its own starter:
  `spring-boot-starter-security-oauth2-resource-server-test`.  It brings
  `spring-security-test`.
- Spring Security 7 has builders for an HMAC key in the decoder and in the
  encoder: `NimbusJwtDecoder.withSecretKey(...)` and
  `NimbusJwtEncoder.withSecretKey(...)`.
- The `and()` methods of the `HttpSecurity` DSL do not exist any more.  Use
  the lambda form, as in this lesson.

</details>
