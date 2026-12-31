package com.gymmanagement.repository.membership;

import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.membership.PackageStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PackageRepository extends JpaRepository<GymPackage, Long> {

    Optional<GymPackage> findByIdAndDeletedFalse(Long id);

    @Query("""
            SELECT p FROM GymPackage p
            WHERE p.deleted=false AND p.status=com.gymmanagement.enums.membership.PackageStatus.ACTIVE
              AND p.category IN :catalog AND p.ptSessionsIncluded>0
            ORDER BY p.category, p.ptSessionsIncluded, p.durationDays, p.id
            """)
    List<GymPackage> findPtOffers(@Param("catalog") List<PackageCategory> catalog);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByNameIgnoreCaseAndDeletedFalse(String name);

    boolean existsByNameIgnoreCaseAndDeletedFalseAndIdNot(String name, Long id);

    default Page<GymPackage> searchPackages(String keyword, PackageStatus status, PackageCategory category, Pageable pageable) {
        return searchCatalog(keyword, status, category, PackageCategory.CATALOG, pageable);
    }

    @Query("""
            SELECT p FROM GymPackage p
            WHERE p.deleted = false AND p.category IN :catalog
              AND (:status IS NULL OR p.status = :status)
              AND (:category IS NULL OR p.category = :category)
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), COLLATE(p.name AS Latin1_General_100_CI_AI)) > 0
                   OR LOCATE(LOWER(:keyword), LOWER(p.code)) > 0)
            """)
    Page<GymPackage> searchCatalog(
            @Param("keyword") String keyword,
            @Param("status") PackageStatus status,
            @Param("category") PackageCategory category,
            @Param("catalog") List<PackageCategory> catalog,
            Pageable pageable
    );

    @Query(value = "SELECT COUNT(*) FROM memberships WHERE package_id = :packageId", nativeQuery = true)
    long countMembershipsByPackageId(@Param("packageId") Long packageId);
}
