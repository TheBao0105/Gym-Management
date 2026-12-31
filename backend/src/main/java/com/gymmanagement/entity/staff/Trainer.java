package com.gymmanagement.entity.staff;

import com.gymmanagement.enums.staff.TrainerLevel;
import com.gymmanagement.enums.staff.TrainerStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Formula;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "trainers")
@Getter
@Setter
@NoArgsConstructor
public class Trainer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(length = 100)
    private String nickname;

    @Column(length = 20)
    private String phone;

    @Column(length = 150)
    private String email;

    @Column(length = 1000)
    private String specialties;

    @Column(length = 2000)
    private String certifications;

    @Column(length = 2000)
    private String bio;

    @Column(name = "experience_years")
    private Integer experienceYears;

    @Enumerated(EnumType.STRING)
    @Column(name = "trainer_level", length = 12, nullable = false)
    private TrainerLevel trainerLevel = TrainerLevel.STANDARD;

    @Column(name = "all_pt_packages", nullable = false)
    private boolean allPtPackages = true;

    @ElementCollection
    @CollectionTable(name = "trainer_packages", joinColumns = @JoinColumn(name = "trainer_id"))
    @Column(name = "package_id", nullable = false)
    @BatchSize(size = 64)
    private Set<Long> ptPackageIds = new HashSet<>();

    public boolean acceptsPtPackage(Long packageId) {
        return allPtPackages || ptPackageIds.contains(packageId);
    }

    @Column(name = "session_rate")
    private Long sessionRate;

    @Column(name = "no_show_percent", nullable = false)
    private int noShowPercent = 50;

    @Column(name = "user_id")
    private Long userId;

    @Formula("(select count(*) from users u where u.id = user_id and u.status = 'ACTIVE' and u.role = 'TRAINER')")
    private int activeLoginCount;

    public boolean canTakePersonalBookings() {
        return !deleted && status == TrainerStatus.ACTIVE && sessionRate != null && userId != null && activeLoginCount == 1;
    }

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TrainerStatus status = TrainerStatus.ACTIVE;

    @Column(nullable = false)
    private boolean deleted;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.status == null) {
            this.status = TrainerStatus.ACTIVE;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
