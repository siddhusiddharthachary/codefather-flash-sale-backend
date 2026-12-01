
package com.codefather.flashsale.order;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

    private final JdbcTemplate jdbcTemplate;

    private static final RowMapper<OrderView> ORDER_MAPPER =
            (rs, rowNum) -> new OrderView(
                    rs.getObject("id", UUID.class),
                    rs.getObject("flash_sale_id", UUID.class),
                    rs.getObject("buyer_id", UUID.class),
                    rs.getInt("quantity"),
                    rs.getBigDecimal("unit_price"),
                    rs.getString("status"),
                    rs.getObject(
                            "created_at", OffsetDateTime.class),
                    rs.getObject(
                            "expires_at", OffsetDateTime.class)
            );

    public OrderService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PurchaseResult purchase(
            UUID saleId,
            UUID buyerId,
            Integer quantity,
            String idempotencyKey) {

        validateRequest(buyerId, quantity, idempotencyKey);

        UUID orderId = UUID.randomUUID();

        int inserted = jdbcTemplate.update(
                """
                INSERT INTO orders (
                    id,
                    flash_sale_id,
                    buyer_id,
                    idempotency_key,
                    quantity,
                    unit_price,
                    status,
                    expires_at
                )
                SELECT
                    ?,
                    id,
                    ?,
                    ?,
                    ?,
                    sale_price,
                    'RESERVED',
                    CURRENT_TIMESTAMP + INTERVAL '10 minutes'
                FROM flash_sales
                WHERE id = ?
                ON CONFLICT (buyer_id, idempotency_key)
                DO NOTHING
                """,
                orderId,
                buyerId,
                idempotencyKey,
                quantity,
                saleId
        );

        if (inserted == 0) {

            List<OrderView> existingOrders = jdbcTemplate.query(
                    """
                    SELECT *
                    FROM orders
                    WHERE buyer_id = ?
                      AND idempotency_key = ?
                    """,
                    ORDER_MAPPER,
                    buyerId,
                    idempotencyKey
            );

            if (existingOrders.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Flash sale not found"
                );
            }

            OrderView existingOrder = existingOrders.getFirst();

            if (!existingOrder.flashSaleId().equals(saleId)
                    || existingOrder.quantity() != quantity) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Idempotency key already used "
                                + "for a different request"
                );
            }

            return new PurchaseResult(existingOrder, false);
        }

        int updated = jdbcTemplate.update(
                """
                UPDATE inventory AS i
                SET available_quantity =
                        i.available_quantity - ?,
                    updated_at = CURRENT_TIMESTAMP
                FROM flash_sales AS s
                WHERE s.id = ?
                  AND i.product_id = s.product_id
                  AND s.starts_at <= CURRENT_TIMESTAMP
                  AND s.ends_at > CURRENT_TIMESTAMP
                  AND i.available_quantity >= ?
                """,
                quantity,
                saleId,
                quantity
        );

        if (updated == 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Sale inactive or insufficient inventory"
            );
        }

        return new PurchaseResult(
                getOrder(orderId),
                true
        );
    }

    public OrderView getOrder(UUID orderId) {

        List<OrderView> orders = jdbcTemplate.query(
                """
                SELECT *
                FROM orders
                WHERE id = ?
                """,
                ORDER_MAPPER,
                orderId
        );

        if (orders.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Order not found"
            );
        }

        return orders.getFirst();
    }

    private void validateRequest(
            UUID buyerId,
            Integer quantity,
            String idempotencyKey) {

        if (buyerId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Buyer ID is required"
            );
        }

        if (quantity == null || quantity <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Quantity must be positive"
            );
        }

        if (idempotencyKey == null
                || idempotencyKey.isBlank()
                || idempotencyKey.length() > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid idempotency key"
            );
        }
    }

    public record PurchaseResult(
            OrderView order,
            boolean created
    ) {}

    public record OrderView(
            UUID id,
            UUID flashSaleId,
            UUID buyerId,
            int quantity,
            BigDecimal unitPrice,
            String status,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt
    ) {}
}
