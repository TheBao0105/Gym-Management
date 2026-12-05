package com.gymmanagement.repository;

import com.gymmanagement.entity.Room;
import com.gymmanagement.enums.RoomStatus;
import com.gymmanagement.enums.RoomType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RoomRepository extends JpaRepository<Room, Long> {

    Optional<Room> findByIdAndDeletedFalse(Long id);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByNameIgnoreCaseAndDeletedFalse(String name);

    boolean existsByNameIgnoreCaseAndDeletedFalseAndIdNot(String name, Long id);

    @Query("""
            SELECT r FROM Room r
            WHERE r.deleted = false
              AND (:status IS NULL OR r.status = :status)
              AND (:roomType IS NULL OR r.roomType = :roomType)
              AND (:keyword IS NULL
                   OR LOWER(r.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
                   OR LOWER(r.code) LIKE LOWER(CONCAT('%', :keyword, '%')))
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
