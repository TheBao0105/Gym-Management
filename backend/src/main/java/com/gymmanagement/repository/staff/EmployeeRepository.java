package com.gymmanagement.repository.staff;

import com.gymmanagement.entity.staff.Employee;
import com.gymmanagement.enums.staff.EmployeeStatus;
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

    String SEARCH_FILTERS = """
            WHERE (:status IS NULL OR e.status = :status)
              AND (:position IS NULL OR LOCATE(LOWER(:position), COLLATE(e.position AS Latin1_General_100_CI_AI)) > 0)
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), COLLATE(u.fullName AS Latin1_General_100_CI_AI)) > 0
                   OR LOCATE(LOWER(:keyword), LOWER(u.email)) > 0
                   OR LOCATE(LOWER(:keyword), LOWER(e.employeeCode)) > 0
                   OR (u.phone IS NOT NULL AND LOCATE(LOWER(:keyword), u.phone) > 0))
            """;

    @Query(value = """
            SELECT e FROM Employee e
            JOIN FETCH e.user u
            """ + SEARCH_FILTERS,
            countQuery = """
                    SELECT COUNT(e) FROM Employee e
                    JOIN e.user u
                    """ + SEARCH_FILTERS)
    Page<Employee> searchEmployees(
            @Param("keyword") String keyword,
            @Param("position") String position,
            @Param("status") EmployeeStatus status,
            Pageable pageable
    );
}
