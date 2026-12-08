package com.gymmanagement.service;

import com.gymmanagement.dto.request.CheckInScanRequest;
import com.gymmanagement.dto.response.CheckInResponse;
import com.gymmanagement.dto.response.MyQrResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.entity.*;
import com.gymmanagement.enums.*;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.*;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class CheckInService {

    public static final ZoneId DEFAULT_APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final String QR_PREFIX = "GYM_QR:";
    private static final int DUPLICATE_WINDOW_MINUTES = 5;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "checkInTime", "checkOutTime", "status", "createdAt");

    private final CheckInRepository checkInRepository;
    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final QrCodeService qrCodeService;
    private final Clock clock;

    @Autowired
    public CheckInService(
            CheckInRepository checkInRepository,
            MemberRepository memberRepository,
            MembershipRepository membershipRepository,
            BookingRepository bookingRepository,
            UserRepository userRepository,
            QrCodeService qrCodeService,
            Clock clock
    ) {
        this.checkInRepository = checkInRepository;
        this.memberRepository = memberRepository;
        this.membershipRepository = membershipRepository;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.qrCodeService = qrCodeService;
        this.clock = clock != null ? clock : Clock.system(DEFAULT_APP_ZONE);
    }

    public CheckInService(
            CheckInRepository checkInRepository,
            MemberRepository memberRepository,
            MembershipRepository membershipRepository,
            BookingRepository bookingRepository,
            UserRepository userRepository,
            QrCodeService qrCodeService
    ) {
        this(checkInRepository, memberRepository, membershipRepository, bookingRepository, userRepository,
                qrCodeService, Clock.system(DEFAULT_APP_ZONE));
    }

    @Transactional
    public MyQrResponse getMyQr() {
        Member member = ensureMemberCheckinToken(getCurrentMember());
        String payload = QR_PREFIX + member.getCheckinToken();
        String imageBase64 = qrCodeService.generateBase64DataUri(payload);
        return new MyQrResponse(member.getMemberCode(), payload, imageBase64, member.getCheckinTokenRotatedAt());
    }

    @Transactional
    public MyQrResponse rotateMyQr() {
        Member current = getCurrentMember();
        Member member = memberRepository.findByIdForUpdate(current.getId()).orElse(current);
        member.setCheckinToken(generateUniqueCheckinToken());
        member.setCheckinTokenRotatedAt(currentDateTime());
        memberRepository.save(member);

        String payload = QR_PREFIX + member.getCheckinToken();
        String imageBase64 = qrCodeService.generateBase64DataUri(payload);
        return new MyQrResponse(member.getMemberCode(), payload, imageBase64, member.getCheckinTokenRotatedAt());
    }

    @Transactional
    public byte[] getMyQrImageBytes() {
        Member member = ensureMemberCheckinToken(getCurrentMember());
        return qrCodeService.generatePngBytes(QR_PREFIX + member.getCheckinToken());
    }

    @Transactional
    public CheckInResponse scanCheckIn(CheckInScanRequest request) {
        String rawCode = request.code().trim();
        boolean hasQrPrefix = rawCode.regionMatches(true, 0, QR_PREFIX, 0, QR_PREFIX.length());
        CheckInMethod method = hasQrPrefix
                ? CheckInMethod.QR
                : (request.method() != null ? request.method() : CheckInMethod.QR);

        Member member = resolveAndLockMemberForCheckIn(rawCode, method)
                .orElseThrow(() -> new ResourceNotFoundException("Mã QR hoặc mã hội viên không hợp lệ"));

        User staff = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);
        LocalDate today = currentDate();
        LocalDateTime now = currentDateTime();

        if (member.getUser().getStatus() != UserStatus.ACTIVE) {
            return saveDenied(member, null, null, method, staff, now, "Tài khoản hội viên đang bị khóa");
        }
        if (member.getStatus() != MemberStatus.ACTIVE) {
            return saveDenied(member, null, null, method, staff, now,
                    "Hồ sơ hội viên đang ở trạng thái " + member.getStatus());
        }

        List<Membership> activeMemberships = membershipRepository.findActiveByMemberId(member.getId(), today);
        if (activeMemberships.isEmpty()) {
            List<Membership> futureMemberships = membershipRepository.findUnexpiredActiveByMemberId(member.getId(), today);
            if (futureMemberships != null && !futureMemberships.isEmpty()) {
                Membership upcoming = futureMemberships.getLast();
                return saveDenied(member, upcoming, null, method, staff, now,
                        "Gói tập của hội viên chưa đến ngày bắt đầu hiệu lực (" + upcoming.getStartDate() + ")");
            }
            return saveDenied(member, null, null, method, staff, now,
                    "Hội viên chưa có gói tập (Membership) hoặc gói tập đã hết hạn");
        }
        Membership activeMembership = activeMemberships.getFirst();

        if (!checkInRepository.findOpenCheckInsByMemberId(member.getId()).isEmpty()) {
            return saveDenied(member, activeMembership, null, method, staff, now,
                    "Hội viên đã check-in và chưa check-out");
        }
        if (checkInRepository.existsRecentSuccessfulCheckIn(member.getId(), now.minusMinutes(DUPLICATE_WINDOW_MINUTES))) {
            return saveDenied(member, activeMembership, null, method, staff, now,
                    "Phát hiện quét trùng trong vòng " + DUPLICATE_WINDOW_MINUTES + " phút");
        }

        Booking linkedBooking = null;
        if (request.bookingId() != null) {
            linkedBooking = bookingRepository.findByIdWithDetails(request.bookingId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đặt lịch với id: " + request.bookingId()));
            if (!linkedBooking.getMember().getId().equals(member.getId())) {
                return saveDenied(member, activeMembership, null, method, staff, now,
                        "Đặt lịch không thuộc về hội viên này");
            }
            if (linkedBooking.getStatus() != BookingStatus.BOOKED) {
                return saveDenied(member, activeMembership, linkedBooking, method, staff, now,
                        "Đặt lịch không ở trạng thái BOOKED");
            }
        }

        CheckIn checkIn = new CheckIn();
        checkIn.setMember(member);
        checkIn.setMembership(activeMembership);
        checkIn.setBooking(linkedBooking);
        checkIn.setCheckInTime(now);
        checkIn.setMethod(method);
        checkIn.setStatus(CheckInStatus.CHECKED_IN);
        checkIn.setProcessedBy(staff);

        return toResponse(checkInRepository.save(checkIn));
    }

    @Transactional
    public CheckInResponse checkOut(Long id) {
        CheckIn checkIn = checkInRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lượt Check-in với id: " + id));
        if (checkIn.getStatus() != CheckInStatus.CHECKED_IN || checkIn.getCheckOutTime() != null) {
            throw new BadRequestException("Lượt Check-in này không ở trạng thái đang tập để Check-out");
        }

        checkIn.setCheckOutTime(currentDateTime());
        checkIn.setStatus(CheckInStatus.CHECKED_OUT);
        return toResponse(checkInRepository.save(checkIn));
    }

    @Transactional(readOnly = true)
    public PageResponse<CheckInResponse> getHistory(
            String keyword,
            Long memberId,
            CheckInStatus status,
            LocalDateTime fromTime,
            LocalDateTime toTime,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        Long effectiveMemberId = memberId;
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            effectiveMemberId = getCurrentMember().getId();
        }

        String sortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "checkInTime";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(direction, sortField));

        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim() : null;
        Page<CheckInResponse> result = checkInRepository
                .searchCheckIns(normalizedKeyword, effectiveMemberId, status, fromTime, toTime, pageable)
                .map(this::toResponse);
        return PageResponse.from(result);
    }

    private Member ensureMemberCheckinToken(Member member) {
        if (StringUtils.hasText(member.getCheckinToken())) {
            return member;
        }
        Member locked = member.getId() != null
                ? memberRepository.findByIdForUpdate(member.getId()).orElse(member)
                : member;
        if (!StringUtils.hasText(locked.getCheckinToken())) {
            locked.setCheckinToken(generateUniqueCheckinToken());
            locked.setCheckinTokenRotatedAt(currentDateTime());
            return memberRepository.save(locked);
        }
        return locked;
    }

    private Optional<Member> resolveAndLockMemberForCheckIn(String rawCode, CheckInMethod method) {
        boolean hasQrPrefix = rawCode.regionMatches(true, 0, QR_PREFIX, 0, QR_PREFIX.length());
        if (hasQrPrefix) {
            String token = rawCode.substring(QR_PREFIX.length()).trim();
            return token.isEmpty() ? Optional.empty() : lockByCheckinToken(token);
        }

        if (method == CheckInMethod.MANUAL) {
            return lockByMemberCode(rawCode);
        }

        return lockByCheckinToken(rawCode);
    }

    private Optional<Member> lockByMemberCode(String memberCode) {
        if (!StringUtils.hasText(memberCode)) {
            return Optional.empty();
        }
        Optional<Long> idOpt = memberRepository.findIdByMemberCodeIgnoreCase(memberCode);
        if (idOpt.isPresent()) {
            return memberRepository.findByIdForUpdate(idOpt.get());
        }
        Optional<Member> unlocked = memberRepository.findByMemberCodeWithUser(memberCode);
        if (unlocked.isPresent() && unlocked.get().getId() != null) {
            return Optional.of(memberRepository.findByIdForUpdate(unlocked.get().getId()).orElse(unlocked.get()));
        }
        return unlocked;
    }

    private Optional<Member> lockByCheckinToken(String token) {
        if (!StringUtils.hasText(token)) {
            return Optional.empty();
        }
        Optional<Long> idOpt = memberRepository.findIdByCheckinToken(token);
        if (idOpt.isPresent()) {
            return memberRepository.findByIdForUpdate(idOpt.get())
                    .filter(m -> token.equals(m.getCheckinToken()));
        }
        Optional<Member> unlocked = memberRepository.findByCheckinTokenWithUser(token);
        if (unlocked.isPresent() && unlocked.get().getId() != null) {
            return Optional.of(memberRepository.findByIdForUpdate(unlocked.get().getId()).orElse(unlocked.get()))
                    .filter(m -> token.equals(m.getCheckinToken()));
        }
        return unlocked.filter(m -> token.equals(m.getCheckinToken()));
    }

    private LocalDate currentDate() {
        return LocalDate.now(clock);
    }

    private LocalDateTime currentDateTime() {
        return LocalDateTime.now(clock);
    }

    private CheckInResponse saveDenied(
            Member member,
            Membership membership,
            Booking booking,
            CheckInMethod method,
            User staff,
            LocalDateTime now,
            String reason
    ) {
        CheckIn denied = new CheckIn();
        denied.setMember(member);
        denied.setMembership(membership);
        denied.setBooking(booking);
        denied.setCheckInTime(now);
        denied.setMethod(method);
        denied.setStatus(CheckInStatus.DENIED);
        denied.setDenialReason(reason);
        denied.setProcessedBy(staff);
        return toResponse(checkInRepository.save(denied));
    }

    private Member getCurrentMember() {
        Long userId = SecurityUtils.getCurrentUserId();
        return memberRepository.findByUserIdWithUser(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ hội viên cho tài khoản hiện tại"));
    }

    private String generateUniqueCheckinToken() {
        String token;
        do {
            byte[] bytes = new byte[32];
            SECURE_RANDOM.nextBytes(bytes);
            token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        } while (memberRepository.existsByCheckinToken(token));
        return token;
    }

    private CheckInResponse toResponse(CheckIn c) {
        Member m = c.getMember();
        Membership ms = c.getMembership();
        return new CheckInResponse(
                c.getId(),
                m.getId(),
                m.getMemberCode(),
                m.getUser().getFullName(),
                ms != null ? ms.getId() : null,
                ms != null ? ms.getPackageName() : null,
                c.getBooking() != null ? c.getBooking().getId() : null,
                c.getCheckInTime(),
                c.getCheckOutTime(),
                c.getMethod().name(),
                c.getStatus().name(),
                c.getStatus() != CheckInStatus.DENIED,
                c.getDenialReason(),
                c.getCreatedAt()
        );
    }
}
