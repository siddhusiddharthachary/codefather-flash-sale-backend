
# CODEFATHER V1 Benchmark

## Objective

Evaluate concurrent purchase handling, inventory consistency,
request throughput and response latency.

## Environment

- GitHub Actions
- Java 21
- Spring Boot
- PostgreSQL 18.7
- Testcontainers
- Java HTTP Client
- JUnit

## Workload Configuration

| Parameter | Value |
|---|---:|
| Total purchase requests | 1000 |
| Concurrent workers | 40 |
| Initial inventory | 100 |
| Quantity per request | 1 |
| Unique buyers | 1000 |

## Measured Results

| Metric | Result |
|---|---:|
| Elapsed time | 1.29 seconds |
| Throughput | 773.22 requests/sec |
| P50 latency | 43.99 ms |
| P95 latency | 102.65 ms |
| P99 latency | 169.72 ms |

## Correctness Assertions

The benchmark requires:

- Exactly 100 successful reservations.
- Exactly 900 rejected purchase requests.
- Zero unexpected HTTP responses.
- Zero remaining inventory.
- Exactly 100 orders.
- Zero oversold units.

The complete CI test result determines whether these
assertions passed.

## Failure Injection

A temporary PostgreSQL trigger raises an exception during
inventory deduction.

The failure test checks transaction rollback, inventory
consistency, successful retry and duplicate-request protection.

## Methodology

The test uses a fixed pool of 40 workers.

Each worker sends HTTP requests to the running Spring Boot
application connected to a PostgreSQL test container.

Request latency is measured using System.nanoTime().

Throughput is calculated using total completed requests divided
by the elapsed execution time.

Latency percentiles use the nearest-rank method.

## Limitations

- Single CI environment and reported execution.
- No dedicated warm-up phase.
- Throughput includes rejected requests.
- Client, application and database share runner resources.
- No external network latency.
- No sustained production traffic measurement.
- No production scalability guarantee.

## Reproduction

```bash
./mvnw -Dtest=PerformanceAndFailureTests test
```

A compatible Docker runtime is required.

The benchmark also executes as part of the GitHub Actions
integration test suite.

## Evidence

GitHub Actions:
https://github.com/siddhusiddharthachary/codefather-flash-sale-backend/actions

Test implementation:

src/test/java/com/codefather/flashsale/benchmark/PerformanceAndFailureTests.java
