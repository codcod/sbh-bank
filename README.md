# Spring Boot and Hexagonal Architecture refresher

This course is a practical refresher for developers who know core Spring.  You
build one small, realistic service for bank accounts and transfers.  Each
lesson adds one idea to the previous lesson.  Everything happens in Docker.
You do not have to install Java or Maven.  The only prerequisites are: Docker
(Docker Desktop, or Docker Engine with the Compose plugin), git, curl, openssl
(lesson 12), and a POSIX shell (macOS, Linux or WSL).

## How to use this repository

Each completed lesson has a git tag.  The notes for each lesson are in
`docs/lesson-NN.md`.  Read the notes on `main`, for example on GitHub.  Check
out a tag only to get the code.  The "Run it" section of each lesson checks out
the finished code of that lesson.  Commit or stash your own changes first.

```bash
git clone https://github.com/codcod/sbh-bank.git && cd sbh-bank
git checkout lesson-03          # Get the code at the end of lesson 3.
git diff lesson-02 lesson-03    # Show the changes of lesson 3.
git checkout main               # Get the latest lesson.
```

We recommend this procedure:

1. Check out the tag of the *previous* lesson.
2. Read the notes of the lesson.
3. Type the changes yourself.
4. If you cannot continue, compare your code with the next tag.

## Course outline

| # | Lesson | Subjects |
| --- | --- | --- |
| 0 | [Docker development setup](docs/lesson-00.md) | Maven and the JDK in a temporary container, a dependency cache volume, Postgres with Compose |
| 1 | [Hello Boot](docs/lesson-01.md) | Starters, `@SpringBootApplication`, auto-configuration and the conditions report |
| 2 | [Configuration](docs/lesson-02.md) | `application.yml`, profiles, `@ConfigurationProperties`, environment overrides |
| 3 | [Domain core](docs/lesson-03.md) | `Money` and `Account`, invariants, plain unit tests without Spring |
| 4 | [Ports and use cases](docs/lesson-04.md) | Inbound and outbound ports, application services, the correct location of `@Transactional` |
| 5 | [Web adapter](docs/lesson-05.md) | `@RestController`, request and response DTOs, `@WebMvcTest` |
| 6 | [Validation and error handling](docs/lesson-06.md) | Bean Validation, `@RestControllerAdvice`, `ProblemDetail` (RFC 9457) |
| 7a | [Persistence adapter](docs/lesson-07a.md) | JPA entities that are separate from the domain, Flyway migrations, optimistic locking |
| 7b | [Testcontainers](docs/lesson-07b.md) | `@DataJpaTest` with a real Postgres, `@ServiceConnection` |
| 8 | [Integration tests](docs/lesson-08.md) | `@SpringBootTest` from end to end, a test for concurrent transfers |
| 9 | [Architecture tests](docs/lesson-09.md) | ArchUnit rules for the hexagonal dependency rule |
| 10 | [Security](docs/lesson-10.md) | The filter chain, a JWT resource server, the ownership check in the use cases, tests for security |
| 11 | [Observability](docs/lesson-11.md) | Actuator, health groups, Micrometer metrics |
| 12 | [Packaging](docs/lesson-12.md) | A layered Docker image, and the full stack in Compose |

## The domain

- Open an account.  An account has an owner and a currency.  The balance starts
  at 0.
- Deposit and withdraw money.  The amount must be more than zero.  The balance
  cannot go below zero.
- Transfer money between two accounts.  Both accounts must use the same
  currency, and the amount must not be more than a configured limit.  The
  transfer changes both accounts or no account.
- Show the balance and the transaction history of an account.

## The target package structure

```text
com.example.bank
├── config/                # BankProperties: the bank.* settings
├── domain/                # Account, Money, MoneyTransfer: pure Java
├── application/
│   ├── port/in/           # the use cases that the outside world can call
│   ├── port/out/          # the things that the core needs from the outside world
│   └── service/           # the use case implementations
└── adapter/
    ├── in/web/            # REST controllers, DTOs, error mapping
    ├── out/persistence/   # JPA entities, repositories, mappers
    └── out/metrics/       # Micrometer metrics from application events
```

The dependencies point inward: `adapter → application → domain`.  They never
point in the opposite direction.

## Quick reference

[`docs/cheatsheet.md`](docs/cheatsheet.md) contains the commands and
annotations from all lessons.

## License

The code has the [MIT License](LICENSE).  The lesson text has the [CC BY
4.0](LICENSE-docs) license.
