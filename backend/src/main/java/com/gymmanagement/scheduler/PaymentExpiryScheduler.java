package com.gymmanagement.scheduler;

import com.gymmanagement.service.PaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentExpiryScheduler {

    private final PaymentService paymentService;

    @EventListener(ApplicationReadyEvent.class)
    public void expireOverduePaymentsOnStartup() {
        try {
            int updated = paymentService.expireOverduePayments();
            if (updated > 0) {
                log.info("Startup catch-up expired {} overdue pending payments", updated);
            }
        } catch (Exception ex) {
            log.error("Failed to expire overdue payments on application startup", ex);
        }
    }

    @Scheduled(fixedDelay = 60_000)
    public void expireOverduePayments() {
        try {
            int updated = paymentService.expireOverduePayments();
            if (updated > 0) {
                log.info("Expired {} overdue pending payments", updated);
            }
        } catch (Exception ex) {
            log.error("Failed to expire overdue payments in scheduled job", ex);
        }
    }
}
