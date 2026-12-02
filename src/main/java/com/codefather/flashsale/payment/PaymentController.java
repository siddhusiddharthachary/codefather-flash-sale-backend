
package com.codefather.flashsale.payment;

import java.util.UUID;

import com.codefather.flashsale.order.OrderService;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/callback")
    public OrderService.OrderView callback(
            @RequestBody PaymentCallbackRequest request) {

        return paymentService.processCallback(
                request.eventId(),
                request.orderId(),
                request.outcome()
        );
    }

    public record PaymentCallbackRequest(
            UUID eventId,
            UUID orderId,
            PaymentService.Outcome outcome
    ) {}
}
