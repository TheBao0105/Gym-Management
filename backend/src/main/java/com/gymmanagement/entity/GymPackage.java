package com.gymmanagement.entity;

import com.gymmanagement.enums.PackageCategory;
import com.gymmanagement.enums.PackageStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "gym_packages")
@Getter
@Setter
@NoArgsConstructor
public class GymPackage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String benefits;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal price;

    @Column(name = "original_price", precision = 15, scale = 2)
    private BigDecimal originalPrice;

    @Column(name = "duration_months", nullable = false)
    private Integer durationMonths;

    @Column(name = "duration_days", nullable = false)
    private Integer durationDays;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private PackageCategory category;

    @Column(name = "pt_sessions_included", nullable = false)
    private Integer ptSessionsIncluded = 0;

    @Column(name = "allow_sauna", nullable = false)
    private boolean allowSauna = false;

    @Column(name = "allow_guests", nullable = false)
    private boolean allowGuests = false;

    @Column(name = "is_popular", nullable = false)
    private boolean popular = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PackageStatus status = PackageStatus.ACTIVE;

    @Column(nullable = false)
    private boolean deleted = false;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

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
            this.status = PackageStatus.ACTIVE;
        }
        if (this.ptSessionsIncluded == null) {
            this.ptSessionsIncluded = 0;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
