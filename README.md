
# CODEFATHER Flash-Sale Backend

A Java and Spring Boot flash-sale backend designed to demonstrate
concurrency control, transactional consistency, idempotency,
reservation management, payment processing and failure recovery.

## Problem Statement

Flash sales generate a large number of purchase requests for
limited inventory.

The system must:

- Prevent overselling.
- Prevent duplicate orders.
- Process duplicate payment callbacks safely.
- Restore inventory after payment failure or reservation expiry.
- Maintain database consistency during failures.

## Technology Stack

| Technology | Purpose |
|---|---|
| Java 21 | Application development |
| Spring Boot | REST APIs and business logic |
| PostgreSQL | Source of truth |
| JdbcTemplate | Explicit database operations |
| Flyway | Database migrations |
| Maven | Build and dependency management |
| JUnit | Automated testing |
| Testcontainers | PostgreSQL integration testing |
| Docker | Containerized database |
| Spring Boot Actuator | Operational monitoring |
| GitHub Actions | Continuous integration |

## Architecture

```mermaid
flowchart TD
    Client[Client] --> API[REST API]
    Admin[Administrator] --> API
    Payment[Simulated Payment Provider] --> API

    subgraph Backend[Spring Boot Modular Monolith]
        API --> Security[API Key Filters]
        Security --> Catalog[Administration Service]
        Security --> Orders[Order Service]
        Security --> Payments[Payment Service]
        Security --> Monitoring[Operations Controller]
        Scheduler[Reservation Expiry Scheduler] --> Payments
    end

    Catalog --> DB[(PostgreSQL)]
    Orders --> DB
    Payments --> DB
    Monitoring --> DB
```

## Features

- Product administration
- Inventory management
- Time-bound flash sales
- Atomic inventory reservations
- Order creation and retrieval
- Concurrent purchase handling
- Request idempotency
- Simulated payment callbacks
- Duplicate payment event handling
- Reservation expiry
- Transactional inventory restoration
- Administrative API key protection
- Operational monitoring
- Automated performance and failure testing

## Database Design

```mermaid
erDiagram
    PRODUCTS ||--o| INVENTORY : has
    PRODUCTS ||--o{ FLASH_SALES : participates
    FLASH_SALES ||--o{ ORDERS : receives
    ORDERS ||--o{ PAYMENT_EVENTS : records
```

Flyway manages the database schema through versioned migrations.

## Concurrency Strategy

Inventory is reserved using an atomic conditional SQL update.

```sql
UPDATE inventory
SET available_quantity = available_quantity - :quantity
WHERE product_id = :productId
  AND available_quantity >= :quantity;
```

The production code also checks the flash-sale time window.

PostgreSQL serializes competing updates to the inventory row
and evaluates the stock condition before allowing a deduction.

Order creation and inventory reservation execute within the
same database transaction.

If inventory reservation fails, order creation is rolled back.

## Idempotency

Purchase requests require an Idempotency-Key header.

A database uniqueness constraint protects the combination of
buyer ID and idempotency key.

Repeated successful requests return the existing order without
deducting inventory again.

Reusing the same key with a different request produces a conflict.

Payment events use a unique event ID to prevent duplicate processing.

## Order Lifecycle

```mermaid
stateDiagram-v2
    [*] --> RESERVED
    RESERVED --> PAID : Payment successful
    RESERVED --> PAYMENT_FAILED : Payment failed
    RESERVED --> EXPIRED : Reservation expired
    PAID --> [*]
    PAYMENT_FAILED --> [*]
    EXPIRED --> [*]
```

Failed and expired reservations restore inventory.

Payment processing and reservation expiry use database row locks
to prevent repeated inventory restoration.

Reservations expire after ten minutes.

## REST API

