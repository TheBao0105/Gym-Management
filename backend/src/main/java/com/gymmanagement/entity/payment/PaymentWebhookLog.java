package com.gymmanagement.entity.payment;

import com.gymmanagement.enums.payment.WebhookResult;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "payment_webhook_logs")
@Getter
@Setter
@NoArgsConstructor
public class PaymentWebhookLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String provider;

    @Column(name = "provider_transaction_id", length = 100)
    private String providerTransactionId;

    @Column(nullable = false, columnDefinition = "NVARCHAR(MAX)")
    private String payload;

    @Column(length = 200)
    private String signature;

    @Column(name = "webhook_timestamp")
    private Long webhookTimestamp;

    @Column(nullable = false)
    private boolean authenticated;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private WebhookResult result;

    @Column(length = 500)
    private String message;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id")
    private Payment payment;

    @Column(name = "received_at", nullable = false, updatable = false)
    private LocalDateTime receivedAt;

    @PrePersist
    void onCreate() {
        if (this.receivedAt == null) {
            this.receivedAt = LocalDateTime.now();
        }
    }
}
