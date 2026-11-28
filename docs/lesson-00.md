# Lesson 0: Docker development setup

⏱ ~15 min · tag `lesson-00` · next: [Lesson 1, Hello Boot](lesson-01.md)

## Why this lesson

With this setup, you can build, test and run a Java project without a local
JDK, Maven or database.  Docker gives all readers the same tools.  One command
removes all of them.

## What you will build

| File | Function |
| --- | --- |
| `mvn` | A script that runs Maven and JDK 21 in a temporary container |
| `compose.yaml` | Postgres 18 as the `db` service, with a healthcheck and a persistent volume |

## Run it

```bash
git checkout lesson-00
chmod +x mvn                   # Do this one time if your checkout lost the executable bit.
./mvn -v                       # The output shows Apache Maven 3.9.x and Java version 21.x.
docker compose up -d           # Start Postgres in the background.
docker compose ps              # Make sure that STATUS shows (healthy).
docker compose exec db psql -U bank -d bank -c 'select version();'
docker compose down            # Stop Postgres. The data stays in the pgdata volume.
```

The `psql` command shows, for example, `PostgreSQL 18.6 (Debian
18.6-1.pgdg13+2) on aarch64-unknown-linux-gnu`.  Intel computers show
`x86_64` instead of `aarch64`.

## Key ideas

### 1. Use `./mvn` instead of a local Maven

```sh
exec docker run --rm $TTY \
  -v "$PWD":/app \
  -v bank-m2:/root/.m2 \
  -w /app \
  maven:3.9-eclipse-temurin-21 \
  mvn "$@"
```

- `--rm` removes the container when Maven stops.  Only the two mounts stay.
- `-v "$PWD":/app` is a **bind mount**.  The container uses your project folder.
  The `target/` folder is on your disk.
- `-v bank-m2:/root/.m2` is a **named volume**.  It keeps the downloaded
  dependencies between runs.
- The image tag `3.9-eclipse-temurin-21` is fixed.  All readers use the
  same Maven and the same JDK.
- `"$@"` sends all arguments to Maven.  In this way, `./mvn test` does the same
  as `mvn test`.

### 2. Compose runs the database

```yaml
ports:
  - "${DB_PORT:-5432}:5432"    # host:container
healthcheck:
  test: ["CMD", "pg_isready", "-U", "bank", "-d", "bank"]
```

- **Host port and container port.**  Your computer connects to Postgres on
  `localhost:5432`.  Other containers in the same Compose project connect to
  `db:5432`.  The service name is the hostname.
- **`${DB_PORT:-5432}`.**  If a different process uses port 5432, use a
  different port: `DB_PORT=5433 docker compose up -d`.
- **Healthcheck.**  A container that runs is not always ready.  `pg_isready`
  sets the container to *healthy* only when Postgres accepts connections.  From
  lesson 1, the application waits for this state.

## Known problems

- **`port is already allocated`.**  If a different process uses port 5432, set
  `DB_PORT` to a free port.
- **Linux only.** The container creates files in `target/` as the root user.
  To remove these files, use `sudo rm -rf target`.  Alternatively, run Docker
  in rootless mode.  This problem does not occur with Docker Desktop on macOS
  or Windows.
- **IDE code completion.**  Code completion in an IDE needs a JDK on your
  computer.  This JDK is optional.  You can do all lessons with any text
  editor.

## Try it yourself

1. Create a table.  Run `docker compose down`, and then run `docker compose up
   -d`.  Is the table still there?  Then, do the same steps with `down -v`.
   <details><summary>Hint</summary>The <code>-v</code> option removes the named
   volumes.  This includes <code>pgdata</code>.</details>

## Summary

- `./mvn` gives you Maven and JDK 21.  You do not install them.
- Use bind mounts for code that you change.  Use named volumes for caches and
  data.
- Compose starts Postgres with a fixed name (`db`), a port that you can change
  (`DB_PORT`) and a healthcheck.
- `docker compose down -v` removes all data.  You then start again from zero.

## Going deeper (optional)

<details>
<summary>Why does the script use <code>[ -t 1 ] && TTY="-it"</code>?</summary>

`-it` connects the container to an interactive terminal.  With `-it`, Maven
shows colors, and Ctrl-C stops Maven.  Without a terminal, `docker run -it`
fails with the error "the input device is not a TTY".  This occurs in CI, in
pipes and in scripts.  `[ -t 1 ]` tests if the standard output is a terminal.
The script adds `-it` only in this condition.
</details>

<details>
<summary>Why does this project not use the Maven Wrapper
(<code>mvnw</code>)?</summary>

The Maven Wrapper sets the Maven version, but it needs a JDK on your computer.
The container sets the Maven version and the JDK version.
</details>

<details>
<summary>Why is the healthcheck in <code>compose.yaml</code> and not in the
image?</summary>

The official `postgres` image has no healthcheck, because the correct check is
different for each database and user.  For this reason, this project declares the
healthcheck in Compose.  Then, other services can use `depends_on: { db: {
condition: service_healthy } }`.
</details>
