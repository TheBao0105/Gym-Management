package com.gymmanagement.service;

import com.gymmanagement.dto.request.CancelMembershipRequest;
import com.gymmanagement.dto.request.CreateMembershipRequest;
import com.gymmanagement.dto.request.RenewMembershipRequest;
import com.gymmanagement.dto.response.MembershipResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.MemberStatus;
import com.gymmanagement.enums.MembershipStatus;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class MembershipService {

    public static final ZoneId DEFAULT_APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "startDate", "endDate", "status",
            "priceAtPurchase", "createdAt");

    private final MembershipRepository membershipRepository;
    private final MemberRepository memberRepository;
    private final PackageRepository packageRepository;
    private final PaymentRepository paymentRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    @Autowired
    public MembershipService(
            MembershipRepository membershipRepository,
            MemberRepository memberRepository,
            PackageRepository packageRepository,
            PaymentRepository paymentRepository,
            UserRepository userRepository,
            Clock clock) {
        this.membershipRepository = membershipRepository;
        this.memberRepository = memberRepository;
        this.packageRepository = packageRepository;
        this.paymentRepository = paymentRepository;
        this.userRepository = userRepository;
        this.clock = clock != null ? clock : Clock.system(DEFAULT_APP_ZONE);
    }

    public MembershipService(
            MembershipRepository membershipRepository,
            MemberRepository memberRepository,
            PackageRepository packageRepository,
            PaymentRepository paymentRepository,
            UserRepository userRepository) {
        this(membershipRepository, memberRepository, packageRepository, paymentRepository, userRepository,
                Clock.system(DEFAULT_APP_ZONE));
    }

    @Transactional(readOnly = true)
    public PageResponse<MembershipResponse> getMemberships(
            String keyword,
            Long memberId,
            MembershipStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        Pageable pageable = buildPageable(page, size, sortBy, sortDir);
        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim() : null;
        LocalDate today = currentDate();
        Page<MembershipResponse> result = membershipRepository
                .searchMemberships(normalizedKeyword, memberId, status, pageable)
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
                .searchMemberships(null, member.getId(), status, pageable)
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
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new BadRequestException("Hội viên đang bị khóa hoặc ngừng hoạt động, không thể đăng ký gói tập");
        }
        if (membershipRepository.existsByMemberIdAndStatus(member.getId(), MembershipStatus.PENDING)) {
            throw new ConflictException("Hội viên đang có một đăng ký gói tập chờ thanh toán (PENDING)");
        }
        LocalDate today = currentDate();
        List<Membership> unexpiredActive = membershipRepository.findUnexpiredActiveByMemberId(member.getId(), today);
        if (unexpiredActive != null && !unexpiredActive.isEmpty()) {
            throw new ConflictException(
                    "Hội viên đang có gói tập còn hiệu lực, vui lòng sử dụng chức năng gia hạn (renew)");
        }

        GymPackage pkg = findActivePackageOrThrow(request.packageId());
        User creator = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);

        Membership membership = buildPendingMembership(member, pkg, null, creator, request.notes());
        return MembershipResponse.from(membershipRepository.save(membership), today);
    }

    @Transactional
    public MembershipResponse renewMembership(Long id, RenewMembershipRequest request) {
        Membership existing = findMembershipOrThrow(id);
        enforceMemberOwnershipIfMember(existing);

        if (existing.getStatus() == MembershipStatus.PENDING || existing.getStatus() == MembershipStatus.CANCELLED) {
            throw new BadRequestException("Chỉ có thể gia hạn gói tập đang ACTIVE hoặc đã EXPIRED");
        }

        Member member = lockMemberOrCurrent(existing.getMember());
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new BadRequestException("Hội viên đang bị khóa hoặc ngừng hoạt động, không thể gia hạn");
        }
        if (membershipRepository.existsByMemberIdAndStatus(member.getId(), MembershipStatus.PENDING)) {
            throw new ConflictException("Hội viên đang có một đăng ký chờ thanh toán (PENDING)");
        }

        Long targetPackageId = request != null && request.packageId() != null
                ? request.packageId()
                : existing.getGymPackage().getId();
        GymPackage pkg = findActivePackageOrThrow(targetPackageId);
        User creator = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);
        String notes = request != null ? request.notes() : null;

        Membership renewed = buildPendingMembership(member, pkg, existing, creator, notes);
        return MembershipResponse.from(membershipRepository.save(renewed), currentDate());
    }

    @Transactional
    public Optional<Membership> lockMembership(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return membershipRepository.findByIdForUpdate(id);
    }

    @Transactional
    public MembershipResponse cancelMembership(Long id, CancelMembershipRequest request) {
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

        String reason = request != null && StringUtils.hasText(request.reason()) ? request.reason().trim() : null;

        if (paymentRepository != null) {
            List<Payment> pendingPayments = paymentRepository.findByMembershipIdAndStatusForUpdate(
                    membership.getId(), PaymentStatus.PENDING);
            if (pendingPayments != null && !pendingPayments.isEmpty()) {
                String failReason = reason != null
                        ? "Gói đăng ký (Membership) đã bị hủy: " + reason
                        : "Gói đăng ký (Membership) đã bị hủy";
                for (Payment p : pendingPayments) {
                    if (p.getStatus() == PaymentStatus.PENDING) {
                        p.setStatus(PaymentStatus.FAILED);
                        p.setFailureReason(failReason);
                        paymentRepository.save(p);
                    }
                }
            }
        }

        membership.setStatus(MembershipStatus.CANCELLED);
        membership.setCancelledAt(currentDateTime());
        membership.setCancelReason(reason);

        Membership saved = membershipRepository.save(membership);
        return MembershipResponse.from(saved, today);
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
        if (membership.getStatus() != MembershipStatus.PENDING) {
            throw new BadRequestException("Chỉ có thể kích hoạt Membership đang ở trạng thái PENDING");
        }

        LocalDate today = currentDate();
        LocalDate baseEndDate = null;

        Membership previous = membership.getRenewedFrom();
        if (previous != null && previous.getStatus() == MembershipStatus.ACTIVE
                && previous.getEndDate() != null && !previous.getEndDate().isBefore(today)) {
            baseEndDate = previous.getEndDate();
        }

        List<Membership> unexpiredActive = membershipRepository.findUnexpiredActiveByMemberId(
                membership.getMember().getId(), today);
        if (unexpiredActive != null) {
            for (Membership active : unexpiredActive) {
                if (!active.getId().equals(membership.getId())
                        && active.getEndDate() != null
                        && !active.getEndDate().isBefore(today)) {
                    if (baseEndDate == null || active.getEndDate().isAfter(baseEndDate)) {
                        baseEndDate = active.getEndDate();
                    }
                }
            }
        }

        int durationDays = membership.getDurationDays() != null ? membership.getDurationDays() : 0;
        LocalDate startDate = baseEndDate != null ? baseEndDate.plusDays(1) : today;
        LocalDate endDate = startDate.plusDays(Math.max(durationDays - 1, 0));

        membership.setStartDate(startDate);
        membership.setEndDate(endDate);
        membership.setStatus(MembershipStatus.ACTIVE);
        membership.setActivatedAt(currentDateTime());

        return membershipRepository.save(membership);
    }

    @Transactional(readOnly = true)
    public boolean hasValidMembership(Long memberId) {
        return !membershipRepository.findActiveByMemberId(memberId, currentDate()).isEmpty();
    }

    @Transactional
    public int expireOverdueMemberships() {
        return membershipRepository.expireOverdueMemberships(currentDate(), currentDateTime());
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
        m.setDurationMonths(pkg.getDurationMonths());
        m.setDurationDays(pkg.getDurationDays());
        m.setPriceAtPurchase(pkg.getPrice());
        m.setStatus(MembershipStatus.PENDING);
        m.setRenewedFrom(renewedFrom);
        m.setCreatedBy(creator);
        m.setNotes(StringUtils.hasText(notes) ? notes.trim() : null);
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
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(direction, sortField));
    }
}
