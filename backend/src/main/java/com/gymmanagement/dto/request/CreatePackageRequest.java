package com.gymmanagement.dto.request;

import com.gymmanagement.enums.PackageCategory;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

public record CreatePackageRequest(
        @Size(max = 30, message = "Mã gói tập tối đa 30 ký tự")
        String code,

        @NotBlank(message = "Tên gói tập không được để trống")
        @Size(min = 2, max = 150, message = "Tên gói tập phải từ 2 đến 150 ký tự")
        String name,

        @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự")
        String description,

        List<String> benefits,

        @NotNull(message = "Giá gói tập không được để trống")
        @DecimalMin(value = "0.01", message = "Giá gói tập phải lớn hơn 0")
        BigDecimal price,

        @DecimalMin(value = "0.01", message = "Giá gốc phải lớn hơn 0")
        BigDecimal originalPrice,

        @Positive(message = "Thời hạn (ngày) phải lớn hơn 0")
        Integer durationDays,

        @Positive(message = "Thời hạn (tháng) phải lớn hơn 0")
        Integer durationMonths,

        PackageCategory category,

        @Min(value = 0, message = "Số buổi PT không được âm")
        Integer ptSessionsIncluded,

        Boolean allowSauna,
        Boolean allowGuests,
        Boolean popular
) {
}
