package com.gymmanagement.service.staff;

import com.gymmanagement.dto.request.staff.CreateEmployeeRequest;
import com.gymmanagement.dto.request.staff.UpdateEmployeeRequest;
import com.gymmanagement.dto.request.staff.UpdateEmployeeStatusRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.staff.EmployeeResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.staff.Employee;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.staff.EmployeeStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.RefreshTokenRepository;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.staff.EmployeeRepository;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.service.TextNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static com.gymmanagement.service.TextNormalizer.trimOrNull;

@Service
@RequiredArgsConstructor
public class EmployeeService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Map<String, String> SORT_FIELD_MAP = Map.of(
            "id", "id",
            "employeeCode", "employeeCode",
            "fullName", "user.fullName",
            "hireDate", "hireDate",
            "status", "status",
            "createdAt", "createdAt"
    );

    private final EmployeeRepository employeeRepository;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional(readOnly = true)
    public PageResponse<EmployeeResponse> getEmployees(
            String keyword,
            String position,
            EmployeeStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        String sortField = SORT_FIELD_MAP.getOrDefault(sortBy, "createdAt");
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(direction, sortField));

        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        String normalizedPosition = TextNormalizer.searchTerm(position);

        Page<EmployeeResponse> result = employeeRepository.searchEmployees(normalizedKeyword, normalizedPosition, status, pageable)
                .map(EmployeeResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public EmployeeResponse getEmployeeById(Long id) {
        return EmployeeResponse.from(findEmployeeOrThrow(id));
    }

    @Transactional
    public EmployeeResponse createEmployee(CreateEmployeeRequest request) {
        String employeeCode = resolveEmployeeCode(request.employeeCode());
        User user = resolveOrCreateEmployeeUser(request);

        Employee employee = new Employee();
        employee.setUser(user);
        employee.setEmployeeCode(employeeCode);
        employee.setGender(request.gender());
        employee.setDateOfBirth(request.dateOfBirth());
        employee.setAddress(trimOrNull(request.address()));
        employee.setPosition(trimOrNull(request.position()));
        employee.setShift(request.shift());
        employee.setSalary(request.salary());
        employee.setHireDate(request.hireDate() != null ? request.hireDate() : LocalDate.now());
        employee.setNotes(trimOrNull(request.notes()));

        return EmployeeResponse.from(employeeRepository.save(employee));
    }

    @Transactional
    public EmployeeResponse updateEmployee(Long id, UpdateEmployeeRequest request) {
        Employee employee = findEmployeeOrThrow(id);
        User user = requireEmployeeAccount(employee);

        String normalizedPhone = trimOrNull(request.phone());
        if (normalizedPhone != null && userRepository.existsByPhoneAndIdNot(normalizedPhone, user.getId())) {
            throw new ConflictException("Số điện thoại này đã được sử dụng bởi tài khoản khác");
        }

        user.setFullName(request.fullName().trim());
        user.setPhone(normalizedPhone);
        userRepository.save(user);

        employee.setGender(request.gender());
        employee.setDateOfBirth(request.dateOfBirth());
        employee.setAddress(trimOrNull(request.address()));
        employee.setPosition(trimOrNull(request.position()));
        employee.setShift(request.shift());
        employee.setSalary(request.salary());
        if (request.hireDate() != null) {
            employee.setHireDate(request.hireDate());
        }
        employee.setNotes(trimOrNull(request.notes()));

        return EmployeeResponse.from(employeeRepository.save(employee));
    }

    @Transactional
    public EmployeeResponse updateEmployeeStatus(Long id, UpdateEmployeeStatusRequest request) {
        Employee employee = findEmployeeOrThrow(id);
        User user = requireEmployeeAccount(employee);

        employee.setStatus(request.status());
        Employee saved = employeeRepository.save(employee);

        boolean shouldLock = request.status() == EmployeeStatus.TERMINATED
                && (request.lockUserAccount() == null || request.lockUserAccount());

        if (shouldLock) {
            Long currentUserId = SecurityUtils.getCurrentUserId();
            if (user.getId().equals(currentUserId)) {
                throw new BadRequestException("Không thể tự khóa tài khoản đang đăng nhập");
            }
            user.setStatus(UserStatus.LOCKED);
            userRepository.save(user);
            refreshTokenRepository.revokeAllActiveByUserId(user.getId(), LocalDateTime.now());
        } else if (request.status() == EmployeeStatus.ACTIVE && Boolean.FALSE.equals(request.lockUserAccount())) {
            user.setStatus(UserStatus.ACTIVE);
            userRepository.save(user);
        }

        return EmployeeResponse.from(saved);
    }

    private User requireEmployeeAccount(Employee employee) {
        User user = employee.getUser();
        if (user.getRole() != Role.EMPLOYEE) {
            throw new ConflictException("Tài khoản đã đổi vai trò. Không thể cập nhật qua hồ sơ nhân viên cũ.");
        }
        return user;
    }

    private User resolveOrCreateEmployeeUser(CreateEmployeeRequest request) {
        if (request.userId() != null) {
            User existing = userRepository.lockUser(request.userId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản với id: " + request.userId()));
            if (existing.getRole() != Role.EMPLOYEE) {
                throw new BadRequestException("Chỉ được liên kết tài khoản có vai trò EMPLOYEE");
            }
            if (employeeRepository.existsByUserId(existing.getId())) {
                throw new ConflictException("Tài khoản này đã có hồ sơ nhân viên");
            }
            return existing;
        }

        if (!StringUtils.hasText(request.fullName()) || !StringUtils.hasText(request.email()) || !StringUtils.hasText(request.password())) {
            throw new BadRequestException("Vui lòng nhập đầy đủ họ tên, email và mật khẩu để tạo tài khoản nhân viên mới");
        }

        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = trimOrNull(request.phone());

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Email này đã tồn tại trong hệ thống");
        }
        if (normalizedPhone != null && userRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException("Số điện thoại này đã tồn tại trong hệ thống");
        }

        User newUser = new User(request.fullName().trim(), normalizedEmail, normalizedPhone,
                passwordEncoder.encode(request.password()), Role.EMPLOYEE);
        return userRepository.save(newUser);
    }

    private String resolveEmployeeCode(String rawCode) {
        if (StringUtils.hasText(rawCode)) {
            String normalized = rawCode.trim().toUpperCase();
            if (employeeRepository.existsByEmployeeCodeIgnoreCase(normalized)) {
                throw new ConflictException("Mã nhân viên này đã tồn tại: " + normalized);
            }
            return normalized;
        }
        for (int i = 0; i < 10; i++) {
            String candidate = "NV-" + (1000 + SECURE_RANDOM.nextInt(9000));
            if (!employeeRepository.existsByEmployeeCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return "NV-" + (System.currentTimeMillis() % 1_000_000);
    }

    private Employee findEmployeeOrThrow(Long id) {
        return employeeRepository.findByIdWithUser(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy nhân viên với id: " + id));
    }
}
