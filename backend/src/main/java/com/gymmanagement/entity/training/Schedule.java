package com.gymmanagement.entity.training;

import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.enums.training.ScheduleIntensity;
import com.gymmanagement.enums.training.ScheduleStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "schedules")
@Getter
@Setter
@NoArgsConstructor
public class Schedule {
    private static final LocalTime OPEN = LocalTime.of(6, 0);
    private static final LocalTime CLOSE = LocalTime.of(22, 0);

    public static boolean openAt(LocalTime time) {
        return !time.isBefore(OPEN) && time.isBefore(CLOSE);
    }

    public static boolean withinHours(LocalDateTime start, LocalDateTime end) {
        return start.toLocalDate().equals(end.toLocalDate()) && openAt(start.toLocalTime())
                && end.isAfter(start) && !end.toLocalTime().isAfter(CLOSE);
    }


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "series_id", length = 36)
    private String seriesId;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 30)
    private String category;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ScheduleIntensity intensity;

    @Column(length = 1000)
    private String description;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trainer_id")
    private Trainer trainer;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Column(nullable = false)
    private Integer capacity;

    @Column(name = "personal_training", nullable = false)
    private boolean personalTraining;

    @Column(name = "booked_count", nullable = false)
    private Integer bookedCount = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ScheduleStatus status = ScheduleStatus.SCHEDULED;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.bookedCount == null) {
            this.bookedCount = 0;
        }
        if (this.status == null) {
            this.status = ScheduleStatus.SCHEDULED;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
