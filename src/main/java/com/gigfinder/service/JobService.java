package com.gigfinder.service;

import com.gigfinder.util.WorkerListing;
import com.gigfinder.dto.JobRequestDTO;
import com.gigfinder.dto.JobResponseDTO;
import com.gigfinder.dto.RatingDTO;
import com.gigfinder.dto.RatingResponseDTO;
import com.gigfinder.dto.ReportDTO;
import com.gigfinder.model.*;
import com.gigfinder.model.enums.JobStatus;
import com.gigfinder.model.enums.VerificationStatus;
import com.gigfinder.model.enums.Role;
import com.gigfinder.model.enums.AssignmentStatus;
import com.gigfinder.repository.*;
import com.gigfinder.util.SecurityUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import jakarta.persistence.criteria.Join;

@Service
@RequiredArgsConstructor
public class JobService {

    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final CategoryRepository categoryRepository;
    private final SubCategoryRepository subCategoryRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final JobAssignmentRepository jobAssignmentRepository;
    private final WorkerProfileRepository workerProfileRepository;
    private final RatingRepository ratingRepository;
    private final ReportRepository reportRepository;
    private final NotificationRepository notificationRepository;
    private final JobCompletionCodeService completionCodeService;
    private final RatingService ratingService;

    @Transactional
    public JobResponseDTO createJob(JobRequestDTO request) {

        // 1️⃣ Get current user
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }

        // 2️⃣ Get client profile
        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
        
        ClientProfile clientProfile = clientProfileRepository.findByUser(user)
                .orElseThrow(() -> new RuntimeException("Client profile not found"));

        // 3️⃣ Get category and subcategory
        Category category = null;
        if (request.getCategoryId() != null) {
            category = categoryRepository.findById(request.getCategoryId())
                    .orElseThrow(() -> new RuntimeException("Category not found"));
        }

        SubCategory subCategory = null;
        if (request.getSubCategoryId() != null) {
            subCategory = subCategoryRepository.findById(request.getSubCategoryId())
                    .orElseThrow(() -> new RuntimeException("SubCategory not found"));
        }

        // 4️⃣ Build and save job
        Job job = Job.builder()
                .title(request.getTitle())
                .description(request.getDescription())
                .category(category)
                .subCategory(subCategory)
                .budget(request.getBudget())
                .address(request.getAddress())
                .locationLat(request.getLocationLat())
                .locationLng(request.getLocationLng())
                .status(JobStatus.OPEN)
                .client(clientProfile)
                .urgent(Boolean.TRUE.equals(request.getUrgent()))
                .build();

        // Scheduled time
        if (request.getScheduledAt() != null && !request.getScheduledAt().isBlank()) {
            try {
                job.setScheduledAt(LocalDateTime.parse(request.getScheduledAt()));
            } catch (Exception ignored) {}
        }

        // Persist photo URLs as JSON array string
        if (request.getImageUrls() != null && !request.getImageUrls().isEmpty()) {
            String json = String.join("|", request.getImageUrls());
            job.setPhotosJson(json);
        }

        Job savedJob = jobRepository.save(job);
        
        int alerted = alertWorkers(savedJob, clientProfile);

