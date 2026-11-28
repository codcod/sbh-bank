# Cheat sheet

This page contains the commands and annotations from all lessons.  Each lesson
adds to this page.

The commands of lessons 1 to 11 are correct at their tags.  From lesson 12,
`app` is the prod image.  It has no `mvn`, and it needs `BANK_JWT_SECRET`.  On
`main`, use `docker compose --profile dev ... dev` instead of `... app`, for
example `docker compose --profile dev up dev`.

## Commands (lesson 0)

```bash
./mvn -v                                 # Run Maven and JDK 21 in a container.
./mvn verify                             # Build the project and run all tests.
docker compose up -d                     # Start Postgres in the background.
DB_PORT=5433 docker compose up -d        # Start Postgres on a different host port.
docker compose ps                        # Show the status. A ready database shows (healthy).
docker compose exec db psql -U bank -d bank
docker compose logs -f db                # Show the logs continuously.
docker compose down                      # Stop Postgres. The data stays.
docker compose down -v                   # Stop Postgres and remove the volumes.
```

## Commands (lesson 1)

```bash
docker compose up app                    # Start db and app. The app waits for a healthy db.
APP_PORT=8081 docker compose up app      # Start the app on a different host port.
docker compose run --rm --service-ports -e DEBUG=true app   # Also show the conditions report.
./mvn dependency:tree -Dscope=compile    # Show the dependencies of the starters.
./mvn help:effective-pom                 # Show the full POM after the merge. The output is long.
```

## Commands (lesson 2)

```bash
curl localhost:8080/config               # Show the bound bank.* properties. Lessons 2 to 4 only.
docker compose run --rm --service-ports -e SPRING_PROFILES_ACTIVE=prod app          # Use a different profile.
docker compose run --rm --service-ports -e BANK_TRANSFER_MAX_AMOUNT=500 app         # Override with an environment variable.
docker compose run --rm --service-ports app \
  mvn -q spring-boot:run -Dspring-boot.run.arguments=--bank.transfer.max-amount=7   # Override with an argument.
```

The sequence of the sources, with the weakest source first: `application.yml`,
`application-{profile}.yml`, environment variables, command line.  The
environment variable for `bank.transfer.max-amount` is
`BANK_TRANSFER_MAX_AMOUNT`.

## Commands (lesson 3)

```bash
./mvn test -Dtest=MoneyTransferTest      # Run one test class.
./mvn test -Dtest='MoneyTest#arithmetic' # Run one test method.
./mvn test -Dtest='*Test'                # Run only the plain unit tests. The @SpringBootTest classes end in *Tests.
```

## Commands (lesson 4)

```bash
./mvn test -Dtest='*ServiceTest'         # Run only the service tests. They use plain JUnit and fakes.
./mvn -q spring-boot:run -Dspring-boot.run.arguments="--debug --spring.main.web-application-type=none" | grep -ci transaction
                                         # The result is 0. No transaction auto-configuration exists before lesson 7a.
```

## Commands (lesson 5)

```bash
./mvn test -Dtest='*ControllerTests'     # Run only the web slice tests.
J='Content-Type: application/json'
curl -si -X POST localhost:8080/accounts -H "$J" -d '{"owner":"alice","currency":"EUR"}'          # The result is 201 and Location.
curl -s  -X POST localhost:8080/accounts/<id>/deposits -H "$J" -d '{"amount":100,"currency":"EUR"}'
curl -s  -X POST localhost:8080/accounts/<id>/withdrawals -H "$J" -d '{"amount":30,"currency":"EUR"}'
curl -s  -X POST localhost:8080/transfers -H "$J" -w '%{http_code}\n' \
  -d '{"from":"<id>","to":"<id>","amount":40,"currency":"EUR"}'                                   # The result is 204.
curl -s  localhost:8080/accounts/<id>
```

## Commands (lesson 6)

```bash
./mvn test -Dtest=ApiErrorTests          # Run only the tests for the error responses.
./mvn test -Dtest=BankPropertiesValidationTest
curl -s -w '\n%{http_code} %{content_type}\n' -X POST localhost:8080/accounts -H "$J" -d '{}'   # The result is 400 application/problem+json.
curl -s localhost:8080/accounts/00000000-0000-0000-0000-000000000000                             # The result is a 404 problem.
./mvn -q spring-boot:run -Dspring-boot.run.arguments="--bank.transfer.max-amount=-1"             # The result is APPLICATION FAILED TO START.
```

## Commands (lesson 7a)

```bash
docker compose up -d db                  # Start the database before ./mvn verify.  Lesson 7b removes this step.
docker compose exec db psql -U bank -d bank -c 'select owner, currency, balance, version from accounts'
docker compose exec db psql -U bank -d bank -c 'select version, description, success from flyway_schema_history'
SPRING_JPA_SHOW_SQL=true                 # An environment variable: show each SQL statement.
```

