package com.gymmanagement.dto.response;

import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.enums.PackageCategory;
import com.gymmanagement.enums.PackageStatus;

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
        Integer ptSessionsIncluded,
        boolean allowSauna,
        boolean allowGuests,
        boolean popular,
        PackageStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static PackageResponse from(GymPackage pkg) {
        List<String> benefitList = pkg.getBenefits() == null || pkg.getBenefits().isBlank()
                ? List.of()
                : Arrays.stream(pkg.getBenefits().split("\\r?\\n"))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();

        return new PackageResponse(
                pkg.getId(),
                pkg.getCode(),
                pkg.getName(),
                pkg.getDescription(),
                benefitList,
                pkg.getPrice(),
                pkg.getOriginalPrice(),
                pkg.getDurationDays(),
                pkg.getDurationMonths(),
                pkg.getCategory(),
                pkg.getPtSessionsIncluded(),
                pkg.isAllowSauna(),
                pkg.isAllowGuests(),
                pkg.isPopular(),
                pkg.getStatus(),
                pkg.getCreatedAt(),
                pkg.getUpdatedAt()
        );
    }
}
