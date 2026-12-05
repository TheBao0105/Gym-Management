package com.gymmanagement.repository;

import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.enums.PackageCategory;
import com.gymmanagement.enums.PackageStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PackageRepository extends JpaRepository<GymPackage, Long> {

    Optional<GymPackage> findByIdAndDeletedFalse(Long id);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByNameIgnoreCaseAndDeletedFalse(String name);

    boolean existsByNameIgnoreCaseAndDeletedFalseAndIdNot(String name, Long id);

    @Query("""
            SELECT p FROM GymPackage p
            WHERE p.deleted = false
              AND (:status IS NULL OR p.status = :status)
              AND (:category IS NULL OR p.category = :category)
              AND (:keyword IS NULL
                   OR LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(p.code) LIKE LOWER(CONCAT('%', :keyword, '%')))
            """)
    Page<GymPackage> searchPackages(
            @Param("keyword") String keyword,
            @Param("status") PackageStatus status,
            @Param("category") PackageCategory category,
            Pageable pageable
    );

    @Query(value = "SELECT COUNT(*) FROM memberships WHERE package_id = :packageId", nativeQuery = true)
    long countMembershipsByPackageId(@Param("packageId") Long packageId);
}
