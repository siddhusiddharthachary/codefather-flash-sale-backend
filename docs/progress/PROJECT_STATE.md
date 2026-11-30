# Current Project State

- Date: November 23, 2026
- Seven-day completion sprint: Day 1 of 7
- Current phase: Runnable foundation
- Current milestone: Spring Boot, PostgreSQL, Flyway, Actuator, tests, and CI

## Completed Today

- Completed and merged the requirements milestone.
- Completed and merged HLD v1 and the technology-baseline ADRs.
- Created the runnable Spring Boot foundation.
- Added Java 21 and Spring Boot 4.1.3 configuration.
- Added the Maven Wrapper.
- Added PostgreSQL 18.7 through Docker Compose.
- Added Flyway and the first schema migration.
- Added Actuator health, info, and Flyway endpoints.
- Added a PostgreSQL Testcontainers integration test.
- Added GitHub Actions CI.
- Added Codespaces run and verification documentation.

## What I Learned

- The application can use PostgreSQL connection details supplied by Spring
  Boot's Docker Compose support without committing database credentials.
- Flyway is the single schema-management mechanism.
- Testcontainers verifies behavior against a real PostgreSQL engine instead of
  an in-memory database with different SQL and locking behavior.
- A foundation milestone should prove startup, persistence, migrations, tests,
  and CI before domain logic is added.

## GitHub Evidence

- Issue: Create runnable Spring Boot foundation with PostgreSQL and CI
- Branch: `feat/issue-5-runnable-foundation`
- Pull request: Pending
- Commit: Pending
- Tests run: `./scripts/verify-foundation.sh`
- Runtime checks: Actuator health, info, and Flyway endpoints

## Current Architecture

- One Spring Boot modular monolith.
- PostgreSQL remains the authoritative datastore.
- Docker Compose provides the development database.
- Flyway owns schema creation.
- Testcontainers supplies disposable PostgreSQL instances for integration tests.
- Redis, Kafka, and Kubernetes remain out of scope.

## Open Problems

- Product, inventory, flash-sale, reservation, order, and payment models do not
  exist yet.
- No business API exists yet.
- The no-overselling strategy is intentionally undecided.
- Idempotency and payment callback handling are not implemented.
- No load or failure test has been performed.

## Decisions Made

- Use Maven Wrapper for repeatable builds.
- Use Spring Boot Docker Compose support for the Codespaces development database.
- Use PostgreSQL 18.7 with the PostgreSQL 18 volume path.
- Use Flyway alone for schema changes.
- Use Testcontainers with PostgreSQL for persistence integration tests.
- Run the Maven verification suite in GitHub Actions.

## YouTube Asset Produced

- Application startup output.
- PostgreSQL container health evidence.
- Flyway migration output.
- Actuator health response.
- Passing Testcontainers test.
- Green GitHub Actions run after the pull request is opened.

## Next Session's First Task

Define the product, inventory, and flash-sale domain model and create the first
business schema migration.

## Exact Resume Evidence Earned

No final resume bullet yet.

This milestone provides verifiable project-foundation evidence, but the first
strong resume bullet will require completed business behavior and concurrency
tests.
