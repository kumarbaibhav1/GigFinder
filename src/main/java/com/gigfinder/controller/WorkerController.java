package com.gigfinder.controller;

import com.gigfinder.util.WorkerListing;
import com.gigfinder.dto.WorkerProfileDTO;
import com.gigfinder.dto.WorkerProfileUpdateDTO;
import com.gigfinder.dto.WorkerPublicDTO;
import com.gigfinder.model.Document;
import com.gigfinder.model.User;
import com.gigfinder.model.WorkerProfile;
import com.gigfinder.model.enums.DocumentType;
import com.gigfinder.model.enums.Role;
import com.gigfinder.model.enums.VerificationStatus;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.repository.WorkerProfileRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Worker profiles. Responses are DTOs, never the WorkerProfile entity: the entity carries
 * the owning User (password hash, email, phone) and identity numbers (Aadhaar, PAN).
 */
@RestController
@RequestMapping("/api/workers")
@RequiredArgsConstructor
@Slf4j
public class WorkerController {

    private final WorkerProfileRepository workerProfileRepository;
    private final UserRepository userRepository;
    private final com.gigfinder.repository.DocumentRepository documentRepository;

    /**
     * Creates or updates the signed-in worker's own profile. Only the fields in
     * WorkerProfileUpdateDTO can be changed; verification status in particular is set
     * only by admins.
     */
    @PostMapping
    public ResponseEntity<?> registerOrUpdateWorker(@Valid @RequestBody WorkerProfileUpdateDTO update) {
        Optional<User> userOpt = currentUser();
        if (userOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "User not found"));
        }
        User user = userOpt.get();
        if (user.getRole() != Role.WORKER) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Only worker accounts have a worker profile"));
        }

        WorkerProfile profile = workerProfileRepository.findByUser(user)
                .orElseGet(() -> WorkerProfile.builder()
                        .user(user)
                        .verificationStatus(VerificationStatus.PENDING)
                        .build());

        if (update.getSkills() != null) profile.setSkills(update.getSkills());
        if (update.getRadiusKm() != null) profile.setRadiusKm(update.getRadiusKm());
        if (update.getExperienceYears() != null) profile.setExperienceYears(update.getExperienceYears());
        if (update.getPhotoUrl() != null) profile.setPhotoUrl(update.getPhotoUrl());
        if (update.getLocationLat() != null) profile.setLocationLat(update.getLocationLat());
        if (update.getLocationLng() != null) profile.setLocationLng(update.getLocationLng());
        if (update.getAddress() != null) profile.setAddress(update.getAddress());

        return ResponseEntity.ok(WorkerProfileDTO.from(workerProfileRepository.save(profile)));
    }

    /** Verified workers who aren't banned (see WorkerListing), for the public directory. */
    @GetMapping
    public List<WorkerPublicDTO> getAllWorkers() {
        return toPublic(workerProfileRepository.findByVerificationStatus(VerificationStatus.VERIFIED));
    }

    /** Public profile of one listed worker (verified, not banned); anyone else is reported as not found. */
    @GetMapping("/{id:\\d+}")
    public ResponseEntity<?> getWorker(@PathVariable Long id) {
        return workerProfileRepository.findById(id)
                .filter(WorkerListing::isListed)
                .<ResponseEntity<?>>map(w -> ResponseEntity.ok(WorkerPublicDTO.from(w)))
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Worker not found")));
    }

    @GetMapping("/search")
    public List<WorkerPublicDTO> searchWorkersBySkill(@RequestParam String skill) {
        return toPublic(workerProfileRepository.findBySkillsContaining(skill));
    }

    @GetMapping("/me")
    public ResponseEntity<?> getMyProfile() {
        return withMyProfile(profile -> ResponseEntity.ok(WorkerProfileDTO.from(profile)));
    }

    /**
     * Asks the admins to verify this worker. Needs an uploaded Aadhaar card and an address proof
     * (POST /api/upload/document; a driving licence or passport also counts as address proof).
     * Body: {"aadhaarNumber": 12 digits, "panNumber": optional}. The numbers are kept for the
     * admins and only ever shown masked to the worker.
     */
    @PutMapping("/verification")
    public ResponseEntity<?> requestVerification(@RequestBody Map<String, String> body) {
        return withMyProfile(profile -> {
            if (profile.getVerificationStatus() == VerificationStatus.VERIFIED) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Your profile is already verified"));
            }
            String aadhaar = body.get("aadhaarNumber") == null ? "" : body.get("aadhaarNumber").replaceAll("[\\s-]", "");
            if (!aadhaar.matches("\\d{12}")) {
                return ResponseEntity.badRequest().body(Map.of("error", "Enter your 12-digit Aadhaar number"));
            }
            String pan = body.get("panNumber") == null ? "" : body.get("panNumber").trim().toUpperCase();
            if (!pan.isEmpty() && !pan.matches("[A-Z]{5}[0-9]{4}[A-Z]")) {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid PAN (format ABCDE1234F)"));
            }
            Set<DocumentType> uploaded = documentRepository.findByWorker(profile).stream()
                    .map(Document::getType).collect(Collectors.toSet());
            boolean hasAddressProof = uploaded.contains(DocumentType.ADDRESS_PROOF)
                    || uploaded.contains(DocumentType.DRIVING_LICENSE) || uploaded.contains(DocumentType.PASSPORT);
            if (!uploaded.contains(DocumentType.AADHAAR_CARD) || !hasAddressProof) {
                return ResponseEntity.badRequest().body(Map.of("error",
                        "Upload your Aadhaar card and an address proof first"));
            }
            profile.setAadhaarNumber(aadhaar);
            if (!pan.isEmpty()) {
                profile.setPanNumber(pan);
            }
            profile.setVerificationStatus(VerificationStatus.PENDING_FULL);
            return ResponseEntity.ok(WorkerProfileDTO.from(workerProfileRepository.save(profile)));
        });
    }

    /** The documents this worker has uploaded, and where each stands. */
    @GetMapping("/me/documents")
    public ResponseEntity<?> myDocuments() {
        return withMyProfile(profile -> ResponseEntity.ok(
                documentRepository.findByWorkerOrderByCreatedAtDesc(profile).stream().map(d -> Map.of(
                        "id", d.getId(),
                        "type", d.getType().name(),
                        "verificationStatus", d.getVerificationStatus().name(),
                        "createdAt", String.valueOf(d.getCreatedAt())))
                        .toList()));
    }

    @PutMapping("/availability")
    public ResponseEntity<?> toggleAvailability(@RequestBody Map<String, Boolean> request) {
        Boolean isAvailable = request.get("isAvailable");
        if (isAvailable == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "isAvailable field is required"));
        }
        return withMyProfile(profile -> {
            profile.setIsAvailable(isAvailable);
            return ResponseEntity.ok(WorkerProfileDTO.from(workerProfileRepository.save(profile)));
        });
    }

    @GetMapping("/available")
    public ResponseEntity<?> getAvailableWorkers(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(defaultValue = "10.0") Double radiusKm) {
        try {
            return ResponseEntity.ok(toPublic(
                    workerProfileRepository.findAvailableWorkers(category, latitude, longitude, radiusKm)));
        } catch (Exception e) {
            log.error("Failed to fetch available workers", e);
            return ResponseEntity.badRequest().body(Map.of("error", "Failed to fetch available workers"));
        }
    }

    private Optional<User> currentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email);
    }

    private ResponseEntity<?> withMyProfile(java.util.function.Function<WorkerProfile, ResponseEntity<?>> action) {
        Optional<User> user = currentUser();
        if (user.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "User not found"));
        }
        Optional<WorkerProfile> profile = workerProfileRepository.findByUser(user.get());
        if (profile.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Worker profile not found"));
        }
        return action.apply(profile.get());
    }

    /** Public view of the listed workers among these: verified and not banned. */
    private static List<WorkerPublicDTO> toPublic(List<WorkerProfile> workers) {
        return workers.stream().filter(WorkerListing::isListed).map(WorkerPublicDTO::from).toList();
    }
}
