# Lesson 12: Packaging

⏱ ~30 min · tag `lesson-12` · the last lesson

## Why this lesson

Until now, `docker compose up` ran Maven on your source folder.  This is
correct for development, but you cannot ship it.  In this lesson, you make
a small image with layers.  The image runs as a user without root rights,
with the prod profile.  Then you start the full stack from the image and do
the full flow with a real JWT.

## What you will build

| File | Change |
| --- | --- |
| `Dockerfile` | **New**: a build with two stages.  Maven builds the jar, and `jarmode=tools` extracts its layers.  A JRE image runs them as user 10001 with the `prod` profile |
| `.dockerignore` | **New**: `target/` and `.git/` are not in the build context |
| `compose.yaml` | `app` builds and runs the image.  It gets `BANK_JWT_SECRET` from your shell.  The old Maven service is now `dev`, in the `dev` profile |

The Java code does not change.  The 72 tests do not change.

## Run it

```bash
git checkout lesson-12
./mvn verify                                  # The tests run here, not in the image build.
export BANK_JWT_SECRET=$(openssl rand -hex 32)
docker compose up -d --build                  # The first build takes approximately 1 min.
docker compose logs -f app                    # Wait for "Started BankApplication", then Ctrl-C.
```

The prod profile has no `/dev/token`.  For this reason, you sign a token
yourself with the same secret.  Copy these lines into your shell.  They
need `openssl`:

```bash
b64() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }
token() {
  h=$(printf '{"alg":"HS256"}' | b64)
  p=$(printf '{"sub":"%s","exp":%d}' "$1" $(( $(date +%s) + 3600 )) | b64)
  s=$(printf '%s.%s' "$h" "$p" | openssl dgst -sha256 -hmac "$BANK_JWT_SECRET" -binary | b64)
  echo "$h.$p.$s"
}
ALICE=$(token alice); BOB=$(token bob); J='Content-Type: application/json'
```

Then do the flow of lesson 10:

```bash
curl -s -X POST localhost:8080/accounts -H "Authorization: Bearer $ALICE" -H "$J" -d '{"currency":"EUR"}'   # Keep the id.
curl -s -X POST localhost:8080/accounts -H "Authorization: Bearer $BOB" -H "$J" -d '{"currency":"EUR"}'
curl -s -X POST localhost:8080/accounts/<alice>/deposits -H "Authorization: Bearer $ALICE" -H "$J" -d '{"amount":100,"currency":"EUR"}'
curl -s -X POST localhost:8080/transfers -H "Authorization: Bearer $ALICE" -H "$J" -w '%{http_code}\n' \
  -d '{"from":"<alice>","to":"<bob>","amount":40,"currency":"EUR"}'
curl -s localhost:8080/accounts/<bob> -H "Authorization: Bearer $BOB"
```

```text
204
{"id":"1e1a0fd8-...","owner":"bob","currency":"EUR","balance":40.00,"transactions":[{"type":"TRANSFER_IN","amount":40.00,"balanceAfter":40.00,"at":"2026-11-28T10:03:26.792114Z"}]}
```

`docker compose logs app` shows one JSON line for each log event.  This is
the ECS format of the prod profile from lesson 2.  When you are done, run
`docker compose down`.

## Key ideas

### 1. Two stages: build with the JDK, run with the JRE

```dockerfile
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -q package -DskipTests
RUN java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:21-jre
...
```

Maven, the JDK and the sources stay in the build stage.  Only the extracted
jar goes into the final image:

| Image | Size |
| --- | --- |
| `maven:3.9-eclipse-temurin-21` (the build stage) | 847 MB |
| `sbh-bank-app` (the final image) | 594 MB |

These sizes come from Docker Desktop.  It counts the compressed layers and the
extracted layers, so the sizes are larger than the sum of the layers below.
Docker Engine on Linux shows smaller sizes.  Compose names the image
`<folder>-app`.  If your folder is not `sbh-bank`, use your folder name in the
commands below.

The cache mount keeps `~/.m2` from one build to the next build.  It is the
cache of BuildKit, not the `bank-m2` volume of `./mvn`.  For this reason,
the first build downloads all dependencies again.

