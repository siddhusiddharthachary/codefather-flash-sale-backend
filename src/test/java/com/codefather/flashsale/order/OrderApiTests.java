
package com.codefather.flashsale.order;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class OrderApiTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRESQL =
            new PostgreSQLContainer("postgres:18.7");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void reservesInventoryAndCreatesOrder() throws Exception {

        Fixture fixture = createSale(10);

        UUID buyerId = UUID.randomUUID();

        var response = purchase(
                fixture.saleId(),
                buyerId,
                2,
                UUID.randomUUID().toString()
        );

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.body()).contains("RESERVED");

        assertThat(stock(fixture.productId())).isEqualTo(8);
        assertThat(orderCount(fixture.saleId())).isEqualTo(1);

        UUID orderId = jdbcTemplate.queryForObject(
                """
                SELECT id
                FROM orders
                WHERE flash_sale_id = ?
                """,
                UUID.class,
                fixture.saleId()
        );

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        baseUrl() + "/orders/" + orderId
                ))
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();

        var orderResponse = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        assertThat(orderResponse.statusCode()).isEqualTo(200);
        assertThat(orderResponse.body())
                .contains(orderId.toString());
    }

    @Test
    void rejectsPurchaseWhenInventoryIsInsufficient()
            throws Exception {

        Fixture fixture = createSale(1);

        var response = purchase(
                fixture.saleId(),
                UUID.randomUUID(),
                2,
                UUID.randomUUID().toString()
        );

        assertThat(response.statusCode()).isEqualTo(409);

        assertThat(stock(fixture.productId())).isEqualTo(1);

        assertThat(orderCount(fixture.saleId())).isZero();
    }

    @Test
    void repeatedRequestDoesNotCreateDuplicateOrder()
            throws Exception {

        Fixture fixture = createSale(10);

        UUID buyerId = UUID.randomUUID();
        String key = UUID.randomUUID().toString();

        var first = purchase(
                fixture.saleId(), buyerId, 2, key
        );

        var second = purchase(
                fixture.saleId(), buyerId, 2, key
        );

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(second.statusCode()).isEqualTo(200);

        assertThat(first.body()).isEqualTo(second.body());

        assertThat(stock(fixture.productId())).isEqualTo(8);

        assertThat(orderCount(fixture.saleId())).isEqualTo(1);
    }

    @Test
    void rejectsIdempotencyKeyWithDifferentQuantity()
            throws Exception {

        Fixture fixture = createSale(10);

        UUID buyerId = UUID.randomUUID();
        String key = UUID.randomUUID().toString();

        var first = purchase(
                fixture.saleId(), buyerId, 2, key
        );

        var second = purchase(
                fixture.saleId(), buyerId, 3, key
        );

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(second.statusCode()).isEqualTo(409);

        assertThat(stock(fixture.productId())).isEqualTo(8);
        assertThat(orderCount(fixture.saleId())).isEqualTo(1);
    }

    @Test
    void concurrentPurchasesNeverOversell() throws Exception {

        Fixture fixture = createSale(10);

        List<Callable<Integer>> tasks = new ArrayList<>();

        for (int i = 0; i < 40; i++) {

            tasks.add(() -> purchase(
                    fixture.saleId(),
                    UUID.randomUUID(),
                    1,
                    UUID.randomUUID().toString()
            ).statusCode());
        }

        List<Integer> statuses = executeConcurrently(tasks);

        assertThat(statuses)
                .containsOnly(201, 409);

        long successfulPurchases = statuses.stream()
                .filter(status -> status == 201)
                .count();

        long rejectedPurchases = statuses.stream()
                .filter(status -> status == 409)
                .count();

        assertThat(successfulPurchases).isEqualTo(10);
        assertThat(rejectedPurchases).isEqualTo(30);

        assertThat(stock(fixture.productId())).isZero();

        assertThat(orderCount(fixture.saleId())).isEqualTo(10);
    }

    @Test
    void concurrentDuplicateRequestsCreateOnlyOneOrder()
            throws Exception {

        Fixture fixture = createSale(100);

        UUID buyerId = UUID.randomUUID();
        String key = UUID.randomUUID().toString();

        List<Callable<Integer>> tasks = new ArrayList<>();

        for (int i = 0; i < 20; i++) {

            tasks.add(() -> purchase(
                    fixture.saleId(),
                    buyerId,
                    1,
                    key
            ).statusCode());
        }

        List<Integer> statuses = executeConcurrently(tasks);

        assertThat(statuses).containsOnly(200, 201);

        long created = statuses.stream()
                .filter(status -> status == 201)
                .count();

        long replayed = statuses.stream()
                .filter(status -> status == 200)
                .count();

        assertThat(created).isEqualTo(1);
        assertThat(replayed).isEqualTo(19);

        assertThat(stock(fixture.productId())).isEqualTo(99);

        assertThat(orderCount(fixture.saleId())).isEqualTo(1);
    }

    @Test
    void rejectsInactiveFlashSale() throws Exception {

        Fixture fixture = createSale(10);

        jdbcTemplate.update(
                """
                UPDATE flash_sales
                SET starts_at =
                        CURRENT_TIMESTAMP + INTERVAL '1 day',
                    ends_at =
                        CURRENT_TIMESTAMP + INTERVAL '2 days'
                WHERE id = ?
                """,
                fixture.saleId()
        );

        var response = purchase(
                fixture.saleId(),
                UUID.randomUUID(),
                1,
                UUID.randomUUID().toString()
        );

        assertThat(response.statusCode()).isEqualTo(409);

        assertThat(stock(fixture.productId())).isEqualTo(10);
        assertThat(orderCount(fixture.saleId())).isZero();
    }

    private List<Integer> executeConcurrently(
            List<Callable<Integer>> tasks) throws Exception {

        var executor = Executors.newFixedThreadPool(20);

        try {
            var futures = executor.invokeAll(
                    tasks,
                    60,
                    TimeUnit.SECONDS
            );

            List<Integer> statuses = new ArrayList<>();

            for (var future : futures) {
                statuses.add(future.get());
            }

            return statuses;

        } finally {
            executor.shutdownNow();
        }
    }

    private Fixture createSale(int quantity) {

        UUID productId = UUID.randomUUID();
        UUID saleId = UUID.randomUUID();

        jdbcTemplate.update(
                """
                INSERT INTO products (
                    id, name, regular_price
                )
                VALUES (?, ?, 1000.00)
                """,
                productId,
                "Product-" + productId
        );

        jdbcTemplate.update(
                """
                INSERT INTO inventory (
                    product_id, available_quantity
                )
                VALUES (?, ?)
                """,
                productId,
                quantity
        );

        jdbcTemplate.update(
                """
                INSERT INTO flash_sales (
                    id,
                    product_id,
                    sale_price,
                    starts_at,
                    ends_at
                )
                VALUES (
                    ?, ?, 500.00,
                    CURRENT_TIMESTAMP - INTERVAL '1 minute',
                    CURRENT_TIMESTAMP + INTERVAL '1 hour'
                )
                """,
                saleId,
                productId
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

    private HttpResponse<String> purchase(
            UUID saleId,
            UUID buyerId,
            int quantity,
            String key) throws Exception {

        String body = """
                {
                    "buyerId": "%s",
                    "quantity": %d
                }
                """.formatted(buyerId, quantity);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        baseUrl()
                                + "/flash-sales/"
                                + saleId
                                + "/purchase"
                ))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", key)
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private String baseUrl() {
        return "http://localhost:" + port + "/api/v1";
    }

    private record Fixture(
            UUID productId,
            UUID saleId
    ) {}
}
