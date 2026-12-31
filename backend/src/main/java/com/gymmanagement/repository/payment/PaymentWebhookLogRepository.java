package com.gymmanagement.repository.payment;

import com.gymmanagement.entity.payment.PaymentWebhookLog;
import com.gymmanagement.enums.payment.WebhookResult;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentWebhookLogRepository extends JpaRepository<PaymentWebhookLog, Long> {

    boolean existsByPaymentIdAndProviderTransactionIdAndAuthenticatedTrueAndResult(
            Long paymentId, String providerTransactionId, WebhookResult result);

    boolean existsByProviderAndProviderTransactionIdAndAuthenticatedTrue(String provider, String providerTransactionId);
}
