package com.gymmanagement.service.membership;

import com.gymmanagement.dto.request.membership.CreatePackageRequest;
import com.gymmanagement.dto.request.membership.UpdatePackageRequest;
import com.gymmanagement.dto.request.membership.UpdatePackageStatusRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.membership.PackageResponse;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.enums.staff.TrainerStatus;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.membership.PackageRepository;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.RoomRepository;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.service.TextNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Set;

import static com.gymmanagement.service.TextNormalizer.joinLines;
import static com.gymmanagement.service.TextNormalizer.trimOrNull;

@Service
@RequiredArgsConstructor
public class PackageService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "name", "price", "durationDays", "durationMonths", "status", "createdAt");

    private final PackageRepository packageRepository;
    private final RoomRepository roomRepository;
    private final TrainerRepository trainerRepository;

    @Transactional(readOnly = true)
    public PageResponse<PackageResponse.Offer> getPublicPackages(int page) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), 100, Sort.by("durationDays", "price", "id"));
        return PageResponse.from(packageRepository.searchPackages(null, PackageStatus.ACTIVE, null, pageable)
                .map(PackageResponse.Offer::from));
    }

    @Transactional(readOnly = true)
    public PageResponse<PackageResponse> getPackages(
            String keyword,
            PackageStatus status,
            PackageCategory category,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        PackageStatus effectiveStatus = SecurityUtils.getCurrentUserRole() == Role.MEMBER
                ? PackageStatus.ACTIVE
                : status;

        String sortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(direction, sortField));

        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        var rooms = roomRepository.findByStatusAndDeletedFalseOrderByNameAsc(RoomStatus.ACTIVE);
        var coaches = trainerRepository.findByStatusAndDeletedFalseOrderByFullNameAsc(TrainerStatus.ACTIVE);
        Page<PackageResponse> result = packageRepository.searchPackages(normalizedKeyword, effectiveStatus, category, pageable)
                .map(pkg -> PackageResponse.from(pkg, rooms, coaches));
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public PackageResponse getPackageById(Long id) {
        GymPackage pkg = findPackageOrThrow(id);
        if (SecurityUtils.getCurrentUserRole() == Role.MEMBER
                && (pkg.getStatus() != PackageStatus.ACTIVE || pkg.getCategory() == null
                    || !PackageCategory.CATALOG.contains(pkg.getCategory()))) {
            throw new ResourceNotFoundException("Gói tập không tồn tại hoặc đã ngừng kinh doanh");
        }
        return PackageResponse.from(pkg,
                roomRepository.findByStatusAndDeletedFalseOrderByNameAsc(RoomStatus.ACTIVE),
                trainerRepository.findByStatusAndDeletedFalseOrderByFullNameAsc(TrainerStatus.ACTIVE));
    }

    @Transactional
    public PackageResponse createPackage(CreatePackageRequest request) {
        String normalizedName = request.name().trim();
        if (packageRepository.existsByNameIgnoreCaseAndDeletedFalse(normalizedName)) {
            throw new ConflictException("Tên gói tập đã tồn tại: " + normalizedName);
        }

        validatePricing(request.price(), request.originalPrice());
        DurationPair duration = resolveDuration(request.durationDays(), request.durationMonths());
        String code = resolvePackageCode(request.code());

        GymPackage pkg = new GymPackage();
        pkg.setCode(code);
        pkg.setName(normalizedName);
        pkg.setDescription(trimOrNull(request.description()));
        pkg.setBenefits(joinLines(request.benefits()));
        pkg.setPrice(request.price());
        pkg.setOriginalPrice(request.originalPrice());
        pkg.setDurationDays(duration.days());
        pkg.setDurationMonths(duration.months());
        pkg.setCategory(request.category() != null ? request.category() : PackageCategory.SELF);
        pkg.setPtSessionsIncluded(request.ptSessionsIncluded() != null ? request.ptSessionsIncluded() : 0);
        pkg.setPopular(Boolean.TRUE.equals(request.popular()));

        applyAccessPolicy(pkg);
        return PackageResponse.from(packageRepository.save(pkg));
    }

    @Transactional
    public PackageResponse updatePackage(Long id, UpdatePackageRequest request) {
        GymPackage pkg = findPackageOrThrow(id);
        if (pkg.getCategory() == null || !PackageCategory.CATALOG.contains(pkg.getCategory())) {
            throw new ConflictException("Không thể đổi quyền lợi gói cũ sang danh mục mới");
        }
        String normalizedName = request.name().trim();

        if (packageRepository.existsByNameIgnoreCaseAndDeletedFalseAndIdNot(normalizedName, id)) {
            throw new ConflictException("Tên gói tập đã tồn tại: " + normalizedName);
        }

        validatePricing(request.price(), request.originalPrice());
        DurationPair duration = resolveDuration(request.durationDays(), request.durationMonths());

        pkg.setName(normalizedName);
        pkg.setDescription(trimOrNull(request.description()));
        pkg.setBenefits(joinLines(request.benefits()));
        pkg.setPrice(request.price());
        pkg.setOriginalPrice(request.originalPrice());
        pkg.setDurationDays(duration.days());
        pkg.setDurationMonths(duration.months());
        if (request.category() != null) pkg.setCategory(request.category());
        if (request.ptSessionsIncluded() != null) {
            pkg.setPtSessionsIncluded(request.ptSessionsIncluded());
        }
        if (request.popular() != null) {
            pkg.setPopular(request.popular());
        }

        applyAccessPolicy(pkg);
        return PackageResponse.from(packageRepository.save(pkg));
    }

    @Transactional
    public PackageResponse updatePackageStatus(Long id, UpdatePackageStatusRequest request) {
        GymPackage pkg = findPackageOrThrow(id);
        pkg.setStatus(request.status());
        return PackageResponse.from(packageRepository.save(pkg));
    }

    @Transactional
    public void deletePackage(Long id) {
        GymPackage pkg = findPackageOrThrow(id);
        if (packageRepository.countMembershipsByPackageId(id) > 0) {
            throw new ConflictException("Không thể xóa gói tập đã có hội viên đăng ký");
        }
        pkg.setDeleted(true);
        pkg.setDeletedAt(LocalDateTime.now());
        pkg.setStatus(PackageStatus.INACTIVE);
        packageRepository.save(pkg);
    }

    private GymPackage findPackageOrThrow(Long id) {
        return packageRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy gói tập với id: " + id));
    }

    private void validatePricing(BigDecimal price, BigDecimal originalPrice) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Giá gói tập phải lớn hơn 0");
        }
        if (originalPrice != null && originalPrice.compareTo(price) < 0) {
            throw new BadRequestException("Giá gốc không được nhỏ hơn giá bán");
        }
    }

    private DurationPair resolveDuration(Integer durationDays, Integer durationMonths) {
        if (durationDays != null) {
            if (durationDays <= 0) {
                throw new BadRequestException("Thời hạn (ngày) phải lớn hơn 0");
            }
            int months = durationMonths != null && durationMonths > 0
                    ? durationMonths
                    : Math.max(1, (int) Math.ceil(durationDays / 30.0));
            return new DurationPair(durationDays, months);
        }
        if (durationMonths != null) {
            if (durationMonths <= 0) {
                throw new BadRequestException("Thời hạn (tháng) phải lớn hơn 0");
            }
            return new DurationPair(durationMonths * 30, durationMonths);
        }
        throw new BadRequestException("Vui lòng nhập thời hạn gói tập (durationDays hoặc durationMonths)");
    }

    private String resolvePackageCode(String rawCode) {
        if (StringUtils.hasText(rawCode)) {
            String normalized = rawCode.trim().toUpperCase();
            if (packageRepository.existsByCodeIgnoreCase(normalized)) {
                throw new ConflictException("Mã gói tập đã tồn tại: " + normalized);
            }
            return normalized;
        }
        for (int i = 0; i < 10; i++) {
            String candidate = "PKG-" + (1000 + SECURE_RANDOM.nextInt(9000));
            if (!packageRepository.existsByCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return "PKG-" + (System.currentTimeMillis() % 1_000_000);
    }

    private void applyAccessPolicy(GymPackage pkg) {
        var category = pkg.getCategory();
        if (!PackageCategory.CATALOG.contains(category)) {
            throw new BadRequestException("Hạng gói tập không còn mở bán");
        }
        boolean includesPt = category == PackageCategory.PREMIUM || category == PackageCategory.PT_ONLY;
        if (includesPt && pkg.getPtSessionsIncluded() <= 0) {
            throw new BadRequestException("Gói VIP và PT 1-1 cần có ít nhất một buổi PT");
        }
        if (!includesPt && pkg.getPtSessionsIncluded() != 0) {
            throw new BadRequestException("Chỉ gói VIP và PT 1-1 được kèm lượt PT");
        }
        pkg.setAllowSauna(false);
    }

    private record DurationPair(int days, int months) {
    }
}
