package com.gymmanagement.service.membership;

import com.gymmanagement.dto.request.membership.CreatePackageRequest;
import com.gymmanagement.dto.request.membership.UpdatePackageRequest;
import com.gymmanagement.dto.request.membership.UpdatePackageStatusRequest;
import com.gymmanagement.dto.response.membership.PackageResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.membership.PackageRepository;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PackageServiceTest {

    @Mock
    private PackageRepository packageRepository;

    @InjectMocks
    private PackageService packageService;

    private GymPackage activePackage;
    private GymPackage inactivePackage;

    @BeforeEach
    void setUp() {
        activePackage = new GymPackage();
        activePackage.setId(1L);
        activePackage.setCategory(PackageCategory.STANDARD);
        activePackage.setCode("FIT-01M");
        activePackage.setName("Gói 1 Tháng");
        activePackage.setPrice(new BigDecimal("900000"));
        activePackage.setDurationDays(30);
        activePackage.setDurationMonths(1);
        activePackage.setStatus(PackageStatus.ACTIVE);

        inactivePackage = new GymPackage();
        inactivePackage.setId(2L);
        inactivePackage.setCode("OLD-01M");
        inactivePackage.setName("Gói Cũ");
        inactivePackage.setPrice(new BigDecimal("700000"));
        inactivePackage.setDurationDays(30);
        inactivePackage.setDurationMonths(1);
        inactivePackage.setStatus(PackageStatus.INACTIVE);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createPackageSuccess() {
        when(packageRepository.existsByNameIgnoreCaseAndDeletedFalse("Gói 1 Tháng Pro")).thenReturn(false);
        when(packageRepository.existsByCodeIgnoreCase("PRO-01M")).thenReturn(false);
        when(packageRepository.save(any(GymPackage.class))).thenAnswer(inv -> {
            GymPackage p = inv.getArgument(0);
            p.setId(10L);
            return p;
        });

        PackageResponse res = packageService.createPackage(new CreatePackageRequest(
                "pro-01m", "Gói 1 Tháng Pro", " Mô tả ", List.of(" Tập full máy ", "  ", "Yoga"),
                new BigDecimal("1200000"), new BigDecimal("1500000"),
                30, null, PackageCategory.PREMIUM, 1, false, true
        ));

        assertThat(res.id()).isEqualTo(10L);
        assertThat(res.code()).isEqualTo("PRO-01M");
        assertThat(res.description()).isEqualTo("Mô tả");
        assertThat(res.benefits()).containsExactly("Tập full máy", "Yoga");
        assertThat(res.durationDays()).isEqualTo(30);
        assertThat(res.durationMonths()).isEqualTo(1);
    }

    @Test
    void rejectsPlansWithPtAccessButNoSessions() {
        for (var tier : List.of(PackageCategory.PREMIUM, PackageCategory.PT_ONLY)) {
            assertThatThrownBy(() -> packageService.createPackage(new CreatePackageRequest(
                    "PT-EMPTY", "Empty pack", null, null, new BigDecimal("100000"), null,
                    30, 1, tier, 0, false, false
            ))).isInstanceOf(BadRequestException.class).hasMessageContaining("ít nhất một buổi");
        }
    }

    @Test
    void rejectsRetiredTiersAndSessionsOnGymOnlyPlans() {
        for (var tier : List.of(PackageCategory.SELF, PackageCategory.STANDARD, PackageCategory.BASIC,
                PackageCategory.SILVER, PackageCategory.GOLD, PackageCategory.DIAMOND)) {
            assertThatThrownBy(() -> packageService.createPackage(new CreatePackageRequest(
                    "GYM", "Gym", null, null, BigDecimal.TEN, null, 30, 1, tier, 1, false, false)))
                    .isInstanceOf(BadRequestException.class);
        }
    }

    @Test
    void createPackageThrowsWhenPriceZeroOrNegative() {
        when(packageRepository.existsByNameIgnoreCaseAndDeletedFalse("Test")).thenReturn(false);

        assertThatThrownBy(() -> packageService.createPackage(new CreatePackageRequest(
                "T1", "Test", null, null, BigDecimal.ZERO, null,
                30, 1, null, 0, false, false
        ))).isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> packageService.createPackage(new CreatePackageRequest(
                "T2", "Test", null, null, new BigDecimal("-100"), null,
                30, 1, null, 0, false, false
        ))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void createPackageThrowsWhenDurationZeroOrNegative() {
        when(packageRepository.existsByNameIgnoreCaseAndDeletedFalse("Test")).thenReturn(false);

        assertThatThrownBy(() -> packageService.createPackage(new CreatePackageRequest(
                "T1", "Test", null, null, new BigDecimal("500000"), null,
                0, null, null, 0, false, false
        ))).isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> packageService.createPackage(new CreatePackageRequest(
                "T2", "Test", null, null, new BigDecimal("500000"), null,
                -5, null, null, 0, false, false
        ))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void createPackageThrowsWhenNameDuplicate() {
        when(packageRepository.existsByNameIgnoreCaseAndDeletedFalse("Gói 1 Tháng")).thenReturn(true);

        assertThatThrownBy(() -> packageService.createPackage(new CreatePackageRequest(
                "T1", "Gói 1 Tháng", null, null, new BigDecimal("500000"), null,
                30, 1, null, 0, false, false
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void getPackageByIdThrowsWhenNotFound() {
        setRole(Role.ADMIN);
        when(packageRepository.findByIdAndDeletedFalse(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> packageService.getPackageById(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void memberCannotViewInactivePackage() {
        setRole(Role.MEMBER);
        when(packageRepository.findByIdAndDeletedFalse(2L)).thenReturn(Optional.of(inactivePackage));

        assertThatThrownBy(() -> packageService.getPackageById(2L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void memberCannotOpenRetiredOffersById() {
        setRole(Role.MEMBER);
        activePackage.setCategory(PackageCategory.GOLD);
        when(packageRepository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(activePackage));

        assertThatThrownBy(() -> packageService.getPackageById(1L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updatePackageSuccess() {
        when(packageRepository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(activePackage));
        when(packageRepository.existsByNameIgnoreCaseAndDeletedFalseAndIdNot("Gói 1 Tháng VIP", 1L)).thenReturn(false);
        when(packageRepository.save(any(GymPackage.class))).thenAnswer(inv -> inv.getArgument(0));

        PackageResponse res = packageService.updatePackage(1L, new UpdatePackageRequest(
                "Gói 1 Tháng VIP", "Mới", List.of("Sauna"),
                new BigDecimal("1100000"), new BigDecimal("1400000"),
                30, 1, PackageCategory.PREMIUM, 2, true, true
        ));

        assertThat(res.name()).isEqualTo("Gói 1 Tháng VIP");
        assertThat(res.price()).isEqualByComparingTo("1100000");
    }

    @Test
    void updatePackageStatusSuccess() {
        when(packageRepository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(activePackage));
        when(packageRepository.save(any(GymPackage.class))).thenAnswer(inv -> inv.getArgument(0));

        PackageResponse res = packageService.updatePackageStatus(1L, new UpdatePackageStatusRequest(PackageStatus.INACTIVE));

        assertThat(res.status()).isEqualTo(PackageStatus.INACTIVE);
    }

    @Test
    void deletePackageThrowsWhenUsedInMembership() {
        when(packageRepository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(activePackage));
        when(packageRepository.countMembershipsByPackageId(1L)).thenReturn(3L);

        assertThatThrownBy(() -> packageService.deletePackage(1L))
                .isInstanceOf(ConflictException.class);
        verify(packageRepository, never()).save(any());
    }

    private void setRole(Role role) {
        User u = new User();
        u.setId(1L);
        u.setEmail("u@apex.gym");
        u.setPasswordHash("h");
        u.setFullName("U");
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        CustomUserDetails details = new CustomUserDetails(u);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }
}
