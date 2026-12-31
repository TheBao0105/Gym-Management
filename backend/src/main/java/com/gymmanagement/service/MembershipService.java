package com.gymmanagement.service;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.CreateMembershipRequest;
import com.gymmanagement.dto.request.RenewMembershipRequest;
import com.gymmanagement.dto.response.MembershipResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.MembershipStatus;
import com.gymmanagement.enums.PackageCategory;
import com.gymmanagement.enums.PackageStatus;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.PackageRepository;
import com.gymmanagement.repository.PaymentRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.SecurityUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.gymmanagement.service.TextNormalizer.trimOrNull;

@Service
public class MembershipService {

    private static final int ORDER_HOURS = 24;
    static final String ACTIVE_PASS_CONFLICT =
            "Hội viên đã có gói tập. Chỉ được đăng ký sau khi gói hết hạn hoặc đã hủy xong.";
    static final String UPGRADE_CONFLICT =
            "Không thể nâng cấp gói. Vui lòng đăng ký lại sau khi gói cũ hết hạn hoặc đã hủy xong.";
    public static final ZoneId DEFAULT_APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "startDate", "endDate", "status",
            "priceAtPurchase", "createdAt");

    private final MembershipRepository membershipRepository;
    private final MemberRepository memberRepository;
    private final PackageRepository packageRepository;
    private final PaymentRepository paymentRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private final BookingService bookings;
    private final ActivityService activity;

    public MembershipService(
            MembershipRepository membershipRepository,
            MemberRepository memberRepository,
            PackageRepository packageRepository,
            PaymentRepository paymentRepository,
            UserRepository userRepository,
            Clock clock, BookingService bookings, ActivityService activity) {
        this.bookings = bookings;
        this.activity = activity;
        this.membershipRepository = membershipRepository;
        this.memberRepository = memberRepository;
        this.packageRepository = packageRepository;
        this.paymentRepository = paymentRepository;
        this.userRepository = userRepository;
        this.clock = clock != null ? clock : Clock.system(DEFAULT_APP_ZONE);
    }

    @Transactional(readOnly = true)
    public PageResponse<MembershipResponse> getMemberships(
            String keyword,
            Long memberId,
            Long packageId,
            MembershipStatus status,
            boolean cancellationRequested,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        Pageable pageable = buildPageable(page, size, sortBy, sortDir);
        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        LocalDate today = currentDate();
        Page<MembershipResponse> result = membershipRepository
                .searchMemberships(normalizedKeyword, memberId, packageId, status, cancellationRequested, pageable)
                .map(m -> MembershipResponse.from(m, today));
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public PageResponse<MembershipResponse> getMyMemberships(
            MembershipStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        Member member = getCurrentMember();
        Pageable pageable = buildPageable(page, size, sortBy, sortDir);
        LocalDate today = currentDate();
        Page<MembershipResponse> result = membershipRepository
                .searchMemberships(null, member.getId(), null, status, false, pageable)
                .map(m -> MembershipResponse.from(m, today));
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public MembershipResponse getMembershipById(Long id) {
        Membership membership = findMembershipOrThrow(id);
        enforceMemberOwnershipIfMember(membership);
        return MembershipResponse.from(membership, currentDate());
    }

    @Transactional
    public MembershipResponse createMembership(CreateMembershipRequest request) {
        Member member = resolveAndLockTargetMember(request.memberId());
        if (!member.canUseGym()) {
            throw new BadRequestException("Hội viên đang bị khóa hoặc ngừng hoạt động, không thể đăng ký gói tập");
        }
        requireNoPendingOrder(member);
        LocalDate today = currentDate();
        GymPackage pkg = findActivePackageOrThrow(request.packageId());
        requireCatalogPackage(pkg);
        checkPrice(pkg, request.expectedPrice());
        requireNoActivePass(member, today);

        User creator = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);

        Membership membership = buildPendingMembership(member, pkg, null, creator, request.notes());
        return MembershipResponse.from(membershipRepository.save(membership), today);
    }

    @Transactional
    public MembershipResponse renewMembership(Long id, RenewMembershipRequest request) {
        Membership existing = findMembershipOrThrow(id);
        enforceMemberOwnershipIfMember(existing);

        if (existing.getStatus() == MembershipStatus.PENDING || existing.getStatus() == MembershipStatus.CANCELLED
                || (existing.getStatus() == MembershipStatus.EXPIRED && existing.getStartDate() == null)) {
            throw new BadRequestException("Chỉ có thể gia hạn gói tập đã sử dụng và hết hạn.");
        }

        Member member = lockMemberOrCurrent(existing.getMember());
        if (!member.canUseGym()) {
            throw new BadRequestException("Hội viên đang bị khóa hoặc ngừng hoạt động, không thể gia hạn");
        }
        requireNoPendingOrder(member);

        Long targetPackageId = request != null && request.packageId() != null
                ? request.packageId()
                : existing.getGymPackage().getId();
        GymPackage pkg = findActivePackageOrThrow(targetPackageId);
        // A renewal can retain its own active legacy package, never switch into a different retired tier.
        if (!targetPackageId.equals(existing.getGymPackage().getId())) {
            requireCatalogPackage(pkg);
        }
        checkPrice(pkg, request == null ? null : request.expectedPrice());
        if (existing.isPtOnly() != (pkg.getCategory() == PackageCategory.PT_ONLY)) {
            throw new BadRequestException("Không thể gia hạn gói thường thành gói PT riêng hoặc ngược lại. Vui lòng đăng ký mới sau khi gói cũ hết hạn.");
        }
        LocalDate today = currentDate();
        requireNoActivePass(member, today);
        User creator = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);
        String notes = request != null ? request.notes() : null;

        Membership renewed = buildPendingMembership(member, pkg, existing, creator, notes);
        return MembershipResponse.from(membershipRepository.save(renewed), today);
    }

    private void requireNoActivePass(Member member, LocalDate today) {
        if (!membershipRepository.findUnexpiredActiveByMemberId(member.getId(), today).isEmpty()) {
            throw new ConflictException(ACTIVE_PASS_CONFLICT);
        }
    }

    // Keep the endpoint for older clients, but never quote a replacement for an active pass.
    @Transactional(readOnly = true)
    public MembershipResponse upgradeMembership(Long id, RenewMembershipRequest request) {
        enforceMemberOwnershipIfMember(findMembershipOrThrow(id));
        throw new ConflictException(UPGRADE_CONFLICT);
    }

    @Transactional
    public Optional<Membership> lockMembership(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return membershipRepository.findByIdForUpdate(id);
    }

    private void checkPrice(GymPackage pkg, BigDecimal expectedPrice) {
        if (expectedPrice != null && pkg.getPrice().compareTo(expectedPrice) != 0) {
            throw new ConflictException("Giá gói tập đã thay đổi. Vui lòng xem lại trước khi xác nhận.");
        }
    }

    private void requireNoPendingOrder(Member member) {
        expirePendingOrdersFor(member.getId());
        if (membershipRepository.existsByMemberIdAndStatus(member.getId(), MembershipStatus.PENDING)) {
            throw new ConflictException("Hội viên đang có một đăng ký chờ xác nhận hoặc thanh toán (PENDING)");
        }
    }

    @Transactional
    public MembershipResponse confirmOrder(Long id) {
        Membership order = lockMembershipOrThrow(id);
        enforceMemberOwnershipIfMember(order);
        LocalDateTime now = currentDateTime();
        if (!order.awaitingConfirmation() || order.orderExpiredAt(now)) {
            throw new ConflictException("Đơn đã được xử lý hoặc đã hết hạn xác nhận.");
        }
        if (!order.getMember().canUseGym()) {
            throw new BadRequestException("Hồ sơ hội viên không hoạt động.");
        }
        requireNoReceipt(order);
        requireActivationAllowed(order);
        order.setMemberConfirmedAt(now);
        order.setConfirmationRequired(false);
        order.setOrderExpiresAt(now.plusHours(ORDER_HOURS));
        return MembershipResponse.from(membershipRepository.save(order), now.toLocalDate());
    }

    private void requireNoReceipt(Membership order) {
        if (paymentRepository.countUnsettledReceipts(order.getId()) > 0) {
            throw new ConflictException("Đơn có giao dịch cần đối soát. Vui lòng liên hệ quản trị viên.");
        }
    }

    @Transactional
    public MembershipResponse closeReviewedOrder(Long id, CancelRequest request) {
        Membership order = lockMembershipOrThrow(id);
        if (SecurityUtils.getCurrentUserRole() != Role.ADMIN) throw new ForbiddenException("Chỉ quản trị viên được đóng đơn.");
        if (!StringUtils.hasText(request.reason()) || request.reason().trim().length() > 400) {
            throw new BadRequestException("Nhập lý do đóng đơn, tối đa 400 ký tự.");
        }
        if (order.getStatus() != MembershipStatus.PENDING || !order.orderExpiredAt(currentDateTime())
                || paymentRepository.countUnsettledReceipts(id) == 0
                || paymentRepository.existsByMembershipIdAndStatusIn(id, List.of(PaymentStatus.SUCCESS, PaymentStatus.REFUND_PENDING))) {
            throw new ConflictException("Chỉ đóng đơn quá hạn đang chờ đối soát, chưa thanh toán thành công hoặc lập phiếu hoàn.");
        }
        // Release only the expired registration. The receipt and audit trail remain open for reconciliation.
        closePendingPayments(id, PaymentStatus.EXPIRED, "Đơn quá hạn đã được đóng để đối soát riêng.");
        order.setStatus(MembershipStatus.CANCELLED);
        order.setCancelledAt(currentDateTime());
        order.setCancelReason("Đối soát riêng · Admin #" + SecurityUtils.getCurrentUserId() + " · " + request.reason().trim());
        return MembershipResponse.from(membershipRepository.save(order), currentDate());
    }

    private String requireReason(CancelRequest request) {
        if (request == null || !StringUtils.hasText(request.reason()) || request.reason().trim().length() > 400) {
            throw new BadRequestException("Cần nhập lý do, tối đa 400 ký tự.");
        }
        return request.reason().trim();
    }

    @Transactional
    public MembershipResponse requestCancellation(Long id, CancelRequest request) {
        Membership pass = lockMembershipOrThrow(id);
        enforceMemberOwnershipIfMember(pass);
        if (pass.getStatus() != MembershipStatus.ACTIVE || pass.getEndDate() == null || pass.getEndDate().isBefore(currentDate())) {
            throw new ConflictException("Gói không còn hiệu lực.");
        }
        requireNoUpgrade(pass);
        String reason = requireReason(request);
        if (pass.getCancellationRequestedAt() == null) {
            pass.setCancellationRequestedAt(currentDateTime());
            pass.setCancellationRequestReason(reason);
            activity.notifyAdmins("Yêu cầu hủy gói · " + pass.getMember().getMemberCode() + " · "
                    + pass.getPackageName() + " · Đăng ký #" + id + " · Xem trong Đăng ký gói");
        }
        return MembershipResponse.from(pass, currentDate());
    }

    private void requireAdminRequest(Membership pass) {
        if (SecurityUtils.getCurrentUserRole() != Role.ADMIN) {
            throw new ForbiddenException("Chỉ quản trị viên được xử lý yêu cầu hủy gói.");
        }
        if (pass.getStatus() != MembershipStatus.ACTIVE || pass.getCancellationRequestedAt() == null) {
            throw new ConflictException("Không có yêu cầu hủy đang chờ.");
        }
    }

    @Transactional
    public MembershipResponse rejectCancellation(Long id, CancelRequest request) {
        Membership pass = lockMembershipOrThrow(id);
        requireAdminRequest(pass);
        pass.setCancellationRequestedAt(null);
        pass.setCancellationRequestReason(null);
        activity.notifyUser(pass.getMember().getUser().getId(), "Từ chối hủy gói #" + id + " · " + requireReason(request));
        return MembershipResponse.from(pass, currentDate());
    }

    @Transactional
    public MembershipResponse freeze(Long id, int days) {
        Membership pass = lockMembershipOrThrow(id);
        LocalDate today = currentDate();
        if (!pass.isValidOn(today) || pass.getRefundStatus() != null || pass.getCancellationRequestedAt() != null || pass.getFrozenUntil() != null
                || pass.getDurationDays() == null || pass.getDurationDays() < 90 || days < 1 || days > 30) {
            throw new ConflictException("Chỉ bảo lưu gói từ 90 ngày đang sử dụng, một lần duy nhất, từ 1 đến 30 ngày.");
        }
        lockMemberOrCurrent(pass.getMember());
        LocalDate resume = today.plusDays(days);
        bookings.requireClearForPassChange(pass, resume.atStartOfDay());
        pass.setFrozenUntil(resume.minusDays(1));
        pass.setEndDate(pass.getEndDate().plusDays(days));
        activity.notifyUser(pass.getMember().getUser().getId(), "Bảo lưu gói #" + id + " · Tập lại từ " + resume
                + " · Hết hạn mới " + pass.getEndDate());
        return MembershipResponse.from(pass, today);
    }

    private void requireNoUpgrade(Membership pass) {
        if (membershipRepository.existsByRenewedFromIdAndUpgradeCreditIsNotNullAndStatus(pass.getId(), MembershipStatus.PENDING)) {
            throw new ConflictException("Vui lòng xử lý đơn nâng cấp trước khi hủy gói cũ.");
        }
    }

    @Transactional
    public MembershipResponse cancelMembership(Long id, CancelRequest request) {
        Membership membership = lockMembershipOrThrow(id);
        Role currentRole = SecurityUtils.getCurrentUserRole();
        if (currentRole == Role.MEMBER) {
            enforceMemberOwnershipIfMember(membership);
            if (membership.getStatus() != MembershipStatus.PENDING) {
                throw new ForbiddenException("Hội viên chỉ có thể tự hủy đăng ký đang ở trạng thái PENDING");
            }
        }

        LocalDate today = currentDate();
        if (membership.getStatus() == MembershipStatus.EXPIRED
                || membership.getStatus() == MembershipStatus.CANCELLED
                || (membership.getEndDate() != null && membership.getEndDate().isBefore(today))) {
            throw new BadRequestException("Không thể hủy gói tập đã hết hạn hoặc đã bị hủy");
        }

        String reason = request == null ? null : trimOrNull(request.reason());

        if (membership.getStatus() == MembershipStatus.PENDING) {
            requireNoReceipt(membership);
            if (membership.awaitingConfirmation() && currentRole == Role.MEMBER) {
                reason = "Hội viên từ chối đăng ký hộ";
            }
        }
        if (membership.getStatus() == MembershipStatus.ACTIVE) {
            requireAdminRequest(membership);
            requireNoUpgrade(membership);
            if (reason == null) reason = membership.getCancellationRequestReason();
        }
        String failureReason = "Gói đăng ký (Membership) đã bị hủy" + (reason == null ? "" : ": " + reason);
        closePendingPayments(id, PaymentStatus.FAILED, failureReason);

        if (membership.getStatus() == MembershipStatus.ACTIVE) {
            lockMemberOrCurrent(membership.getMember());
            bookings.requireClearForPassChange(membership, currentDateTime());
            if (paymentRepository.existsByMembershipIdAndStatusIn(id, List.of(PaymentStatus.REFUND_PENDING))) {
                throw new ConflictException("Giao dịch cũ chưa đối soát xong. Cần kiểm tra chứng từ trước khi hủy.");
            }
            activity.notifyUser(membership.getMember().getUser().getId(), "Đã duyệt hủy gói #" + id + ". Phí đã thanh toán không được hoàn lại.");
            bookings.releaseForCancelledPass(membership, currentDateTime());
        }
        membership.setStatus(MembershipStatus.CANCELLED);
        membership.setCancelledAt(currentDateTime());
        membership.setCancelReason(reason);

        Membership saved = membershipRepository.save(membership);
        return MembershipResponse.from(saved, today);
    }

    // Serialize settlement of older pending orders for the same member, even across different payments.
    String activationConflict(Membership order) {
        if (order.getUpgradeCredit() != null) return UPGRADE_CONFLICT;
        Member member = lockMemberOrCurrent(order.getMember());
        return membershipRepository.findUnexpiredActiveByMemberId(member.getId(), currentDate()).isEmpty()
                ? null : ACTIVE_PASS_CONFLICT;
    }

    private void requireActivationAllowed(Membership order) {
        String conflict = activationConflict(order);
        if (conflict != null) throw new ConflictException(conflict);
    }

    /**
     * Kích hoạt Membership sau khi giao dịch thanh toán được xác nhận hợp lệ.
     */
    @Transactional
    public Membership activateMembership(Long membershipId) {
        Membership membership = lockMembershipOrThrow(membershipId);
        if (membership.getStatus() == MembershipStatus.ACTIVE) {
            return membership;
        }
        if (membership.getStatus() != MembershipStatus.PENDING || membership.awaitingConfirmation()) {
            throw new BadRequestException("Chỉ có thể kích hoạt Membership đang ở trạng thái PENDING");
        }

        requireActivationAllowed(membership);
        LocalDate today = currentDate();
        int durationDays = membership.getDurationDays() != null ? membership.getDurationDays() : 0;
        membership.setStartDate(today);
        membership.setEndDate(today.plusDays(Math.max(durationDays - 1, 0)));
        membership.setStatus(MembershipStatus.ACTIVE);
        membership.setActivatedAt(currentDateTime());
        return membershipRepository.save(membership);
    }

    @Transactional
    public int expireOverdueMemberships() {
        return membershipRepository.expireOverdueMemberships(currentDate(), currentDateTime());
    }

    @Transactional
    public int expirePendingOrders() {
        return expirePendingOrdersFor(null);
    }

    private int expirePendingOrdersFor(Long memberId) {
        LocalDateTime now = currentDateTime();
        int count = 0;
        for (Long id : membershipRepository.findOverdueOrderIds(now, memberId)) {
            // Match the webhook's membership-before-payment lock order and recheck after waiting.
            Membership order = lockMembershipOrThrow(id);
            if (order.getStatus() != MembershipStatus.PENDING || !order.orderExpiredAt(now)
                    || paymentRepository.countUnsettledReceipts(id) > 0) continue;
            closePendingPayments(id, PaymentStatus.EXPIRED, "Đơn đăng ký đã hết hạn");
            order.setStatus(MembershipStatus.EXPIRED);
            count++;
        }
        return count;
    }

    private void closePendingPayments(Long membershipId, PaymentStatus status, String reason) {
        for (Payment payment : paymentRepository.findByMembershipIdAndStatusForUpdate(membershipId, PaymentStatus.PENDING)) {
            payment.setStatus(status);
            payment.setFailureReason(reason);
        }
    }

    private Membership buildPendingMembership(
            Member member,
            GymPackage pkg,
            Membership renewedFrom,
            User creator,
            String notes) {
        Membership m = new Membership();
        m.setMember(member);
        m.setGymPackage(pkg);
        m.setPackageName(pkg.getName());
        m.setAccessCategory(pkg.getCategory() == null ? PackageCategory.BASIC : pkg.getCategory());
        m.setPtOnly(pkg.getCategory() == PackageCategory.PT_ONLY);
        m.setPtSessionsIncluded(pkg.getPtSessionsIncluded());
        if (m.isPtOnly() && m.getPtSessionsIncluded() <= 0) {
            throw new BadRequestException("Gói PT riêng cần có ít nhất một buổi");
        }
        m.setDurationMonths(pkg.getDurationMonths());
        m.setDurationDays(pkg.getDurationDays());
        m.setPriceAtPurchase(pkg.getPrice());
        m.setRenewedFrom(renewedFrom);
        m.setCreatedBy(creator);
        m.setConfirmationRequired(SecurityUtils.getCurrentUserRole() != Role.MEMBER);
        m.setOrderExpiresAt(currentDateTime().plusHours(ORDER_HOURS));
        m.setNotes(trimOrNull(notes));
        return m;
    }

    private Member resolveAndLockTargetMember(Long requestedMemberId) {
        Member resolved = resolveTargetMember(requestedMemberId);
        return lockMemberOrCurrent(resolved);
    }

    private Member lockMemberOrCurrent(Member resolved) {
        if (resolved == null || resolved.getId() == null) {
            return resolved;
        }
        return memberRepository.findByIdForUpdate(resolved.getId()).orElse(resolved);
    }

    private Member resolveTargetMember(Long requestedMemberId) {
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            Member self = getCurrentMember();
            if (requestedMemberId != null && !requestedMemberId.equals(self.getId())) {
                throw new ForbiddenException("Không thể đăng ký gói tập cho hội viên khác");
            }
            return self;
        }
        if (requestedMemberId == null) {
            throw new BadRequestException("Vui lòng chọn hội viên (memberId)");
        }
        return memberRepository.findByIdWithUser(requestedMemberId)
                .orElseThrow(
                        () -> new ResourceNotFoundException("Không tìm thấy hội viên với id: " + requestedMemberId));
    }

    private Member getCurrentMember() {
        Long userId = SecurityUtils.getCurrentUserId();
        return memberRepository.findByUserIdWithUser(userId)
                .orElseThrow(
                        () -> new ResourceNotFoundException("Không tìm thấy hồ sơ hội viên cho tài khoản hiện tại"));
    }

    private void requireCatalogPackage(GymPackage pkg) {
        if (pkg.getCategory() == null || !PackageCategory.CATALOG.contains(pkg.getCategory())) {
            throw new BadRequestException("Gói cũ không còn mở bán mới");
        }
    }

    private GymPackage findActivePackageOrThrow(Long packageId) {
        GymPackage pkg = packageRepository.findByIdAndDeletedFalse(packageId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy gói tập với id: " + packageId));
        if (pkg.getStatus() != PackageStatus.ACTIVE) {
            throw new BadRequestException("Gói tập đã ngừng kinh doanh, không thể đăng ký mới");
        }
        return pkg;
    }

    private Membership findMembershipOrThrow(Long id) {
        return membershipRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đăng ký Membership với id: " + id));
    }

    private Membership lockMembershipOrThrow(Long id) {
        return membershipRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đăng ký Membership với id: " + id));
    }

    private LocalDate currentDate() {
        return LocalDate.now(clock);
    }

    private LocalDateTime currentDateTime() {
        return LocalDateTime.now(clock);
    }

    private void enforceMemberOwnershipIfMember(Membership membership) {
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            Long ownerUserId = membership.getMember().getUser().getId();
            if (!ownerUserId.equals(SecurityUtils.getCurrentUserId())) {
                throw new ForbiddenException("Bạn không có quyền truy cập Membership của hội viên khác");
            }
        }
    }

    private Pageable buildPageable(int page, int size, String sortBy, String sortDir) {
        String sortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(direction, sortField).and(Sort.by("id")));
    }
}
