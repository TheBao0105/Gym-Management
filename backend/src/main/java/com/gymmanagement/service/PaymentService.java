package com.gymmanagement.service;

import com.gymmanagement.dto.request.CancelPaymentRequest;
import com.gymmanagement.dto.request.CreateDirectPaymentRequest;
import com.gymmanagement.dto.request.CreateQrPaymentRequest;
import com.gymmanagement.dto.request.RefundPaymentRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.PaymentResponse;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.enums.MembershipStatus;
import com.gymmanagement.enums.PaymentMethod;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.PaymentRepository;
import com.gymmanagement.security.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

@Service
public class PaymentService {

    public static final ZoneId DEFAULT_APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int RANDOM_CODE_LENGTH = 12;
    private static final String PROVIDER_SEPAY = "SEPAY";
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "amount", "method", "status", "paidAt",
            "createdAt");

    private final PaymentRepository paymentRepository;
    private final MembershipRepository membershipRepository;
    private final MemberRepository memberRepository;
    private final VietQrService vietQrService;
    private final SepayReconciliationService sepayReconciliationService;
    private final Clock clock;

    @Autowired
    public PaymentService(
            PaymentRepository paymentRepository,
            MembershipRepository membershipRepository,
            MemberRepository memberRepository,
            VietQrService vietQrService,
            SepayReconciliationService sepayReconciliationService,
            Clock clock) {
        this.paymentRepository = paymentRepository;
        this.membershipRepository = membershipRepository;
        this.memberRepository = memberRepository;
        this.vietQrService = vietQrService;
        this.sepayReconciliationService = sepayReconciliationService;
        this.clock = clock != null ? clock : Clock.system(DEFAULT_APP_ZONE);
    }

    public PaymentService(
            PaymentRepository paymentRepository,
            MembershipRepository membershipRepository,
            MemberRepository memberRepository,
            VietQrService vietQrService,
            Clock clock) {
        this(paymentRepository, membershipRepository, memberRepository, vietQrService, null, clock);
    }

    public PaymentService(
            PaymentRepository paymentRepository,
            MembershipRepository membershipRepository,
            MemberRepository memberRepository,
            VietQrService vietQrService) {
        this(paymentRepository, membershipRepository, memberRepository, vietQrService, null,
                Clock.system(DEFAULT_APP_ZONE));
    }

    /**
     * Tạo giao dịch Dynamic QR MB Bank (SePay) cho Membership đang PENDING.
     * Backend tự tính số tiền từ Membership/GymPackage và sinh mã giao dịch duy
     * nhất.
     */
    @Transactional
    public PaymentResponse createQrPayment(CreateQrPaymentRequest request) {
        Membership membership = membershipRepository.findByIdForUpdate(request.membershipId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy Membership với id: " + request.membershipId()));

        enforceMembershipOwnerIfMember(membership);

        // Tự động đóng các giao dịch PENDING đã quá hạn của Membership này trước khi
        // kiểm tra
        LocalDateTime now = currentDateTime();
        paymentRepository.expireOverduePaymentsByMembershipId(membership.getId(), now);

        validateMembershipPayable(membership);

        long amountVnd = resolveAuthoritativeAmountVnd(membership);
        String bankCode = vietQrService.getConfiguredBankCode();
        String bankAccountNo = vietQrService.getConfiguredAccountNo();
        String bankAccountName = trimOrNull(vietQrService.getConfiguredAccountName());
        String paymentCode = generateUniquePaymentCode();
        String transferContent = paymentCode;
        LocalDateTime expiresAt = now.plusMinutes(vietQrService.getExpiresMinutes());
        String qrUrl = vietQrService.buildQrImageUrl(amountVnd, transferContent);

        Payment payment = new Payment();
        payment.setPaymentCode(paymentCode);
        payment.setMembership(membership);
        payment.setMember(membership.getMember());
        payment.setGymPackage(membership.getGymPackage());
        payment.setAmount(amountVnd);
        payment.setMethod(PaymentMethod.MB_BANK);
        payment.setProvider(PROVIDER_SEPAY);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setTransferContent(transferContent);
        payment.setBankCode(bankCode);
        payment.setBankAccountNo(bankAccountNo);
        payment.setBankAccountName(bankAccountName);
        payment.setQrCodeUrl(qrUrl);
        payment.setExpiresAt(expiresAt);
        payment.setNotes(trimOrNull(request.notes()));

        Payment saved = paymentRepository.save(payment);
        return PaymentResponse.from(saved, qrUrl);
    }

    /**
     * Hệ thống chỉ hỗ trợ duy nhất phương thức MB_BANK qua SePay Webhook.
     * Chặn tạo giao dịch CASH / thanh toán trực tiếp mới để đảm bảo mọi gói tập chỉ
     * kích hoạt khi có xác nhận ngân hàng.
     */
    @Transactional(readOnly = true)
    public PaymentResponse createDirectPayment(CreateDirectPaymentRequest request) {
        throw new BadRequestException(
                "Hệ thống chỉ hỗ trợ thanh toán qua MB Bank QR (SePay). Không cho phép tạo giao dịch tiền mặt hoặc thu trực tiếp mới.");
    }

    public PaymentResponse getPaymentById(Long id) {
        Payment payment = paymentRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch với id: " + id));

        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            Long ownerUserId = payment.getMember().getUser().getId();
            if (!ownerUserId.equals(SecurityUtils.getCurrentUserId())) {
                throw new ForbiddenException("Bạn không có quyền xem giao dịch của hội viên khác");
            }
        }

        if (payment.getStatus() == PaymentStatus.PENDING
                && sepayReconciliationService != null
                && sepayReconciliationService.hasValidApiToken()
                && sepayReconciliationService.checkAndConfirmPendingPayment(payment)) {
            payment = paymentRepository.findByIdWithDetails(id).orElse(payment);
        }

        String qrUrl = resolveQrImageUrl(payment);
        return PaymentResponse.from(payment, qrUrl);
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> getPaymentHistory(
            String keyword,
            Long memberId,
            Long membershipId,
            PaymentMethod method,
            PaymentStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        Long effectiveMemberId = memberId;
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            Member self = memberRepository.findByUserIdWithUser(SecurityUtils.getCurrentUserId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ hội viên"));
            effectiveMemberId = self.getId();
        }

        String sortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(direction, sortField));

        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim() : null;
        Page<PaymentResponse> result = paymentRepository
                .searchPayments(normalizedKeyword, effectiveMemberId, membershipId, method, status, pageable)
                .map(p -> PaymentResponse.from(p, resolveQrImageUrl(p)));
        return PageResponse.from(result);
    }

    private String resolveQrImageUrl(Payment payment) {
        boolean isQrMethod = payment.getMethod() == PaymentMethod.MB_BANK
                || payment.getMethod() == PaymentMethod.VIETQR;
        if (!isQrMethod || payment.getStatus() != PaymentStatus.PENDING) {
            return null;
        }
        if (payment.getExpiresAt() != null && !payment.getExpiresAt().isAfter(currentDateTime())) {
            return null;
        }
        if (payment.getMembership() != null && payment.getMembership().getStatus() != MembershipStatus.PENDING) {
            return null;
        }
        if (StringUtils.hasText(payment.getQrCodeUrl())) {
            return payment.getQrCodeUrl();
        }
        return vietQrService.buildQrImageUrl(payment.getAmount(), payment.getTransferContent());
    }

    @Transactional
    public PaymentResponse cancelPayment(Long id, CancelPaymentRequest request) {
        Long membershipId = paymentRepository.findMembershipIdById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch với id: " + id));
        membershipRepository.findByIdForUpdate(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy Membership với id: " + membershipId));
        Payment payment = paymentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch với id: " + id));

        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            Long ownerUserId = payment.getMember().getUser().getId();
            if (!ownerUserId.equals(SecurityUtils.getCurrentUserId())) {
                throw new ForbiddenException("Bạn không có quyền hủy giao dịch của hội viên khác");
            }
        }

        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new BadRequestException("Chỉ có thể hủy giao dịch đang ở trạng thái PENDING");
        }

        payment.setStatus(PaymentStatus.FAILED);
        payment.setFailureReason(request != null && StringUtils.hasText(request.reason())
                ? request.reason().trim()
                : "Giao dịch đã bị hủy");

        return PaymentResponse.from(paymentRepository.save(payment), null);
    }

    @Transactional
    public PaymentResponse refundPayment(Long id, RefundPaymentRequest request) {
        Long membershipId = paymentRepository.findMembershipIdById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch với id: " + id));
        Membership lockedMembership = membershipRepository.findByIdForUpdate(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy Membership với id: " + membershipId));
        Payment payment = paymentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch với id: " + id));

        if (payment.getStatus() != PaymentStatus.SUCCESS) {
            throw new BadRequestException("Chỉ có thể hoàn tiền cho giao dịch đã thành công (SUCCESS)");
        }
        long refundVnd = toVndLong(request.refundAmount());
        if (refundVnd <= 0 || refundVnd > payment.getAmount()) {
            throw new BadRequestException("Số tiền hoàn phải lớn hơn 0 và không vượt quá số tiền đã thanh toán");
        }

        LocalDateTime now = currentDateTime();
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setRefundAmount(refundVnd);
        payment.setRefundedAt(now);
        payment.setRefundReason(request.reason().trim());

        Payment saved = paymentRepository.save(payment);

        if (Boolean.TRUE.equals(request.cancelMembership())
                && lockedMembership.getStatus() == MembershipStatus.ACTIVE) {
            lockedMembership.setStatus(MembershipStatus.CANCELLED);
            lockedMembership.setCancelledAt(now);
            lockedMembership.setCancelReason("Hoàn tiền giao dịch " + payment.getPaymentCode());
            membershipRepository.save(lockedMembership);
        }

        return PaymentResponse.from(saved, null);
    }

    @Transactional
    public int expireOverduePayments() {
        return paymentRepository.expireOverduePayments(currentDateTime());
    }

    private LocalDateTime currentDateTime() {
        return LocalDateTime.now(clock);
    }

    private long resolveAuthoritativeAmountVnd(Membership membership) {
        BigDecimal authoritativePrice = membership.getPriceAtPurchase();
        if (authoritativePrice == null) {
            GymPackage pkg = membership.getGymPackage();
            authoritativePrice = pkg != null ? pkg.getPrice() : null;
        }
        long amountVnd = toVndLong(authoritativePrice);
        if (amountVnd <= 0) {
            throw new BadRequestException("Số tiền thanh toán của gói tập phải lớn hơn 0 VND");
        }
        return amountVnd;
    }

    private void validateMembershipPayable(Membership membership) {
        if (membership.getStatus() != MembershipStatus.PENDING) {
            throw new BadRequestException("Chỉ có thể tạo thanh toán cho Membership đang ở trạng thái PENDING");
        }
        boolean hasOpenOrPaid = paymentRepository.existsByMembershipIdAndStatusIn(
                membership.getId(),
                List.of(PaymentStatus.PENDING, PaymentStatus.SUCCESS));
        if (hasOpenOrPaid) {
            throw new ConflictException("Membership này đã có giao dịch đang chờ hoặc đã thanh toán thành công");
        }
    }

    private void enforceMembershipOwnerIfMember(Membership membership) {
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            Long ownerUserId = membership.getMember().getUser().getId();
            if (!ownerUserId.equals(SecurityUtils.getCurrentUserId())) {
                throw new ForbiddenException("Bạn không có quyền thanh toán cho Membership của hội viên khác");
            }
        }
    }

    private String generateUniquePaymentCode() {
        for (int i = 0; i < 20; i++) {
            StringBuilder sb = new StringBuilder("GYM");
            for (int j = 0; j < RANDOM_CODE_LENGTH; j++) {
                sb.append(CODE_CHARS.charAt(SECURE_RANDOM.nextInt(CODE_CHARS.length())));
            }
            String candidate = sb.toString();
            if (!paymentRepository.existsByPaymentCode(candidate)
                    && !paymentRepository.existsByTransferContentAndStatus(candidate, PaymentStatus.PENDING)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Không thể sinh mã thanh toán duy nhất, vui lòng thử lại");
    }

    private static long toVndLong(BigDecimal value) {
        if (value == null) {
            return 0L;
        }
        return value.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private static String trimOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
