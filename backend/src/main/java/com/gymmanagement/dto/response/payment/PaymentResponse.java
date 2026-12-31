package com.gymmanagement.dto.response.payment;

import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.payment.Payment;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;

import java.time.LocalDateTime;

public record PaymentResponse(
                Long id,
                String paymentCode,
                Long membershipId,
                MembershipStatus membershipStatus,
                Long packageId,
                String packageName,
                Long memberId,
                String memberCode,
                String memberName,
                Long amount,
                PaymentMethod method,
                PaymentStatus status,
                String transferContent,
                String bankCode,
                String bankAccountNo,
                String bankAccountName,
                String qrImageUrl,
                LocalDateTime expiresAt,
                LocalDateTime paidAt,
                String provider,
                String providerTransactionId,
                String bankReferenceCode,
                Long receivedAmount,
                String failureReason,
                String notes,
                LocalDateTime createdAt,
                LocalDateTime updatedAt,
                boolean needsReview,
                LocalDateTime orderExpiresAt,
                Long adjustmentAmount,
                String adjustmentNote,
                boolean simulatedRefund,
                Long refundAmount,
                LocalDateTime refundedAt) {
        public static PaymentResponse from(Payment p, String qrImageUrl) {
                return from(p, qrImageUrl, false);
        }

        public static PaymentResponse from(Payment p, String qrImageUrl, boolean admin) {
                Member member = p.getMember();
                Membership membership = p.getMembership();
                Long resolvedPackageId = p.getGymPackage() != null
                                ? p.getGymPackage().getId()
                                : (membership.getGymPackage() != null ? membership.getGymPackage().getId() : null);
                return new PaymentResponse(
                                p.getId(),
                                p.getPaymentCode(),
                                membership.getId(),
                                membership.getStatus(),
                                resolvedPackageId,
                                membership.getPackageName(),
                                member.getId(),
                                member.getMemberCode(),
                                member.getUser().getFullName(),
                                p.getAmount(),
                                p.getMethod(),
                                p.getStatus(),
                                p.getTransferContent(),
                                p.getBankCode(),
                                p.getBankAccountNo(),
                                p.getBankAccountName(),
                                qrImageUrl,
                                p.getExpiresAt(),
                                p.getPaidAt(),
                                p.getProvider(),
                                p.getProviderTransactionId(),
                                p.getBankReferenceCode(),
                                p.getReceivedAmount(),
                                p.getFailureReason(),
                                p.getNotes(),
                                p.getCreatedAt(),
                                p.getUpdatedAt(),
                                p.needsReview(),
                                membership == null ? null : membership.getOrderExpiresAt(),
                                admin ? p.getAdjustmentAmount() : null,
                                admin ? p.getAdjustmentNote() : null,
                                p.isSimulatedRefund(),
                                p.getRefundAmount(),
                                p.getRefundedAt());
        }
}
