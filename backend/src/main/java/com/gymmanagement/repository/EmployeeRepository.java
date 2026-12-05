package com.gymmanagement.repository;

import com.gymmanagement.entity.Employee;
import com.gymmanagement.enums.EmployeeStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    boolean existsByUserId(Long userId);

    boolean existsByEmployeeCodeIgnoreCase(String employeeCode);

    @Query("SELECT e FROM Employee e JOIN FETCH e.user WHERE e.id = :id")
    Optional<Employee> findByIdWithUser(@Param("id") Long id);

    @Query(
            value = """
                    SELECT e FROM Employee e
                    JOIN FETCH e.user u
                    WHERE (:status IS NULL OR e.status = :status)
                      AND (:position IS NULL OR LOWER(e.position) LIKE LOWER(CONCAT('%', :position, '%')))
                      AND (:keyword IS NULL
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(e.employeeCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR (u.phone IS NOT NULL AND u.phone LIKE CONCAT('%', :keyword, '%')))
                    """,
            countQuery = """
                    SELECT COUNT(e) FROM Employee e
                    JOIN e.user u
                    WHERE (:status IS NULL OR e.status = :status)
                      AND (:position IS NULL OR LOWER(e.position) LIKE LOWER(CONCAT('%', :position, '%')))
                      AND (:keyword IS NULL
                           OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(e.employeeCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR (u.phone IS NOT NULL AND u.phone LIKE CONCAT('%', :keyword, '%')))
                    """
    )
    Page<Employee> searchEmployees(
            @Param("keyword") String keyword,
            @Param("position") String position,
            @Param("status") EmployeeStatus status,
            Pageable pageable
    );
}
