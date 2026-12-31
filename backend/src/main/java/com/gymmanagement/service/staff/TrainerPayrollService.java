package com.gymmanagement.service.staff;

import com.gymmanagement.dto.request.staff.TrainerPayrollRequest.*;
import com.gymmanagement.dto.response.staff.TrainerPayrollResponse;
import com.gymmanagement.dto.response.staff.TrainerPayrollResponse.*;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.staff.TrainerStatus;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.CheckInStatus;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.PackageRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.repository.staff.TrainerBankRequestRepository;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.service.training.ActivityService;
import com.gymmanagement.service.training.CheckInService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TrainerPayrollService {
    private final TrainerRepository trainers;
    private final PackageRepository packages;
    private final UserRepository users;
    private final ScheduleRepository schedules;
    private final BookingRepository bookings;
    private final TrainerBankRequestRepository bankRequests;
    private final PaymentRepository payments;
    private final Clock clock;
    private final ActivityService activity;
    private final PtCommissionService legacyCommissions;
    private final CheckInService checkIns;

    private Trainer currentTrainer() {
        return trainers.findByUserIdAndDeletedFalse(SecurityUtils.getCurrentUserId())
                .orElseThrow(() -> new ForbiddenException("Tài khoản chưa được quản trị viên liên kết với hồ sơ HLV"));
    }

    private Trainer lockTrainer(Long id) {
        return trainers.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy HLV"));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock.withZone(DEFAULT_APP_ZONE));
    }

    // A simultaneous booking or cancellation can deadlock the read of the monthly roster.
    @Retryable(includes = CannotAcquireLockException.class, maxRetries = 1, delay = 100)
    public TrainerPayrollResponse overview(Long trainerId, YearMonth month) {
        boolean admin = SecurityUtils.getCurrentUserRole() == Role.ADMIN;
        Trainer trainer = admin ? trainers.findByIdAndDeletedFalse(trainerId)
                .orElseThrow(() -> new ResourceNotFoundException("Chọn hồ sơ HLV")) : currentTrainer();
        Long id = trainer.getId();
        LocalDateTime monthStart = month.atDay(1).atStartOfDay();
        LocalDateTime nextMonth = monthStart.plusMonths(1);
        var bookingsInMonth = bookings.findTeachingRoster(id, monthStart, nextMonth);
        var sessions = bookingsInMonth.stream()
                .filter(b -> b.getSchedule().isPersonalTraining() && b.getSchedule().getStatus() != ScheduleStatus.CANCELLED)
                .toList();
        long completed = sessions.stream().filter(b -> b.getStatus() == BookingStatus.COMPLETED).count();
        long absent = sessions.stream().filter(b -> b.getStatus() == BookingStatus.NO_SHOW).count();
        long totalPay = sessions.stream().map(Booking::earnedSessionPay).filter(Objects::nonNull)
                .reduce(0L, Math::addExact);
        var byLesson = bookingsInMonth.stream().collect(Collectors.groupingBy(b -> b.getSchedule().getId()));
        var attendance = checkIns.bookingAttendance(bookingsInMonth);
        var calendar = schedules.teachingCalendar(id, monthStart, nextMonth);
        var lessons = calendar.stream().map(s -> new Lesson(s.getId(), s.getTitle(), s.getRoom().getName(),
                s.getStartTime(), s.getEndTime(), s.getStatus(), s.isPersonalTraining(), s.getCapacity(),
                byLesson.getOrDefault(s.getId(), List.of()).stream()
                        .map(b -> attendee(b, attendance.get(b.getId()))).toList())).toList();
        return new TrainerPayrollResponse(id, trainer.getFullName(), trainer.getUserId(), trainer.getSessionRate(),
                completed, absent, totalPay, lessons,
                trainer.isAllPtPackages(), offers(trainer).stream()
                        .filter(p -> admin || trainer.acceptsPtPackage(p.getId()))
                        .map(p -> new PtPackage(p.getId(), p.getCode(), p.getName(), p.getPtSessionsIncluded(),
                                p.getDurationDays(), trainer.acceptsPtPackage(p.getId()))).toList());
    }

    private Attendee attendee(Booking b, CheckInStatus attendance) {
        Membership pass = b.getPtMembership();
        return new Attendee(b.getId(), b.getMember().getUser().getFullName(), b.getMember().getMemberCode(),
                b.getStatus(), b.getPtReport(), b.getPtReportedAt(), false,
                b.getPtConfirmedAt(), b.getPtOverrideReason(),
                b.earnedSessionPay(), b.getPtSessionRate() == null ? null : b.getPtNoShowRate(),
                b.missingPtTerms(), b.getPtCommission(), b.getPayoutId(),
                pass == null || pass.getGymPackage() == null ? null : pass.getGymPackage().getId(),
                pass == null ? null : pass.getPackageName(), attendance != null, attendance == CheckInStatus.CHECKED_OUT,
                b.workoutConfirmed());
    }

    private List<GymPackage> offers(Trainer trainer) {
        return packages.findPtOffers(PackageCategory.CATALOG).stream()
                .filter(p -> p.getCategory().allowsTrainer(trainer.getTrainerLevel())).toList();
    }

    @Transactional
    public void assignPackages(Long id, PackageSelection selection) {
        Trainer trainer = lockTrainer(id);
        Set<Long> selected = selection.packageIds();
        if (selection.allPackages() && !selected.isEmpty()) {
            throw new BadRequestException("Chế độ tự động không nhận danh sách gói riêng");
        }
        if (!selected.isEmpty()) {
            Set<Long> eligible = offers(trainer).stream().map(GymPackage::getId).collect(Collectors.toSet());
            if (!eligible.containsAll(selected)) {
                throw new BadRequestException("Chỉ chọn gói PT đang mở bán và phù hợp với hạng HLV");
            }
        }
        trainer.setAllPtPackages(selection.allPackages());
        trainer.getPtPackageIds().clear();
        trainer.getPtPackageIds().addAll(selected);
    }

    @Transactional
    public void configure(Long id, Settings data) {
        Trainer trainer = lockTrainer(id);
        if (data.userId() != null) {
            users.lockUser(data.userId()).filter(u -> u.getRole() == Role.TRAINER && u.getStatus() == UserStatus.ACTIVE)
                    .orElseThrow(() -> new BadRequestException("Chọn tài khoản TRAINER đang hoạt động"));
            if (trainers.findByUserIdAndDeletedFalse(data.userId()).filter(t -> !t.getId().equals(id)).isPresent()) {
                throw new ConflictException("Tài khoản đã liên kết với HLV khác");
            }
        }
        if (!Objects.equals(trainer.getUserId(), data.userId())) {
            if (trainer.getUserId() != null && (trainers.countOpenPtSessions(id) > 0
                    || trainers.countUpcomingScheduledByTrainerId(id) > 0)) {
                throw new ConflictException("Cần xử lý lịch đang mở và buổi PT chưa chốt trước khi đổi tài khoản HLV.");
            }
            bankRequests.findByTrainerIdAndCurrentTrue(id).ifPresent(r -> r.setCurrent(false));
        }
        trainer.setUserId(data.userId());
        trainer.setSessionRate(data.sessionRate().longValueExact());
    }

    private Booking lockSession(Long id) {
        Booking b = bookings.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Không có lượt đặt"));
        if (!b.getSchedule().isPersonalTraining() || b.getSchedule().getTrainer() == null || b.getPtMembership() == null) {
            throw new BadRequestException("Chỉ áp dụng cho buổi PT riêng");
        }
        return b;
    }

    private void requireFinished(Booking b) {
        Schedule s = b.getSchedule();
        Membership pass = b.getPtMembership();
        if (b.getPtTrainerId() != null && !b.getPtTrainerId().equals(s.getTrainer().getId())) {
            throw new ConflictException("HLV đã thay đổi, cần đối chiếu lại lượt đặt");
        }
        var lessonDate = s.getStartTime().toLocalDate();
        if (b.getStatus() != BookingStatus.BOOKED || s.getStatus() == ScheduleStatus.CANCELLED
                || s.getEndTime().isAfter(now()) || (pass.getStatus() == MembershipStatus.CANCELLED
                    && (pass.getCancelledAt() == null || pass.getCancelledAt().isBefore(s.getEndTime())))
                || pass.getStatus() == MembershipStatus.PENDING
                || pass.getStartDate() == null || pass.getEndDate() == null
                || lessonDate.isBefore(pass.getStartDate()) || lessonDate.isAfter(pass.getEndDate())
                || !pass.getMember().getId().equals(b.getMember().getId())) {
            throw new ConflictException("Chỉ chốt buổi PT đã kết thúc, chưa hủy và chưa được chốt");
        }
    }

    @Transactional
    public void report(Long id, Attendance request) {
        Trainer trainer = currentTrainer();
        Booking b = lockSession(id);
        if (!trainer.getId().equals(b.getSchedule().getTrainer().getId()) || trainer.getStatus() != TrainerStatus.ACTIVE) {
            throw new ForbiddenException("Bạn không được phân công buổi này hoặc HLV đang ngừng hoạt động");
        }
        requireFinished(b);
        if (b.getPtReport() != null) throw new ConflictException("Đã gửi báo cáo buổi tập");
        checkOutcome(request.status());
        checkIns.verifyPtReport(b, request.status());
        b.setPtReport(request.status());
        b.setPtReportedAt(now());
        if (request.status() == BookingStatus.NO_SHOW) {
            activity.notifyAdmins(b.getSchedule(), "PT báo vắng, chờ xác minh", b.getBookingCode());
        }
        activity.notifyUser(b.getMember().getUser().getId(), b.getSchedule().getTitle() +
                (request.status() == BookingStatus.COMPLETED ? " · PT đã báo hoàn thành. Chờ nhân viên xác nhận sau khi check-out."
                        : " · PT báo vắng. Liên hệ quầy nếu có sai sót."));
    }

    private void checkOutcome(BookingStatus status) {
        if (status != BookingStatus.COMPLETED && status != BookingStatus.NO_SHOW) {
            throw new BadRequestException("Chỉ chọn hoàn thành hoặc hội viên vắng");
        }
    }

    @Transactional
    public void confirm(Long id) {
        Role role = SecurityUtils.getCurrentUserRole();
        if (role != Role.EMPLOYEE && role != Role.ADMIN) {
            throw new ForbiddenException("Chỉ nhân viên hoặc quản trị viên được xác nhận buổi PT");
        }
        Booking b = lockSession(id);
        if (b.getPtReport() != BookingStatus.COMPLETED) throw new ConflictException("Chưa có báo cáo hoàn thành của PT");
        settle(b, BookingStatus.COMPLETED);
        activity.notifyAdmins(b.getSchedule(), "Nhân viên đã xác nhận buổi PT", b.getBookingCode());
    }

    private String requireOverrideReason(String reason) {
        if (!StringUtils.hasText(reason)) throw new BadRequestException("Cần nhập lý do xác minh của admin");
        return reason.trim();
    }

    @Transactional
    public void trainerAbsent(Long id, String reason) {
        if (SecurityUtils.getCurrentUserRole() != Role.ADMIN) throw new ForbiddenException("Cần quyền quản trị viên.");
        String overrideReason = requireOverrideReason(reason);
        Booking booking = lockSession(id);
        requireFinished(booking);
        Schedule slot = booking.getSchedule();
        LocalDateTime time = now();
        booking.cancel(time, "HLV vắng");
        booking.setPtOverrideReason(overrideReason);
        booking.setPtConfirmedBy(SecurityUtils.getCurrentUserId());
        booking.setPtConfirmedAt(time);
        slot.setBookedCount(0);
        slot.setStatus(ScheduleStatus.CANCELLED);
        slot.setCancelReason("HLV vắng");
        activity.lesson(slot, "HLV vắng, đã trả buổi PT", booking.getMember().getUser().getId());
    }

    @Transactional
    public void override(Long id, Attendance request) {
        String reason = requireOverrideReason(request.reason());
        checkOutcome(request.status());
        Booking b = lockSession(id);
        settle(b, request.status());
        b.setPtOverrideReason(reason);
    }

    private void settle(Booking b, BookingStatus status) {
        requireFinished(b);
        Schedule s = b.getSchedule();
        checkIns.verifyAttendance(b, status);
        if (!payments.hasConfirmedPayment(b.getPtMembership().getId())) {
            throw new ConflictException("Chưa xác minh được thanh toán của gói PT");
        }
        if (status == BookingStatus.COMPLETED) checkIns.confirmPtVisit(b);
        if (b.getPtSessionRate() == null) {
            legacyCommissions.settleLegacy(b, status);
        }
        b.setPtConfirmedAt(now());
        b.setPtConfirmedBy(SecurityUtils.getCurrentUserId());
        b.setStatus(status);
        s.setStatus(ScheduleStatus.COMPLETED);
        activity.lesson(s, "Đã chốt buổi PT", b.getMember().getUser().getId());
    }
}
