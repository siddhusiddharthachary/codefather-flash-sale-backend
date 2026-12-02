
package com.codefather.flashsale.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class ReservationExpiryScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    ReservationExpiryScheduler.class
            );

    private final PaymentService paymentService;

    public ReservationExpiryScheduler(
            PaymentService paymentService) {

        this.paymentService = paymentService;
    }

    @Scheduled(
            fixedDelayString =
                    "${flashsale.expiry.delay-ms:30000}",
            initialDelayString =
                    "${flashsale.expiry.delay-ms:30000}"
    )
    public void expireReservations() {

        int expired = 0;

        while (expired < 100
                && paymentService.expireNextReservation()) {

            expired++;
        }

        if (expired > 0) {

            log.info(
                    "Expired {} reservations and restored inventory",
                    expired
            );
        }
    }
}
