package com.gymmanagement.service.training;

import com.gymmanagement.dto.request.training.CreateRoomRequest;
import com.gymmanagement.dto.request.training.UpdateRoomRequest;
import com.gymmanagement.dto.request.training.UpdateRoomStatusRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.training.RoomResponse;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.RoomType;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.training.RoomRepository;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.service.TextNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.util.Set;

import static com.gymmanagement.service.TextNormalizer.joinLines;
import static com.gymmanagement.service.TextNormalizer.trimOrNull;

@Service
@RequiredArgsConstructor
public class RoomService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "code", "name", "capacity", "status", "createdAt");

    private final RoomRepository roomRepository;

    @Transactional(readOnly = true)
    public PageResponse<RoomResponse> getRooms(
            String keyword,
            RoomType roomType,
            RoomStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        RoomStatus effectiveStatus = SecurityUtils.getCurrentUserRole() == Role.MEMBER
                ? RoomStatus.ACTIVE
                : status;

        String sortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(direction, sortField));

        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        Page<RoomResponse> result = roomRepository.searchRooms(normalizedKeyword, roomType, effectiveStatus, pageable)
                .map(RoomResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public RoomResponse getRoomById(Long id) {
        Room room = findRoomOrThrow(id);
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER && room.getStatus() != RoomStatus.ACTIVE) {
            throw new ResourceNotFoundException("Phòng tập không tồn tại hoặc đang ngừng hoạt động");
        }
        return RoomResponse.from(room);
    }

    @Transactional
    public RoomResponse createRoom(CreateRoomRequest request) {
        String normalizedName = request.name().trim();
        if (roomRepository.existsByNameIgnoreCaseAndDeletedFalse(normalizedName)) {
            throw new ConflictException("Tên phòng tập đã tồn tại: " + normalizedName);
        }

        String code = resolveRoomCode(request.code());

        Room room = new Room();
        room.setCode(code);
        room.setName(normalizedName);
        room.setRoomType(request.roomType());
        room.setDescription(trimOrNull(request.description()));
        room.setCapacity(request.capacity());
        room.setEquipmentCount(request.equipmentCount());
        room.setEquipmentHighlights(joinLines(request.equipmentHighlights()));

        return RoomResponse.from(roomRepository.save(room));
    }

    @Transactional
    public RoomResponse updateRoom(Long id, UpdateRoomRequest request) {
        Room room = roomRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phòng tập với id: " + id));
        String normalizedName = request.name().trim();

        if (roomRepository.existsByNameIgnoreCaseAndDeletedFalseAndIdNot(normalizedName, id)) {
            throw new ConflictException("Tên phòng tập đã tồn tại: " + normalizedName);
        }
        if (request.roomType() != room.getRoomType() && roomRepository.countUpcomingScheduledByRoomId(id) > 0) {
            throw new ConflictException("Cần xử lý các lịch sắp tới trước khi đổi loại phòng");
        }
        if (request.capacity() < room.getCapacity()
                && roomRepository.hasScheduleExceedingCapacity(id, request.capacity())) {
            throw new ConflictException("Sức chứa mới thấp hơn sức chứa lớp đang diễn ra hoặc sắp tới. Hãy điều chỉnh lớp trước.");
        }

        room.setName(normalizedName);
        room.setRoomType(request.roomType());
        room.setDescription(trimOrNull(request.description()));
        room.setCapacity(request.capacity());
        room.setEquipmentCount(request.equipmentCount());
        room.setEquipmentHighlights(joinLines(request.equipmentHighlights()));

        return RoomResponse.from(roomRepository.save(room));
    }

    @Transactional
    public RoomResponse updateRoomStatus(Long id, UpdateRoomStatusRequest request) {
        Room room = findRoomOrThrow(id);
        if (request.status() != RoomStatus.ACTIVE && roomRepository.countUpcomingScheduledByRoomId(id) > 0) {
            throw new ConflictException("Phòng tập đang có lịch tập sắp diễn ra, vui lòng hủy hoặc chuyển lịch trước");
        }
        room.setStatus(request.status());
        return RoomResponse.from(roomRepository.save(room));
    }

    @Transactional
    public void deleteRoom(Long id) {
        Room room = findRoomOrThrow(id);
        if (roomRepository.countUpcomingScheduledByRoomId(id) > 0) {
            throw new ConflictException("Không thể xóa phòng tập đang có lịch tập sắp diễn ra");
        }
        room.setDeleted(true);
        room.setStatus(RoomStatus.INACTIVE);
        roomRepository.save(room);
    }

    private Room findRoomOrThrow(Long id) {
        return roomRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phòng tập với id: " + id));
    }

    private String resolveRoomCode(String rawCode) {
        if (StringUtils.hasText(rawCode)) {
            String normalized = rawCode.trim().toUpperCase();
            if (roomRepository.existsByCodeIgnoreCase(normalized)) {
                throw new ConflictException("Mã phòng tập đã tồn tại: " + normalized);
            }
            return normalized;
        }
        for (int i = 0; i < 10; i++) {
            String candidate = "R-" + (1000 + SECURE_RANDOM.nextInt(9000));
            if (!roomRepository.existsByCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return "R-" + (System.currentTimeMillis() % 1_000_000);
    }
}
