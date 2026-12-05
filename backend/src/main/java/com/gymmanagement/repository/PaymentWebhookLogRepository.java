package com.gymmanagement.repository;

import com.gymmanagement.entity.PaymentWebhookLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentWebhookLogRepository extends JpaRepository<PaymentWebhookLog, Long> {

    boolean existsByProviderAndProviderTransactionIdAndAuthenticatedTrue(String provider, String providerTransactionId);
}