### 2. The layers, in the sequence of their rate of change

`extract --layers` divides the jar into four folders.  The Dockerfile copies
them in sequence, with the most stable folder first:

```dockerfile
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
```

Change one class, and build again.  Only the last layer is new:

```bash
docker history sbh-bank-app --format '{{.CreatedSince}}\t{{.Size}}\t{{.CreatedBy}}' | sed -n 5,8p
```

```text
Less than a second ago  397kB   COPY /build/extracted/application/ ./ # buil…
About a minute ago      4.1kB   COPY /build/extracted/snapshot-dependencies/…
About a minute ago      696kB   COPY /build/extracted/spring-boot-loader/ ./…
About a minute ago      61.3MB  COPY /build/extracted/dependencies/ ./ # bui…
```

The four layers of the application add approximately 62 MB to the JRE.
After a code change, a push or a pull moves 397 kB, not 62 MB.  With one
`COPY app.jar`, each change makes a new layer of 62 MB.

`--launcher` also extracts the loader of Spring Boot.  For this reason, the
entry point is the launcher class, not `java -jar`:

```dockerfile
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
```

### 3. No root, and the prod profile as the default

```dockerfile
RUN useradd --system --uid 10001 --no-create-home bank
USER 10001
ENV SPRING_PROFILES_ACTIVE=prod
```

```bash
docker compose exec app id
```

```text
uid=10001(bank) gid=999(bank) groups=999(bank)
```

The files of the application belong to root, so the application cannot
change them.  `USER` is a number, not a name.  Kubernetes can examine
`runAsNonRoot` only for a numeric user.

The image is the prod build.  The dev settings need
`SPRING_PROFILES_ACTIVE=dev`.  These settings are the debug logs, all
actuator endpoints and `/dev/token`.

### 4. Without the secret, the application does not start

The prod profile reads `bank.jwt.secret` from `BANK_JWT_SECRET` (lesson 10).
Compose gives the value from your shell to the container:

```yaml
app:
  build: .
  environment:
    SPRING_DATASOURCE_URL: jdbc:postgresql://db:5432/bank
    BANK_JWT_SECRET: ${BANK_JWT_SECRET:-}
```

If you forget the `export`, the container stops after some seconds:

```text
Binding to target com.example.bank.adapter.in.web.JwtProperties failed:

    Property: bank.jwt.secret
    Value: ""
    Origin: System Environment Property "BANK_JWT_SECRET"
    Reason: size must be between 32 and 2147483647

    Property: bank.jwt.secret
    Value: ""
    Origin: System Environment Property "BANK_JWT_SECRET"
    Reason: must not be blank
```

An empty value breaks two rules: `@NotBlank` and `@Size(min = 32)`.

This is the `@Validated` record of lesson 10.  A missing secret stops the
application at startup.  It does not give a 401 for each request later.

### 5. The dev mode is still available, in a Compose profile

```yaml
dev:
  profiles: [dev]
  image: maven:3.9-eclipse-temurin-21
  command: mvn -q spring-boot:run
  ...
```

| Command | Services that start |
| --- | --- |
| `docker compose up -d --build` | `db` and `app` (the image, with the prod profile) |
| `docker compose --profile dev up -d dev` | `db` and `dev` (Maven on your folder, the dev profile, `/dev/token`) |

A service with `profiles` starts only if you name the profile.  The two
services use `APP_PORT`, so start only one of them.

### 6. A token with a different secret gives 401

The `token` function does the same work as `/dev/token` (lesson 10, key
idea 2):

```bash
curl -s -o /dev/null -w '%{http_code}\n' localhost:8080/accounts/<alice> \
  -H "Authorization: Bearer $(BANK_JWT_SECRET=$(openssl rand -hex 32) token alice)"
```

```text
401
```

In a real system, an identity provider signs the tokens.  The application
only examines them.  Refer to the comment in `SecurityConfig`.

## Known problems

