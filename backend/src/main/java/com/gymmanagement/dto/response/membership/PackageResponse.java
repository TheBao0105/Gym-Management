package com.gymmanagement.dto.response.membership;

import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.enums.staff.TrainerLevel;
import com.gymmanagement.enums.training.RoomType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

public record PackageResponse(
        Long id,
        String code,
        String name,
        String description,
        List<String> benefits,
        BigDecimal price,
        BigDecimal originalPrice,
        Integer durationDays,
        Integer durationMonths,
        PackageCategory category,
        boolean groupClasses,
        List<String> accessibleRooms,
        List<Coach> accessibleTrainers,
        Integer ptSessionsIncluded,
        boolean allowSauna,
        boolean popular,
        PackageStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public record Coach(Long id, String name, TrainerLevel level) {}

    public record Offer(Long id, String name, String description, List<String> benefits, BigDecimal price,
                        Integer durationDays, PackageCategory category, Integer ptSessionsIncluded,
                        boolean groupClasses, boolean allowSauna) {
        public static Offer from(GymPackage pkg) {
            return new Offer(pkg.getId(), pkg.getName(), pkg.getDescription(), benefitList(pkg), pkg.getPrice(),
                    pkg.getDurationDays(), pkg.getCategory(), pkg.getPtSessionsIncluded(),
                    pkg.getCategory().allowsGroups(), pkg.isAllowSauna());
        }
    }

    public static PackageResponse from(GymPackage pkg) {
        return from(pkg, List.of(), List.of());
    }

    public static PackageResponse from(GymPackage pkg, List<Room> rooms, List<Trainer> trainers) {
        PackageCategory tier = pkg.getCategory() == null ? PackageCategory.BASIC : pkg.getCategory();
        return new PackageResponse(
                pkg.getId(),
                pkg.getCode(),
                pkg.getName(),
                pkg.getDescription(),
                benefitList(pkg),
                pkg.getPrice(),
                pkg.getOriginalPrice(),
                pkg.getDurationDays(),
                pkg.getDurationMonths(),
                tier,
                tier.allowsGroups(),
                rooms.stream().filter(room -> room.getRoomType() != null && tier.rooms().contains(room.getRoomType())
                        && (room.getRoomType() != RoomType.SAUNA || pkg.isAllowSauna()))
                        .map(Room::getName).toList(),
                trainers.stream().filter(t -> pkg.getPtSessionsIncluded() > 0 && tier.allowsTrainer(t.getTrainerLevel())
                                && t.canTakePersonalBookings() && t.acceptsPtPackage(pkg.getId()))
                        .map(t -> new Coach(t.getId(), t.getFullName(), t.getTrainerLevel())).toList(),
                pkg.getPtSessionsIncluded(),
                pkg.isAllowSauna(),
                pkg.isPopular(),
                pkg.getStatus(),
                pkg.getCreatedAt(),
                pkg.getUpdatedAt()
        );
    }

    private static List<String> benefitList(GymPackage pkg) {
        return pkg.getBenefits() == null || pkg.getBenefits().isBlank()
                ? List.of()
                : Arrays.stream(pkg.getBenefits().split("\\r?\\n"))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();
    }
}
