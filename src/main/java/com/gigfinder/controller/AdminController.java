package com.gigfinder.controller;

import com.gigfinder.util.WorkerListing;
import com.gigfinder.model.User;
import com.gigfinder.model.Category;
import com.gigfinder.model.WorkerProfile;
import com.gigfinder.model.Document;
import com.gigfinder.model.enums.VerificationStatus;
import com.gigfinder.model.enums.Role;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.repository.WorkerProfileRepository;
import com.gigfinder.service.CategoryService;
import com.gigfinder.repository.DocumentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WorkerProfileRepository workerProfileRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private com.gigfinder.service.NotificationService notificationService;

    @Autowired
    private com.gigfinder.repository.PaymentRepository paymentRepository;

    @Autowired
    private com.gigfinder.repository.ReportRepository reportRepository;

    private static final int TIMESERIES_DAYS = 14;

    @GetMapping("/dashboard")
    public ResponseEntity<Map<String, Object>> getDashboardStats() {
        try {
            LocalDateTime today = LocalDateTime.now().withHour(0).withMinute(0).withSecond(0);
            LocalDateTime thisMonth = LocalDateTime.now().withDayOfMonth(1).withHour(0).withMinute(0).withSecond(0);

            Map<String, Object> stats = new HashMap<>();

            // Job statistics
            stats.put("totalJobs", jobRepository.count());
            stats.put("jobsToday", jobRepository.countJobsPostedToday(today));
            stats.put("jobsThisMonth", jobRepository.countByCreatedAtBetween(thisMonth, LocalDateTime.now()));
            stats.put("completedJobs", jobRepository.countCompletedJobsBetween(thisMonth, LocalDateTime.now()));

            // User statistics
            stats.put("totalUsers", userRepository.count());
            stats.put("totalWorkers", workerProfileRepository.count());
            // Approving a worker sets VERIFIED (see approveWorker), which is what acceptJob checks.
            stats.put("verifiedWorkers", workerProfileRepository.findByVerificationStatus(
                    VerificationStatus.VERIFIED).size());

            // Popular categories
            stats.put("mostPopularCategory", jobRepository.findMostPopularCategory());

            // Money actually settled, and jobs someone is working on right now.
            java.math.BigDecimal revenue = paymentRepository.sumCompletedPayments();
            stats.put("totalRevenue", revenue != null ? revenue : java.math.BigDecimal.ZERO);
            stats.put("activeJobs", jobRepository.countByStatusIn(
                    List.of(com.gigfinder.model.enums.JobStatus.ASSIGNED,
                            com.gigfinder.model.enums.JobStatus.IN_PROGRESS)));

            // Jobs posted per day for the last TIMESERIES_DAYS days (oldest first), for the chart.
            java.time.LocalDate firstDay = java.time.LocalDate.now().minusDays(TIMESERIES_DAYS - 1);
            List<Map<String, Object>> timeseries = new java.util.ArrayList<>();
            for (int i = 0; i < TIMESERIES_DAYS; i++) {
                java.time.LocalDate day = firstDay.plusDays(i);
                Long jobs = jobRepository.countByCreatedAtBetween(day.atStartOfDay(), day.plusDays(1).atStartOfDay());
                timeseries.add(Map.of("date", day.toString(), "jobs", jobs != null ? jobs : 0L));
            }
            stats.put("timeseries", timeseries);

            return ResponseEntity.ok(stats);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @GetMapping("/jobs")
    public ResponseEntity<List<Map<String,Object>>> listJobs() {
        try {
            List<com.gigfinder.model.Job> jobs = jobRepository.findAll();
            List<Map<String,Object>> resp = jobs.stream().map(j -> {
                Map<String,Object> m = new HashMap<>();
                m.put("id", j.getId());
                m.put("title", j.getTitle());
                m.put("status", j.getStatus());
                m.put("clientName", j.getClient().getUser().getName());
                m.put("workerId", j.getWorker() != null ? j.getWorker().getId() : null);
                m.put("address", j.getAddress());
                m.put("scheduledAt", j.getScheduledAt());
                m.put("createdAt", j.getCreatedAt());
                return m;
            }).toList();
            return ResponseEntity.ok(resp);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(List.of());
        }
    }

    @GetMapping("/workers/verified")
    public ResponseEntity<List<Map<String,Object>>> listVerifiedWorkers() {
        try {
            List<WorkerProfile> workers = workerProfileRepository.findByVerificationStatus(VerificationStatus.VERIFIED);
            List<Map<String,Object>> resp = workers.stream().map(w -> {
                Map<String,Object> m = new HashMap<>();
                m.put("id", w.getId());
                m.put("userId", w.getUser().getId());
                m.put("name", w.getUser().getName());
                m.put("phone", w.getUser().getPhone());
                return m;
            }).toList();
            return ResponseEntity.ok(resp);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(List.of());
        }
    }

    @Autowired
    private com.gigfinder.repository.JobAssignmentRepository jobAssignmentRepository;

    @PostMapping("/jobs/{jobId}/reassign")
    public ResponseEntity<?> reassignJob(@PathVariable Long jobId, @RequestBody Map<String, Long> body) {
        try {
            Long workerProfileId = body.get("workerProfileId");
            if (workerProfileId == null) return ResponseEntity.badRequest().body(Map.of("error","workerProfileId required"));

            com.gigfinder.model.Job job = jobRepository.findById(jobId).orElseThrow(() -> new RuntimeException("Job not found"));
            WorkerProfile newWorker = workerProfileRepository.findById(workerProfileId).orElseThrow(() -> new RuntimeException("Worker not found"));

            // Update or create assignment
            java.util.Optional<com.gigfinder.model.JobAssignment> existing = jobAssignmentRepository.findByJob(job);
            if (existing.isPresent()) {
                com.gigfinder.model.JobAssignment a = existing.get();
                a.setWorker(newWorker);
                jobAssignmentRepository.save(a);
            } else {
                com.gigfinder.model.JobAssignment a = com.gigfinder.model.JobAssignment.builder()
                        .job(job)
                        .worker(newWorker)
                        .status(com.gigfinder.model.enums.AssignmentStatus.ASSIGNED)
                        .build();
                jobAssignmentRepository.save(a);
            }

            job.setWorker(newWorker.getUser());
            if (job.getStatus() == com.gigfinder.model.enums.JobStatus.OPEN) {
                job.setStatus(com.gigfinder.model.enums.JobStatus.ASSIGNED);
            }
            jobRepository.save(job);

            notificationService.sendJobAccepted(job.getClient().getUser().getId(), jobId, newWorker.getUser().getName());
            return ResponseEntity.ok(Map.of("message","Job reassigned"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Where demand is: jobs posted in the last {@code days} days (default 90), grouped into cells
     * of 0.1 degree (about 11 km), busiest first. A job without its own coordinates counts at its
     * client's saved location; jobs with neither are left out.
     */
    @GetMapping("/jobs/heatmap")
    public ResponseEntity<List<Map<String, Object>>> getJobHeatmap(
            @RequestParam(defaultValue = "90") int days) {
        int window = Math.max(1, Math.min(days, 365));
        Map<String, double[]> cells = new HashMap<>();   // key -> {lat, lng, count}
        for (Object[] row : jobRepository.findJobCoordinatesSince(LocalDateTime.now().minusDays(window))) {
            if (row[0] == null || row[1] == null) continue;
            double lat = Math.round(((Number) row[0]).doubleValue() * 10) / 10.0;
            double lng = Math.round(((Number) row[1]).doubleValue() * 10) / 10.0;
            cells.computeIfAbsent(lat + "," + lng, k -> new double[]{lat, lng, 0})[2]++;
        }
        List<Map<String, Object>> heatmap = cells.values().stream()
                .sorted((a, b) -> Double.compare(b[2], a[2]))
                .limit(100)
                .map(c -> Map.<String, Object>of("lat", c[0], "lng", c[1], "count", (long) c[2]))
                .collect(Collectors.toList());
        return ResponseEntity.ok(heatmap);
    }

    /** The ten best-rated verified workers (banned ones left out), with how many jobs each has completed. */
    @GetMapping("/workers/leaderboard")
    public ResponseEntity<List<Map<String, Object>>> getWorkerLeaderboard() {
        List<Map<String, Object>> leaderboard = workerProfileRepository
                .findByVerificationStatusAndRatingAvgIsNotNullOrderByRatingAvgDesc(VerificationStatus.VERIFIED)
                .stream()
                .filter(WorkerListing::isListed)
                .limit(10)
                .map(w -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("workerId", w.getId());
                    m.put("userId", w.getUser().getId());
                    m.put("name", w.getUser().getName());
                    m.put("skills", w.getSkills());
                    m.put("ratingAvg", w.getRatingAvg());
                    m.put("completedJobs", jobRepository.countByWorkerAndStatus(
                            w.getUser(), com.gigfinder.model.enums.JobStatus.COMPLETED));
                    return m;
                })
                .collect(Collectors.toList());
        return ResponseEntity.ok(leaderboard);
    }

    @GetMapping("/users")
    public ResponseEntity<List<Map<String, Object>>> listUsers() {
        try {
            List<User> users = userRepository.findAll();
            List<Map<String, Object>> response = users.stream().map(u -> {
                Map<String, Object> m = new HashMap<>();
                m.put("id", u.getId());
                m.put("name", u.getName());
                m.put("email", u.getEmail());
                m.put("phone", u.getPhone());
                m.put("role", u.getRole());
                m.put("banned", Boolean.TRUE.equals(u.getBanned()));
                return m;
            }).collect(Collectors.toList());
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(List.of());
        }
    }

    @PostMapping("/users/{userId}/ban")
    public ResponseEntity<?> banUser(@PathVariable Long userId) {
        try {
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new RuntimeException("User not found"));
            // Banning an admin (including yourself) could lock everyone out of the panel.
            if (user.getRole() == Role.ADMIN) {
                return ResponseEntity.badRequest().body(Map.of("error", "Admin accounts cannot be banned"));
            }
            user.setBanned(true);
            userRepository.save(user);

            Map<String, Object> response = new HashMap<>();
            response.put("message", "User banned successfully");

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Failed to ban user: " + e.getMessage());
        }
    }

    @PostMapping("/users/{userId}/unban")
    public ResponseEntity<?> unbanUser(@PathVariable Long userId) {
        try {
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new RuntimeException("User not found"));
            user.setBanned(false);
            userRepository.save(user);

            Map<String, Object> response = new HashMap<>();
            response.put("message", "User unbanned successfully");

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Failed to unban user: " + e.getMessage());
        }
    }

    /**
     * Reports users have filed, newest first, optionally only one status. Each row says how many
     * reports the reported person has in total, so repeat offenders stand out.
     */
    @GetMapping("/fraud/reports")
    public ResponseEntity<?> getFraudReports(@RequestParam(required = false) String status) {
        List<com.gigfinder.model.Report> reports;
        if (status == null || status.isBlank()) {
            reports = reportRepository.findAllByOrderByCreatedAtDesc();
        } else {
            com.gigfinder.model.enums.ReportStatus wanted = parseReportStatus(status);
            if (wanted == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Unknown report status: " + status));
            }
            reports = reportRepository.findByStatusOrderByCreatedAtDesc(wanted);
        }
        Map<Long, Long> reportsPerUser = new HashMap<>();
        List<Map<String, Object>> rows = reports.stream().map(r -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", r.getId());
            m.put("reason", r.getReason());
            m.put("status", r.getStatus().name());
            m.put("createdAt", r.getCreatedAt());
            m.put("reporterId", r.getReporter().getId());
            m.put("reporterName", r.getReporter().getName());
            User reported = r.getReported();
            m.put("reportedUserId", reported.getId());
            m.put("reportedName", reported.getName());
            m.put("reportedEmail", reported.getEmail());
            m.put("reportedRole", reported.getRole().name());
            m.put("reportedBanned", Boolean.TRUE.equals(reported.getBanned()));
            m.put("reportsAgainstUser", reportsPerUser.computeIfAbsent(
                    reported.getId(), id -> reportRepository.countByReported(reported)));
            m.put("jobId", r.getJob() != null ? r.getJob().getId() : null);
            m.put("jobTitle", r.getJob() != null ? r.getJob().getTitle() : null);
            return m;
        }).collect(Collectors.toList());
        return ResponseEntity.ok(rows);
    }

    /** Move a report along: body {"status": "UNDER_REVIEW" | "RESOLVED" | "DISMISSED" | "OPEN"}. */
    @PutMapping("/fraud/reports/{reportId}/status")
    public ResponseEntity<?> updateReportStatus(@PathVariable Long reportId,
                                                @RequestBody Map<String, String> body) {
        com.gigfinder.model.enums.ReportStatus status = parseReportStatus(body != null ? body.get("status") : null);
        if (status == null) {
            return ResponseEntity.badRequest().body(Map.of("error",
                    "status must be one of OPEN, UNDER_REVIEW, RESOLVED, DISMISSED"));
        }
        return reportRepository.findById(reportId)
                .<ResponseEntity<?>>map(report -> {
                    report.setStatus(status);
                    reportRepository.save(report);
                    return ResponseEntity.ok(Map.of("id", report.getId(), "status", status.name()));
                })
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Report not found")));
    }

    private static com.gigfinder.model.enums.ReportStatus parseReportStatus(String value) {
        if (value == null) return null;
        try {
            return com.gigfinder.model.enums.ReportStatus.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @GetMapping("/workers/pending")
    public ResponseEntity<List<Map<String, Object>>> getPendingWorkers() {
        try {
            // Every "waiting for review" status. Sign-up and document resubmission set plain
            // PENDING, so leaving it out hid those workers from admins for good.
            List<WorkerProfile> pendingWorkers = workerProfileRepository.findByVerificationStatusIn(
                    List.of(VerificationStatus.PENDING, VerificationStatus.PENDING_BASIC,
                            VerificationStatus.PENDING_FULL));

            List<Map<String, Object>> result = pendingWorkers.stream()
                    .map(worker -> {
                        Map<String, Object> workerData = new HashMap<>();
                        workerData.put("id", worker.getId());
                        workerData.put("name", worker.getUser().getName());
                        workerData.put("email", worker.getUser().getEmail());
                        workerData.put("phone", worker.getUser().getPhone());
                        workerData.put("verificationStatus", worker.getVerificationStatus());
                        workerData.put("aadhaarNumber", worker.getAadhaarNumber());
                        workerData.put("panNumber", worker.getPanNumber());
                        workerData.put("address", worker.getAddress());

                        List<Document> documents = documentRepository.findByWorker(worker);
                        List<Map<String, Object>> docData = documents.stream()
                                .map(doc -> {
                                    Map<String, Object> map = new HashMap<>();
                                    map.put("id", doc.getId());
                                    map.put("type", doc.getType());
                                    map.put("fileUrl", doc.getFileUrl());
                                    map.put("verificationStatus", doc.getVerificationStatus());
                                    return map;
                                })
                                .collect(Collectors.toList());

                        workerData.put("documents", docData);

                        return workerData;
                    })
                    .collect(Collectors.toList());

            return ResponseEntity.ok(result);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(List.of());
        }
    }

    @PostMapping("/workers/{workerId}/approve")
    public ResponseEntity<?> approveWorker(@PathVariable Long workerId) {
        try {
            WorkerProfile worker = workerProfileRepository.findById(workerId)
                    .orElseThrow(() -> new RuntimeException("Worker not found"));

            worker.setVerificationStatus(VerificationStatus.VERIFIED);
            workerProfileRepository.save(worker);

            List<Document> documents = documentRepository.findByWorker(worker);
            documents.forEach(doc -> {
                doc.setVerificationStatus(VerificationStatus.VERIFIED);
                documentRepository.save(doc);
            });

            Map<String, Object> response = new HashMap<>();
            response.put("message", "Worker approved successfully");
            // TODO: send email here via NotificationService or Mailer; for now, emit websocket
            // This simplistic notification informs the user in-app
            // notificationService.sendJobNotification(worker.getUser().getId(), "WORKER_APPROVED", Map.of("message", "You are verified. Start exploring jobs."));

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Failed to approve worker: " + e.getMessage()));
        }
    }

    @PostMapping("/workers/{workerId}/reject")
    public ResponseEntity<?> rejectWorker(@PathVariable Long workerId, @RequestBody Map<String, String> request) {
        try {
            WorkerProfile worker = workerProfileRepository.findById(workerId)
                    .orElseThrow(() -> new RuntimeException("Worker not found"));

            worker.setVerificationStatus(VerificationStatus.REJECTED);
            workerProfileRepository.save(worker);

            String reason = request.get("reason");

            Map<String, Object> response = new HashMap<>();
            response.put("message", "Worker rejected successfully");
            response.put("reason", reason);

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Failed to reject worker: " + e.getMessage()));
        }
    }

    // ===== Category management =====
    // Through CategoryService, which keeps the public category list's cache up to date.
    @GetMapping("/categories")
    public ResponseEntity<List<Category>> listCategories() {
        return ResponseEntity.ok(categoryService.findAll());
    }

    @PostMapping("/categories")
    public ResponseEntity<?> createCategory(@RequestBody Map<String, String> body) {
        String name = categoryName(body);
        if (name == null) return ResponseEntity.badRequest().body(Map.of("error", "Name is required (at most 100 characters)"));
        try {
            return ResponseEntity.ok(categoryService.create(name));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(409).body(Map.of("error", "A category with this name already exists"));
        }
    }

    @PutMapping("/categories/{id}")
    public ResponseEntity<?> updateCategory(@PathVariable Long id, @RequestBody Map<String, String> body) {
        String name = categoryName(body);
        if (name == null) return ResponseEntity.badRequest().body(Map.of("error", "Name is required (at most 100 characters)"));
        try {
            return ResponseEntity.ok(categoryService.rename(id, name));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", "Category not found"));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(409).body(Map.of("error", "A category with this name already exists"));
        }
    }

    @DeleteMapping("/categories/{id}")
    public ResponseEntity<?> deleteCategory(@PathVariable Long id) {
        try {
            categoryService.delete(id);
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(409).body(Map.of("error", "This category still has sub-categories"));
        }
        return ResponseEntity.ok(Map.of("message", "Category deleted"));
    }

    private static String categoryName(Map<String, String> body) {
        String name = body == null ? null : body.get("name");
        if (name == null || name.isBlank() || name.trim().length() > 100) return null;
        return name.trim();
    }
}
