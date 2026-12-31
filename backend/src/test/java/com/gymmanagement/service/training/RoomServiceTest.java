package com.gymmanagement.service.training;

import com.gymmanagement.dto.request.training.CreateRoomRequest;
import com.gymmanagement.dto.request.training.UpdateRoomRequest;
import com.gymmanagement.dto.request.training.UpdateRoomStatusRequest;
import com.gymmanagement.dto.response.training.RoomResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.RoomType;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.training.RoomRepository;
import com.gymmanagement.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomServiceTest {

    @Mock
    private RoomRepository roomRepository;

    @InjectMocks
    private RoomService roomService;

    private Room activeRoom;
    private Room maintenanceRoom;

    @BeforeEach
    void setUp() {
        activeRoom = new Room();
        activeRoom.setId(1L);
        activeRoom.setCode("R-YOGA");
        activeRoom.setName("Studio Yoga");
        activeRoom.setRoomType(RoomType.YOGA);
        activeRoom.setCapacity(25);
        activeRoom.setStatus(RoomStatus.ACTIVE);

        maintenanceRoom = new Room();
        maintenanceRoom.setId(2L);
        maintenanceRoom.setCode("R-BOX");
        maintenanceRoom.setName("Phòng Boxing");
        maintenanceRoom.setRoomType(RoomType.BOXING);
        maintenanceRoom.setCapacity(20);
        maintenanceRoom.setStatus(RoomStatus.MAINTENANCE);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createRoomSuccess() {
        when(roomRepository.existsByNameIgnoreCaseAndDeletedFalse("Phòng Cycling")).thenReturn(false);
        when(roomRepository.existsByCodeIgnoreCase("R-CYC")).thenReturn(false);
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> {
            Room r = inv.getArgument(0);
            r.setId(10L);
            return r;
        });

        RoomResponse res = roomService.createRoom(new CreateRoomRequest(
                "r-cyc", "Phòng Cycling", RoomType.CYCLING, "Xe đạp", 30, 30, List.of("Spin Bike")
        ));

        assertThat(res.id()).isEqualTo(10L);
        assertThat(res.code()).isEqualTo("R-CYC");
        assertThat(res.capacity()).isEqualTo(30);
    }

    @Test
    void createRoomThrowsWhenNameDuplicate() {
        when(roomRepository.existsByNameIgnoreCaseAndDeletedFalse("Studio Yoga")).thenReturn(true);

        assertThatThrownBy(() -> roomService.createRoom(new CreateRoomRequest(
                "R-NEW", "Studio Yoga", RoomType.YOGA, null, 20, null, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void updateRoomSuccess() {
        when(roomRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(activeRoom));
        when(roomRepository.existsByNameIgnoreCaseAndDeletedFalseAndIdNot("Studio Yoga Pro", 1L)).thenReturn(false);
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> inv.getArgument(0));

        RoomResponse res = roomService.updateRoom(1L, new UpdateRoomRequest(
                "Studio Yoga Pro", RoomType.YOGA, "Mới", 35, 40, List.of("Thảm Manduka")
        ));

        assertThat(res.name()).isEqualTo("Studio Yoga Pro");
        assertThat(res.capacity()).isEqualTo(35);
    }

    @Test
    void updateRoomStatusThrowsWhenUpcomingSchedulesExist() {
        when(roomRepository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(activeRoom));
        when(roomRepository.countUpcomingScheduledByRoomId(1L)).thenReturn(2L);

        assertThatThrownBy(() -> roomService.updateRoomStatus(1L, new UpdateRoomStatusRequest(RoomStatus.MAINTENANCE)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void deleteRoomThrowsWhenUpcomingSchedulesExist() {
        when(roomRepository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(activeRoom));
        when(roomRepository.countUpcomingScheduledByRoomId(1L)).thenReturn(1L);

        assertThatThrownBy(() -> roomService.deleteRoom(1L))
                .isInstanceOf(ConflictException.class);
        verify(roomRepository, never()).save(any());
    }

    @Test
    void memberCannotViewMaintenanceRoom() {
        User m = new User();
        m.setId(5L);
        m.setEmail("m@apex.gym");
        m.setPasswordHash("h");
        m.setFullName("M");
        m.setRole(Role.MEMBER);
        m.setStatus(UserStatus.ACTIVE);
        CustomUserDetails details = new CustomUserDetails(m);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );

        when(roomRepository.findByIdAndDeletedFalse(2L)).thenReturn(Optional.of(maintenanceRoom));

        assertThatThrownBy(() -> roomService.getRoomById(2L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
