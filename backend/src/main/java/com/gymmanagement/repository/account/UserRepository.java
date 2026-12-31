package com.gymmanagement.repository.account;

import com.gymmanagement.entity.account.User;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.List;
import java.util.Set;

public interface UserRepository extends JpaRepository<User, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id=:id")
    Optional<User> lockUser(@Param("id") long id);

    Optional<User> findByEmailIgnoreCase(String email);

    @Query("""
            SELECT u.id FROM User u WHERE u.id IN :ids AND (
              (u.role=com.gymmanagement.enums.account.Role.EMPLOYEE AND EXISTS (SELECT e.id FROM Employee e WHERE e.user=u))
              OR (u.role=com.gymmanagement.enums.account.Role.TRAINER AND EXISTS
                (SELECT t.id FROM Trainer t WHERE t.userId=u.id AND t.deleted=false)))
            """)
    Set<Long> linkedStaffIds(@Param("ids") List<Long> ids);

    @Query(value = """
            SELECT CAST(CASE WHEN EXISTS (SELECT 1 FROM members m WHERE m.user_id=:id AND m.deleted=0 AND (
              EXISTS (SELECT 1 FROM memberships ms WHERE ms.member_id=m.id AND
                (ms.status='PENDING' OR (ms.status='ACTIVE' AND ms.end_date>=:today)))
              OR EXISTS (SELECT 1 FROM bookings b WHERE b.member_id=m.id AND b.status='BOOKED')
              OR EXISTS (SELECT 1 FROM check_ins c WHERE c.member_id=m.id AND c.status='CHECKED_IN')
            )) THEN 1 ELSE 0 END AS bit)
            """, nativeQuery = true)
    boolean hasOpenMemberWork(@Param("id") Long id, @Param("today") java.time.LocalDate today);

    @Query("SELECT COUNT(t)>0 FROM Trainer t WHERE t.userId=:id AND t.deleted=false")
    boolean linkedToTrainer(@Param("id") Long id);

    @Query("SELECT COUNT(e)>0 FROM Employee e WHERE e.user.id=:id AND e.status<>com.gymmanagement.enums.staff.EmployeeStatus.TERMINATED")
    boolean hasCurrentEmployment(@Param("id") Long id);
    boolean existsByEmailIgnoreCase(String email);
    boolean existsByPhone(String phone);
    boolean existsByPhoneAndIdNot(String phone, Long id);
    boolean existsByRole(Role role);

    @Query("""
            SELECT u FROM User u
            WHERE (:role IS NULL OR u.role = :role)
              AND (:status IS NULL OR u.status = :status)
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), COLLATE(u.fullName AS Latin1_General_100_CI_AI)) > 0
                   OR LOCATE(LOWER(:keyword), LOWER(u.email)) > 0
                   OR (u.phone IS NOT NULL AND LOCATE(LOWER(:keyword), u.phone) > 0))
            """)
    Page<User> searchUsers(
            @Param("keyword") String keyword,
            @Param("role") Role role,
            @Param("status") UserStatus status,
            Pageable pageable
    );
}
