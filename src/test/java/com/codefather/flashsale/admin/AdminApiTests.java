
package com.codefather.flashsale.admin;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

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
class AdminApiTests {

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
    void createsProductInventoryAndFlashSale() throws Exception {

        String productName = "PlayStation-" + UUID.randomUUID();

        var productResponse = send(
                "POST",
                "/products",
                """
                {
                    "name": "%s",
                    "description": "Limited edition",
                    "regularPrice": 54999.00
                }
                """.formatted(productName)
        );

        assertThat(productResponse.statusCode()).isEqualTo(201);

        UUID productId = jdbcTemplate.queryForObject(
                "SELECT id FROM products WHERE name = ?",
                UUID.class,
                productName
        );

        assertThat(productId).isNotNull();

        assertThat(productResponse.body())
                .contains(productId.toString());

        var inventoryResponse = send(
                "PUT",
                "/products/" + productId + "/inventory",
                """
                {"availableQuantity": 100}
                """
        );

        assertThat(inventoryResponse.statusCode()).isEqualTo(204);

        var updateResponse = send(
                "PUT",
                "/products/" + productId + "/inventory",
                """
                {"availableQuantity": 120}
                """
        );

        assertThat(updateResponse.statusCode()).isEqualTo(204);

        Integer availableQuantity = jdbcTemplate.queryForObject(
                """
                SELECT available_quantity
                FROM inventory
                WHERE product_id = ?
                """,
                Integer.class,
                productId
        );

        assertThat(availableQuantity).isEqualTo(120);

        var saleResponse = send(
                "POST",
                "/flash-sales",
                """
                {
                    "productId": "%s",
                    "salePrice": 39999.00,
                    "startsAt": "2030-01-01T10:00:00Z",
                    "endsAt": "2030-01-01T10:10:00Z"
                }
                """.formatted(productId)
        );

        assertThat(saleResponse.statusCode()).isEqualTo(201);

        BigDecimal salePrice = jdbcTemplate.queryForObject(
                """
                SELECT sale_price
                FROM flash_sales
                WHERE product_id = ?
                """,
                BigDecimal.class,
                productId
        );

        assertThat(salePrice)
                .isEqualByComparingTo("39999.00");
    }

    @Test
    void rejectsInvalidProduct() throws Exception {

        var response = send(
                "POST",
                "/products",
                """
                {
                    "name": "",
                    "regularPrice": -100
                }
                """
        );

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void rejectsNegativeInventory() throws Exception {

        var response = send(
                "PUT",
                "/products/" + UUID.randomUUID() + "/inventory",
                """
                {"availableQuantity": -5}
                """
        );

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void rejectsInventoryForUnknownProduct() throws Exception {

        var response = send(
                "PUT",
                "/products/" + UUID.randomUUID() + "/inventory",
                """
                {"availableQuantity": 100}
                """
        );

        assertThat(response.statusCode()).isEqualTo(404);
    }

    @Test
    void rejectsInvalidSaleWindow() throws Exception {

        var response = send(
                "POST",
                "/flash-sales",
                """
                {
                    "productId": "%s",
                    "salePrice": 100,
                    "startsAt": "2030-01-01T12:00:00Z",
                    "endsAt": "2030-01-01T10:00:00Z"
                }
                """.formatted(UUID.randomUUID())
        );

        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void rejectsSaleForUnknownProduct() throws Exception {

        var response = send(
                "POST",
                "/flash-sales",
                """
                {
                    "productId": "%s",
                    "salePrice": 100,
                    "startsAt": "2030-01-01T10:00:00Z",
                    "endsAt": "2030-01-01T12:00:00Z"
                }
                """.formatted(UUID.randomUUID())
        );

        assertThat(response.statusCode()).isEqualTo(404);
    }

    private HttpResponse<String> send(
            String method,
            String path,
            String body) throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://localhost:" + port
                                + "/api/v1/admin" + path
                ))
                .header("Content-Type", "application/json")
                .header("X-API-Key", "test-admin-key")
                .method(
                        method,
                        HttpRequest.BodyPublishers.ofString(body)
                )
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }
}
