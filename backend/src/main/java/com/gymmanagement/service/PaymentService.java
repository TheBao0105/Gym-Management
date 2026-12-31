package com.gymmanagement.service;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.CreateDirectPaymentRequest;
import com.gymmanagement.dto.request.CreateQrPaymentRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.PaymentResponse;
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

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static com.gymmanagement.service.TextNormalizer.trimOrNull;

@Service
public class PaymentService {

    public static final ZoneId DEFAULT_APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int RANDOM_CODE_LENGTH = 12;
    private static final int QR_VALIDITY_MINUTES = 15;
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

    @Transactional
    public PaymentResponse createQrPayment(CreateQrPaymentRequest request) {
        Membership membership = membershipRepository.findByIdForUpdate(request.membershipId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy Membership với id: " + request.membershipId()));

        requireOwnership(membership.getMember(), "Bạn không có quyền thanh toán cho Membership của hội viên khác");

        LocalDateTime now = currentDateTime();
        if (membership.awaitingConfirmation()) {
            throw new ConflictException("Hội viên chưa xác nhận đơn đăng ký hộ.");
        }
        if (membership.orderExpiredAt(now)) {
            throw new ConflictException("Đơn đăng ký đã hết hạn.");
        }
        paymentRepository.expireOverduePaymentsByMembershipId(membership.getId(), now);

        validateMembershipPayable(membership, now);

        long amountVnd = resolveAuthoritativeAmountVnd(membership);
        String bankCode = vietQrService.getConfiguredBankCode();
        String bankAccountNo = vietQrService.getConfiguredAccountNo();
        String paymentCode = generateUniquePaymentCode();
        LocalDateTime expiresAt = now.plusMinutes(QR_VALIDITY_MINUTES);
        if (membership.getOrderExpiresAt() != null && membership.getOrderExpiresAt().isBefore(expiresAt)) {
            expiresAt = membership.getOrderExpiresAt();
        }
        String qrUrl = vietQrService.buildQrImageUrl(amountVnd, paymentCode);

        Payment payment = new Payment();
        payment.setPaymentCode(paymentCode);
        payment.setMembership(membership);
        payment.setMember(membership.getMember());
        payment.setGymPackage(membership.getGymPackage());
        payment.setAmount(amountVnd);
        payment.setMethod(PaymentMethod.MB_BANK);
        payment.setProvider(PROVIDER_SEPAY);
        payment.setTransferContent(paymentCode);
        payment.setBankCode(bankCode);
        payment.setBankAccountNo(bankAccountNo);
        payment.setQrCodeUrl(qrUrl);
        payment.setExpiresAt(expiresAt);
        payment.setNotes(trimOrNull(request.notes()));

        Payment saved = paymentRepository.save(payment);
        return PaymentResponse.from(saved, qrUrl);
    }

    // Giữ endpoint cũ để trả lỗi rõ ràng cho các ứng dụng còn gửi yêu cầu thu trực tiếp.
    @Transactional(readOnly = true)
    public PaymentResponse createDirectPayment(CreateDirectPaymentRequest request) {
        throw new BadRequestException(
                "Hệ thống chỉ hỗ trợ thanh toán qua MB Bank QR (SePay). Không cho phép tạo giao dịch tiền mặt hoặc thu trực tiếp mới.");
    }

    public PaymentResponse getPaymentById(Long id) {
        Payment payment = findPaymentWithDetails(id);
        requireOwnership(payment.getMember(), "Bạn không có quyền xem giao dịch của hội viên khác");

        if (payment.getStatus() == PaymentStatus.PENDING
                && sepayReconciliationService != null && sepayReconciliationService.isConfiguredAndEnabled()) {
            sepayReconciliationService.checkAndConfirmPendingPayment(payment);
            // A webhook or scheduled reconciliation can settle the order while the API call is in flight.
            payment = findPaymentWithDetails(id);
        }

        String qrUrl = resolveQrImageUrl(payment);
        return PaymentResponse.from(payment, qrUrl, SecurityUtils.getCurrentUserRole() == Role.ADMIN);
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

        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        boolean admin = SecurityUtils.getCurrentUserRole() == Role.ADMIN;
        Page<PaymentResponse> result = paymentRepository
                .searchPayments(normalizedKeyword, effectiveMemberId, membershipId, method, status, pageable)
                .map(p -> PaymentResponse.from(p, resolveQrImageUrl(p), admin));
        return PageResponse.from(result);
    }

    private String resolveQrImageUrl(Payment payment) {
        boolean isQrMethod = payment.getMethod() == PaymentMethod.MB_BANK
                || payment.getMethod() == PaymentMethod.VIETQR;
        if (!vietQrService.canDisplayQr() || !isQrMethod || payment.getStatus() != PaymentStatus.PENDING || payment.needsReview()) {
            return null;
        }
        LocalDateTime now = currentDateTime();
        if (payment.getExpiresAt() != null && !payment.getExpiresAt().isAfter(now)) {
            return null;
        }
        Membership order = payment.getMembership();
        if (order == null || order.getStatus() != MembershipStatus.PENDING || order.awaitingConfirmation()
                || order.orderExpiredAt(now)) {
            return null;
        }
        if (StringUtils.hasText(payment.getQrCodeUrl())) {
            return payment.getQrCodeUrl();
        }
        return vietQrService.buildQrImageUrl(payment.getAmount(), payment.getTransferContent());
    }

    @Transactional
    public PaymentResponse cancelPayment(Long id, CancelRequest request) {
        Payment payment = lockPayment(id);

        requireOwnership(payment.getMember(), "Bạn không có quyền hủy giao dịch của hội viên khác");

        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new BadRequestException("Chỉ có thể hủy giao dịch đang ở trạng thái PENDING");
        }

        if (payment.needsReview()) {
            throw new ConflictException("Giao dịch cần đối soát trước khi hủy.");
        }

        payment.setStatus(PaymentStatus.FAILED);
        payment.setFailureReason(request != null && StringUtils.hasText(request.reason())
                ? request.reason().trim()
                : "Giao dịch đã bị hủy");

        return PaymentResponse.from(paymentRepository.save(payment), null);
    }

