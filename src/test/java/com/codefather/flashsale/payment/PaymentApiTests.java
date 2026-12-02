
package com.codefather.flashsale.payment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.codefather.flashsale.order.OrderService;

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
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "flashsale.expiry.delay-ms=3600000"
)
class PaymentApiTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRESQL =
            new PostgreSQLContainer("postgres:18.7");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OrderService orderService;

    @Autowired
    private PaymentService paymentService;

    private final HttpClient client =
            HttpClient.newHttpClient();

    @Test
    void successfulPaymentMarksOrderPaid() throws Exception {

        Fixture fixture = reserveOrder();

        var response = callback(
                UUID.randomUUID(),
                fixture.orderId(),
                "SUCCESS"
        );

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(status(fixture)).isEqualTo("PAID");
        assertThat(stock(fixture)).isEqualTo(8);
    }

    @Test
    void failedPaymentRestoresInventory() throws Exception {

        Fixture fixture = reserveOrder();

        var response = callback(
                UUID.randomUUID(),
                fixture.orderId(),
                "FAILURE"
        );

        assertThat(response.statusCode()).isEqualTo(200);

        assertThat(status(fixture))
                .isEqualTo("PAYMENT_FAILED");

        assertThat(stock(fixture)).isEqualTo(10);
    }

    @Test
    void duplicatePaymentEventRestoresInventoryOnlyOnce()
            throws Exception {

        Fixture fixture = reserveOrder();

        UUID eventId = UUID.randomUUID();

        var first = callback(
                eventId,
                fixture.orderId(),
                "FAILURE"
        );

        var second = callback(
                eventId,
                fixture.orderId(),
                "FAILURE"
        );

        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(second.statusCode()).isEqualTo(200);

        assertThat(stock(fixture)).isEqualTo(10);

        assertThat(eventCount(fixture)).isEqualTo(1);
    }

    @Test
    void conflictingPaymentEventIsRejected()
            throws Exception {

        Fixture fixture = reserveOrder();

        UUID eventId = UUID.randomUUID();

        assertThat(callback(
                eventId,
                fixture.orderId(),
                "SUCCESS"
        ).statusCode()).isEqualTo(200);

        assertThat(callback(
                eventId,
                fixture.orderId(),
                "FAILURE"
        ).statusCode()).isEqualTo(409);

        assertThat(status(fixture)).isEqualTo("PAID");
        assertThat(stock(fixture)).isEqualTo(8);
        assertThat(eventCount(fixture)).isEqualTo(1);
    }

    @Test
    void paidOrderCannotTransitionToPaymentFailed()
            throws Exception {

        Fixture fixture = reserveOrder();

        callback(
                UUID.randomUUID(),
                fixture.orderId(),
                "SUCCESS"
        );

        var response = callback(
                UUID.randomUUID(),
                fixture.orderId(),
                "FAILURE"
        );

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(status(fixture)).isEqualTo("PAID");
        assertThat(stock(fixture)).isEqualTo(8);
    }

    @Test
    void expiryRestoresInventoryOnlyOnce() {

        Fixture fixture = reserveOrder();

        makeExpired(fixture);

        assertThat(
                paymentService.expireNextReservation()
        ).isTrue();

        assertThat(status(fixture)).isEqualTo("EXPIRED");
        assertThat(stock(fixture)).isEqualTo(10);

        assertThat(
                paymentService.expireNextReservation()
        ).isFalse();

        assertThat(stock(fixture)).isEqualTo(10);
    }

    @Test
    void latePaymentCannotReviveExpiredReservation()
            throws Exception {

        Fixture fixture = reserveOrder();

        makeExpired(fixture);

        var response = callback(
                UUID.randomUUID(),
                fixture.orderId(),
                "SUCCESS"
        );

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(status(fixture)).isEqualTo("EXPIRED");
        assertThat(stock(fixture)).isEqualTo(10);

        callback(
                UUID.randomUUID(),
                fixture.orderId(),
                "SUCCESS"
        );

        assertThat(stock(fixture)).isEqualTo(10);
    }

    @Test
    void concurrentFailureCallbacksRestoreStockOnlyOnce()
            throws Exception {

        Fixture fixture = reserveOrder();

        var executor = Executors.newFixedThreadPool(2);

        try {

            var first = executor.submit(() ->
                    callback(
                            UUID.randomUUID(),
                            fixture.orderId(),
                            "FAILURE"
                    ).statusCode()
            );

            var second = executor.submit(() ->
                    callback(
                            UUID.randomUUID(),
                            fixture.orderId(),
                            "FAILURE"
                    ).statusCode()
            );

            assertThat(first.get(30, TimeUnit.SECONDS))
                    .isEqualTo(200);

            assertThat(second.get(30, TimeUnit.SECONDS))
                    .isEqualTo(200);

        } finally {
            executor.shutdownNow();
        }

        assertThat(status(fixture))
                .isEqualTo("PAYMENT_FAILED");

        assertThat(stock(fixture)).isEqualTo(10);
        assertThat(eventCount(fixture)).isEqualTo(2);
    }

    @Test
    void expiryAndPaymentRaceDoesNotRestoreStockTwice()
            throws Exception {

        Fixture fixture = reserveOrder();

        makeExpired(fixture);

        var executor = Executors.newFixedThreadPool(2);

        try {

            var expiry = executor.submit(
                    paymentService::expireNextReservation
            );

            var payment = executor.submit(() ->
                    callback(
                            UUID.randomUUID(),
                            fixture.orderId(),
                            "SUCCESS"
                    ).statusCode()
            );

            expiry.get(30, TimeUnit.SECONDS);

            assertThat(payment.get(30, TimeUnit.SECONDS))
                    .isEqualTo(200);

        } finally {
            executor.shutdownNow();
        }

        assertThat(status(fixture)).isEqualTo("EXPIRED");
        assertThat(stock(fixture)).isEqualTo(10);
    }

    private Fixture reserveOrder() {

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
                VALUES (?, 10)
                """,
                productId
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

        var result = orderService.purchase(
                saleId,
                UUID.randomUUID(),
                2,
                UUID.randomUUID().toString()
        );

        return new Fixture(
                productId,
                result.order().id()
        );
    }

    private void makeExpired(Fixture fixture) {

        jdbcTemplate.update(
                """
                UPDATE orders
                SET created_at =
                        CURRENT_TIMESTAMP - INTERVAL '20 minutes',
                    expires_at =
                        CURRENT_TIMESTAMP - INTERVAL '10 minutes'
                WHERE id = ?
                """,
                fixture.orderId()
        );
    }

    private int stock(Fixture fixture) {

        return jdbcTemplate.queryForObject(
                """
                SELECT available_quantity
                FROM inventory
                WHERE product_id = ?
                """,
                Integer.class,
                fixture.productId()
        );
    }

    private String status(Fixture fixture) {

        return jdbcTemplate.queryForObject(
                """
                SELECT status
                FROM orders
                WHERE id = ?
                """,
                String.class,
                fixture.orderId()
        );
    }

    private int eventCount(Fixture fixture) {

        return jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM payment_events
                WHERE order_id = ?
                """,
                Integer.class,
                fixture.orderId()
        );
    }

    private HttpResponse<String> callback(
            UUID eventId,
            UUID orderId,
            String outcome) throws Exception {

        String body = """
                {
                    "eventId": "%s",
                    "orderId": "%s",
                    "outcome": "%s"
                }
                """.formatted(
                        eventId,
                        orderId,
                        outcome
                );

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://localhost:" + port
                                + "/api/v1/payments/callback"
                ))
                .header("Content-Type", "application/json")
                .header("X-API-Key", "test-payment-key")
                .timeout(Duration.ofSeconds(30))
                .POST(
                        HttpRequest.BodyPublishers.ofString(body)
                )
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private record Fixture(
            UUID productId,
            UUID orderId
    ) {}
}
