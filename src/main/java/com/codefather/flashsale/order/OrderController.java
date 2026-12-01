package com.codefather.flashsale.order;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/flash-sales/{saleId}/purchase")
    public ResponseEntity<OrderService.OrderView> purchase(
            @PathVariable("saleId") UUID saleId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody PurchaseRequest request) {

        var result = orderService.purchase(
                saleId,
                request.buyerId(),
                request.quantity(),
                idempotencyKey
        );

        HttpStatus status = result.created()
                ? HttpStatus.CREATED
                : HttpStatus.OK;

        return ResponseEntity.status(status)
                .body(result.order());
    }

    @GetMapping("/orders/{orderId}")
    public OrderService.OrderView getOrder(
            @PathVariable("orderId") UUID orderId) {

        return orderService.getOrder(orderId);
    }

    public record PurchaseRequest(
            UUID buyerId,
            Integer quantity
    ) {}
}