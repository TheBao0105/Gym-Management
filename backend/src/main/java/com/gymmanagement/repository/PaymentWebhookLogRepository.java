package com.gymmanagement.repository;

import com.gymmanagement.entity.PaymentWebhookLog;
import com.gymmanagement.enums.WebhookResult;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentWebhookLogRepository extends JpaRepository<PaymentWebhookLog, Long> {

    boolean existsByPaymentIdAndProviderTransactionIdAndAuthenticatedTrueAndResult(
            Long paymentId, String providerTransactionId, WebhookResult result);

    boolean existsByProviderAndProviderTransactionIdAndAuthenticatedTrue(String provider, String providerTransactionId);
}
