package com.gymmanagement.service.training;

import com.gymmanagement.dto.request.training.CheckInScanRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.training.CheckInResponse;
import com.gymmanagement.dto.response.training.MyQrResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.CheckIn;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.CheckInMethod;
import com.gymmanagement.enums.training.CheckInStatus;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.repository.training.CheckInRepository;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.service.TextNormalizer;
import com.gymmanagement.service.membership.MemberService;
import com.gymmanagement.service.membership.QrCodeService;
import lombok.RequiredArgsConstructor;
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
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static com.gymmanagement.service.membership.MemberService.QR_PREFIX;

@Service
@RequiredArgsConstructor
public class CheckInService {

    private static final int DUPLICATE_WINDOW_MINUTES = 5;
    private static final int ATTENDANCE_BATCH_SIZE = 1000;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "checkInTime", "checkOutTime", "status", "createdAt");

    private final CheckInRepository checkInRepository;
    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final QrCodeService qrCodeService;
    private final Clock clock;

    @Transactional
    public MyQrResponse getMyQr() {
        return memberQr(false);
    }

    @Transactional
    public MyQrResponse rotateMyQr() {
        return memberQr(true);
    }

    private MyQrResponse memberQr(boolean rotate) {
        Member member = currentMemberForQr(rotate);
        String payload = QR_PREFIX + member.getCheckinToken();
        String imageBase64 = qrCodeService.generateBase64DataUri(payload);
        return new MyQrResponse(member.getMemberCode(), payload, imageBase64, member.getCheckinTokenRotatedAt());
    }

    @Transactional
    public byte[] getMyQrImageBytes() {
        Member member = currentMemberForQr(false);
        return qrCodeService.generatePngBytes(QR_PREFIX + member.getCheckinToken());
    }

    @Transactional(readOnly = true)
    public CheckInResponse.ManualPreview manualPreview(String code) {
        String memberCode = code.trim();
        if (memberCode.isEmpty() || memberCode.length() > 20) {
            throw new BadRequestException("Mã hội viên phải có từ 1 đến 20 ký tự.");
        }
        Member member = memberRepository.findByMemberCodeWithUser(memberCode)
                .filter(m -> memberCode.equalsIgnoreCase(m.getMemberCode()))
                .orElseThrow(() -> new ResourceNotFoundException("Mã hội viên không hợp lệ"));
        return new CheckInResponse.ManualPreview(member.getId(), member.getMemberCode(),
                member.getUser().getFullName(), member.getUser().getAvatarUrl());
    }

    @Transactional
    public CheckInResponse scanCheckIn(CheckInScanRequest request) {
        String rawCode = request.code().trim();
        boolean hasQrPrefix = rawCode.regionMatches(true, 0, QR_PREFIX, 0, QR_PREFIX.length());
        CheckInMethod method = hasQrPrefix || request.method() == null ? CheckInMethod.QR : request.method();

        Member member = resolveAndLockMemberForCheckIn(rawCode, method, hasQrPrefix)
                .orElseThrow(() -> new ResourceNotFoundException("Mã QR hoặc mã hội viên không hợp lệ"));
        if (method == CheckInMethod.MANUAL && !member.getId().equals(request.verifiedMemberId())) {
            throw new BadRequestException("Cần đối chiếu đúng hội viên trước khi check-in thủ công.");
        }

        User staff = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);
        LocalDateTime now = currentDateTime();
        LocalDate today = now.toLocalDate();

        if (member.getUser().getStatus() != UserStatus.ACTIVE) {
            return saveDenied(member, null, null, method, staff, now, "Tài khoản hội viên đang bị khóa");
        }
        if (!member.canUseGym()) {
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
        activeMemberships = activeMemberships.stream().filter(pass -> !pass.frozenOn(today)).toList();
        if (activeMemberships.isEmpty()) {
            return saveDenied(member, null, null, method, staff, now, "Gói tập đang bảo lưu.");
        }
        Membership activeMembership = activeMemberships.stream().filter(m -> !m.isPtOnly()).findFirst()
                .orElse(activeMemberships.getFirst());

        if (!checkInRepository.findOpenCheckInsByMemberId(member.getId()).isEmpty()) {
            return saveDenied(member, activeMembership, null, method, staff, now,
                    "Hội viên đã check-in và chưa check-out");
        }
        if (checkInRepository.existsRecentSuccessfulCheckIn(member.getId(), now.minusMinutes(DUPLICATE_WINDOW_MINUTES))) {
            return saveDenied(member, activeMembership, null, method, staff, now,
                    "Phát hiện quét trùng trong vòng " + DUPLICATE_WINDOW_MINUTES + " phút");
        }

        if (!Schedule.openAt(now.toLocalTime())) {
            return saveDenied(member, activeMembership, null, method, staff, now, "Chỉ check-in từ 06:00 đến trước 22:00.");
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
            var lesson = linkedBooking.getSchedule();
            if (!lesson.getStartTime().toLocalDate().equals(today) || !lesson.getEndTime().isAfter(now)
                    || lesson.getStatus() != ScheduleStatus.SCHEDULED) {
                return saveDenied(member, activeMembership, linkedBooking, method, staff, now,
                        "Lịch đã đặt không đúng ngày, đã hủy hoặc đã hoàn thành");
            }
        }

        // A PT-only pass grants access only near the reserved session.
        Membership gymPass = activeMembership.isPtOnly() ? null : activeMembership;
        if (gymPass == null && linkedBooking == null) {
            linkedBooking = bookingRepository.ptOnDay(member.getId(), today.atStartOfDay(),
                    today.plusDays(1).atStartOfDay()).stream()
                    .filter(b -> b.getSchedule().getEndTime().isAfter(now)
                            && !b.getSchedule().getStartTime().isAfter(now.plusMinutes(30)))
                    .filter(b -> validReservedPass(b.getPtMembership(), member, today))
                    .findFirst().orElse(null);
        }
        Membership pt = linkedBooking == null ? null : linkedBooking.getPtMembership();
        if (linkedBooking != null && (linkedBooking.getSchedule().isPersonalTraining() != (pt != null)
                || (pt != null && !validReservedPass(pt, member, today)))) {
            return saveDenied(member, activeMembership, linkedBooking, method, staff, now,
                    "Buổi PT hoặc gói đã dùng để đặt không hợp lệ hôm nay");
        }
        if (pt != null && pt.isPtOnly() && linkedBooking.getSchedule().getStartTime().isAfter(now.plusMinutes(30))) {
            return saveDenied(member, pt, linkedBooking, method, staff, now, "Chỉ vào trước buổi PT tối đa 30 phút.");
        }
        if (linkedBooking != null && pt == null) {
            Membership group = linkedBooking.getGroupMembership();
            if (group != null) {
                gymPass = activeMemberships.stream()
                        .filter(pass -> !pass.isPtOnly() && pass.getId().equals(group.getId()))
                        .findFirst().orElse(null);
            }
            if (gymPass == null || !gymPass.permits(linkedBooking.getSchedule())) {
                return saveDenied(member, activeMembership, linkedBooking, method, staff, now,
                        "Gói tập không còn quyền tham gia lớp này.");
            }
        }
        if (gymPass == null && pt == null) {
            return saveDenied(member, activeMembership, linkedBooking, method, staff, now,
                    "Gói PT riêng cần lịch hợp lệ, chỉ vào trước giờ tập tối đa 30 phút.");
        }
        activeMembership = pt != null ? pt : gymPass;

        CheckIn checkIn = new CheckIn();
        checkIn.setMember(member);
        checkIn.setMembership(activeMembership);
        checkIn.setBooking(linkedBooking);
        checkIn.setCheckInTime(now);
        checkIn.setMethod(method);
        checkIn.setStatus(CheckInStatus.CHECKED_IN);
        checkIn.setProcessedBy(staff);

        return CheckInResponse.from(checkInRepository.save(checkIn));
    }

    public Map<Long, CheckInStatus> bookingAttendance(List<Booking> bookings) {
        LocalDateTime now = currentDateTime();
        List<Long> ids = bookings.stream()
                .filter(b -> b.getStatus() != BookingStatus.CANCELLED && !b.getSchedule().getStartTime().isAfter(now))
                .map(Booking::getId).toList();
        // A trainer's monthly roster can exceed SQL Server's parameter limit.
        Map<Long, CheckInStatus> attended = new HashMap<>();
        for (int i = 0; i < ids.size(); i += ATTENDANCE_BATCH_SIZE) {
            var batch = ids.subList(i, Math.min(i + ATTENDANCE_BATCH_SIZE, ids.size()));
            for (var visit : checkInRepository.findAttendance(batch, now)) {
                attended.put(visit.bookingId(), visit.checkedOut() ? CheckInStatus.CHECKED_OUT : CheckInStatus.CHECKED_IN);
            }
        }
        return attended;
    }

    public void verifyPtReport(Booking booking, BookingStatus outcome) {
        if (outcome == BookingStatus.NO_SHOW) {
            requireNoConfirmedVisit(booking);
        } else if (!bookingAttendance(List.of(booking)).containsKey(booking.getId())) {
            throw new ConflictException("Hội viên cần check-in hợp lệ trong ca tập trước khi PT xác nhận đã dạy.");
        }
    }

    private void requireNoConfirmedVisit(Booking booking) {
        if (booking.getWorkoutVisitId() != null) {
            throw new ConflictException("Buổi tập đã gắn với lượt vào phòng, không thể ghi vắng.");
        }
    }

    public CheckInStatus verifyAttendance(Booking booking, BookingStatus outcome) {
        if (outcome == BookingStatus.NO_SHOW) requireNoConfirmedVisit(booking);
        var attendance = bookingAttendance(List.of(booking)).get(booking.getId());
        if (outcome == BookingStatus.COMPLETED && attendance != CheckInStatus.CHECKED_OUT) {
            throw new ConflictException("Hội viên cần check-in hợp lệ trong ca tập và check-out thành công trước khi xác nhận hoàn thành.");
        }
        return attendance;
    }

    public void confirmPtVisit(Booking booking) {
        if (booking.getWorkoutVisitId() == null) {
            throw new ConflictException("Chưa có lượt check-out cho buổi PT.");
        }
        CheckIn visit = lockVisit(booking.getWorkoutVisitId());
        if (visit.getStatus() != CheckInStatus.CHECKED_OUT || visit.getCheckOutTime() == null
                || visit.getCheckOutTime().isBefore(booking.getSchedule().getEndTime())) {
            throw new ConflictException("Cần check-out sau khi kết thúc buổi PT.");
        }
        // A mixed visit or a legacy visit may already have a staff signature.
        if (visit.getWorkoutConfirmedAt() == null) {
            visit.setWorkoutConfirmedBy(SecurityUtils.getCurrentUserId());
            visit.setWorkoutConfirmedAt(currentDateTime());
        }
    }

    void requireCheckedOut(Long memberId) {
        if (!checkInRepository.findOpenCheckInsByMemberId(memberId).isEmpty()) {
            throw new ConflictException("Hội viên cần check-out trước khi thay đổi gói.");
        }
    }

    @Transactional(readOnly = true)
    public List<CheckInResponse.Session> sessions(Long id) {
        CheckIn visit = checkInRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lượt check-in"));
        return finishedBookings(visit, currentDateTime()).stream()
                .map(s -> new CheckInResponse.Session(s.id(), s.title(), s.startTime(), s.endTime())).toList();
    }

    private List<BookingRepository.VisitSession> finishedBookings(CheckIn visit, LocalDateTime now) {
        if (visit.getWorkoutConfirmedAt() != null || visit.getStatus() != CheckInStatus.CHECKED_IN
                || visit.getCheckOutTime() != null || visit.getCheckInTime().isAfter(now)) {
            throw new ConflictException("Lượt tập đã xác nhận hoặc không còn mở.");
        }
        LocalDateTime arrival = visit.getCheckInTime();
        Long linked = visit.getBooking() == null ? null : visit.getBooking().getId();
        return bookingRepository.finishedDuringVisit(visit.getMember().getId(), linked,
                arrival.toLocalDate().atStartOfDay(), arrival, now);
    }

    @Transactional
    public CheckInResponse confirmWorkout(Long id, List<Long> bookingIds) {
        CheckIn visit = lockVisit(id);
        LocalDateTime now = currentDateTime();
        var eligible = finishedBookings(visit, now);
        if (bookingIds.size() > eligible.size()
                || bookingIds.stream().distinct().count() != bookingIds.size()
                || !eligible.stream().map(BookingRepository.VisitSession::id).toList().containsAll(bookingIds)) {
            throw new BadRequestException("Buổi tập không thuộc lượt check-in hoặc chưa kết thúc.");
        }
        if (bookingIds.isEmpty() && (visit.getBooking() != null || visit.getMembership() == null
                || visit.getMembership().isPtOnly())) {
            throw new BadRequestException("Cần chọn buổi tập đã đặt và đã kết thúc.");
        }
        for (Long bookingId : bookingIds.stream().sorted().toList()) {
            Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đặt lịch"));
            if (booking.getSchedule().isPersonalTraining() || booking.getStatus() != BookingStatus.BOOKED
                    || booking.getWorkoutVisitId() != null
                    || booking.getPtReport() != null) {
                throw new ConflictException("Trạng thái buổi tập đã thay đổi.");
            }
            booking.setWorkoutVisitId(id);
        }
        visit.setWorkoutConfirmedBy(SecurityUtils.getCurrentUserId());
        visit.setWorkoutConfirmedAt(now);
        return CheckInResponse.from(visit);
    }

    private CheckIn lockVisit(Long id) {
        return checkInRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lượt Check-in với id: " + id));
    }

    @Transactional
    public int closeMissedCheckouts() {
        // A missed exit is not proof of attendance. Never finalize a booking or invent a departure time.
        return checkInRepository.closeMissedCheckouts(LocalDate.now(clock).atStartOfDay());
    }

    @Transactional
    public CheckInResponse checkOut(Long id, LocalTime missedExitTime, boolean exitOnly) {
        CheckIn checkIn = lockVisit(id);
        LocalDateTime departure = departureTime(checkIn, missedExitTime);
        if (checkIn.getWorkoutConfirmedAt() != null) {
            if (departure.isBefore(checkIn.getWorkoutConfirmedAt())) {
                throw new ConflictException("Thời điểm check-out phải sau thời điểm xác nhận.");
            }
            for (Booking booking : bookingRepository.findByWorkoutVisitIdOrderById(id)) {
                if (!booking.getSchedule().isPersonalTraining() && booking.getStatus() == BookingStatus.BOOKED) {
                    booking.setStatus(BookingStatus.COMPLETED);
                }
            }
        }
        var pending = missedExitTime == null ? linkPtSessions(id, departure, exitOnly)
                : List.<CheckInResponse.PtSession>of();
        checkIn.setCheckOutTime(departure);
        checkIn.setStatus(CheckInStatus.CHECKED_OUT);
        return CheckInResponse.from(checkInRepository.save(checkIn), pending);
    }

    // A checkout links a PT visit, but staff must still confirm each reported booking separately.
    private List<CheckInResponse.PtSession> linkPtSessions(Long id, LocalDateTime departure, boolean exitOnly) {
        var pending = checkInRepository.pendingPtSessions(List.of(id), departure);
        if (exitOnly) {
            if (pending.stream().anyMatch(s -> s.report() == BookingStatus.COMPLETED)) {
                throw new ConflictException("PT đã xác nhận đã dạy. Vui lòng tải lại và chọn Check-out.");
            }
            return List.of();
        }
        for (var session : pending) {
            Booking booking = bookingRepository.findByIdForUpdate(session.bookingId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đặt lịch"));
            if (booking.getStatus() != BookingStatus.BOOKED || booking.getPtReport() == BookingStatus.NO_SHOW
                    || (booking.getWorkoutVisitId() != null && !id.equals(booking.getWorkoutVisitId()))) {
                throw new ConflictException("Trạng thái buổi PT đã thay đổi. Vui lòng tải lại.");
            }
            booking.setWorkoutVisitId(id);
        }
        return pending;
    }

    private LocalDateTime departureTime(CheckIn visit, LocalTime missedExitTime) {
        if (visit.getCheckOutTime() == null && visit.getStatus() == CheckInStatus.CHECKED_IN && missedExitTime == null) {
            return currentDateTime();
        }
        // A confirmed class must remain reconcilable after midnight, without allowing a new workout claim.
        if (visit.getStatus() != CheckInStatus.AUTO_CLOSED || visit.getWorkoutConfirmedAt() == null || missedExitTime == null) {
            throw new BadRequestException("Không thể ghi nhận giờ ra cho lượt check-in này.");
        }
        LocalDateTime departure = visit.getCheckInTime().toLocalDate().atTime(missedExitTime);
        if (!departure.isAfter(visit.getCheckInTime()) || departure.isAfter(currentDateTime())) {
            throw new BadRequestException("Giờ ra phải sau giờ vào và không được ở tương lai.");
        }
        return departure;
    }

    @Transactional(readOnly = true)
    public PageResponse<CheckInResponse> getHistory(
            String keyword,
            Long memberId,
            CheckInStatus status,
            boolean successfulOnly,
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
        Sort sort = Sort.by(direction, sortField);
        if (!"id".equals(sortField)) {
            sort = sort.and(Sort.by(direction, "id"));
        }
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), sort);

        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        Page<CheckIn> visits = checkInRepository.searchCheckIns(normalizedKeyword, effectiveMemberId, status,
                successfulOnly, fromTime, toTime, pageable);
        if (visits.isEmpty() || SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            return PageResponse.from(visits.map(CheckInResponse::from));
        }
        var ids = visits.stream().map(CheckIn::getId).toList();
        var sessions = checkInRepository.pendingPtSessions(ids, currentDateTime()).stream()
                .collect(Collectors.groupingBy(CheckInResponse.PtSession::visitId));
        return PageResponse.from(visits.map(visit ->
                CheckInResponse.from(visit, sessions.getOrDefault(visit.getId(), List.of()))));
    }

    private Member currentMemberForQr(boolean rotate) {
        // Lock on the first read so simultaneous requests cannot initialize different tokens.
        Member member = memberRepository.findByUserIdForUpdate(SecurityUtils.getCurrentUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ hội viên cho tài khoản hiện tại"));
        if (rotate || !StringUtils.hasText(member.getCheckinToken())) {
            member.setCheckinToken(MemberService.generateCheckinToken(memberRepository, null));
            member.setCheckinTokenRotatedAt(currentDateTime());
            memberRepository.save(member);
        }
        return member;
    }

    private Optional<Member> resolveAndLockMemberForCheckIn(String rawCode, CheckInMethod method, boolean hasQrPrefix) {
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
        return memberRepository.findIdByMemberCodeIgnoreCase(memberCode)
                .flatMap(memberRepository::findByIdForUpdate)
                .filter(m -> memberCode.equalsIgnoreCase(m.getMemberCode()));
    }

    private Optional<Member> lockByCheckinToken(String token) {
        return memberRepository.findIdByCheckinToken(token)
                .flatMap(memberRepository::findByIdForUpdate)
                .filter(m -> token.equals(m.getCheckinToken()));
    }

    private static boolean validReservedPass(Membership pass, Member member, LocalDate today) {
        // The booking already reserved a session, including the last one on a pass.
        return pass != null && member.getId().equals(pass.getMember().getId())
                && pass.getPtSessionsIncluded() > 0 && pass.isValidOn(today);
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
        return CheckInResponse.from(checkInRepository.save(denied));
    }

    private Member getCurrentMember() {
        Long userId = SecurityUtils.getCurrentUserId();
        return memberRepository.findByUserIdWithUser(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ hội viên cho tài khoản hiện tại"));
    }
}