- **The image build does not run the tests.**  The tests need Docker for
  Testcontainers, and `docker build` has no Docker inside.  Run `./mvn
  verify` first.  A CI pipeline uses the same sequence: first the tests,
  then the image.
- **`/actuator/info` shows `"git":{}`.**  `.dockerignore` removes `.git`
  from the build context, so the git plugin finds no data.  Lesson 11 set
  `failOnNoGitDirectory=false`.  The `build` section is still available
  (exercise 2).
- **`docker compose up` without `--build` uses the old image.**  Compose
  builds `app` only if no image exists.  After a code change, add
  `--build`.
- **`docker compose down` does not stop `dev`.**  It removes `db`, but
  `dev` continues to run.  Use `docker compose --profile dev down`.
- **`docker inspect` shows the secret.**  Environment variables are
  sufficient for this course.  On a real platform, use its secret store,
  for example a Kubernetes Secret, Docker secrets or a vault.
- **The `app` service has no healthcheck.**  For this reason, `docker
  compose ps` shows `Up`, but never `(healthy)` (exercise 1).

## Try it yourself

1. Add a healthcheck to `app` that uses `/actuator/health/readiness`.
   Then `docker compose ps` must show `(healthy)`.
   <details><summary>Hint</summary>Find out if the JRE image has an HTTP
   client: <code>docker run --rm --entrypoint sh eclipse-temurin:21-jre -c
   'command -v curl wget'</code>.  Use the healthcheck of <code>db</code>
   as an example.  <code>curl -f</code> fails for a 503.  Many smaller base
   images have no curl.  What can you do then?</details>
2. Put the `git` section back into `/actuator/info` in the image.
   <details><summary>Hint</summary>The build stage needs
   <code>.git</code>.  Remove it from <code>.dockerignore</code>, and copy
   it before <code>mvn package</code>.  What occurs to the build cache
   when you only make a commit?  A different solution: run the git plugin
   outside Docker, and copy the <code>git.properties</code> file.</details>
3. Make the image with Cloud Native Buildpacks instead of the Dockerfile:
   `./mvn spring-boot:build-image -DskipTests`.  Compare it with the image
   of the Dockerfile.
   <details><summary>Hint</summary>This works because <code>./mvn</code>
   mounts the Docker socket (lesson 7b).  The image is
   <code>bank:0.0.1-SNAPSHOT</code>.  Compare <code>docker images</code>,
   <code>docker image inspect --format '{{.Config.User}}'</code> and
   <code>docker history</code>.  Why does the image show "46 years
   ago"?</details>

## Summary

- A build with two stages keeps Maven, the JDK and the sources out of the
  runtime image.
- `java -Djarmode=tools -jar app.jar extract --layers --launcher` divides
  the jar by the rate of change.  Copy the stable layers first.  Then a
  code change makes only one small new layer.
- Run the application as a numeric user without root rights.  Make the
  prod profile the default of the image.
- Give the secrets from the environment.  The validation stops the
  application if a secret is missing.
- A Compose profile keeps the dev workflow next to the packaged
  application.  The tests run before the image build, not in it.

This is the end of the course.  You built a hexagonal Spring Boot 4 service
with a pure domain, ports and adapters, migrations, tests with a real
database, architecture rules, JWT security, metrics and a production image.

## Going deeper (optional)

<details>
<summary>A Dockerfile or Buildpacks?</summary>

`./mvn spring-boot:build-image` makes an image without a Dockerfile.  It
uses Cloud Native Buildpacks (Paketo).  The comparison below uses the real
values from this project:

| | This Dockerfile | `spring-boot:build-image` |
| --- | --- | --- |
| Size | 594 MB | 615 MB |
| User | `10001` | `1002:1001` |
| Layers | The four layers of Spring Boot | The layers of Spring Boot, and separate layers for the JRE and the helpers |
| Created | The time of the build | 1980-01-01, so "46 years ago".  The build is reproducible: the same input gives the same digest |
| JVM memory | The defaults of the JVM | A memory calculator sets the heap and the other areas from the container limit |
| Needs | Docker with BuildKit | The Docker socket, and a builder image of 1.25 GB on the first run |
| Control | Each line is yours | Settings in the POM and environment variables |

