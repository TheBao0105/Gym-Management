package com.gymmanagement.repository.training;

import com.gymmanagement.entity.training.Room;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.RoomType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RoomRepository extends JpaRepository<Room, Long> {

    java.util.List<Room> findByStatusAndDeletedFalseOrderByNameAsc(RoomStatus status);

    Optional<Room> findByIdAndDeletedFalse(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Room r WHERE r.id = :id AND r.deleted = false")
    Optional<Room> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END FROM Schedule s
            WHERE s.room.id = :roomId AND s.status = com.gymmanagement.enums.training.ScheduleStatus.SCHEDULED
              AND s.endTime > CURRENT_TIMESTAMP AND s.capacity > :capacity
            """)
    boolean hasScheduleExceedingCapacity(@Param("roomId") Long roomId, @Param("capacity") int capacity);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByNameIgnoreCaseAndDeletedFalse(String name);

    boolean existsByNameIgnoreCaseAndDeletedFalseAndIdNot(String name, Long id);

    @Query("""
            SELECT r FROM Room r
            WHERE r.deleted = false
              AND (:status IS NULL OR r.status = :status)
              AND (:roomType IS NULL OR r.roomType = :roomType)
              AND (:keyword IS NULL
                   OR LOCATE(LOWER(:keyword), COLLATE(r.name AS Latin1_General_100_CI_AI)) > 0
                   OR LOCATE(LOWER(:keyword), LOWER(r.code)) > 0)
            """)
    Page<Room> searchRooms(
            @Param("keyword") String keyword,
            @Param("roomType") RoomType roomType,
            @Param("status") RoomStatus status,
            Pageable pageable
    );

    @Query(value = "SELECT COUNT(*) FROM schedules WHERE room_id = :roomId AND status = 'SCHEDULED' AND end_time > SYSDATETIME()", nativeQuery = true)
    long countUpcomingScheduledByRoomId(@Param("roomId") Long roomId);
}
