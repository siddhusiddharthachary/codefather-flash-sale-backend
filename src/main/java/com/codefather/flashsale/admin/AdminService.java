
package com.codefather.flashsale.admin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminService {

    private final JdbcTemplate jdbcTemplate;

    public AdminService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public UUID createProduct(
            String name,
            String description,
            BigDecimal regularPrice) {

        if (name == null || name.isBlank()
                || name.strip().length() > 150) {
            throw badRequest("Invalid product name");
        }

        if (description != null
                && description.length() > 1000) {
            throw badRequest("Description is too long");
        }

        validatePrice(regularPrice);

        UUID productId = UUID.randomUUID();

        jdbcTemplate.update(
                """
                INSERT INTO products
                    (id, name, description, regular_price)
                VALUES (?, ?, ?, ?)
                """,
                productId,
                name.strip(),
                description,
                regularPrice
        );

        return productId;
    }

    public void updateInventory(
            UUID productId,
            Integer availableQuantity) {

        if (availableQuantity == null
                || availableQuantity < 0) {
            throw badRequest(
                    "Inventory quantity cannot be negative or null"
            );
        }

        int affectedRows = jdbcTemplate.update(
                """
                INSERT INTO inventory
                    (product_id, available_quantity)
                SELECT id, ?
                FROM products
                WHERE id = ?
                ON CONFLICT (product_id)
                DO UPDATE SET
                    available_quantity =
                        EXCLUDED.available_quantity,
                    updated_at = CURRENT_TIMESTAMP
                """,
                availableQuantity,
                productId
        );

        if (affectedRows == 0) {
            throw notFound("Product not found");
        }
    }

    public UUID createFlashSale(
            UUID productId,
            BigDecimal salePrice,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt) {

        if (productId == null) {
            throw badRequest("Product ID is required");
        }

        validatePrice(salePrice);

        if (startsAt == null || endsAt == null
                || !endsAt.isAfter(startsAt)) {
            throw badRequest("Invalid flash-sale time window");
        }

        UUID saleId = UUID.randomUUID();

        int affectedRows = jdbcTemplate.update(
                """
                INSERT INTO flash_sales
                    (id, product_id, sale_price,
                     starts_at, ends_at)
                SELECT ?, id, ?, ?, ?
                FROM products
                WHERE id = ?
                """,
                saleId,
                salePrice,
                startsAt,
                endsAt,
                productId
        );

        if (affectedRows == 0) {
            throw notFound("Product not found");
        }

        return saleId;
    }

    private void validatePrice(BigDecimal price) {

        if (price == null || price.signum() <= 0) {
            throw badRequest("Price must be positive");
        }

        try {
            BigDecimal normalized =
                    price.setScale(2, RoundingMode.UNNECESSARY);

            if (normalized.precision() > 12) {
                throw badRequest("Price exceeds maximum value");
            }

        } catch (ArithmeticException exception) {
            throw badRequest(
                    "Price cannot have more than two decimal places"
            );
        }
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST, message
        );
    }

    private ResponseStatusException notFound(String message) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, message
        );
    }
}
