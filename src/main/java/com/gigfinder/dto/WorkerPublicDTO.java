package com.gigfinder.dto;

import com.gigfinder.model.WorkerProfile;

import java.math.BigDecimal;

/**
 * What anyone may see about a worker. Deliberately leaves out contact details (email,
 * phone), identity documents (Aadhaar, PAN), home address and exact location.
 */
public record WorkerPublicDTO(
        Long id,
        String name,
        String skills,
        Integer experienceYears,
        BigDecimal ratingAvg,
        String photoUrl,
        Integer radiusKm,
        Boolean isAvailable,
        String verificationStatus) {

    public static WorkerPublicDTO from(WorkerProfile w) {
        return new WorkerPublicDTO(
                w.getId(),
                w.getUser() != null ? w.getUser().getName() : null,
                w.getSkills(),
                w.getExperienceYears(),
                w.getRatingAvg(),
                w.getPhotoUrl(),
                w.getRadiusKm(),
                w.getIsAvailable(),
                w.getVerificationStatus() != null ? w.getVerificationStatus().name() : null);
    }
}
