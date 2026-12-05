package com.gymmanagement.service;

import com.gymmanagement.dto.request.CancelScheduleRequest;
import com.gymmanagement.dto.request.CreateScheduleRequest;
import com.gymmanagement.dto.request.UpdateScheduleRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.ScheduleResponse;
import com.gymmanagement.entity.Booking;
import com.gymmanagement.entity.Room;
import com.gymmanagement.entity.Schedule;
import com.gymmanagement.entity.Trainer;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.BookingStatus;
import com.gymmanagement.enums.RoomStatus;
import com.gymmanagement.enums.ScheduleStatus;
import com.gymmanagement.enums.TrainerStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.BookingRepository;
import com.gymmanagement.repository.RoomRepository;
import com.gymmanagement.repository.ScheduleRepository;
import com.gymmanagement.repository.TrainerRepository;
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

import java.time.LocalDateTime;
import java.util.Set;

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

    @Transactional(readOnly = true)
    public PageResponse<ScheduleResponse> getSchedules(
            String keyword,
            Long roomId,
            Long trainerId,
            ScheduleStatus status,
            LocalDateTime fromTime,
            LocalDateTime toTime,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        String sortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "startTime";
        Sort.Direction direction = "desc".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(direction, sortField));

        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim() : null;
        Page<ScheduleResponse> result = scheduleRepository
                .searchSchedules(normalizedKeyword, roomId, trainerId, status, fromTime, toTime, pageable)
                .map(ScheduleResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public ScheduleResponse getScheduleById(Long id) {
        return ScheduleResponse.from(findScheduleOrThrow(id));
    }

    @Transactional
    public ScheduleResponse createSchedule(CreateScheduleRequest request) {
        validateTimeRange(request.startTime(), request.endTime());

        Room room = findActiveRoomOrThrow(request.roomId());
        if (request.capacity() > room.getCapacity()) {
            throw new BadRequestException("Sức chứa lịch tập (" + request.capacity()
                    + ") vượt quá sức chứa phòng (" + room.getCapacity() + ")");
        }

        Trainer trainer = request.trainerId() != null ? findActiveTrainerOrThrow(request.trainerId()) : null;
        checkOverlaps(room.getId(), trainer != null ? trainer.getId() : null, request.startTime(), request.endTime(),
                null);

        User creator = userRepository.findById(SecurityUtils.getCurrentUserId()).orElse(null);

        Schedule schedule = new Schedule();
        schedule.setTitle(request.title().trim());
        schedule.setCategory(trimOrNull(request.category()));
        schedule.setIntensity(request.intensity());
        schedule.setDescription(trimOrNull(request.description()));
        schedule.setRoom(room);
        schedule.setTrainer(trainer);
        schedule.setStartTime(request.startTime());
        schedule.setEndTime(request.endTime());
        schedule.setCapacity(request.capacity());
        schedule.setBookedCount(0);
        schedule.setStatus(ScheduleStatus.SCHEDULED);
        schedule.setCreatedBy(creator);

        return ScheduleResponse.from(scheduleRepository.save(schedule));
    }

    @Transactional
    public ScheduleResponse updateSchedule(Long id, UpdateScheduleRequest request) {
        Schedule schedule = findScheduleOrThrow(id);
        if (schedule.getStatus() != ScheduleStatus.SCHEDULED) {
            throw new BadRequestException("Chỉ có thể cập nhật lịch tập đang ở trạng thái SCHEDULED");
        }

        validateTimeRange(request.startTime(), request.endTime());

        Room room = findActiveRoomOrThrow(request.roomId());
        if (request.capacity() > room.getCapacity()) {
            throw new BadRequestException("Sức chứa lịch tập (" + request.capacity()
                    + ") vượt quá sức chứa phòng (" + room.getCapacity() + ")");
        }
        if (request.capacity() < schedule.getBookedCount()) {
            throw new BadRequestException("Sức chứa mới (" + request.capacity()
                    + ") không được nhỏ hơn số lượng đã đặt (" + schedule.getBookedCount() + ")");
        }

        Trainer trainer = request.trainerId() != null ? findActiveTrainerOrThrow(request.trainerId()) : null;
        checkOverlaps(room.getId(), trainer != null ? trainer.getId() : null, request.startTime(), request.endTime(),
                id);

        schedule.setTitle(request.title().trim());
        schedule.setCategory(trimOrNull(request.category()));
        schedule.setIntensity(request.intensity());
        schedule.setDescription(trimOrNull(request.description()));
        schedule.setRoom(room);
        schedule.setTrainer(trainer);
        schedule.setStartTime(request.startTime());
        schedule.setEndTime(request.endTime());
        schedule.setCapacity(request.capacity());

        return ScheduleResponse.from(scheduleRepository.save(schedule));
    }

    @Transactional
    public ScheduleResponse cancelSchedule(Long id, CancelScheduleRequest request) {
        Schedule schedule = findScheduleOrThrow(id);
        if (schedule.getStatus() != ScheduleStatus.SCHEDULED) {
            throw new BadRequestException("Chỉ có thể hủy lịch tập đang ở trạng thái SCHEDULED");
        }

        LocalDateTime now = LocalDateTime.now();
        String reason = request != null && StringUtils.hasText(request.reason()) ? request.reason().trim() : null;
        for (Booking booking : bookingRepository.findByScheduleIdAndStatus(id, BookingStatus.BOOKED)) {
            booking.setStatus(BookingStatus.CANCELLED);
            booking.setCancelledAt(now);
            booking.setCancelReason(reason != null ? reason : "Lịch tập đã bị hủy");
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
        if (!startTime.isAfter(LocalDateTime.now())) {
            throw new BadRequestException("Không thể tạo hoặc dời lịch tập về thời điểm trong quá khứ");
        }
    }

    private Room findActiveRoomOrThrow(Long roomId) {
        Room room = roomRepository.findByIdAndDeletedFalse(roomId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phòng tập với id: " + roomId));
        if (room.getStatus() != RoomStatus.ACTIVE) {
            throw new BadRequestException("Phòng tập hiện không khả dụng (" + room.getStatus() + ")");
        }
        return room;
    }

    private Trainer findActiveTrainerOrThrow(Long trainerId) {
        Trainer trainer = trainerRepository.findByIdAndDeletedFalse(trainerId)
                .orElseThrow(
                        () -> new ResourceNotFoundException("Không tìm thấy huấn luyện viên với id: " + trainerId));
        if (trainer.getStatus() != TrainerStatus.ACTIVE) {
            throw new BadRequestException("Huấn luyện viên hiện không khả dụng (" + trainer.getStatus() + ")");
        }
        return trainer;
    }

    private void checkOverlaps(Long roomId, Long trainerId, LocalDateTime start, LocalDateTime end, Long excludeId) {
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

    private static String trimOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
