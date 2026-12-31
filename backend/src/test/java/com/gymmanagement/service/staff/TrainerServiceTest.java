package com.gymmanagement.service.staff;

import com.gymmanagement.dto.request.staff.CreateTrainerRequest;
import com.gymmanagement.dto.request.staff.UpdateTrainerRequest;
import com.gymmanagement.dto.request.staff.UpdateTrainerStatusRequest;
import com.gymmanagement.dto.response.staff.TrainerResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.staff.TrainerStatus;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.staff.TrainerRepository;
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
class TrainerServiceTest {

    @Mock
    private TrainerRepository trainerRepository;

    @InjectMocks
    private TrainerService trainerService;

    private Trainer activeTrainer;
    private Trainer onLeaveTrainer;

    @BeforeEach
    void setUp() {
        activeTrainer = new Trainer();
        activeTrainer.setId(1L);
        activeTrainer.setCode("PT-01");
        activeTrainer.setFullName("Nguyễn Tuấn Anh");
        activeTrainer.setEmail("tuananh@apex.gym");
        activeTrainer.setPhone("0903344556");
        activeTrainer.setStatus(TrainerStatus.ACTIVE);

        onLeaveTrainer = new Trainer();
        onLeaveTrainer.setId(2L);
        onLeaveTrainer.setCode("PT-02");
        onLeaveTrainer.setFullName("Coach Nghỉ Phép");
        onLeaveTrainer.setStatus(TrainerStatus.ON_LEAVE);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createTrainerSuccess() {
        when(trainerRepository.existsByEmailIgnoreCaseAndDeletedFalse("new.pt@apex.gym")).thenReturn(false);
        when(trainerRepository.existsByPhoneAndDeletedFalse("0901234567")).thenReturn(false);
        when(trainerRepository.existsByCodeIgnoreCase("PT-99")).thenReturn(false);
        when(trainerRepository.save(any(Trainer.class))).thenAnswer(inv -> {
            Trainer t = inv.getArgument(0);
            t.setId(10L);
            return t;
        });

        TrainerResponse res = trainerService.createTrainer(new CreateTrainerRequest(
                "pt-99", "Lê Văn PT", "Coach Leo", "0901234567", "new.pt@apex.gym",
                List.of("Tăng cơ", "HIIT"), List.of("NASM CPT"), "Bio", 5, null
        ));

        assertThat(res.id()).isEqualTo(10L);
        assertThat(res.code()).isEqualTo("PT-99");
        assertThat(res.specialties()).containsExactly("Tăng cơ", "HIIT");
    }

    @Test
    void createTrainerThrowsWhenEmailDuplicate() {
        when(trainerRepository.existsByEmailIgnoreCaseAndDeletedFalse("tuananh@apex.gym")).thenReturn(true);

        assertThatThrownBy(() -> trainerService.createTrainer(new CreateTrainerRequest(
                "PT-99", "Dup", null, null, "tuananh@apex.gym", null, null, null, 2, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void updateTrainerSuccess() {
        when(trainerRepository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(activeTrainer));
        when(trainerRepository.existsByEmailIgnoreCaseAndDeletedFalseAndIdNot("tuananh@apex.gym", 1L)).thenReturn(false);
        when(trainerRepository.existsByPhoneAndDeletedFalseAndIdNot("0903344556", 1L)).thenReturn(false);
        when(trainerRepository.save(any(Trainer.class))).thenAnswer(inv -> inv.getArgument(0));

        TrainerResponse res = trainerService.updateTrainer(1L, new UpdateTrainerRequest(
                "Nguyễn Tuấn Anh Pro", "Coach Kevin", "0903344556", "tuananh@apex.gym",
                List.of("Hypertrophy"), List.of("NASM"), "Bio mới", 8, null
        ));

        assertThat(res.fullName()).isEqualTo("Nguyễn Tuấn Anh Pro");
        assertThat(res.experienceYears()).isEqualTo(8);
    }

    @Test
    void updateTrainerStatusThrowsWhenUpcomingSchedulesExist() {
        when(trainerRepository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(activeTrainer));
        when(trainerRepository.countUpcomingScheduledByTrainerId(1L)).thenReturn(2L);

        assertThatThrownBy(() -> trainerService.updateTrainerStatus(1L, new UpdateTrainerStatusRequest(TrainerStatus.ON_LEAVE)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void cannotDisableTrainerBeforePendingSessionsAreSettled() {
        when(trainerRepository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(activeTrainer));
        when(trainerRepository.countOpenPtSessions(1L)).thenReturn(1L);

        assertThatThrownBy(() -> trainerService.updateTrainerStatus(1L, new UpdateTrainerStatusRequest(TrainerStatus.INACTIVE)))
                .isInstanceOf(ConflictException.class);
        assertThat(activeTrainer.getStatus()).isEqualTo(TrainerStatus.ACTIVE);
    }

    @Test
    void memberCannotViewInactiveOrOnLeaveTrainer() {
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

        when(trainerRepository.findByIdAndDeletedFalse(2L)).thenReturn(Optional.of(onLeaveTrainer));

        assertThatThrownBy(() -> trainerService.getTrainerById(2L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