| Method | Endpoint |
|---|---|
| POST | /api/v1/admin/products |
| PUT | /api/v1/admin/products/{productId}/inventory |
| POST | /api/v1/admin/flash-sales |
| POST | /api/v1/flash-sales/{saleId}/purchase |
| GET | /api/v1/orders/{orderId} |
| POST | /api/v1/payments/callback |
| GET | /api/v1/ops/summary |
| GET | /actuator/health |
| GET | /actuator/metrics |
| GET | /actuator/flyway |

Administrative and operational endpoints require an X-API-Key
header containing the configured administration key.

Payment callbacks require a separate payment API key.

The public health endpoint does not require an API key.

### Example Purchase Request

POST /api/v1/flash-sales/{saleId}/purchase

Headers:

    Content-Type: application/json
    Idempotency-Key: purchase-request-001

Request body:

```json
{
  "buyerId": "550e8400-e29b-41d4-a716-446655440000",
  "quantity": 1
}
```

Responses:

- 201: Reservation created
- 200: Existing order returned
- 400: Invalid request
- 404: Flash sale not found
- 409: Insufficient inventory, inactive sale or idempotency conflict

### Example Payment Callback

POST /api/v1/payments/callback

Headers:

    Content-Type: application/json
    X-API-Key: <configured-payment-key>

Request body:

```json
{
  "eventId": "550e8400-e29b-41d4-a716-446655440001",
  "orderId": "<existing-order-id>",
  "outcome": "SUCCESS"
}
```

Supported payment outcomes are SUCCESS and FAILURE.

## Performance Benchmark

The initial benchmark executes 1,000 purchase requests using
40 concurrent workers against 100 available units.

Environment: GitHub Actions, Spring Boot and PostgreSQL Testcontainers.

| Metric | Measured result |
|---|---:|
| Total elapsed time | 1.29 seconds |
| Throughput | 773.22 requests/second |
| P50 latency | 43.99 ms |
| P95 latency | 102.65 ms |
| P99 latency | 169.72 ms |

The benchmark asserts that exactly 100 reservations succeed,
900 requests are rejected, and inventory never becomes negative.

Throughput includes successful and rejected requests.

These measurements represent a controlled CI workload, not
production capacity.

See [Benchmark Report](docs/benchmarks/v1-benchmark.md).

## Failure Recovery

The failure test injects a PostgreSQL trigger that raises an
exception during inventory deduction.

The test verifies that:

- The order transaction rolls back.
- Inventory remains unchanged.
- Retrying after removing the failure succeeds.
- Replaying the successful request does not create another order.

## Build and Test

Clone the repository:

```bash
git clone https://github.com/siddhusiddharthachary/codefather-flash-sale-backend.git
cd codefather-flash-sale-backend
```

Run the complete automated test suite on an environment with
Java 21 and a compatible Docker runtime:

```bash
./mvnw verify
```

On Windows Command Prompt:

```cmd
mvnw.cmd verify
```

Without Docker, compile and package without executing tests:

```cmd
mvnw.cmd -DskipTests package
```

GitHub Actions executes the full integration test suite using
PostgreSQL Testcontainers.

For local runtime configuration, refer to the existing
[setup documentation](docs/setup/runnable-foundation.md).

Configure FLASHSALE_ADMIN_KEY and FLASHSALE_PAYMENT_KEY using
environment variables before accessing protected endpoints.

Never commit actual credentials.

## Current Limitations

- This is an educational backend simulator.
- Payments are simulated.
- Late successful payments require external reconciliation in a
  real payment system.
- Administrative stock resets are blocked after sale creation.
- Buyer authentication and order-level authorization are not implemented.
- Rate limiting and distributed caching are not implemented.
- The benchmark is a single CI measurement.
- No production deployment or availability guarantees are claimed.

## Future Improvements

- Buyer authentication and authorization
- Rate limiting
- Redis-backed traffic optimization
- Transactional outbox
- Asynchronous event processing
- Payment reconciliation
- Extended load and failure testing
- Production observability and deployment

## License

See the LICENSE file.
