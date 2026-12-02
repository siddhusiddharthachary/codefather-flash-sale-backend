
package com.codefather.flashsale.security;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.codefather.flashsale.admin.AdminService;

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
class HardeningApiTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRESQL =
            new PostgreSQLContainer("postgres:18.7");

    @LocalServerPort
    private int port;

    @Autowired
    private AdminService adminService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient client =
            HttpClient.newHttpClient();

    @Test
    void adminRequiresValidApiKey() throws Exception {

        String body = """
                {
                    "name": "Test product",
                    "regularPrice": 1000
                }
                """;

        String path = "/api/v1/admin/products";

        assertThat(send(
                "POST", path, body, null
        ).statusCode()).isEqualTo(401);

        assertThat(send(
                "POST", path, body, "invalid-key"
        ).statusCode()).isEqualTo(401);

        assertThat(send(
                "POST", path, body, "test-payment-key"
        ).statusCode()).isEqualTo(401);

        assertThat(send(
                "POST", path, body, "test-admin-key"
        ).statusCode()).isEqualTo(201);
    }

    @Test
    void paymentRequiresSeparateApiKey() throws Exception {

        String body = """
                {
                    "eventId": "%s",
                    "orderId": "%s",
                    "outcome": "SUCCESS"
                }
                """.formatted(
                        UUID.randomUUID(),
                        UUID.randomUUID()
                );

        String path = "/api/v1/payments/callback";

        assertThat(send(
                "POST", path, body, null
        ).statusCode()).isEqualTo(401);

        assertThat(send(
                "POST", path, body, "test-admin-key"
        ).statusCode()).isEqualTo(401);

        assertThat(send(
                "POST", path, body, "test-payment-key"
        ).statusCode()).isEqualTo(404);
    }

    @Test
    void inventoryCannotBeResetAfterSaleCreation()
            throws Exception {

        UUID productId = adminService.createProduct(
                "Limited product",
                null,
                new BigDecimal("1000.00")
        );

        adminService.updateInventory(productId, 10);

        adminService.createFlashSale(
                productId,
                new BigDecimal("500.00"),
                OffsetDateTime.now().minusMinutes(1),
                OffsetDateTime.now().plusHours(1)
        );

        var response = send(
                "PUT",
                "/api/v1/admin/products/"
                        + productId + "/inventory",
                """
                {"availableQuantity": 9999}
                """,
                "test-admin-key"
        );

        assertThat(response.statusCode()).isEqualTo(409);

        Integer quantity = jdbcTemplate.queryForObject(
                """
                SELECT available_quantity
                FROM inventory
                WHERE product_id = ?
                """,
                Integer.class,
                productId
        );

        assertThat(quantity).isEqualTo(10);
    }

    @Test
    void operationalEndpointsAreProtected()
            throws Exception {

        assertThat(send(
                "GET", "/actuator/health", null, null
        ).statusCode()).isEqualTo(200);

        assertThat(send(
                "GET", "/actuator/metrics", null, null
        ).statusCode()).isEqualTo(401);

        assertThat(send(
                "GET",
                "/actuator/metrics",
                null,
                "test-admin-key"
        ).statusCode()).isEqualTo(200);

        assertThat(send(
                "GET",
                "/api/v1/ops/summary",
                null,
                null
        ).statusCode()).isEqualTo(401);

        var summary = send(
                "GET",
                "/api/v1/ops/summary",
                null,
                "test-admin-key"
        );

        assertThat(summary.statusCode()).isEqualTo(200);

        assertThat(summary.body())
                .contains("availableInventory")
                .contains("orderStatuses")
                .contains("paymentEvents");
    }

    private HttpResponse<String> send(
            String method,
            String path,
            String body,
            String apiKey) throws Exception {

        var builder = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://localhost:" + port + path
                ))
                .timeout(Duration.ofSeconds(30));

        if (apiKey != null) {
            builder.header("X-API-Key", apiKey);
        }

        if (body != null) {

            builder.header(
                    "Content-Type",
                    "application/json"
            );

            builder.method(
                    method,
                    HttpRequest.BodyPublishers.ofString(body)
            );

        } else {

            builder.method(
                    method,
                    HttpRequest.BodyPublishers.noBody()
            );
        }

        return client.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }
}