        JobResponseDTO response = convertToResponseDTO(savedJob);
        response.setAlertedWorkers(alerted);
        return response;
    }

    public List<JobResponseDTO> getAllOpenJobs() {
        return jobRepository.findByStatusOrderByCreatedAtDesc(JobStatus.OPEN)
                .stream()
                .sorted(URGENT_FIRST)
                .map(this::convertToResponseDTO)
                .collect(Collectors.toList());
    }

    /**
     * Open jobs are public, like the open-jobs list. Once a job is taken, its details
     * (address, description) are visible only to its client, its worker and admins;
     * anyone else is told it doesn't exist.
     */
    public JobResponseDTO getJobById(Long id) {
        Job job = jobRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Job not found"));
        if (job.getStatus() != JobStatus.OPEN && !canSeeJob(job)) {
            throw new RuntimeException("Job not found");
        }
        return convertToResponseDTO(job);
    }

    private boolean canSeeJob(Job job) {
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            return false;
        }
        User user = userRepository.findByEmail(username).orElse(null);
        if (user == null) {
            return false;
        }
        boolean isClient = job.getClient() != null && job.getClient().getUser().getId().equals(user.getId());
        boolean isWorker = job.getWorker() != null && job.getWorker().getId().equals(user.getId());
        return isClient || isWorker || user.getRole() == Role.ADMIN;
    }

    public List<JobResponseDTO> getMyJobs() {
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }

        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // Clients see the jobs they posted; workers see the jobs they accepted.
        List<Job> jobs = user.getRole() == Role.WORKER
                ? jobRepository.findByWorkerOrderByCreatedAtDesc(user)
                : jobRepository.findByClientUser(user);
        return jobs
                .stream()
                .map(this::convertToResponseDTO)
                .collect(Collectors.toList());
    }
    
    @Transactional
    public JobResponseDTO acceptJob(Long jobId) {
        // 1️⃣ Get the username (email) of the logged in user
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }

        // 2️⃣ Find the User and WorkerProfile for this user
        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        WorkerProfile workerProfile = workerProfileRepository.findByUser(user)
                .orElseThrow(() -> new RuntimeException("Worker profile not found"));

        if (workerProfile.getVerificationStatus() == null || !workerProfile.getVerificationStatus().name().equals("VERIFIED")) {
            throw new RuntimeException("Worker not verified yet");
        }

        // 3️⃣ Find the job (locked until this transaction ends) and validate it can be accepted
        Job job = jobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> new RuntimeException("Job not found"));

        if (job.getStatus() != JobStatus.OPEN) {
            throw new RuntimeException("Job is not available for acceptance");
        }

        if (jobAssignmentRepository.existsByJob(job)) {
            throw new RuntimeException("Job is already assigned");
        }

        // Enforce daily job limit (5 per day)
        LocalDateTime startOfDay = LocalDateTime.now().withHour(0).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime endOfDay = startOfDay.plusDays(1);
        long acceptedToday = jobAssignmentRepository.countByWorkerAndAssignedAtBetween(workerProfile, startOfDay, endOfDay);
        if (acceptedToday >= 5) {
            throw new RuntimeException("Daily job limit reached (5). Try again tomorrow");
        }

        // 4️⃣ Create job assignment
        JobAssignment assignment = JobAssignment.builder()
                .job(job)
                .worker(workerProfile)
                .status(AssignmentStatus.ASSIGNED)
                .assignedAt(LocalDateTime.now())
                .build();

        jobAssignmentRepository.save(assignment);

        // 5️⃣ Create notification for worker
        Notification workerNotification = Notification.builder()
                .user(workerProfile.getUser())
                .title("Job Assigned")
                .message("You have been assigned to: " + job.getTitle())
                .readStatus(false)
                .createdAt(LocalDateTime.now())
                .build();

        // Save notification for worker
        notificationRepository.save(workerNotification);

        // 6️⃣ Create notification for client
        Notification clientNotification = Notification.builder()
                .user(job.getClient().getUser())
                .title("Job Accepted")
                .message("Your job '" + job.getTitle() + "' has been accepted by " + workerProfile.getUser().getName())
                .readStatus(false)
                .createdAt(LocalDateTime.now())
                .build();

        // Save notification for client
        notificationRepository.save(clientNotification);

        job.setStatus(JobStatus.ASSIGNED);
        job.setWorker(workerProfile.getUser());
        job.setAcceptedAt(LocalDateTime.now());
        jobRepository.save(job);
        
        // Send real-time notification to client
        notificationService.sendJobAccepted(job.getClient().getUser().getId(), jobId, workerProfile.getUser().getName());
        
        return convertToResponseDTO(job);
    }
    
    /**
     * Completes a started job. The assigned worker must supply the handover code that
     * the client sees in their dashboard (see {@link #getCompletionCode}).
     */
    @Transactional
    public JobResponseDTO completeJob(Long jobId, String completionCode) {
        // 1️⃣ Get the username (email) of the logged in user
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }

        // 2️⃣ Find the User and WorkerProfile for this user
        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        WorkerProfile workerProfile = workerProfileRepository.findByUser(user)
                .orElseThrow(() -> new RuntimeException("Worker profile not found"));

        // 3️⃣ Find the job and validate it can be completed
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new RuntimeException("Job not found"));

        // Jobs are started (IN_PROGRESS) before they can be completed.
        if (job.getStatus() != JobStatus.IN_PROGRESS) {
            throw new RuntimeException("Job cannot be completed - it has not been started");
        }

        // 4️⃣ Check if this worker is actually assigned to this job
        JobAssignment assignment = jobAssignmentRepository.findByJob(job)
                .orElseThrow(() -> new RuntimeException("Job assignment not found"));

        if (!assignment.getWorker().getId().equals(workerProfile.getId())) {
            throw new RuntimeException("Not authorized to complete this job");
        }

        // The client's code shows they agree the work is done.
        if (!completionCodeService.verify(jobId, completionCode)) {
            throw new RuntimeException("Invalid completion code - ask the customer for the code shown in their app");
        }
        completionCodeService.clear(jobId);

        // 5️⃣ Update job assignment status
        assignment.setStatus(AssignmentStatus.COMPLETED);
        assignment.setCompletedAt(LocalDateTime.now());
        jobAssignmentRepository.save(assignment);

        // 6️⃣ Create notification for client
        Notification clientNotification = Notification.builder()
                .user(job.getClient().getUser())
                .title("Job Completed")
                .message("Your job '" + job.getTitle() + "' has been completed by " + workerProfile.getUser().getName())
                .readStatus(false)
                .createdAt(LocalDateTime.now())
                .build();

        // Save notification for client
        notificationRepository.save(clientNotification);

        // 7️⃣ Update job status
        job.setStatus(JobStatus.COMPLETED);
        jobRepository.save(job);

        // Send real-time notification to client
        notificationService.sendJobCompleted(job.getClient().getUser().getId(), jobId);

        return convertToResponseDTO(job);
    }

    /** The completion code for a started job. Only the job's client may read it. */
    public String getCompletionCode(Long jobId) {
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }
        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new RuntimeException("Job not found"));

        if (!job.getClient().getUser().getId().equals(user.getId())) {
            throw new RuntimeException("Not authorized to view this job's completion code");
        }
        if (job.getStatus() != JobStatus.IN_PROGRESS) {
            throw new RuntimeException("Completion code cannot be shown - job is not in progress");
        }
        return completionCodeService.getOrCreate(jobId);
    }

    @Transactional
    public JobResponseDTO startJob(Long jobId) {
        // 1️⃣ Get the username (email) of the logged in user
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }

        // 2️⃣ Find the User and WorkerProfile for this user
        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        WorkerProfile workerProfile = workerProfileRepository.findByUser(user)
                .orElseThrow(() -> new RuntimeException("Worker profile not found"));

        // 3️⃣ Find the job and validate it can be started
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new RuntimeException("Job not found"));

        if (job.getStatus() != JobStatus.ASSIGNED) {
            throw new RuntimeException("Job cannot be started - not in ASSIGNED status");
        }

        // 4️⃣ Check if this worker is actually assigned to this job
        JobAssignment assignment = jobAssignmentRepository.findByJob(job)
                .orElseThrow(() -> new RuntimeException("Job assignment not found"));

        if (!assignment.getWorker().getId().equals(workerProfile.getId())) {
            throw new RuntimeException("Not authorized to start this job");
        }

        // 5️⃣ Update job assignment status
        assignment.setStatus(AssignmentStatus.IN_PROGRESS);
        assignment.setStartedAt(LocalDateTime.now());
        jobAssignmentRepository.save(assignment);

        // 6️⃣ Create notification for client
        Notification clientNotification = Notification.builder()
                .user(job.getClient().getUser())
                .title("Job Started")
                .message("Your job '" + job.getTitle() + "' has been started by " + workerProfile.getUser().getName())
                .readStatus(false)
                .createdAt(LocalDateTime.now())
                .build();

        // Save notification for client
        notificationRepository.save(clientNotification);

        // 7️⃣ Update job status
        job.setStatus(JobStatus.IN_PROGRESS);
        jobRepository.save(job);

        // Send real-time notification
        notificationService.sendJobStarted(job.getClient().getUser().getId(), jobId);

        return convertToResponseDTO(job);
    }

    public JobResponseDTO markOnTheWay(Long jobId) {
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }

        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        WorkerProfile workerProfile = workerProfileRepository.findByUser(user)
                .orElseThrow(() -> new RuntimeException("Worker profile not found"));

        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new RuntimeException("Job not found"));

        if (job.getStatus() != JobStatus.ASSIGNED && job.getStatus() != JobStatus.IN_PROGRESS) {
            throw new RuntimeException("Job cannot be updated to On The Way");
        }

        JobAssignment assignment = jobAssignmentRepository.findByJob(job)
                .orElseThrow(() -> new RuntimeException("Job assignment not found"));
        if (!assignment.getWorker().getId().equals(workerProfile.getId())) {
            throw new RuntimeException("Not authorized to update this job");
        }

        // We keep Job.status as ASSIGNED until start; use notification to reflect "on the way"
        notificationService.sendJobStarted(job.getClient().getUser().getId(), jobId);
        return convertToResponseDTO(job);
    }

    public List<JobResponseDTO> getNearbyJobs(Double latitude, Double longitude, Double radiusKm) {
        // Calculate bounding box for radius search
        double latDelta = radiusKm / 111.0; // 1 degree latitude ≈ 111 km
        double lonDelta = radiusKm / (111.0 * Math.cos(Math.toRadians(latitude)));
        
        double minLat = latitude - latDelta;
        double maxLat = latitude + latDelta;
        double minLon = longitude - lonDelta;
        double maxLon = longitude + lonDelta;
        
        List<Job> nearbyJobs = jobRepository.findByLocationWithinBounds(
            minLat, maxLat, minLon, maxLon, JobStatus.OPEN);
        
        return nearbyJobs.stream()
                .sorted(URGENT_FIRST)
                .map(this::convertToResponseDTO)
                .collect(Collectors.toList());
    }
    
    public String rateJob(Long jobId, RatingDTO ratingDTO) {
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }
        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        ratingService.rate(jobId, user, ratingDTO.getRating(), ratingDTO.getComment());
        return "Rating submitted successfully";
    }
    
    /**
     * Files a report for the admins' fraud review. A report names a job (the reported person is
     * then the other side of that job: the worker for its client, the client for anyone else),
     * a user id, or both. Reports about a job that is no longer open come only from its client or
     * worker; while it is open any worker can flag a suspicious posting.
     */
    @Transactional
    public String reportUser(ReportDTO reportDTO) {
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }
        User reporter = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        Job job = null;
        User reportedUser;
        if (reportDTO.getJobId() != null) {
            job = jobRepository.findById(reportDTO.getJobId())
                    .orElseThrow(() -> new RuntimeException("Job not found"));
            User client = job.getClient().getUser();
            User worker = job.getWorker();
            boolean isClient = client.getId().equals(reporter.getId());
            boolean isWorker = worker != null && worker.getId().equals(reporter.getId());
            if (job.getStatus() != JobStatus.OPEN && !isClient && !isWorker) {
                throw new RuntimeException("Job not found");
            }
            if (isClient) {
                if (worker == null) {
                    throw new RuntimeException("Nobody has taken this job yet, so there is no one to report");
                }
                reportedUser = worker;
            } else {
                reportedUser = client;
            }
            if (reportDTO.getReportedUserId() != null
                    && !reportDTO.getReportedUserId().equals(reportedUser.getId())) {
                throw new RuntimeException("That user is not part of this job");
            }
        } else if (reportDTO.getReportedUserId() != null) {
            reportedUser = userRepository.findById(reportDTO.getReportedUserId())
                    .orElseThrow(() -> new RuntimeException("Reported user not found"));
        } else {
            throw new RuntimeException("Say which job or user you are reporting");
        }

        if (reporter.getId().equals(reportedUser.getId())) {
            throw new RuntimeException("Cannot report yourself");
        }
        if (reportRepository.existsByReporterAndReportedAndStatusIn(reporter, reportedUser,
                List.of(com.gigfinder.model.enums.ReportStatus.OPEN,
                        com.gigfinder.model.enums.ReportStatus.UNDER_REVIEW))) {
            throw new RuntimeException("You have already reported this person; an admin is looking into it");
        }

        String details = reportDTO.getAdditionalDetails();
        Report report = Report.builder()
                .reporter(reporter)
                .reported(reportedUser)
                .job(job)
                .reason(details == null || details.isBlank()
                        ? reportDTO.getReason().trim()
                        : reportDTO.getReason().trim() + "\n\n" + details.trim())
                .status(com.gigfinder.model.enums.ReportStatus.OPEN)
                .createdAt(LocalDateTime.now())
                .build();
        reportRepository.save(report);

        return "Report submitted successfully";
    }
    
    public List<RatingResponseDTO> getRatingHistory() {
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }

        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        List<Rating> ratings = ratingRepository.findByReviewee(user);

        return ratings.stream()
                .map(this::convertToRatingResponseDTO)
                .collect(Collectors.toList());
    }

    public List<JobResponseDTO> searchJobs(String location, String category, Double minPrice, Double maxPrice, String status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new RuntimeException("Invalid page or size (page >= 0, size 1-100)");
        }
        JobStatus statusFilter = null;
        if (status != null && !status.trim().isEmpty()) {
            try {
                statusFilter = JobStatus.valueOf(status.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new RuntimeException("Unknown job status: " + status.trim());
            }
        }
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        
        Specification<Job> spec = Specification.where(null);
        
        if (location != null && !location.trim().isEmpty()) {
            spec = spec.and((root, query, cb) -> 
                cb.like(cb.lower(root.get("address")), "%" + location.toLowerCase() + "%"));
        }
        
        if (category != null && !category.trim().isEmpty()) {
            spec = spec.and((root, query, cb) -> {
                Join<Job, Category> categoryJoin = root.join("category");
                return cb.equal(categoryJoin.get("name"), category);
            });
        }
        
        if (minPrice != null) {
            spec = spec.and((root, query, cb) -> 
                cb.greaterThanOrEqualTo(root.get("budget"), minPrice));
        }
        
        if (maxPrice != null) {
            spec = spec.and((root, query, cb) -> 
                cb.lessThanOrEqualTo(root.get("budget"), maxPrice));
        }
        
        if (statusFilter != null) {
            JobStatus wanted = statusFilter;
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), wanted));
        }
        
        Page<Job> jobPage = jobRepository.findAll(spec, pageable);
        return jobPage.getContent().stream()
                .map(this::convertToResponseDTO)
                .collect(Collectors.toList());
    }

    public List<JobResponseDTO> getJobsForWorker() {
        String username = SecurityUtil.getCurrentUsername();
        if (username == null) {
            throw new RuntimeException("Unauthorized");
        }

        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        WorkerProfile workerProfile = workerProfileRepository.findByUser(user)
                .orElseThrow(() -> new RuntimeException("Worker profile not found"));

        if (workerProfile.getLocationLat() == null || workerProfile.getLocationLng() == null) {
            return getAllOpenJobs(); // Return all jobs if no location set
        }

        // Get jobs within worker's service radius
        double latitude = workerProfile.getLocationLat().doubleValue();
        double longitude = workerProfile.getLocationLng().doubleValue();
        double radiusKm = workerProfile.getRadiusKm() != null ? workerProfile.getRadiusKm().doubleValue() : 10.0;

        return getNearbyJobs(latitude, longitude, radiusKm);
    }

    public Map<String, List<String>> getJobCategories() {
        Map<String, List<String>> categories = new HashMap<>();
        
        // Maids / Helpers
        categories.put("Maids / Helpers", Arrays.asList(
            "Full-time maid (all-rounder)", "Cleaning maid", "Cooking maid (home cook)",
            "Babysitter / Nanny", "Elderly caretaker", "Pet caretaker / Dog walker",
            "Deep Cleaning Specialists (sofa, carpet, kitchen, bathroom)", "Laundry & Ironing Services"
        ));
        
        // Food & Kitchen Services
        categories.put("Food & Kitchen Services", Arrays.asList(
            "Home Cooks / Chefs (daily meals or special occasions)", "Tiffin Services (homemade food delivery)",
            "Event Catering Helpers"
        ));
        
        // Education & Tutoring
        categories.put("Education & Tutoring", Arrays.asList(
            "Tuition Teachers (school/college subjects)", "Music Teachers (guitar, piano, singing, tabla etc.)",
            "Dance / Fitness Trainers (Zumba, Yoga, Gym trainer)", "Coding / Skill Tutors (Java, Python, Photoshop etc.)"
        ));
        
        // Appliance & Tech Repairs
        categories.put("Appliance & Tech Repairs", Arrays.asList(
            "Fridge, Washing Machine, TV, Geyser repairs", "Mobile / Laptop / Tablet repairs",
            "CCTV & Smart Home Installation"
        ));
        
        // Lifestyle & Personal Care
        categories.put("Lifestyle & Personal Care", Arrays.asList(
            "Beauticians (home salon)", "Massage therapists", "Personal trainers",
            "Dieticians / Nutritionists (consult online + offline)"
        ));
        
        // Vehicle & Travel Support
        categories.put("Vehicle & Travel Support", Arrays.asList(
            "Car cleaning & detailing", "Driver on demand", "Bike/Car mechanics (home visit)"
        ));
        
        // Event & Occasion Services
        categories.put("Event & Occasion Services", Arrays.asList(
            "Photographers & Videographers", "Decorators (birthday, small events)",
            "Pooja / Ritual helpers (pandit, arrangements)", "Party helpers (servers, decorators, sound system guys)"
        ));
        
        // Traditional Services (keeping existing ones)
        categories.put("Home Repairs", Arrays.asList(
            "Electrical", "Plumbing", "Construction", "Cleaning", "Painting", "AC Repair"
        ));
        
        return categories;
    }
    
    /** At most this many workers are alerted about one job. */
    private static final int MAX_ALERTS = 50;

    /**
     * Tells workers about a new job: available, verified workers whose own service radius covers
     * the job's location (the job's coordinates, else the client's saved location), nearest
     * first, preferring those whose skills mention the job's category. Urgent jobs (Instant Hire)
     * get a saved notification as well as the live alert. Returns how many were alerted.
     */
    private int alertWorkers(Job job, ClientProfile client) {
        BigDecimal lat = job.getLocationLat() != null ? job.getLocationLat() : client.getLocationLat();
        BigDecimal lng = job.getLocationLng() != null ? job.getLocationLng() : client.getLocationLng();
        if (lat == null || lng == null) {
            return 0;
        }
        double jobLat = lat.doubleValue();
        double jobLng = lng.doubleValue();

        List<WorkerProfile> inRange = workerProfileRepository
                .findByVerificationStatusAndIsAvailableTrue(VerificationStatus.VERIFIED).stream()
                .filter(WorkerListing::isListed)
                .filter(w -> w.getLocationLat() != null && w.getLocationLng() != null)
                .filter(w -> distanceTo(w, jobLat, jobLng) <= (w.getRadiusKm() != null ? w.getRadiusKm() : 10))
                .sorted(java.util.Comparator.comparingDouble(w -> distanceTo(w, jobLat, jobLng)))
                .collect(Collectors.toList());

        String category = job.getCategory() != null ? job.getCategory().getName().toLowerCase() : null;
        if (category != null) {
            List<WorkerProfile> skilled = inRange.stream()
                    .filter(w -> w.getSkills() != null && w.getSkills().toLowerCase().contains(category))
                    .collect(Collectors.toList());
            if (!skilled.isEmpty()) {
                inRange = skilled;
            }
        }

        List<WorkerProfile> chosen = inRange.stream().limit(MAX_ALERTS).collect(Collectors.toList());
        boolean urgent = Boolean.TRUE.equals(job.getUrgent());
        for (WorkerProfile worker : chosen) {
            if (urgent) {
                notificationService.notify(worker.getUser(), "URGENT_JOB", "Urgent job near you",
                        "'" + job.getTitle() + "' needs someone now"
                                + (job.getBudget() != null ? " (₹" + job.getBudget().toPlainString() + ")" : ""),
                        java.util.Map.of("jobId", job.getId(), "jobTitle", job.getTitle()));
            } else {
                notificationService.sendNewJobAvailable(worker.getUser().getId(), job.getId(), job.getTitle());
            }
        }
        return chosen.size();
    }

    private static double distanceTo(WorkerProfile w, double lat, double lng) {
        return com.gigfinder.util.GeoUtil.distanceKm(lat, lng,
                w.getLocationLat().doubleValue(), w.getLocationLng().doubleValue());
    }

    /** Urgent jobs first, then newest first. */
    private static final java.util.Comparator<Job> URGENT_FIRST = java.util.Comparator
            .comparing((Job j) -> !Boolean.TRUE.equals(j.getUrgent()))
            .thenComparing(Job::getCreatedAt, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()));
    
    private RatingResponseDTO convertToRatingResponseDTO(Rating rating) {
        return RatingResponseDTO.builder()
                .id(rating.getId())
                .jobTitle(rating.getJob().getTitle())
                .reviewerName(rating.getReviewer().getName())
                .revieweeName(rating.getReviewee().getName())
                .score(rating.getScore())
                .comment(rating.getComment())
                .createdAt(rating.getCreatedAt())
                .build();
    }

    private JobResponseDTO convertToResponseDTO(Job job) {
        return JobResponseDTO.builder()
                .id(job.getId())
                .title(job.getTitle())
                .description(job.getDescription())
                .categoryName(job.getCategory() != null ? job.getCategory().getName() : null)
                .subCategoryName(job.getSubCategory() != null ? job.getSubCategory().getName() : null)
                .budget(job.getBudget())
                .address(job.getAddress())
                .status(job.getStatus().toString())
                .createdAt(job.getCreatedAt())
                .scheduledAt(job.getScheduledAt())
                .urgent(Boolean.TRUE.equals(job.getUrgent()))
                .build();
    }
}
