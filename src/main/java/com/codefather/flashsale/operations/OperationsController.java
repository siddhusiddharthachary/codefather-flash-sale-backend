
package com.codefather.flashsale.operations;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ops")
public class OperationsController {

    private final JdbcTemplate jdbcTemplate;

    public OperationsController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("products", count("products"));
        result.put("flashSales", count("flash_sales"));
        result.put("orders", count("orders"));
        result.put("paymentEvents", count("payment_events"));

        result.put(
                "availableInventory",
                jdbcTemplate.queryForObject(
                        """
                        SELECT COALESCE(
                            SUM(available_quantity), 0
                        )
                        FROM inventory
                        """,
                        Long.class
                )
        );

        Map<String, Long> orderStatuses =
                new LinkedHashMap<>();

        for (String status : new String[]{
                "RESERVED",
                "PAID",
                "PAYMENT_FAILED",
                "EXPIRED",
                "CANCELLED"
        }) {
            orderStatuses.put(status, 0L);
        }

        jdbcTemplate.query(
                """
                SELECT status, COUNT(*) AS total
                FROM orders
                GROUP BY status
                """,
                rs -> {
                    orderStatuses.put(
                            rs.getString("status"),
                            rs.getLong("total")
                    );
                }
        );

        result.put("orderStatuses", orderStatuses);

        return result;
    }

    private Long count(String table) {

        // Called only with fixed internal table names.
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table,
                Long.class
        );
    }
}