## Commands (lesson 7b)

```bash
./mvn verify                             # The tests start their own Postgres containers.  Compose is not necessary.
./mvn test -Dtest=AccountPersistenceAdapterTests   # Run only the @DataJpaTest slice.
docker ps -a --filter label=org.testcontainers     # Show the containers of Testcontainers.  After the build, the list is empty.
```

## Commands (lesson 8)

```bash
./mvn test -Dtest=BankApiIntegrationTests   # Run only the end-to-end tests on a random port.
./mvn test -Dtest='*Test'                   # Run only the fast tests (32 tests, no containers).
```

## Commands (lesson 9)

```bash
./mvn test -Dtest=ArchitectureTest        # Run only the ArchUnit rules (approximately 1 s).
```

## Commands (lesson 10)

```bash
T=$(curl -s -X POST 'localhost:8080/dev/token?sub=alice')    # Get a token for alice (dev profile only).
curl -s localhost:8080/accounts/<id> -H "Authorization: Bearer $T"
echo "$T" | cut -d. -f2 | tr '_-' '/+' | base64 -d          # Show the claims.  If base64 gives an error, add "=".
```

## Commands (lesson 11)

```bash
curl -s localhost:8080/actuator/health/liveness             # Is the process alive?  It is public, without a token.
curl -s localhost:8080/actuator/health/readiness            # Can it accept traffic?  It includes the database.
A="Authorization: Bearer $T"
curl -s localhost:8080/actuator -H "$A"                     # Show the links to all exposed endpoints.
curl -s localhost:8080/actuator/info -H "$A"                # Show the build and the git commit.
curl -s localhost:8080/actuator/metrics -H "$A"             # Show the names of all metrics.
curl -s localhost:8080/actuator/metrics/bank.transfers -H "$A"
curl -s 'localhost:8080/actuator/metrics/http.server.requests?tag=uri:/transfers&tag=status:422' -H "$A"
curl -s -X POST localhost:8080/actuator/loggers/org.hibernate.SQL -H "$A" -H "$J" -d '{"configuredLevel":"DEBUG"}'
                                                            # Change a log level while the application runs (dev only).
```

| Property | Function |
| --- | --- |
| `management.endpoints.web.exposure.include` | The endpoints that exist over HTTP.  The filter chain controls who can call them |
| `management.endpoint.health.show-details` | `never`, `when-authorized` or `always`: who sees the components |
| `management.endpoint.health.probes.enabled` | Adds the groups `liveness` and `readiness` |
| `management.endpoint.health.group.readiness.include` | The health indicators of the readiness group, for example `readinessState, db` |

## Commands (lesson 12)

```bash
export BANK_JWT_SECRET=$(openssl rand -hex 32)      # The prod profile needs it.  Without it, the application stops.
docker compose up -d --build                        # Start db and app from the Dockerfile (prod profile).
docker compose --profile dev up -d dev              # Start db and the Maven dev service of lessons 1 to 11.
docker compose --profile dev down                   # Stop all services.  Without --profile dev, dev continues to run.
docker compose exec app id                          # The result is uid=10001(bank), not root.
docker history sbh-bank-app                         # Show the four layers of the application on the JRE.
docker compose logs app                             # Show the log lines in JSON (ECS).
./mvn spring-boot:build-image -DskipTests           # Make the image with Buildpacks: bank:0.0.1-SNAPSHOT.
```

Sign a token without `/dev/token` (prod profile):

```bash
b64() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }
token() {
  h=$(printf '{"alg":"HS256"}' | b64)
  p=$(printf '{"sub":"%s","exp":%d}' "$1" $(( $(date +%s) + 3600 )) | b64)
  s=$(printf '%s.%s' "$h" "$p" | openssl dgst -sha256 -hmac "$BANK_JWT_SECRET" -binary | b64)
  echo "$h.$p.$s"
}
ALICE=$(token alice)
```

## Annotations

