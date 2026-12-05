package com.gymmanagement.service;

import com.gymmanagement.dto.request.CancelBookingRequest;
import com.gymmanagement.dto.request.CreateBookingRequest;
import com.gymmanagement.dto.request.UpdateBookingStatusRequest;
import com.gymmanagement.dto.response.BookingResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.entity.Booking;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Schedule;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.BookingStatus;
import com.gymmanagement.enums.MemberStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.ScheduleStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.BookingRepository;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.ScheduleRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class BookingService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int MEMBER_CANCEL_MIN_HOURS_BEFORE = 2;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "bookingCode", "status", "createdAt");

    private final BookingRepository bookingRepository;
    private final MemberRepository memberRepository;
    private final MembershipRepository membershipRepository;
    private final ScheduleRepository scheduleRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> getBookings(
            String keyword,
            Long memberId,
            Long scheduleId,
            BookingStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        Pageable pageable = buildPageable(page, size, sortBy, sortDir);
        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim() : null;
        Page<BookingResponse> result = bookingRepository
                .searchBookings(normalizedKeyword, memberId, scheduleId, status, pageable)
                .map(BookingResponse::from);
        return PageResponse.from(result);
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
        Page<BookingResponse> result = bookingRepository
                .searchBookings(null, member.getId(), null, status, pageable)
                .map(BookingResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public BookingResponse getBookingById(Long id) {
        Booking booking = findBookingOrThrow(id);
        enforceMemberOwnershipIfMember(booking);
        return BookingResponse.from(booking);
    }

    @Transactional
    public BookingResponse createBooking(CreateBookingRequest request) {
        Member member = resolveTargetMember(request.memberId());
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new BadRequestException("Hội viên đang bị khóa hoặc ngừng hoạt động, không thể đặt lịch");
        }

        List<Membership> activeMemberships = membershipRepository.findUnexpiredActiveByMemberId(member.getId(),
                LocalDate.now());
        if (activeMemberships.isEmpty()) {
            activeMemberships = membershipRepository.findActiveByMemberId(member.getId(), LocalDate.now());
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
        if (!schedule.getStartTime().isAfter(LocalDateTime.now())) {
            throw new BadRequestException("Không thể đặt lịch tập đã bắt đầu hoặc đã qua");
        }

        LocalDate scheduleDate = schedule.getStartTime().toLocalDate();
        boolean validOnScheduleDate = activeMemberships.stream().anyMatch(m -> m.isValidOn(scheduleDate));
        if (!validOnScheduleDate) {
            throw new BadRequestException(
                    "Gói tập (Membership) của hội viên không có hiệu lực vào ngày diễn ra lịch tập");
        }

        if (bookingRepository.existsActiveBookingForMemberAndSchedule(member.getId(), schedule.getId())) {
            throw new ConflictException("Hội viên đã đặt lịch tập này rồi");
        }
        if (bookingRepository.existsOverlappingTimeBookingForMember(member.getId(), schedule.getStartTime(),
                schedule.getEndTime())) {
            throw new ConflictException("Hội viên đã có lịch tập khác trùng khung giờ này");
        }
        if (schedule.getBookedCount() >= schedule.getCapacity()) {
            throw new ConflictException("Lịch tập đã hết chỗ");
        }

        schedule.setBookedCount(schedule.getBookedCount() + 1);
        scheduleRepository.save(schedule);

        User creator = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);

        Booking booking = new Booking();
        booking.setBookingCode(generateUniqueBookingCode());
        booking.setMember(member);
        booking.setSchedule(schedule);
        booking.setStatus(BookingStatus.BOOKED);
        booking.setNotes(StringUtils.hasText(request.notes()) ? request.notes().trim() : null);
        booking.setCreatedBy(creator);

        Booking saved = bookingRepository.save(booking);
        return BookingResponse.from(saved);
    }

    @Transactional
    public BookingResponse cancelBooking(Long id, CancelBookingRequest request) {
        Booking booking = findBookingOrThrow(id);
        Role currentRole = SecurityUtils.getCurrentUserRole();

        if (currentRole == Role.MEMBER) {
            enforceMemberOwnershipIfMember(booking);
        }
        if (booking.getStatus() != BookingStatus.BOOKED) {
            throw new BadRequestException("Chỉ có thể hủy đặt lịch đang ở trạng thái BOOKED");
        }

        Schedule schedule = scheduleRepository.findByIdForUpdate(booking.getSchedule().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch tập"));

        LocalDateTime now = LocalDateTime.now();
        if (currentRole == Role.MEMBER
                && !schedule.getStartTime().isAfter(now.plusHours(MEMBER_CANCEL_MIN_HOURS_BEFORE))) {
            throw new BadRequestException("Hội viên chỉ có thể hủy đặt lịch trước giờ tập ít nhất "
                    + MEMBER_CANCEL_MIN_HOURS_BEFORE + " giờ");
        }

        if (schedule.getBookedCount() > 0) {
            schedule.setBookedCount(schedule.getBookedCount() - 1);
            scheduleRepository.save(schedule);
        }

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(now);
        booking.setCancelReason(
                request != null && StringUtils.hasText(request.reason()) ? request.reason().trim() : null);

        return BookingResponse.from(bookingRepository.save(booking));
    }

    @Transactional
    public BookingResponse updateBookingStatus(Long id, UpdateBookingStatusRequest request) {
        Booking booking = findBookingOrThrow(id);
        if (booking.getStatus() != BookingStatus.BOOKED) {
            throw new BadRequestException("Chỉ có thể cập nhật trạng thái hoàn thành/vắng mặt cho booking đang BOOKED");
        }
        if (request.status() != BookingStatus.COMPLETED && request.status() != BookingStatus.NO_SHOW) {
            throw new BadRequestException(
                    "Chỉ hỗ trợ chuyển trạng thái sang COMPLETED hoặc NO_SHOW (dùng API cancel để hủy)");
        }

        booking.setStatus(request.status());
        return BookingResponse.from(bookingRepository.save(booking));
    }

    private Member resolveTargetMember(Long requestedMemberId) {
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER) {
            Member self = getCurrentMember();
            if (requestedMemberId != null && !requestedMemberId.equals(self.getId())) {
                throw new ForbiddenException("Không thể đặt lịch cho hội viên khác");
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
