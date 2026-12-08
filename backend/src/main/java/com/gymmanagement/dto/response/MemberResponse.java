package com.gymmanagement.dto.response;

import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.Gender;
import com.gymmanagement.enums.MemberStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record MemberResponse(
        Long id,
        String memberCode,
        String fullName,
        String email,
        String phone,
        Gender gender,
        LocalDate dateOfBirth,
        String address,
        String emergencyContactName,
        String emergencyContactPhone,
        BigDecimal heightCm,
        BigDecimal weightKg,
        LocalDate joinDate,
        MemberStatus status,
        String notes,
        String checkinToken,
        String qrPayload,
        boolean hasActiveMembership,
        long totalMemberships,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LinkedAccountInfo account
) {
    public record LinkedAccountInfo(
            Long userId,
            String email,
            Role role,
            UserStatus status
    ) {
    }

    public static MemberResponse from(Member member, long activeMemberships, long totalMemberships) {
        User user = member.getUser();
        String token = member.getCheckinToken();
        String payload = (token != null && !token.isBlank()) ? "GYM_QR:" + token : null;
        return new MemberResponse(
                member.getId(),
                member.getMemberCode(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                member.getGender(),
                member.getDateOfBirth(),
                member.getAddress(),
                member.getEmergencyContactName(),
                member.getEmergencyContactPhone(),
                member.getHeightCm(),
                member.getWeightKg(),
                member.getJoinDate(),
                member.getStatus(),
                member.getNotes(),
                token,
                payload,
                activeMemberships > 0,
                totalMemberships,
                member.getCreatedAt(),
                member.getUpdatedAt(),
                new LinkedAccountInfo(user.getId(), user.getEmail(), user.getRole(), user.getStatus())
        );
    }
}