| Annotation | Lesson | Function |
| --- | --- | --- |
| `@SpringBootApplication` | 1 | `@SpringBootConfiguration`, `@ComponentScan` (this package and its subpackages) and `@EnableAutoConfiguration` |
| `@RestController` | 1 | A `@Controller`.  The return values of its methods become the response body |
| `@GetMapping` | 1 | Connects an HTTP GET path to a method |
| `@SpringBootTest` | 1 | Starts the full application context in a test |
| `@ConditionalOnClass` | 1 | The auto-configuration applies only if a class is on the classpath |
| `@ConditionalOnMissingBean` | 1 | The auto-configuration does not apply if you define the bean |
| `@Value("${...}")` | 2 | Injects the value of one property |
| `@ConfigurationProperties("prefix")` | 2 | Binds all keys under a prefix to one typed object, in this course a record |
| `@ConfigurationPropertiesScan` | 2 | Registers each `@ConfigurationProperties` class in the package tree as a bean |
| `@DefaultValue` | 2 | Gives the value of a record component if no source sets the key |
| `@ActiveProfiles("dev")` | 2 | Activates profiles in a test |
| `@Bean` | 4 | A method in a configuration class that returns a bean, in this course the `Clock` |
| `@Service`, `@Component` | 4 | Marks a class as a bean for the component scan.  `@Service` is a `@Component` with a more specific name |
| `@Transactional` | 4 | Runs the method in one transaction.  Put it on the service method, which is the boundary of the use case |
| `@RequestMapping("/path")` | 5 | A common path prefix for all methods of a controller |
| `@PostMapping` | 5 | Connects an HTTP POST path to a method |
| `@PathVariable` | 5 | Binds a part of the path to a parameter.  Spring converts it to the type of the parameter (`UUID`) |
| `@RequestBody` | 5 | Jackson reads the JSON body into the parameter, in this course a record |
| `@ResponseStatus(NO_CONTENT)` | 5 | The status if the method returns without an exception |
| `@WebMvcTest(Controller.class)` | 5 | A slice test: only the web layer for that controller |
| `@MockitoBean` | 5 | Puts a Mockito mock in the test context.  It replaces the old `@MockBean` of Spring Boot |
| `@Valid` | 6 | Starts Bean Validation for a `@RequestBody` parameter.  On a field, it also validates the object in the field |
| `@NotNull`, `@NotBlank`, `@NotEmpty`, `@Positive`, `@Size` | 6 | Frequent constraints (`jakarta.validation.constraints`) |
| `@Validated` | 6 | On a `@ConfigurationProperties` class: validates the configuration at the start |
| `@RestControllerAdvice` | 6 | Exception handlers for all controllers.  The return value becomes the response body |
| `@ExceptionHandler(X.class)` | 6 | Handles X and its subclasses.  The handler with the most specific type wins |
| `@Entity`, `@Table(name = "...")` | 7a | A JPA entity and its table |
| `@Id` | 7a | The field of the primary key |
| `@Version` | 7a | Optimistic locking: each `UPDATE` examines and increases this value |
| `@Embeddable` | 7a | A value that is stored in the rows of its owner.  A record is possible |
| `@ElementCollection`, `@CollectionTable`, `@OrderColumn` | 7a | A list of embeddables in a separate table, in a fixed sequence |
| `@Enumerated(EnumType.STRING)` | 7a | Stores an enum by its name, not by its position |
| `@DataJpaTest` | 7b | A slice test: only the `DataSource`, Flyway, JPA and the repositories.  Each test is rolled back |
| `@TestConfiguration` | 7b | A configuration class for tests.  A test uses it with `@Import` |
| `@ServiceConnection` | 7b | On a container bean: Spring Boot gets the connection data from the container |
| `@Import(X.class)` | 7b | Adds a configuration class or a bean class to the test context |
| `@Transactional(propagation = NOT_SUPPORTED)` | 7b | On a test method: the test runs without a test transaction |
| `@SpringBootTest(webEnvironment = RANDOM_PORT)` | 8 | Starts the full application with a real server on a free port |
| `@AutoConfigureRestTestClient` | 8 | Makes a `RestTestClient` bean that sends requests to the random port |
| `@AnalyzeClasses(packages = ...)` | 9 | ArchUnit: the compiled classes that the `@ArchTest` rules of the class examine |
| `@ArchTest` | 9 | ArchUnit: a `static final ArchRule` field that runs as one test |
| `@EnableConfigurationProperties(X.class)` | 10 | Registers one `@ConfigurationProperties` class.  It also works in a slice test that imports the configuration |
| `@Profile("dev")` | 10 | The bean exists only if the profile is active |
| `jwt()` (`spring-security-test`) | 10 | MockMvc: the request comes from an authenticated JWT user.  There is no signature, no decoder and no CSRF check |
| `@TransactionalEventListener` | 11 | Receives an event after the commit of the transaction of the publisher.  After a rollback, it does not receive the event |

## Ports

| Service | From your computer | From a different container |
| --- | --- | --- |
| Postgres | `localhost:${DB_PORT:-5432}` | `db:5432` |
| Application | `localhost:${APP_PORT:-8080}` | `app:8080` |
| Dev application (lesson 12, `dev` profile) | `localhost:${APP_PORT:-8080}` | `dev:8080` |

The database name, the user and the password are all `bank`.
