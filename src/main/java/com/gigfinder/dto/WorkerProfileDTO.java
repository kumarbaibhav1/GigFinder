package com.gigfinder.dto;

import com.gigfinder.model.User;
import com.gigfinder.model.WorkerProfile;

import java.math.BigDecimal;

/**
 * A worker's view of their own profile. Identity numbers are masked even here, so a
 * stolen session or a shoulder-surfed screen doesn't expose them in full.
 */
public record WorkerProfileDTO(
        Long id,
        Long userId,
        String name,
        String email,
        String phone,
        String skills,
        Integer experienceYears,
        BigDecimal ratingAvg,
        String photoUrl,
        Integer radiusKm,
        Boolean isAvailable,
        String verificationStatus,
        BigDecimal locationLat,
        BigDecimal locationLng,
        String address,
        String aadhaarNumber,
        String panNumber) {

    public static WorkerProfileDTO from(WorkerProfile w) {
        User u = w.getUser();
        return new WorkerProfileDTO(
                w.getId(),
                u != null ? u.getId() : null,
                u != null ? u.getName() : null,
                u != null ? u.getEmail() : null,
                u != null ? u.getPhone() : null,
                w.getSkills(),
                w.getExperienceYears(),
                w.getRatingAvg(),
                w.getPhotoUrl(),
                w.getRadiusKm(),
                w.getIsAvailable(),
                w.getVerificationStatus() != null ? w.getVerificationStatus().name() : null,
                w.getLocationLat(),
                w.getLocationLng(),
                w.getAddress(),
                maskLast4(w.getAadhaarNumber()),
                maskLast4(w.getPanNumber()));
    }

    /** "123412341234" -> "********1234"; short or empty values are fully masked. */
    static String maskLast4(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim();
        if (v.length() <= 4) {
            return "*".repeat(v.length());
        }
        return "*".repeat(v.length() - 4) + v.substring(v.length() - 4);
    }
}
