package com.gigfinder.controller;

import com.gigfinder.model.Document;
import com.gigfinder.model.Job;
import com.gigfinder.model.User;
import com.gigfinder.model.WorkerProfile;
import com.gigfinder.model.enums.DocumentType;
import com.gigfinder.model.enums.VerificationStatus;
import com.gigfinder.repository.DocumentRepository;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.repository.WorkerProfileRepository;
import com.gigfinder.service.AuthService;
import com.gigfinder.service.FileUploadService;
import com.gigfinder.service.FileUploadService.InvalidUploadException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.Optional;

/**
 * Uploads are always tied to the signed-in user: workers upload their own documents,
 * clients add photos to their own jobs, and only the assigned worker adds proof of work.
 */
@RestController
@RequestMapping("/api/upload")
@RequiredArgsConstructor
@Slf4j
public class FileUploadController {

    private final FileUploadService fileUploadService;
    private final DocumentRepository documentRepository;
    private final WorkerProfileRepository workerProfileRepository;
    private final JobRepository jobRepository;
    private final AuthService authService;

    /** workerId is optional and, if sent, must be the caller's own worker profile. */
    @PostMapping("/document")
    public ResponseEntity<?> uploadDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "workerId", required = false) Long workerId,
            @RequestParam("documentType") String documentType) {
        User user = authService.getCurrentUser();
        Optional<WorkerProfile> workerOpt = workerProfileRepository.findByUser(user);
        if (workerOpt.isEmpty() || (workerId != null && !workerId.equals(workerOpt.get().getId()))) {
            return forbidden("You can only upload documents to your own worker profile");
        }

        DocumentType type;
        try {
            type = DocumentType.valueOf(documentType.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Unknown document type"));
        }

        return store(file, fileUrl -> {
            Document saved = documentRepository.save(Document.builder()
                    .worker(workerOpt.get())
                    .type(type)
                    .fileUrl(fileUrl)
                    .verificationStatus(VerificationStatus.PENDING)
                    .build());
            return Map.of("id", saved.getId(), "fileUrl", saved.getFileUrl(), "type", saved.getType(),
                    "message", "Document uploaded successfully");
        });
    }

    @PostMapping("/job-image")
    public ResponseEntity<?> uploadJobImage(@RequestParam("file") MultipartFile file,
                                            @RequestParam("jobId") Long jobId) {
        User user = authService.getCurrentUser();
        Optional<Job> jobOpt = jobRepository.findById(jobId);
        if (jobOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Job not found"));
        }
        Job job = jobOpt.get();
        if (!job.getClient().getUser().getId().equals(user.getId())) {
            return forbidden("Only the job's client can add photos");
        }

        return store(file, fileUrl -> {
            String existing = job.getPhotosJson();
            job.setPhotosJson(existing == null || existing.isBlank() ? fileUrl : existing + "|" + fileUrl);
            jobRepository.save(job);
            return Map.of("fileUrl", fileUrl, "message", "Job image uploaded");
        });
    }

    @PostMapping("/job-proof")
    public ResponseEntity<?> uploadJobProof(@RequestParam("file") MultipartFile file,
                                            @RequestParam("jobId") Long jobId) {
        User user = authService.getCurrentUser();
        Optional<Job> jobOpt = jobRepository.findById(jobId);
        if (jobOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Job not found"));
        }
        Job job = jobOpt.get();
        if (job.getWorker() == null || !job.getWorker().getId().equals(user.getId())) {
            return forbidden("Only the assigned worker can upload proof of work");
        }

        return store(file, fileUrl -> {
            job.setProofPhotoUrl(fileUrl);
            jobRepository.save(job);
            return Map.of("fileUrl", fileUrl, "message", "Proof uploaded");
        });
    }

    private ResponseEntity<?> store(MultipartFile file,
                                    java.util.function.Function<String, Map<String, Object>> onSaved) {
        try {
            String fileUrl = fileUploadService.saveFile(file);
            return ResponseEntity.ok(onSaved.apply(fileUrl));
        } catch (InvalidUploadException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("File upload failed", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "File upload failed"));
        }
    }

    private static ResponseEntity<?> forbidden(String message) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", message));
    }
}
