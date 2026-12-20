package com.gigfinder.controller;

import com.gigfinder.model.Job;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.Role;
import com.gigfinder.repository.DocumentRepository;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.service.AuthService;
import com.gigfinder.service.FileUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Serves uploaded files to the people allowed to see them: admins see everything; a worker sees
 * their own verification documents; a job's client and worker see its photos and proof of work.
 * Everyone else gets 404, so file names can't be probed.
 */
@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private static final Map<String, MediaType> TYPES = Map.of(
            "jpg", MediaType.IMAGE_JPEG,
            "jpeg", MediaType.IMAGE_JPEG,
            "png", MediaType.IMAGE_PNG,
            "webp", MediaType.parseMediaType("image/webp"),
            "pdf", MediaType.APPLICATION_PDF);

    private final AuthService authService;
    private final DocumentRepository documentRepository;
    private final JobRepository jobRepository;

    /** {filename} is the last part of a stored file URL, e.g. 3f2a...e1.jpg. */
    @GetMapping("/{filename:[A-Za-z0-9-]+\\.[a-z]+}")
    public ResponseEntity<?> get(@PathVariable String filename) {
        MediaType type = TYPES.get(filename.substring(filename.lastIndexOf('.') + 1));
        String stored = FileUploadService.UPLOAD_DIR + filename;
        Path path = Paths.get(stored);
        if (type == null || !canSee(authService.getCurrentUser(), stored) || !Files.isRegularFile(path)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "File not found"));
        }
        return ResponseEntity.ok()
                .contentType(type)
                .header("Content-Disposition", "inline")
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePrivate())
                .body(new FileSystemResource(path));
    }

    private boolean canSee(User user, String stored) {
        if (user.getRole() == Role.ADMIN) {
            return true;
        }
        boolean ownDocument = documentRepository.findByFileUrl(stored).stream()
                .anyMatch(d -> d.getWorker().getUser().getId().equals(user.getId()));
        if (ownDocument) {
            return true;
        }
        List<Job> jobs = new java.util.ArrayList<>(jobRepository.findByProofPhotoUrl(stored));
        jobs.addAll(jobRepository.findByPhotosJsonContaining(stored));
        return jobs.stream().anyMatch(j -> j.getClient().getUser().getId().equals(user.getId())
                || (j.getWorker() != null && j.getWorker().getId().equals(user.getId())));
    }
}
