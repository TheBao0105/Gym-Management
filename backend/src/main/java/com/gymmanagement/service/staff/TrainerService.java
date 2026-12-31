package com.gymmanagement.service.staff;

import com.gymmanagement.dto.request.staff.CreateTrainerRequest;
import com.gymmanagement.dto.request.staff.UpdateTrainerRequest;
import com.gymmanagement.dto.request.staff.UpdateTrainerStatusRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.staff.TrainerResponse;
import com.gymmanagement.dto.response.staff.TrainerScheduleItemResponse;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.staff.TrainerStatus;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.staff.TrainerRepository;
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
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static com.gymmanagement.service.TextNormalizer.joinLines;
import static com.gymmanagement.service.TextNormalizer.trimOrNull;

@Service
@RequiredArgsConstructor
public class TrainerService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "code", "fullName", "experienceYears", "status", "createdAt");

    private final TrainerRepository trainerRepository;

    @Transactional(readOnly = true)
    public PageResponse<TrainerResponse> getTrainers(
            String keyword,
            String specialty,
            TrainerStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        TrainerStatus effectiveStatus = SecurityUtils.getCurrentUserRole() == Role.MEMBER
                ? TrainerStatus.ACTIVE
                : status;

        String sortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(direction, sortField));

        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        String normalizedSpecialty = TextNormalizer.searchTerm(specialty);

        Page<TrainerResponse> result = trainerRepository
                .searchTrainers(normalizedKeyword, normalizedSpecialty, effectiveStatus, pageable)
                .map(TrainerResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public TrainerResponse getTrainerById(Long id) {
        Trainer trainer = findTrainerOrThrow(id);
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER && trainer.getStatus() != TrainerStatus.ACTIVE) {
            throw new ResourceNotFoundException("Huấn luyện viên không tồn tại hoặc đang ngừng hoạt động");
        }
        return TrainerResponse.from(trainer);
    }

    @Transactional(readOnly = true)
    public List<TrainerScheduleItemResponse> getTrainerSchedules(Long id) {
        findTrainerOrThrow(id);
        return trainerRepository.findTrainerScheduleRows(id).stream()
                .map(row -> new TrainerScheduleItemResponse(
                        ((Number) row[0]).longValue(),
                        (String) row[1],
                        (String) row[2],
                        toLocalDateTime(row[3]),
                        toLocalDateTime(row[4]),
                        ((Number) row[5]).intValue(),
                        ((Number) row[6]).intValue(),
                        (String) row[7],
                        Boolean.TRUE.equals(row[8])
                ))
                .toList();
    }

    @Transactional
    public TrainerResponse createTrainer(CreateTrainerRequest request) {
        Trainer trainer = new Trainer();
        setContactDetails(trainer, request.email(), request.phone());
        trainer.setCode(resolveTrainerCode(request.code()));
        trainer.setFullName(request.fullName().trim());
        trainer.setNickname(trimOrNull(request.nickname()));
        trainer.setSpecialties(joinLines(request.specialties()));
        trainer.setCertifications(joinLines(request.certifications()));
        trainer.setBio(trimOrNull(request.bio()));
        trainer.setExperienceYears(request.experienceYears());
        if (request.trainerLevel() != null) trainer.setTrainerLevel(request.trainerLevel());
        trainer.setAvatarUrl(trimOrNull(request.avatarUrl()));

        return TrainerResponse.from(trainerRepository.save(trainer));
    }

    @Transactional
    public TrainerResponse updateTrainer(Long id, UpdateTrainerRequest request) {
        Trainer trainer = findTrainerOrThrow(id);
        if (request.trainerLevel() != null && request.trainerLevel() != trainer.getTrainerLevel()
                && trainerRepository.countUpcomingScheduledByTrainerId(id) > 0) {
            throw new ConflictException("Cần xử lý các lịch dạy sắp tới trước khi đổi hạng HLV");
        }
        setContactDetails(trainer, request.email(), request.phone());
        trainer.setFullName(request.fullName().trim());
        trainer.setNickname(trimOrNull(request.nickname()));
        trainer.setSpecialties(joinLines(request.specialties()));
        trainer.setCertifications(joinLines(request.certifications()));
        trainer.setBio(trimOrNull(request.bio()));
        trainer.setExperienceYears(request.experienceYears());
        if (request.trainerLevel() != null) trainer.setTrainerLevel(request.trainerLevel());
        trainer.setAvatarUrl(trimOrNull(request.avatarUrl()));

        return TrainerResponse.from(trainerRepository.save(trainer));
    }

    @Transactional
    public TrainerResponse updateTrainerStatus(Long id, UpdateTrainerStatusRequest request) {
        Trainer trainer = findTrainerOrThrow(id);
        if (request.status() != TrainerStatus.ACTIVE && trainerRepository.countUpcomingScheduledByTrainerId(id) > 0) {
            throw new ConflictException("Huấn luyện viên đang có lịch dạy sắp diễn ra, vui lòng hủy hoặc chuyển lịch trước");
        }
        if (request.status() != TrainerStatus.ACTIVE && trainerRepository.countOpenPtSessions(id) > 0) {
            throw new ConflictException("Cần chốt buổi PT trước khi ngừng hoạt động HLV");
        }
        trainer.setStatus(request.status());
        return TrainerResponse.from(trainerRepository.save(trainer));
    }

    @Transactional
    public void deleteTrainer(Long id) {
        Trainer trainer = findTrainerOrThrow(id);
        if (trainerRepository.countUpcomingScheduledByTrainerId(id) > 0) {
            throw new ConflictException("Không thể xóa huấn luyện viên đang có lịch dạy sắp diễn ra");
        }
        if (trainerRepository.countOpenPtSessions(id) > 0) {
            throw new ConflictException("Cần chốt buổi PT trước khi xóa HLV");
        }
        trainer.setDeleted(true);
        trainer.setStatus(TrainerStatus.INACTIVE);
        trainerRepository.save(trainer);
    }

    private Trainer findTrainerOrThrow(Long id) {
        return trainerRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy huấn luyện viên với id: " + id));
    }

    private String resolveTrainerCode(String rawCode) {
        if (StringUtils.hasText(rawCode)) {
            String normalized = rawCode.trim().toUpperCase();
            if (trainerRepository.existsByCodeIgnoreCase(normalized)) {
                throw new ConflictException("Mã huấn luyện viên đã tồn tại: " + normalized);
            }
            return normalized;
        }
        for (int i = 0; i < 10; i++) {
            String candidate = "PT-" + (1000 + SECURE_RANDOM.nextInt(9000));
            if (!trainerRepository.existsByCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return "PT-" + (System.currentTimeMillis() % 1_000_000);
    }

    private static LocalDateTime toLocalDateTime(Object value) {
        if (value instanceof LocalDateTime ldt) {
            return ldt;
        }
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime();
        }
        return null;
    }

    private void setContactDetails(Trainer trainer, String rawEmail, String rawPhone) {
        Long id = trainer.getId();
        String email = StringUtils.hasText(rawEmail) ? rawEmail.trim().toLowerCase() : null;
        String phone = trimOrNull(rawPhone);
        if (email != null && (id == null
                ? trainerRepository.existsByEmailIgnoreCaseAndDeletedFalse(email)
                : trainerRepository.existsByEmailIgnoreCaseAndDeletedFalseAndIdNot(email, id))) {
            throw new ConflictException("Email huấn luyện viên đã tồn tại: " + email);
        }
        if (phone != null && (id == null
                ? trainerRepository.existsByPhoneAndDeletedFalse(phone)
                : trainerRepository.existsByPhoneAndDeletedFalseAndIdNot(phone, id))) {
            throw new ConflictException("Số điện thoại huấn luyện viên đã tồn tại: " + phone);
        }
        trainer.setEmail(email);
        trainer.setPhone(phone);
    }
}
