
package com.codefather.flashsale.admin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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

    @Transactional
    public void updateInventory(
            UUID productId,
            Integer availableQuantity) {

        if (availableQuantity == null
                || availableQuantity < 0) {

            throw badRequest(
                    "Inventory quantity cannot be negative or null"
            );
        }

        lockProduct(productId);

        Boolean saleExists = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1
                    FROM flash_sales
                    WHERE product_id = ?
                )
                """,
                Boolean.class,
                productId
        );

        if (Boolean.TRUE.equals(saleExists)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Inventory cannot be reset after sale creation"
            );
        }

        jdbcTemplate.update(
                """
                INSERT INTO inventory
                    (product_id, available_quantity)
                VALUES (?, ?)
                ON CONFLICT (product_id)
                DO UPDATE SET
                    available_quantity =
                        EXCLUDED.available_quantity,
                    updated_at = CURRENT_TIMESTAMP
                """,
                productId,
                availableQuantity
        );
    }

    @Transactional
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

        lockProduct(productId);

        Boolean inventoryExists = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1
                    FROM inventory
                    WHERE product_id = ?
                )
                """,
                Boolean.class,
                productId
        );

        if (!Boolean.TRUE.equals(inventoryExists)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Initialize inventory before creating a sale"
            );
        }

        UUID saleId = UUID.randomUUID();

        jdbcTemplate.update(
                """
                INSERT INTO flash_sales
                    (id, product_id, sale_price,
                     starts_at, ends_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                saleId,
                productId,
                salePrice,
                startsAt,
                endsAt
        );

        return saleId;
    }

    private void lockProduct(UUID productId) {

        var products = jdbcTemplate.queryForList(
                """
                SELECT id
                FROM products
                WHERE id = ?
                FOR UPDATE
                """,
                UUID.class,
                productId
        );

        if (products.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Product not found"
            );
        }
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
                HttpStatus.BAD_REQUEST,
                message
        );
    }
}
