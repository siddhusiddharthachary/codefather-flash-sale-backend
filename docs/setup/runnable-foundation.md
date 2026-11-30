# Runnable Foundation

## What this milestone proves

This milestone establishes a minimal runnable backend foundation:

- Java 21 application
- Spring Boot 4.1.3
- Maven Wrapper
- PostgreSQL 18.7
- Flyway migration execution
- Actuator health, info, and Flyway endpoints
- Testcontainers integration test
- GitHub Actions CI

It does not implement flash-sale business behavior yet.

## Run in GitHub Codespaces

Create a local-only environment file:

```bash
cp .env.example .env
```

Replace `replace-with-a-local-only-password` in `.env` with a development-only
password. The `.env` file is ignored by Git and must never be committed.

Start the application:

```bash
./mvnw spring-boot:run
```

Spring Boot's development-time Docker Compose support starts PostgreSQL from
`docker-compose.yml` and creates the JDBC connection details.

## Verify the running application

In a second Codespaces terminal:

```bash
curl -sS http://localhost:8080/actuator/health
curl -sS http://localhost:8080/actuator/info
curl -sS http://localhost:8080/actuator/flyway
```

The health response must report `UP`.

## Run automated verification

```bash
./scripts/verify-foundation.sh
```

The integration test starts a disposable PostgreSQL 18.7 container and verifies
that Flyway created and seeded the `app_metadata` table.

## Stop local services

Stop the application with `Ctrl+C`.

If PostgreSQL remains active:

```bash
docker compose --env-file .env down
```

To remove the development database volume and reset all local data:

```bash
docker compose --env-file .env down -v
```

The `-v` command is destructive and should only be used when a full local reset
is intentional.
