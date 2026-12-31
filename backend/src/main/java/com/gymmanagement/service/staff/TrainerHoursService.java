package com.gymmanagement.service.staff;

import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TrainerHoursService {
    private final JdbcTemplate db;
    private final TrainerRepository trainers;
    private final ScheduleRepository schedules;

    public record Window(Long id, @Min(1) @Max(7) Integer weekday, @NotNull LocalDateTime start,
                         @NotNull LocalDateTime end) {}

    public List<Window> hours(Long trainer) {
        if (trainer == null) return List.of();
        return db.query("SELECT id,weekday_no,starts_at,ends_at FROM trainer_hours WHERE trainer_id=? ORDER BY starts_at",
                (r,i) -> new Window(r.getLong(1), r.getObject(2, Integer.class),
                        r.getTimestamp(3).toLocalDateTime(), r.getTimestamp(4).toLocalDateTime()), trainer);
    }

    // An unconfigured weekday keeps the previous unrestricted behaviour.
    public static boolean unavailable(List<Window> windows, LocalDateTime start, LocalDateTime end) {
        boolean constrained = false, fits = false;
        for (var w : windows) {
            if (w.weekday() == null) {
                if (w.start().isBefore(end) && start.isBefore(w.end())) return true;
            } else if (w.weekday() == start.getDayOfWeek().getValue()) {
                constrained = true;
                fits |= start.toLocalDate().equals(end.toLocalDate())
                        && !start.toLocalTime().isBefore(w.start().toLocalTime())
                        && !end.toLocalTime().isAfter(w.end().toLocalTime());
            }
        }
        return constrained && !fits;
    }

    @Transactional
    public List<Window> change(Long trainer, Window add, Long remove) {
        trainers.findByIdForUpdate(trainer).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy HLV"));
        if (remove != null) {
            if (db.update("DELETE FROM trainer_hours WHERE id=? AND trainer_id=?", remove, trainer) != 1)
                throw new ResourceNotFoundException("Không tìm thấy khung giờ");
        } else {
            if (!add.start().isBefore(add.end()) || (add.weekday() != null &&
                    !add.start().toLocalDate().equals(add.end().toLocalDate())))
                throw new BadRequestException("Kiểm tra lại ngày và giờ làm việc");
            if (hours(trainer).stream().anyMatch(w -> add.weekday() == null
                    ? w.weekday() == null && w.start().isBefore(add.end()) && add.start().isBefore(w.end())
                    : add.weekday().equals(w.weekday()) && w.start().toLocalTime().isBefore(add.end().toLocalTime())
                        && add.start().toLocalTime().isBefore(w.end().toLocalTime())))
                throw new ConflictException("Khung giờ đã khai báo");
            db.update("INSERT INTO trainer_hours(trainer_id,weekday_no,starts_at,ends_at) VALUES (?,?,?,?)",
                    trainer, add.weekday(), add.start(), add.end());
        }
        var updated = hours(trainer);
        for (var slot : schedules.upcomingForTrainer(trainer, LocalDateTime.now())) {
            if (unavailable(updated, slot.getStartTime(), slot.getEndTime()))
                throw new ConflictException("Cần dời lịch " + slot.getTitle() + " ngày " + slot.getStartTime().toLocalDate());
        }
        return updated;
    }
}
