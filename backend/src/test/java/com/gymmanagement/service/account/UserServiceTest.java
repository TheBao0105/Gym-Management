package com.gymmanagement.service.account;

import com.gymmanagement.dto.request.account.CreateUserRequest;
import com.gymmanagement.dto.request.account.UpdateUserRequest;
import com.gymmanagement.dto.request.account.UpdateUserRoleRequest;
import com.gymmanagement.dto.request.account.UpdateUserStatusRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.account.UserResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.RefreshTokenRepository;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    private User adminUser;
    private User targetUser;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setEmail("admin@apex.gym");
        adminUser.setPasswordHash("hash");
        adminUser.setFullName("Admin");
        adminUser.setRole(Role.ADMIN);
        adminUser.setStatus(UserStatus.ACTIVE);

        targetUser = new User();
        targetUser.setId(2L);
        targetUser.setEmail("emp@apex.gym");
        targetUser.setPasswordHash("hash2");
        targetUser.setFullName("Employee One");
        targetUser.setPhone("0912345678");
        targetUser.setRole(Role.EMPLOYEE);
        targetUser.setStatus(UserStatus.ACTIVE);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getUsersReturnsPagedResult() {
        when(userRepository.searchUsers(eq("emp"), eq(Role.EMPLOYEE), eq(UserStatus.ACTIVE), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(targetUser)));

        PageResponse<UserResponse> res = userService.getUsers(" emp ", Role.EMPLOYEE, UserStatus.ACTIVE, 0, 10, "createdAt", "desc");

        assertThat(res.content()).hasSize(1);
        assertThat(res.content().getFirst().email()).isEqualTo("emp@apex.gym");
    }

    @Test
    void getUserByIdThrowsWhenNotFound() {
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUserById(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createUserEncodesPasswordAndNormalizesEmail() {
        when(userRepository.existsByEmailIgnoreCase("new@apex.gym")).thenReturn(false);
        when(userRepository.existsByPhone("0901112223")).thenReturn(false);
        when(passwordEncoder.encode("Secret@123")).thenReturn("bcrypt-hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(5L);
            return u;
        });

        UserResponse res = userService.createUser(new CreateUserRequest(
                "New Staff", "NEW@apex.gym", "0901112223", "Secret@123", Role.EMPLOYEE
        ));

        assertThat(res.id()).isEqualTo(5L);
        assertThat(res.email()).isEqualTo("new@apex.gym");
        assertThat(res.role()).isEqualTo(Role.EMPLOYEE);
    }

    @Test
    void createUserThrowsConflictOnDuplicateEmail() {
        when(userRepository.existsByEmailIgnoreCase("emp@apex.gym")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(new CreateUserRequest(
                "Dup", "emp@apex.gym", null, "Secret@123", Role.EMPLOYEE
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void updateUserThrowsConflictOnDuplicatePhone() {
        when(userRepository.lockUser(2L)).thenReturn(Optional.of(targetUser));
        when(userRepository.existsByPhoneAndIdNot("0999888777", 2L)).thenReturn(true);

        assertThatThrownBy(() -> userService.updateUser(2L, new UpdateUserRequest("Updated", "0999888777", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updateUserStatusLockRevokesRefreshTokens() {
        setCurrentUser(adminUser);
        when(userRepository.findById(2L)).thenReturn(Optional.of(targetUser));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse res = userService.updateUserStatus(2L, new UpdateUserStatusRequest(UserStatus.LOCKED));

        assertThat(res.status()).isEqualTo(UserStatus.LOCKED);
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(2L), any(LocalDateTime.class));
    }

    @Test
    void updateUserStatusRejectsSelfLock() {
        setCurrentUser(adminUser);
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminUser));

        assertThatThrownBy(() -> userService.updateUserStatus(1L, new UpdateUserStatusRequest(UserStatus.LOCKED)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void updateUserRoleRejectsSelfRoleChange() {
        setCurrentUser(adminUser);
        when(userRepository.lockUser(1L)).thenReturn(Optional.of(adminUser));

        assertThatThrownBy(() -> userService.updateUserRole(1L, new UpdateUserRoleRequest(Role.MEMBER)))
                .isInstanceOf(BadRequestException.class);
    }

    private void setCurrentUser(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }
}
