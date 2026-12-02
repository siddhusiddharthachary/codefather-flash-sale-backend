
package com.codefather.flashsale.payment;

import java.util.List;
import java.util.UUID;

import com.codefather.flashsale.order.OrderService;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentService {

    private final JdbcTemplate jdbcTemplate;
    private final OrderService orderService;

    public enum Outcome {
        SUCCESS,
        FAILURE
    }

    private record LockedOrder(
            UUID id,
            UUID productId,
            int quantity,
            String status
    ) {}

    private static final RowMapper<LockedOrder> ORDER_MAPPER =
            (rs, rowNum) -> new LockedOrder(
                    rs.getObject("id", UUID.class),
                    rs.getObject("product_id", UUID.class),
                    rs.getInt("quantity"),
                    rs.getString("status")
            );

    public PaymentService(
            JdbcTemplate jdbcTemplate,
            OrderService orderService) {

        this.jdbcTemplate = jdbcTemplate;
        this.orderService = orderService;
    }

    @Transactional
    public OrderService.OrderView processCallback(
            UUID eventId,
            UUID orderId,
            Outcome outcome) {

        if (eventId == null || orderId == null
                || outcome == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Event ID, order ID and outcome are required"
            );
        }

        LockedOrder order = lockOrder(orderId);

        int inserted = jdbcTemplate.update(
                """
                INSERT INTO payment_events (
                    event_id, order_id, outcome
                )
                VALUES (?, ?, ?)
                ON CONFLICT (event_id) DO NOTHING
                """,
                eventId,
                orderId,
                outcome.name()
        );

        if (inserted == 0) {

            Integer matchingEvents = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM payment_events
                    WHERE event_id = ?
                      AND order_id = ?
                      AND outcome = ?
                    """,
                    Integer.class,
                    eventId,
                    orderId,
                    outcome.name()
            );

            if (matchingEvents == null || matchingEvents != 1) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Payment event ID already used "
                                + "with different data"
                );
            }

            return orderService.getOrder(orderId);
        }

        if ("RESERVED".equals(order.status())) {

            Boolean expired = jdbcTemplate.queryForObject(
                    """
                    SELECT clock_timestamp() >= expires_at
                    FROM orders
                    WHERE id = ?
                    """,
                    Boolean.class,
                    orderId
            );

            if (Boolean.TRUE.equals(expired)) {

                transition(order, "EXPIRED", true);

            } else if (outcome == Outcome.SUCCESS) {

                transition(order, "PAID", false);

            } else {

                transition(order, "PAYMENT_FAILED", true);
            }

        } else if (
                ("PAID".equals(order.status())
                        && outcome == Outcome.FAILURE)
                ||
                ("PAYMENT_FAILED".equals(order.status())
                        && outcome == Outcome.SUCCESS)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment conflicts with terminal order state"
            );
        }

        return orderService.getOrder(orderId);
    }

    @Transactional
    public boolean expireNextReservation() {

        List<LockedOrder> expiredOrders = jdbcTemplate.query(
                """
                SELECT
                    o.id,
                    s.product_id,
                    o.quantity,
                    o.status
                FROM orders o
                JOIN flash_sales s
                    ON s.id = o.flash_sale_id
                WHERE o.status = 'RESERVED'
                  AND o.expires_at <= CURRENT_TIMESTAMP
                ORDER BY o.expires_at, o.id
                LIMIT 1
                FOR UPDATE OF o SKIP LOCKED
                """,
                ORDER_MAPPER
        );

        if (expiredOrders.isEmpty()) {
            return false;
        }

        transition(
                expiredOrders.getFirst(),
                "EXPIRED",
                true
        );

        return true;
    }

    private LockedOrder lockOrder(UUID orderId) {

        List<LockedOrder> orders = jdbcTemplate.query(
                """
                SELECT
                    o.id,
                    s.product_id,
                    o.quantity,
                    o.status
                FROM orders o
                JOIN flash_sales s
                    ON s.id = o.flash_sale_id
                WHERE o.id = ?
                FOR UPDATE OF o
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

    private void transition(
            LockedOrder order,
            String nextStatus,
            boolean restoreInventory) {

        int changed = jdbcTemplate.update(
                """
                UPDATE orders
                SET status = ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
                  AND status = 'RESERVED'
                """,
                nextStatus,
                order.id()
        );

        if (changed != 1) {
            throw new IllegalStateException(
                    "Order state transition failed"
            );
        }

        if (restoreInventory) {

            int updated = jdbcTemplate.update(
                    """
                    UPDATE inventory
                    SET available_quantity =
                            available_quantity + ?,
                        updated_at = CURRENT_TIMESTAMP
                    WHERE product_id = ?
                    """,
                    order.quantity(),
                    order.productId()
            );

            if (updated != 1) {

                throw new IllegalStateException(
                        "Inventory restoration failed"
                );
            }
        }
    }
}
