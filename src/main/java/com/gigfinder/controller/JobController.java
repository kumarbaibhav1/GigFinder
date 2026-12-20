package com.gigfinder.controller;

import com.gigfinder.dto.*;
import com.gigfinder.service.JobService;
import com.gigfinder.service.RatingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
@Slf4j
public class JobController {

    private final JobService jobService;

    @PostMapping
    public ResponseEntity<?> createJob(@Valid @RequestBody JobRequestDTO request) {
        try {
            JobResponseDTO response = jobService.createJob(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (Exception e) {
            return fail("Creating job", e);
        }
    }

    @GetMapping
    public ResponseEntity<List<JobResponseDTO>> getAllOpenJobs() {
        return ResponseEntity.ok(jobService.getAllOpenJobs());
    }

    @GetMapping("/me")
    public ResponseEntity<?> getMyJobs() {
        try {
            return ResponseEntity.ok(jobService.getMyJobs());
        } catch (Exception e) {
            return fail("Fetching my jobs", e);
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getJobById(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(jobService.getJobById(id));
        } catch (Exception e) {
            return fail("Fetching job " + id, e);
        }
    }

    @PutMapping("/{id}/accept")
    public ResponseEntity<?> acceptJob(@PathVariable Long id) {
        return handleJobAction(id, jobService::acceptJob, "Accepting");
    }

    @PutMapping("/{id}/start")
    public ResponseEntity<?> startJob(@PathVariable Long id) {
        return handleJobAction(id, jobService::startJob, "Starting");
    }

    @PutMapping("/{id}/on-the-way")
    public ResponseEntity<?> onTheWay(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(jobService.markOnTheWay(id));
        } catch (Exception e) {
            return fail("Marking job " + id + " on the way", e);
        }
    }

    /** Body: {"otp": "<code the client sees in their app>"}. */
    @PutMapping("/{id}/complete")
    public ResponseEntity<?> completeJob(@PathVariable Long id,
                                         @RequestBody(required = false) Map<String, String> body) {
        String code = body != null ? body.get("otp") : null;
        return handleJobAction(id, jobId -> jobService.completeJob(jobId, code), "Completing");
    }

    /** The handover code the client gives the worker. Only the job's client can read it. */
    @GetMapping("/{id}/completion-code")
    public ResponseEntity<?> getCompletionCode(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(Map.of("code", jobService.getCompletionCode(id)));
        } catch (Exception e) {
            return fail("Reading completion code of job " + id, e);
        }
    }

    @PostMapping("/{id}/rating")
    public ResponseEntity<?> rateJob(@PathVariable Long id, @Valid @RequestBody RatingDTO ratingDTO) {
        try {
            String message = jobService.rateJob(id, ratingDTO);
            return ResponseEntity.ok(Map.of("message", message));
        } catch (Exception e) {
            return fail("Rating job " + id, e);
        }
    }

    @PostMapping("/reports")
    public ResponseEntity<?> reportUser(@Valid @RequestBody ReportDTO reportDTO) {
        try {
            String message = jobService.reportUser(reportDTO);
            return ResponseEntity.ok(Map.of("message", message));
        } catch (Exception e) {
            return fail("Reporting user", e);
        }
    }

    @GetMapping("/nearby")
    public ResponseEntity<?> getNearbyJobs(
            @RequestParam Double latitude,
            @RequestParam Double longitude,
            @RequestParam(defaultValue = "10.0") Double radiusKm) {
        try {
            return ResponseEntity.ok(jobService.getNearbyJobs(latitude, longitude, radiusKm));
        } catch (Exception e) {
            return fail("Fetching nearby jobs", e);
        }
    }

    @GetMapping("/worker/nearby")
    public ResponseEntity<?> getJobsForWorker() {
        try {
            return ResponseEntity.ok(jobService.getJobsForWorker());
        } catch (Exception e) {
            return fail("Fetching jobs for worker", e);
        }
    }

    @GetMapping("/categories")
    public ResponseEntity<?> getJobCategories() {
        try {
            return ResponseEntity.ok(jobService.getJobCategories());
        } catch (Exception e) {
            return fail("Fetching job categories", e);
        }
    }

    @GetMapping("/ratings")
    public ResponseEntity<?> getRatingHistory() {
        try {
            return ResponseEntity.ok(jobService.getRatingHistory());
        } catch (Exception e) {
            return fail("Fetching rating history", e);
        }
    }

    @GetMapping("/search")
    public ResponseEntity<?> searchJobs(
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Double minPrice,
            @RequestParam(required = false) Double maxPrice,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        try {
            return ResponseEntity.ok(jobService.searchJobs(location, category, minPrice, maxPrice, status, page, size));
        } catch (Exception e) {
            return fail("Searching jobs", e);
        }
    }

    // -------------------------
    // 🔧 Utility methods
    // -------------------------

    private ResponseEntity<?> handleJobAction(Long jobId,
                                              JobAction action,
                                              String actionName) {
        try {
            return ResponseEntity.ok(action.execute(jobId));
        } catch (Exception e) {
            return fail(actionName + " job " + jobId, e);
        }
    }

    /**
     * Turns a failure into a response. The service layer rejects requests with a plain
     * RuntimeException (or a RatingException) whose message is written for the user: those
     * are expected, so they are logged in one line at WARN and returned as they are.
     * Anything else is a bug: it is logged with its stack trace and answered with a generic
     * 500, so database or framework details don't reach the client.
     */
    private ResponseEntity<?> fail(String what, Exception e) {
        if (e.getClass() == RuntimeException.class || e instanceof RatingService.RatingException) {
            log.warn("{} rejected: {}", what, e.getMessage());
            return buildErrorResponse(e);
        }
        log.error("{} failed", what, e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Something went wrong. Please try again."));
    }

    private ResponseEntity<?> buildErrorResponse(Exception e) {
        String msg = e.getMessage() != null ? e.getMessage() : "Unknown error";
        if (msg.equals("Unauthorized")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", msg));
        } else if (msg.contains("not found")) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", msg));
        } else if (msg.contains("Not authorized")) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", msg));
        } else if (msg.contains("cannot")) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", msg));
        } else {
            return ResponseEntity.badRequest().body(Map.of("error", msg));
        }
    }

    @FunctionalInterface
    private interface JobAction {
        JobResponseDTO execute(Long jobId) throws Exception;
    }
}
