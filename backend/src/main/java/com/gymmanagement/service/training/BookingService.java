package com.gymmanagement.service.training;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.training.CreateBookingRequest;
import com.gymmanagement.dto.request.training.UpdateBookingStatusRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.training.BookingResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.service.TextNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import static com.gymmanagement.service.TextNormalizer.trimOrNull;

@Service
@RequiredArgsConstructor
public class BookingService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "bookingCode", "status", "createdAt");

    private final BookingRepository bookingRepository;
    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;
    private final PaymentRepository paymentRepository;
    private final ScheduleRepository scheduleRepository;
    private final UserRepository userRepository;
    private final ActivityService activity;
    private final CheckInService checkIns;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> getBookings(
            String keyword,
            Long memberId,
            Long scheduleId,
            BookingStatus status,
            boolean awaitingAttendance,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        Pageable pageable = buildPageable(page, size, sortBy, sortDir);
        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        LocalDateTime now = LocalDateTime.now(clock);
        return responses(bookingRepository.searchFiltered(normalizedKeyword, memberId, scheduleId, status,
                awaitingAttendance ? now : null, pageable));
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> getMyBookings(
            BookingStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        Member member = getCurrentMember();
        Pageable pageable = buildPageable(page, size, sortBy, sortDir);
        return responses(bookingRepository.searchBookings(null, member.getId(), null, status, pageable));
    }

    private PageResponse<BookingResponse> responses(Page<Booking> page) {
        var attendance = checkIns.bookingAttendance(page.getContent());
        var now = LocalDateTime.now(clock);
        return PageResponse.from(page.map(b -> BookingResponse.from(b, now, attendance.get(b.getId()))));
    }

    @Transactional(readOnly = true)
    public BookingResponse getBookingById(Long id) {
        Booking booking = findBookingOrThrow(id);
        enforceMemberOwnershipIfMember(booking);
        var attendance = checkIns.bookingAttendance(List.of(booking)).get(id);
        return BookingResponse.from(booking, LocalDateTime.now(clock), attendance);
    }

    private record Reservation(Member member, Schedule schedule, Membership pass, LocalDateTime bookedAt) {}

    private Reservation validateReservation(CreateBookingRequest request) {
        Member member = lockTargetMember(request.memberId());
        if (!member.canUseGym()) {
            throw new BadRequestException("Hội viên đang bị khóa hoặc ngừng hoạt động, không thể đặt lịch");
        }

        List<Membership> activeMemberships = membershipRepository.findUnexpiredActiveByMemberId(member.getId(),
                LocalDate.now(clock));
        if (request.membershipId() != null) {
            activeMemberships = activeMemberships.stream()
                    .filter(pass -> request.membershipId().equals(pass.getId())).toList();
            if (activeMemberships.isEmpty()) {
                throw new BadRequestException("Gói đã chọn không thuộc hội viên hoặc không còn hiệu lực");
            }
        }
        if (activeMemberships.isEmpty()) {
            throw new BadRequestException("Hội viên chưa có gói tập (Membership) đang hoạt động hoặc đã hết hạn");
        }

        // Khóa dòng Schedule (PESSIMISTIC_WRITE) để chống đặt vượt sức chứa khi nhiều
        // người đặt đồng thời
        Schedule schedule = scheduleRepository.findByIdForUpdate(request.scheduleId())
                .orElseThrow(
                        () -> new ResourceNotFoundException("Không tìm thấy lịch tập với id: " + request.scheduleId()));

        if (schedule.getStatus() != ScheduleStatus.SCHEDULED) {
            throw new BadRequestException("Lịch tập không ở trạng thái mở đặt lịch (" + schedule.getStatus() + ")");
        }
        LocalDateTime bookedAt = LocalDateTime.now(clock);
        if (!schedule.getStartTime().isAfter(bookedAt)) {
            throw new BadRequestException("Không thể đặt lịch tập đã bắt đầu hoặc đã qua");
        }

        if (!Schedule.withinHours(schedule.getStartTime(), schedule.getEndTime())) {
            throw new BadRequestException("Lịch nằm ngoài giờ hoạt động 06:00–22:00.");
        }
        Membership bookedPass = selectBookingPass(activeMemberships, schedule);

        if (bookingRepository.existsActiveBookingForMemberAndSchedule(member.getId(), schedule.getId())) {
            throw new ConflictException("Hội viên đã đặt lịch tập này rồi");
        }
        if (bookingRepository.existsOverlappingTimeBookingForMember(member.getId(), schedule.getStartTime(),
                schedule.getEndTime())) {
            throw new ConflictException("Hội viên đã có lịch tập khác trùng khung giờ này");
        }
        return new Reservation(member, schedule, bookedPass, bookedAt);
    }

    @Transactional
    public void joinWaitlist(CreateBookingRequest request) {
        Reservation reservation = validateReservation(request);
        Schedule slot = reservation.schedule();
        if (slot.isPersonalTraining() || slot.getBookedCount() < slot.getCapacity()) {
            throw new ConflictException("Chỉ nhận chờ cho lớp nhóm đã đủ chỗ. Vui lòng tải lại lịch.");
        }
        activity.waitForClass(slot.getId(), reservation.member().getId());
    }

    @Transactional
    public BookingResponse createBooking(CreateBookingRequest request) {
        Reservation reservation = validateReservation(request);
        Member member = reservation.member();
        Schedule schedule = reservation.schedule();
        Membership bookedPass = reservation.pass();
        LocalDateTime bookedAt = reservation.bookedAt();
        if (schedule.getBookedCount() >= schedule.getCapacity()) {
            throw new ConflictException("Lịch tập đã hết chỗ");
        }

        Booking booking = new Booking();
        booking.setBookingCode(generateUniqueBookingCode());
        booking.setMember(member);
        booking.setSchedule(schedule);
        if (schedule.isPersonalTraining()) {
            booking.setPtMembership(bookedPass);
            var trainer = schedule.getTrainer();
            booking.setPtTrainerId(trainer.getId());
            booking.setPtSessionRate(trainer.getSessionRate());
            booking.setPtNoShowRate(trainer.getNoShowPercent());
        } else {
            booking.setGroupMembership(bookedPass);
        }
        schedule.setBookedCount(schedule.getBookedCount() + 1);
        scheduleRepository.save(schedule);

        User creator = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);

        booking.setNotes(trimOrNull(request.notes()));
        booking.setCreatedBy(creator);
        booking.setCreatedAt(bookedAt);

        Booking saved = bookingRepository.save(booking);
        activity.lesson(schedule, "Đã đặt", member.getUser().getId());
        return BookingResponse.from(saved, bookedAt, null);
    }

    private Membership selectBookingPass(List<Membership> passes, Schedule schedule) {
        LocalDate day = schedule.getStartTime().toLocalDate();
        boolean pt = schedule.isPersonalTraining();
        var eligible = passes.stream()
                .filter(m -> m.isValidOn(day) && m.permits(schedule) && (!pt || m.getPtSessionsRemaining() > 0))
                .sorted(Comparator.comparing(Membership::getEndDate).thenComparing(Membership::getId))
                .toList();
        if (eligible.isEmpty()) {
            throw new BadRequestException(pt
                    ? "Không còn lượt PT hợp lệ vào ngày tập hoặc hạng gói không hỗ trợ phòng và HLV này."
                    : "Gói tập (Membership) của hội viên không có hiệu lực vào ngày diễn ra lịch tập hoặc không hỗ trợ lớp và phòng này");
        }
        if (!pt) return eligible.getFirst();
        if (schedule.getTrainer() == null || !schedule.getTrainer().canTakePersonalBookings()) {
            throw new ConflictException("HLV chưa có tài khoản PT hoạt động hoặc chưa được thiết lập đơn giá.");
        }
        return eligible.stream().filter(m -> paymentRepository.hasConfirmedPayment(m.getId()))
                .findFirst().orElseThrow(() -> new ConflictException("Gói PT chưa xác minh được thanh toán. Chưa trừ lượt."));
    }

    @Transactional
    public BookingResponse cancelBooking(Long id, CancelRequest request) {
        Booking booking = bookingRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đặt lịch"));
        Role currentRole = SecurityUtils.getCurrentUserRole();

        if (currentRole == Role.MEMBER) {
            enforceMemberOwnershipIfMember(booking);
        }
        if (booking.getStatus() != BookingStatus.BOOKED) {
            throw new BadRequestException("Chỉ có thể hủy đặt lịch đang ở trạng thái BOOKED");
        }

        Schedule schedule = scheduleRepository.findByIdForUpdate(booking.getSchedule().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch tập"));

        LocalDateTime now = LocalDateTime.now(clock);
        if (!schedule.getStartTime().isAfter(now)) {
            throw new BadRequestException("Buổi đã bắt đầu, vui lòng điểm danh thay vì hủy");
        }
        if (currentRole == Role.MEMBER && !booking.memberCanCancel(now)) {
            throw new BadRequestException("Chỉ được hủy lớp nhóm khi còn hơn "
                    + Booking.MEMBER_CANCEL_MIN_HOURS_BEFORE + " giờ.");
        }
        booking.setLatePtCancellation(currentRole == Role.MEMBER && booking.costsPtSession(now));
        release(booking, schedule, now, request != null ? request.reason() : null);
        return BookingResponse.from(bookingRepository.save(booking), now, null);
    }

    public void requireClearForPassChange(Membership pass, LocalDateTime through) {
        checkIns.requireCheckedOut(pass.getMember().getId());
        if (bookingRepository.unresolvedForPass(pass.getMember().getId(), pass.getId(), through) > 0) {
            throw new ConflictException("Cần xử lý lịch trong kỳ bảo lưu hoặc chốt các buổi đã diễn ra trước.");
        }
    }

    // Only future reservations that actually lose entitlement are released.
    public void releaseForCancelledPass(Membership pass, LocalDateTime now) {
        var memberId = pass.getMember().getId();
        var alternatives = membershipRepository.findUnexpiredActiveByMemberId(memberId, now.toLocalDate()).stream()
                .filter(m -> !pass.getId().equals(m.getId()))
                .sorted(Comparator.comparing(Membership::getEndDate).thenComparing(Membership::getId))
                .toList();
        for (Booking candidate : bookingRepository.upcoming(memberId, now)) {
            var booking = bookingRepository.findByIdForUpdate(candidate.getId()).orElseThrow();
            Schedule slot = scheduleRepository.findByIdForUpdate(booking.getSchedule().getId()).orElseThrow();
            if (booking.getStatus() != BookingStatus.BOOKED || !slot.getStartTime().isAfter(now)) continue;
            Membership booked = booking.getBookedMembership();
            if (booked != null && !pass.getId().equals(booked.getId())) continue;
            if (!slot.isPersonalTraining()) {
                if (pass.isPtOnly()) continue;
                // A retained group seat must name the pass that check-in will validate.
                var replacement = alternatives.stream()
                        .filter(m -> m.isValidOn(slot.getStartTime().toLocalDate()) && m.permits(slot))
                        .findFirst();
                if (replacement.isPresent()) {
                    booking.setGroupMembership(replacement.get());
                    continue;
                }
            }
            release(booking, slot, now, "Gói tập đã hủy");
        }
    }

    private void release(Booking booking, Schedule schedule, LocalDateTime now, String reason) {
        if (schedule.getBookedCount() > 0) {
            schedule.setBookedCount(schedule.getBookedCount() - 1);
            scheduleRepository.save(schedule);
        }

        booking.cancel(now, trimOrNull(reason));
        if (!schedule.isPersonalTraining()) activity.openClassSeat(schedule);
        activity.lesson(schedule, booking.isLatePtCancellation() ? "Hủy sát giờ, mất một buổi PT" : "Đã hủy đặt chỗ",
                booking.getMember().getUser().getId());
    }

    @Transactional
    public BookingResponse updateBookingStatus(Long id, UpdateBookingStatusRequest request) {
        Booking booking = bookingRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đặt lịch"));
        if (booking.getSchedule().isPersonalTraining()) {
            throw new BadRequestException("Vui lòng chốt buổi PT qua phân hệ PT");
        }
        if (booking.getStatus() != BookingStatus.BOOKED) {
            throw new BadRequestException("Chỉ có thể cập nhật trạng thái hoàn thành/vắng mặt cho booking đang BOOKED");
        }
        if (request.status() != BookingStatus.COMPLETED && request.status() != BookingStatus.NO_SHOW) {
            throw new BadRequestException(
                    "Chỉ hỗ trợ chuyển trạng thái sang COMPLETED hoặc NO_SHOW (dùng API cancel để hủy)");
        }

        if (booking.getSchedule().getEndTime().isAfter(LocalDateTime.now(clock))
                || booking.getSchedule().getStatus() == ScheduleStatus.CANCELLED) {
            throw new BadRequestException("Chỉ điểm danh khi lớp đã kết thúc và không bị hủy");
        }
        var attendance = checkIns.verifyAttendance(booking, request.status());
        booking.setStatus(request.status());
        return BookingResponse.from(bookingRepository.save(booking), LocalDateTime.now(clock), attendance);
    }

    private Member lockTargetMember(Long requestedMemberId) {
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            Member self = getCurrentMember();
            if (requestedMemberId != null && !requestedMemberId.equals(self.getId())) {
                throw new ForbiddenException("Không thể đặt lịch cho hội viên khác");
            }
            requestedMemberId = self.getId();
        }
        if (requestedMemberId == null) {
            throw new BadRequestException("Vui lòng chọn hội viên (memberId)");
        }
        // Serialize bookings across different slots before reading the member's remaining credits.
        Long memberId = requestedMemberId;
        return memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(
                        () -> new ResourceNotFoundException("Không tìm thấy hội viên với id: " + memberId));
    }

    private Member getCurrentMember() {
        Long userId = SecurityUtils.getCurrentUserId();
        return memberRepository.findByUserIdWithUser(userId)
                .orElseThrow(
                        () -> new ResourceNotFoundException("Không tìm thấy hồ sơ hội viên cho tài khoản hiện tại"));
    }

    private Booking findBookingOrThrow(Long id) {
        return bookingRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đặt lịch với id: " + id));
    }

    private void enforceMemberOwnershipIfMember(Booking booking) {
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            Long ownerUserId = booking.getMember().getUser().getId();
            if (!ownerUserId.equals(SecurityUtils.getCurrentUserId())) {
                throw new ForbiddenException("Bạn không có quyền truy cập đặt lịch của hội viên khác");
            }
        }
    }

    private String generateUniqueBookingCode() {
        for (int i = 0; i < 10; i++) {
            String candidate = "BK-" + (10000 + SECURE_RANDOM.nextInt(90000));
            if (!bookingRepository.existsByBookingCode(candidate)) {
                return candidate;
            }
        }
        return "BK-" + (System.currentTimeMillis() % 10_000_000);
    }

    private Pageable buildPageable(int page, int size, String sortBy, String sortDir) {
        String sortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(direction, sortField));
    }
}
