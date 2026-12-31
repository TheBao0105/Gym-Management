package com.gymmanagement.service.training;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.training.ScheduleRequest;
import com.gymmanagement.dto.request.training.WeeklyScheduleRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.training.ScheduleResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.staff.TrainerStatus;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.RoomType;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.repository.training.RoomRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.service.TextNormalizer;
import com.gymmanagement.service.staff.TrainerHoursService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.gymmanagement.service.TextNormalizer.trimOrNull;

@Service
@RequiredArgsConstructor
public class ScheduleService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "startTime", "endTime", "capacity",
            "bookedCount", "status", "createdAt");

    private final ScheduleRepository scheduleRepository;
    private final BookingRepository bookingRepository;
    private final RoomRepository roomRepository;
    private final TrainerRepository trainerRepository;
    private final UserRepository userRepository;
    private final ActivityService activity;
    private final Clock clock;
    private final TrainerHoursService hours;

    @Transactional(readOnly = true)
    public PageResponse<ScheduleResponse> getSchedules(
            String keyword,
            Long roomId,
            Long trainerId,
            ScheduleStatus status,
            LocalDateTime fromTime,
            LocalDateTime toTime,
            Boolean personalTraining,
            boolean availableOnly,
            PackageCategory tier,
            Long packageId,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        String sortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "startTime";
        Sort.Direction direction = "desc".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(direction, sortField).and(Sort.by("id")));

        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        Page<ScheduleResponse> result = scheduleRepository
                .searchByTier(normalizedKeyword, roomId, trainerId, status, fromTime, toTime,
                        personalTraining, availableOnly ? LocalDateTime.now(clock) : null, tier, packageId, pageable)
                .map(ScheduleResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public ScheduleResponse getScheduleById(Long id) {
        return ScheduleResponse.from(findScheduleOrThrow(id));
    }

    @Transactional
    public ScheduleResponse createSchedule(ScheduleRequest request) {
        validateTimeRange(request.startTime(), request.endTime());
        Room room = findActiveRoomOrThrow(request.roomId());
        validateClass(request, room);
        Trainer trainer = resolveTrainer(request);
        checkOverlaps(room.getId(), request.trainerId(), request.startTime(), request.endTime(), null);
        User creator = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);
        Schedule schedule = newSchedule(request, room, trainer, creator, request.startTime(), request.endTime());
        return ScheduleResponse.from(scheduleRepository.save(schedule));
    }

    @Transactional
    public List<ScheduleResponse> createWeeklySchedules(WeeklyScheduleRequest weekly) {
        ScheduleRequest request = weekly.schedule();
        LocalDate first = request.startTime().toLocalDate();
        LocalDate last = weekly.repeatUntil();
        if (!first.equals(request.endTime().toLocalDate())) {
            throw new BadRequestException("Mỗi buổi lặp phải bắt đầu và kết thúc trong cùng ngày");
        }
        if (last.isBefore(first) || last.isAfter(first.plusDays(365))) {
            throw new BadRequestException("Ngày kết thúc lặp phải từ ngày tập đến tối đa 365 ngày sau");
        }
        List<LocalDate> dates = first.datesUntil(last.plusDays(1))
                .filter(date -> weekly.daysOfWeek().contains(date.getDayOfWeek())).toList();
        if (dates.isEmpty()) {
            throw new BadRequestException("Không có ngày nào khớp với các thứ đã chọn");
        }
        var start = request.startTime().toLocalTime();
        var end = request.endTime().toLocalTime();
        validateTimeRange(dates.getFirst().atTime(start), dates.getFirst().atTime(end));
        Room room = findActiveRoomOrThrow(request.roomId());
        validateClass(request, room);
        Trainer trainer = resolveTrainer(request);
        checkWeeklyConflicts(request, dates);
        User creator = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);
        List<Schedule> schedules = dates.stream().map(day -> newSchedule(request, room, trainer, creator,
                day.atTime(start), day.atTime(end))).toList();
        String series = java.util.UUID.randomUUID().toString();
        schedules.forEach(s -> s.setSeriesId(series));
        return scheduleRepository.saveAll(schedules).stream().map(ScheduleResponse::from).toList();
    }

    private void checkWeeklyConflicts(ScheduleRequest request, List<LocalDate> dates) {
        var start = request.startTime().toLocalTime();
        var end = request.endTime().toLocalTime();
        List<Schedule> occupied = scheduleRepository.findOccupiedSlots(request.roomId(), request.trainerId(),
                dates.getFirst().atTime(start), dates.getLast().atTime(end));
        List<String> conflicts = new ArrayList<>();
        DateTimeFormatter format = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        var windows = hours.hours(request.trainerId());
        for (LocalDate day : dates) {
            LocalDateTime slotStart = day.atTime(start);
            LocalDateTime slotEnd = day.atTime(end);
            boolean roomBusy = false;
            boolean trainerBusy = TrainerHoursService.unavailable(windows, slotStart, slotEnd);
            for (Schedule slot : occupied) {
                if (slot.getStartTime().isBefore(slotEnd) && slot.getEndTime().isAfter(slotStart)) {
                    roomBusy |= slot.getRoom().getId().equals(request.roomId());
                    trainerBusy |= slot.getTrainer() != null && slot.getTrainer().getId().equals(request.trainerId());
                }
            }
            if (roomBusy || trainerBusy) {
                String resource = roomBusy && trainerBusy ? "phòng và HLV" : roomBusy ? "phòng" : "HLV";
                conflicts.add(day.format(format) + " (" + resource + ")");
            }
        }
        if (!conflicts.isEmpty()) {
            throw new ConflictException("Chưa tạo buổi nào. Trùng lịch " + String.join(", ", conflicts));
        }
    }

    private void validateClass(ScheduleRequest request, Room room) {
        if (room.getRoomType() == RoomType.SAUNA) {
            throw new BadRequestException("Khu sauna không dùng để xếp lớp tập");
        }
        if (request.personalTraining() && (request.trainerId() == null || request.capacity() != 1)) {
            throw new BadRequestException("Buổi PT riêng cần một huấn luyện viên và đúng một chỗ");
        }
        if (request.capacity() > room.getCapacity()) {
            throw new BadRequestException("Sức chứa lịch tập (" + request.capacity()
                    + ") vượt quá sức chứa phòng (" + room.getCapacity() + ")");
        }
    }

    private Schedule newSchedule(ScheduleRequest request, Room room, Trainer trainer, User creator,
            LocalDateTime start, LocalDateTime end) {
        Schedule schedule = new Schedule();
        applyDetails(schedule, request, room, trainer, start, end);
        schedule.setCreatedBy(creator);
        return schedule;
    }

    private void applyDetails(Schedule schedule, ScheduleRequest request, Room room, Trainer trainer,
            LocalDateTime start, LocalDateTime end) {
        schedule.setPersonalTraining(request.personalTraining());
        schedule.setTitle(request.title().trim());
        schedule.setCategory(trimOrNull(request.category()));
        schedule.setIntensity(request.intensity());
        schedule.setDescription(trimOrNull(request.description()));
        schedule.setRoom(room);
        schedule.setTrainer(trainer);
        schedule.setStartTime(start);
        schedule.setEndTime(end);
        schedule.setCapacity(request.capacity());
    }

    public enum Scope { ONE, FOLLOWING, ALL }

    @Transactional
    public ScheduleResponse edit(Long id, ScheduleRequest request, Scope scope) {
        if (scope == Scope.ONE) return updateSchedule(id, request);
        var original = findScheduleOrThrow(id);
        var now = LocalDateTime.now(clock);
        if (original.getSeriesId() == null || original.getStatus() != ScheduleStatus.SCHEDULED
                || !original.getStartTime().isAfter(now)
                || !original.getStartTime().toLocalDate().equals(request.startTime().toLocalDate())
                || !request.startTime().toLocalDate().equals(request.endTime().toLocalDate()))
            throw new BadRequestException("Chỉ chỉnh giờ của chuỗi sắp tới. Giữ nguyên ngày tập.");
        var from = scope == Scope.ALL ? now : original.getStartTime();
        for (var slot : scheduleRepository.upcomingSeries(original.getSeriesId(), from)) {
            var day = slot.getStartTime().toLocalDate();
            try {
                updateSchedule(slot.getId(), new ScheduleRequest(request.title(), request.category(),
                        request.intensity(), request.description(), request.roomId(), request.trainerId(),
                        day.atTime(request.startTime().toLocalTime()), day.atTime(request.endTime().toLocalTime()),
                        request.capacity(), request.personalTraining()));
            } catch (ConflictException conflict) {
                throw new ConflictException("Chưa lưu chuỗi. " + day + " · " + conflict.getMessage());
            }
        }
        return ScheduleResponse.from(original);
    }

    @Transactional
    public ScheduleResponse updateSchedule(Long id, ScheduleRequest request) {
        // Serialize room capacity changes first, then lock the class against new bookings.
        Room room = findActiveRoomOrThrow(request.roomId());
        Schedule schedule = lockUpcomingSchedule(id, "sửa");

        validateTimeRange(request.startTime(), request.endTime());

        validateClass(request, room);
        if (schedule.getBookedCount() > 0 && room.getRoomType() != schedule.getRoom().getRoomType()) {
            throw new ConflictException("Không thể đổi loại phòng khi lớp đã có người đặt");
        }
        if (schedule.getBookedCount() > 0 && request.personalTraining() != schedule.isPersonalTraining()) {
            throw new ConflictException("Không thể đổi loại buổi tập khi đã có người đặt");
        }
        if (schedule.isPersonalTraining() && schedule.getBookedCount() > 0
                && (!schedule.getTrainer().getId().equals(request.trainerId())
                    || !schedule.getStartTime().isAfter(LocalDateTime.now(clock)))) {
            throw new ConflictException("Không thể đổi PT đã được đặt hoặc sửa buổi PT đã bắt đầu");
        }
        if (request.capacity() < schedule.getBookedCount()) {
            throw new BadRequestException("Sức chứa mới (" + request.capacity()
                    + ") không được nhỏ hơn số lượng đã đặt (" + schedule.getBookedCount() + ")");
        }

        Trainer trainer = resolveTrainer(request);
        checkOverlaps(room.getId(), request.trainerId(), request.startTime(), request.endTime(), id);
        if (!request.startTime().equals(schedule.getStartTime()) || !request.endTime().equals(schedule.getEndTime())) {
            validateExistingBookings(id, request.startTime(), request.endTime());
        }

        if (schedule.getTrainer() != null && !schedule.getTrainer().getId().equals(request.trainerId())) {
            activity.lesson(schedule, "Đã chuyển lịch dạy", null);
        }
        applyDetails(schedule, request, room, trainer, request.startTime(), request.endTime());
        if (!schedule.isPersonalTraining() && schedule.getBookedCount() < schedule.getCapacity()) {
            activity.openClassSeat(schedule);
        }
        notifyBooked(schedule, "Thay đổi lịch", bookingRepository.findByScheduleIdAndStatus(id, BookingStatus.BOOKED));
        return ScheduleResponse.from(scheduleRepository.save(schedule));
    }

    private Schedule lockUpcomingSchedule(Long id, String action) {
        Schedule schedule = scheduleRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch tập với id: " + id));
        if (schedule.getStatus() != ScheduleStatus.SCHEDULED || !schedule.getStartTime().isAfter(LocalDateTime.now(clock))) {
            throw new BadRequestException("Chỉ có thể " + action + " lịch chưa bắt đầu và đang ở trạng thái SCHEDULED");
        }
        return schedule;
    }

    private void notifyBooked(Schedule slot, String action, List<Booking> bookings) {
        activity.lesson(slot, action, null);
        String message = action + " · " + slot.getTitle() + " · "
                + slot.getStartTime().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        for (Booking booking : bookings) {
            activity.notifyUser(booking.getMember().getUser().getId(), message);
        }
    }

    @Transactional
    public ScheduleResponse cancelSchedule(Long id, CancelRequest request) {
        Schedule schedule = lockUpcomingSchedule(id, "hủy");
        LocalDateTime now = LocalDateTime.now(clock);
        List<Booking> booked = bookingRepository.findByScheduleIdAndStatus(id, BookingStatus.BOOKED);
        if (schedule.isPersonalTraining() && schedule.getBookedCount() > 0 && booked.isEmpty()) {
            throw new ConflictException("Buổi PT đã chốt không thể hủy");
        }
        String reason = request == null ? null : trimOrNull(request.reason());
        notifyBooked(schedule, "Hủy lịch", booked);
        activity.clearWaitlist(id);
        for (Booking booking : booked) {
            booking.cancel(now, reason != null ? reason : "Lịch tập đã bị hủy");
            bookingRepository.save(booking);
        }

        schedule.setStatus(ScheduleStatus.CANCELLED);
        schedule.setBookedCount(0);
        schedule.setCancelReason(reason);

        return ScheduleResponse.from(scheduleRepository.save(schedule));
    }

    private void validateTimeRange(LocalDateTime startTime, LocalDateTime endTime) {
        if (!endTime.isAfter(startTime)) {
            throw new BadRequestException("Thời gian kết thúc phải sau thời gian bắt đầu");
        }
        if (!Schedule.withinHours(startTime, endTime)) {
            throw new BadRequestException("Lịch tập phải nằm trong giờ mở cửa 06:00–22:00 cùng ngày.");
        }
        if (endTime.isAfter(startTime.plusHours(4))) {
            throw new BadRequestException("Mỗi buổi tập tối đa 4 giờ. Hãy dùng lịch lặp cho nhiều buổi.");
        }
        if (!startTime.isAfter(LocalDateTime.now(clock))) {
            throw new BadRequestException("Không thể tạo hoặc dời lịch tập về thời điểm trong quá khứ");
        }
    }

    private void validateExistingBookings(Long scheduleId, LocalDateTime start, LocalDateTime end) {
        if (bookingRepository.hasBookingWithoutValidMembership(scheduleId, start.toLocalDate())) {
            throw new ConflictException("Có hội viên đã đặt lớp nhưng gói tập không còn hiệu lực vào ngày mới.");
        }
        if (bookingRepository.hasConflictingMemberBooking(scheduleId, start, end)) {
            throw new ConflictException("Có hội viên đã đặt lớp khác trùng với khung giờ mới.");
        }
    }

    private Room findActiveRoomOrThrow(Long roomId) {
        Room room = roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phòng tập với id: " + roomId));
        if (room.getStatus() != RoomStatus.ACTIVE) {
            throw new BadRequestException("Phòng tập hiện không khả dụng (" + room.getStatus() + ")");
        }
        return room;
    }

    private Trainer resolveTrainer(ScheduleRequest request) {
        Long trainerId = request.trainerId();
        if (trainerId == null) return null;
        Trainer trainer = trainerRepository.findByIdForUpdate(trainerId)
                .orElseThrow(
                        () -> new ResourceNotFoundException("Không tìm thấy huấn luyện viên với id: " + trainerId));
        if (trainer.getStatus() != TrainerStatus.ACTIVE) {
            throw new BadRequestException("Huấn luyện viên hiện không khả dụng (" + trainer.getStatus() + ")");
        }
        if (request.personalTraining() && !trainer.canTakePersonalBookings()) {
            throw new ConflictException("Cần liên kết tài khoản PT hoạt động và thiết lập đơn giá trước khi mở lịch PT.");
        }
        return trainer;
    }

    private void checkOverlaps(Long roomId, Long trainerId, LocalDateTime start, LocalDateTime end, Long excludeId) {
        if (trainerId != null && TrainerHoursService.unavailable(hours.hours(trainerId), start, end)) {
            throw new ConflictException("HLV đang nghỉ hoặc ngoài giờ làm việc");
        }
        if (scheduleRepository.existsOverlappingRoomSchedule(roomId, start, end, excludeId)) {
            throw new ConflictException("Phòng tập đã có lịch khác trong khung giờ này");
        }
        if (trainerId != null && scheduleRepository.existsOverlappingTrainerSchedule(trainerId, start, end, excludeId)) {
            throw new ConflictException("Huấn luyện viên đã có lịch dạy khác trong khung giờ này");
        }
    }

    private Schedule findScheduleOrThrow(Long id) {
        return scheduleRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch tập với id: " + id));
    }
}
