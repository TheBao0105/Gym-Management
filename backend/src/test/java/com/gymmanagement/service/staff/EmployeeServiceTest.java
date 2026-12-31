package com.gymmanagement.service.staff;

import com.gymmanagement.dto.request.staff.CreateEmployeeRequest;
import com.gymmanagement.dto.request.staff.UpdateEmployeeRequest;
import com.gymmanagement.dto.request.staff.UpdateEmployeeStatusRequest;
import com.gymmanagement.dto.response.staff.EmployeeResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.staff.Employee;
import com.gymmanagement.enums.account.Gender;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.staff.EmployeeShift;
import com.gymmanagement.enums.staff.EmployeeStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.RefreshTokenRepository;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.staff.EmployeeRepository;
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
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmployeeServiceTest {

    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private EmployeeService employeeService;

    private User adminUser;
    private User empUser;
    private Employee employee;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setEmail("admin@apex.gym");
        adminUser.setPasswordHash("hash");
        adminUser.setFullName("Admin");
        adminUser.setRole(Role.ADMIN);
        adminUser.setStatus(UserStatus.ACTIVE);

        empUser = new User();
        empUser.setId(2L);
        empUser.setEmail("linh@apex.gym");
        empUser.setPasswordHash("hash2");
        empUser.setFullName("Lê Thùy Linh");
        empUser.setPhone("0912345678");
        empUser.setRole(Role.EMPLOYEE);
        empUser.setStatus(UserStatus.ACTIVE);

        employee = new Employee();
        employee.setId(10L);
        employee.setUser(empUser);
        employee.setEmployeeCode("NV-01");
        employee.setPosition("Lễ tân");
        employee.setShift(EmployeeShift.MORNING);
        employee.setSalary(new BigDecimal("12000000.00"));
        employee.setHireDate(LocalDate.of(2025, 1, 10));
        employee.setStatus(EmployeeStatus.ACTIVE);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createEmployeeWithNewUserSuccess() {
        when(employeeRepository.existsByEmployeeCodeIgnoreCase("NV-100")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("new.emp@apex.gym")).thenReturn(false);
        when(userRepository.existsByPhone("0901234567")).thenReturn(false);
        when(passwordEncoder.encode("Emp@123")).thenReturn("bcrypt");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(99L);
            return u;
        });
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> {
            Employee e = inv.getArgument(0);
            e.setId(50L);
            return e;
        });

        EmployeeResponse res = employeeService.createEmployee(new CreateEmployeeRequest(
                null, "Nguyễn Văn B", "new.emp@apex.gym", "0901234567", "Emp@123",
                "nv-100", Gender.MALE, LocalDate.of(1998, 5, 1), "Q1, TP.HCM",
                "Tư vấn viên", EmployeeShift.FULL_TIME, new BigDecimal("15000000"), LocalDate.now(), null
        ));

        assertThat(res.id()).isEqualTo(50L);
        assertThat(res.employeeCode()).isEqualTo("NV-100");
        assertThat(res.account().role()).isEqualTo(Role.EMPLOYEE);
    }

    @Test
    void createEmployeeThrowsWhenEmailDuplicate() {
        when(employeeRepository.existsByEmployeeCodeIgnoreCase("NV-100")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("linh@apex.gym")).thenReturn(true);

        assertThatThrownBy(() -> employeeService.createEmployee(new CreateEmployeeRequest(
                null, "Linh", "linh@apex.gym", "0901234567", "Emp@123",
                "NV-100", null, null, null, "Lễ tân", null, null, null, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void createEmployeeThrowsWhenPhoneDuplicate() {
        when(employeeRepository.existsByEmployeeCodeIgnoreCase("NV-100")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("x@apex.gym")).thenReturn(false);
        when(userRepository.existsByPhone("0912345678")).thenReturn(true);

        assertThatThrownBy(() -> employeeService.createEmployee(new CreateEmployeeRequest(
                null, "X", "x@apex.gym", "0912345678", "Emp@123",
                "NV-100", null, null, null, "Lễ tân", null, null, null, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void createEmployeeThrowsWhenEmployeeCodeDuplicate() {
        when(employeeRepository.existsByEmployeeCodeIgnoreCase("NV-01")).thenReturn(true);

        assertThatThrownBy(() -> employeeService.createEmployee(new CreateEmployeeRequest(
                null, "X", "x@apex.gym", "0901234567", "Emp@123",
                "NV-01", null, null, null, "Lễ tân", null, null, null, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void createEmployeeThrowsWhenLinkedUserNotFound() {
        when(employeeRepository.existsByEmployeeCodeIgnoreCase("NV-100")).thenReturn(false);
        when(userRepository.lockUser(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> employeeService.createEmployee(new CreateEmployeeRequest(
                404L, null, null, null, null, "NV-100",
                null, null, null, null, null, null, null, null
        ))).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createEmployeeThrowsWhenLinkedUserIsNotEmployeeRole() {
        when(employeeRepository.existsByEmployeeCodeIgnoreCase("NV-100")).thenReturn(false);
        when(userRepository.lockUser(1L)).thenReturn(Optional.of(adminUser));

        assertThatThrownBy(() -> employeeService.createEmployee(new CreateEmployeeRequest(
                1L, null, null, null, null, "NV-100",
                null, null, null, null, null, null, null, null
        ))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void createEmployeeThrowsWhenLinkedUserAlreadyHasProfile() {
        when(employeeRepository.existsByEmployeeCodeIgnoreCase("NV-100")).thenReturn(false);
        when(userRepository.lockUser(2L)).thenReturn(Optional.of(empUser));
        when(employeeRepository.existsByUserId(2L)).thenReturn(true);

        assertThatThrownBy(() -> employeeService.createEmployee(new CreateEmployeeRequest(
                2L, null, null, null, null, "NV-100",
                null, null, null, null, null, null, null, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void oldEmployeeProfileCannotLockAnotherRole() {
        empUser.setRole(Role.ADMIN);
        when(employeeRepository.findByIdWithUser(10L)).thenReturn(Optional.of(employee));
        assertThatThrownBy(() -> employeeService.updateEmployeeStatus(10L,
                new UpdateEmployeeStatusRequest(EmployeeStatus.TERMINATED, true)))
                .isInstanceOf(ConflictException.class);
        assertThat(empUser.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void updateEmployeeSuccess() {
        when(employeeRepository.findByIdWithUser(10L)).thenReturn(Optional.of(employee));
        when(userRepository.existsByPhoneAndIdNot("0988777666", 2L)).thenReturn(false);
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));

        EmployeeResponse res = employeeService.updateEmployee(10L, new UpdateEmployeeRequest(
                "Lê Thùy Linh Updated", "0988777666", Gender.FEMALE,
                LocalDate.of(1997, 3, 20), "Q3, TP.HCM", "Trưởng ca",
                EmployeeShift.AFTERNOON, new BigDecimal("18000000"),
                LocalDate.of(2025, 1, 10), "Ghi chú"
        ));

        assertThat(res.fullName()).isEqualTo("Lê Thùy Linh Updated");
        assertThat(res.position()).isEqualTo("Trưởng ca");
        assertThat(res.address()).isEqualTo("Q3, TP.HCM");
    }

    @Test
    void getEmployeeByIdThrowsWhenNotFound() {
        when(employeeRepository.findByIdWithUser(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> employeeService.getEmployeeById(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateEmployeeStatusTerminatedLocksUserAndRevokesTokens() {
        CustomUserDetails details = new CustomUserDetails(adminUser);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
        when(employeeRepository.findByIdWithUser(10L)).thenReturn(Optional.of(employee));
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));

        EmployeeResponse res = employeeService.updateEmployeeStatus(10L, new UpdateEmployeeStatusRequest(
                EmployeeStatus.TERMINATED, true
        ));

        assertThat(res.status()).isEqualTo(EmployeeStatus.TERMINATED);
        assertThat(empUser.getStatus()).isEqualTo(UserStatus.LOCKED);
        verify(userRepository).save(empUser);
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(2L), any(LocalDateTime.class));
    }
}
