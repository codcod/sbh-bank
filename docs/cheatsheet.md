# Cheat sheet

This page contains the commands and annotations from all lessons.  Each lesson
adds to this page.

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

## Ports

| Service | From your computer | From a different container |
|---|---|---|
| Postgres | `localhost:${DB_PORT:-5432}` | `db:5432` |

The database name, the user and the password are all `bank`.