Use Buildpacks if many teams must make images in the same way.  A platform
team then updates the JRE and the base image for all teams.  Use a
Dockerfile if you need full control, or if your CI has no Docker socket.
</details>

<details>
<summary>How much memory does the JVM use in a container?</summary>

The JVM reads the memory limit of the container.  By default, the maximum
heap is 25% of that limit (`MaxRAMPercentage=25`).  With `docker run -m 1g`,
the JVM shows `MaxHeapSize = 268435456`, which is 256 MB.

For a container that runs only one JVM, 25% is frequently too low.  Set
a higher value without a change to the image:

```yaml
environment:
  JAVA_TOOL_OPTIONS: -XX:MaxRAMPercentage=75
```

Do not use 100%.  The JVM also needs memory outside the heap, for example
for the threads, the metaspace and the direct buffers.  If the total is
more than the limit, the kernel stops the process (`OOMKilled`).
</details>

<details>
<summary>Why the exec form of ENTRYPOINT?</summary>

The exec form `["java", ...]` makes `java` the process with PID 1.  The log
line `with PID 1` shows this.  `docker compose stop` sends `SIGTERM` to
PID 1.  Spring Boot then does a graceful shutdown:

```text
"message":"Commencing graceful shutdown. Waiting for active requests to complete"
"message":"Graceful shutdown complete"
"message":"HikariPool-1 - Shutdown initiated..."
```

Here, the stop took 0.2 s.  With the shell form (`ENTRYPOINT java ...`),
`sh` is PID 1, and `sh` does not send the signal to `java`.  Docker then
waits 10 s and stops the process with `SIGKILL`.  The active requests and
the open transactions are lost.

The default timeout is 30 s (`spring.lifecycle.timeout-per-shutdown-phase`).
Kubernetes waits 30 s by default before `SIGKILL`.  Keep the timeout of
Spring Boot shorter than the timeout of the platform.
</details>

<details>
<summary>Can the image be smaller?</summary>

| Option | Effect | Cost |
| --- | --- | --- |
| A custom runtime with `jlink` | Only the JDK modules that the application uses, so the JRE part becomes much smaller | One more build step.  `jdeps` must find all modules, also the modules that the code loads by reflection |
| A distroless base image | No shell and no package manager, so the attack surface is smaller | No curl for a healthcheck, and no `docker exec ... sh` for a diagnosis |
| An Alpine base image | A small operating system | musl instead of glibc.  Use only a JDK build for Alpine |

For most services, the JRE image is a good default.  The layers of the base
image are shared by all images that use them, so a node pulls them only once.
</details>

<details>
<summary>How can the application start faster?</summary>

The application starts in approximately 3 s.  Most of the time goes to the
load of classes and the configuration of the context.  Java 21 has Class
Data Sharing (CDS).  A first run writes an archive of the loaded classes,
and later starts read the archive.

CDS needs the classpath of a normal jar.  For this reason, the `extract`
command of Spring Boot without `--layers --launcher` writes a small jar and
a `lib/` folder with the dependencies.  Start it with `java -jar`.  In
Java 24 and later, the AOT cache (JEP 483) also keeps the linked classes,
so the gain is larger.  A GraalVM native image starts in a fraction of a
second.  But the build takes minutes, and reflection needs extra
configuration.
</details>

<details>
<summary>What changed from Spring Boot 3?</summary>

- `-Djarmode=layertools` does not exist any more.  The 4.1 jar answers
  `Error: Unsupported jarmode 'layertools'`.  Use `-Djarmode=tools` with
  `extract --layers --launcher`, or `list-layers`.
- Since Spring Boot 3.2, the launcher class is
  `org.springframework.boot.loader.launch.JarLauncher`.  The old class
  `org.springframework.boot.loader.JarLauncher` is not in the jar.
  Old Dockerfiles stop with `ClassNotFoundException`.
- Since Spring Boot 3.4, graceful shutdown is the default.  Before 3.4,
  you set `server.shutdown=graceful` yourself.

</details>
