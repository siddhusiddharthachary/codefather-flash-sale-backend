
package com.codefather.flashsale.benchmark;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.codefather.flashsale.admin.AdminService;
import com.codefather.flashsale.order.OrderService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "flashsale.expiry.delay-ms=3600000"
)
class PerformanceAndFailureTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRESQL =
            new PostgreSQLContainer("postgres:18.7");

    @LocalServerPort
    private int port;

    @Autowired
    private AdminService adminService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Test
    void thousandPurchaseRequestsNeverOversell()
            throws Exception {

        int initialInventory = 100;
        int totalRequests = 1000;
        int concurrentWorkers = 40;

        Fixture fixture = createSale(initialInventory);

        List<Callable<RequestResult>> tasks =
                new ArrayList<>();

        for (int i = 0; i < totalRequests; i++) {

            tasks.add(() -> purchase(fixture.saleId()));
        }

        var executor = Executors.newFixedThreadPool(
                concurrentWorkers
        );

        List<RequestResult> results = new ArrayList<>();

        long startedAt = System.nanoTime();
        long elapsedNanos;

        try {

            var futures = executor.invokeAll(
                    tasks,
                    180,
                    TimeUnit.SECONDS
            );

            for (var future : futures) {
                results.add(future.get());
            }

            elapsedNanos = System.nanoTime() - startedAt;

        } finally {
            executor.shutdownNow();
        }

        long successful = results.stream()
                .filter(result -> result.statusCode() == 201)
                .count();

        long rejected = results.stream()
                .filter(result -> result.statusCode() == 409)
                .count();

        long unexpected =
                results.size() - successful - rejected;

        List<Double> latencies = results.stream()
                .map(RequestResult::latencyMs)
                .sorted()
                .toList();

        double elapsedSeconds =
                elapsedNanos / 1_000_000_000.0;

        double throughput =
                results.size() / elapsedSeconds;

        int remainingInventory =
                stock(fixture.productId());

        int orders = orderCount(fixture.saleId());

        System.out.println();
        System.out.println(
                "========== FLASH SALE BENCHMARK =========="
        );

        System.out.println(
                "Total requests       : " + totalRequests
        );

        System.out.println(
                "Concurrent workers   : " + concurrentWorkers
        );

        System.out.println(
                "Initial inventory    : " + initialInventory
        );

        System.out.println(
                "Successful purchases : " + successful
        );

        System.out.println(
                "Rejected purchases   : " + rejected
        );

        System.out.println(
                "Unexpected responses : " + unexpected
        );

        System.out.println(
                "Remaining inventory  : " + remainingInventory
        );

        System.out.println(
                "Orders created       : " + orders
        );

        System.out.printf(
                Locale.ROOT,
                "Elapsed time         : %.2f seconds%n",
                elapsedSeconds
        );

        System.out.printf(
                Locale.ROOT,
                "Throughput           : %.2f requests/sec%n",
                throughput
        );

        System.out.printf(
                Locale.ROOT,
                "P50 latency          : %.2f ms%n",
                percentile(latencies, 50)
        );

        System.out.printf(
                Locale.ROOT,
                "P95 latency          : %.2f ms%n",
                percentile(latencies, 95)
        );

        System.out.printf(
                Locale.ROOT,
                "P99 latency          : %.2f ms%n",
                percentile(latencies, 99)
        );

        System.out.println(
                "=========================================="
        );

        assertThat(results).hasSize(totalRequests);

        assertThat(successful).isEqualTo(100);
        assertThat(rejected).isEqualTo(900);
        assertThat(unexpected).isZero();

        assertThat(remainingInventory).isZero();
        assertThat(orders).isEqualTo(100);

        Integer reservedQuantity = jdbcTemplate.queryForObject(
                """
                SELECT COALESCE(SUM(quantity), 0)
                FROM orders
                WHERE flash_sale_id = ?
                  AND status = 'RESERVED'
                """,
                Integer.class,
                fixture.saleId()
        );

        assertThat(reservedQuantity).isEqualTo(100);

        System.out.println(
                "NO OVERSELLING: VERIFIED FOR THIS WORKLOAD"
        );
    }

    @Test
    void databaseWriteFailureRollsBackOrderAndAllowsRetry() {

        Fixture fixture = createSale(10);

        UUID buyerId = UUID.randomUUID();
        String key = UUID.randomUUID().toString();

        jdbcTemplate.execute(
                """
                CREATE FUNCTION simulate_inventory_failure()
                RETURNS TRIGGER
                LANGUAGE plpgsql
                AS $$
                BEGIN
                    RAISE EXCEPTION
                        'Simulated inventory write failure';
                END;
                $$
                """
        );

        try {

            jdbcTemplate.execute(
                    """
                    CREATE TRIGGER simulate_inventory_failure_trigger
                    AFTER UPDATE ON inventory
                    FOR EACH ROW
                    WHEN (
                        OLD.product_id = '%s'::uuid
                        AND NEW.available_quantity
                            < OLD.available_quantity
                    )
                    EXECUTE FUNCTION
                        simulate_inventory_failure()
                    """.formatted(fixture.productId())
            );

            assertThatThrownBy(() ->
                    orderService.purchase(
                            fixture.saleId(),
                            buyerId,
                            2,
                            key
                    )
            ).isInstanceOf(DataAccessException.class);

            assertThat(stock(fixture.productId()))
                    .isEqualTo(10);

            assertThat(orderCount(fixture.saleId()))
                    .isZero();

            System.out.println(
                    "FAILURE TEST: transaction rolled back"
            );

        } finally {

            jdbcTemplate.execute(
                    """
                    DROP TRIGGER IF EXISTS
                        simulate_inventory_failure_trigger
                    ON inventory
                    """
            );

            jdbcTemplate.execute(
                    """
                    DROP FUNCTION IF EXISTS
                        simulate_inventory_failure()
                    """
            );
        }

        var result = orderService.purchase(
                fixture.saleId(),
                buyerId,
                2,
                key
        );

        assertThat(result.created()).isTrue();

        assertThat(result.order().status())
                .isEqualTo("RESERVED");

        assertThat(stock(fixture.productId()))
                .isEqualTo(8);

        assertThat(orderCount(fixture.saleId()))
                .isEqualTo(1);

        var replay = orderService.purchase(
                fixture.saleId(),
                buyerId,
                2,
                key
        );

        assertThat(replay.created()).isFalse();

        assertThat(replay.order().id())
                .isEqualTo(result.order().id());

        assertThat(stock(fixture.productId()))
                .isEqualTo(8);

        assertThat(orderCount(fixture.saleId()))
                .isEqualTo(1);

        System.out.println(
                "RECOVERY TEST: retry succeeded without duplicates"
        );
    }

    private RequestResult purchase(UUID saleId)
            throws Exception {

        String body = """
                {
                    "buyerId": "%s",
                    "quantity": 1
                }
                """.formatted(UUID.randomUUID());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://localhost:" + port
                                + "/api/v1/flash-sales/"
                                + saleId
                                + "/purchase"
                ))
                .header(
                        "Content-Type",
                        "application/json"
                )
                .header(
                        "Idempotency-Key",
                        UUID.randomUUID().toString()
                )
                .timeout(Duration.ofSeconds(30))
                .POST(
                        HttpRequest.BodyPublishers.ofString(body)
                )
                .build();

        long startedAt = System.nanoTime();

        var response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        double latencyMs =
                (System.nanoTime() - startedAt)
                        / 1_000_000.0;

        return new RequestResult(
                response.statusCode(),
                latencyMs
        );
    }

    private double percentile(
            List<Double> sortedValues,
            int percentile) {

        if (sortedValues.isEmpty()) {
            return 0;
        }

        int index = (int) Math.ceil(
                percentile / 100.0
                        * sortedValues.size()
        ) - 1;

        return sortedValues.get(
                Math.max(0, index)
        );
    }

    private Fixture createSale(int quantity) {

        UUID productId = adminService.createProduct(
                "Benchmark-" + UUID.randomUUID(),
                "Performance test product",
                new BigDecimal("1000.00")
        );

        adminService.updateInventory(
                productId,
                quantity
        );

        OffsetDateTime now = OffsetDateTime.now();

        UUID saleId = adminService.createFlashSale(
                productId,
                new BigDecimal("500.00"),
                now.minusMinutes(5),
                now.plusHours(1)
        );

        return new Fixture(productId, saleId);
    }

    private int stock(UUID productId) {

        return jdbcTemplate.queryForObject(
                """
                SELECT available_quantity
                FROM inventory
                WHERE product_id = ?
                """,
                Integer.class,
                productId
        );
    }

    private int orderCount(UUID saleId) {

        return jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM orders
                WHERE flash_sale_id = ?
                """,
                Integer.class,
                saleId
        );
    }

    private record RequestResult(
            int statusCode,
            double latencyMs
    ) {}

    private record Fixture(
            UUID productId,
            UUID saleId
    ) {}
}