    public PaymentResponse reconcile(Long id) {
        Payment payment = paymentRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch"));
        if (!sepayReconciliationService.isConfiguredAndEnabled()) {
            throw new ConflictException("Đối soát qua API SePay đang tắt. Kiểm tra lịch sử webhook trên SePay.");
        }
        if (!sepayReconciliationService.checkReceipt(payment)) {
            throw new ConflictException("Chưa tìm thấy giao dịch SePay hợp lệ. Giữ nguyên đơn và kiểm tra lại sao kê.");
        }
        return PaymentResponse.from(paymentRepository.findByIdWithDetails(id).orElseThrow(), null, true);
    }

    private Payment lockPayment(Long id) {
        // Keep the same lock order as the payment webhook.
        Long membershipId = paymentRepository.findMembershipIdById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch với id: " + id));
        membershipRepository.findByIdForUpdate(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy Membership với id: " + membershipId));
        return paymentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch với id: " + id));
    }

    @Transactional
    public int expireOverduePayments() {
        return paymentRepository.expireOverduePayments(currentDateTime());
    }

    private LocalDateTime currentDateTime() {
        return LocalDateTime.now(clock);
    }

    private long resolveAuthoritativeAmountVnd(Membership membership) {
        long amountVnd = membership.paymentAmountVnd();
        if (amountVnd <= 0) {
            throw new BadRequestException("Số tiền thanh toán của gói tập phải lớn hơn 0 VND");
        }
        return amountVnd;
    }

    private void validateMembershipPayable(Membership membership, LocalDateTime now) {
        if (!membership.getMember().canUseGym()) {
            throw new ConflictException("Hồ sơ hoặc tài khoản hội viên không hoạt động, không thể tạo mã thanh toán.");
        }
        if (membership.getStatus() != MembershipStatus.PENDING) {
            throw new BadRequestException("Chỉ có thể tạo thanh toán cho Membership đang ở trạng thái PENDING");
        }
        if (membership.getUpgradeCredit() != null) {
            throw new ConflictException(MembershipService.UPGRADE_CONFLICT);
        }
        if (!membershipRepository.findUnexpiredActiveByMemberId(membership.getMember().getId(), now.toLocalDate()).isEmpty()) {
            throw new ConflictException(MembershipService.ACTIVE_PASS_CONFLICT);
        }
        boolean hasOpenOrPaid = paymentRepository.existsByMembershipIdAndStatusIn(
                membership.getId(),
                List.of(PaymentStatus.PENDING, PaymentStatus.SUCCESS, PaymentStatus.REVIEW_REQUIRED, PaymentStatus.REFUND_PENDING));
        if (hasOpenOrPaid || paymentRepository.countUnsettledReceipts(membership.getId()) > 0) {
            throw new ConflictException("Membership này đã có giao dịch đang chờ hoặc đã thanh toán thành công");
        }
    }

    private Payment findPaymentWithDetails(Long id) {
        return paymentRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch với id: " + id));
    }

    private void requireOwnership(Member owner, String message) {
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER
                && !owner.getUser().getId().equals(SecurityUtils.getCurrentUserId())) {
            throw new ForbiddenException(message);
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

}
