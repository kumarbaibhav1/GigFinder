package com.gigfinder.controller;

import com.gigfinder.model.User;
import com.gigfinder.repository.RatingRepository;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.service.AuthService;
import com.gigfinder.service.RatingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/ratings")
@RequiredArgsConstructor
public class RatingController {

    private final RatingRepository ratingRepository;
    private final UserRepository userRepository;
    private final AuthService authService;
    private final RatingService ratingService;

    @PostMapping("/job/{jobId}")
    public ResponseEntity<?> rateJob(@PathVariable Long jobId, @RequestBody Map<String, Object> request) {
        try {
            User currentUser = authService.getCurrentUser();
            Object rawScore = request.get("score");
            Integer score = rawScore instanceof Number n && n.doubleValue() == n.intValue() ? n.intValue() : null;
            Object rawComment = request.get("comment");
            String comment = rawComment instanceof String c ? c : null;

            ratingService.rate(jobId, currentUser, score, comment);
            return ResponseEntity.ok(Map.of("message", "Rating submitted successfully"));
        } catch (RatingService.RatingException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            String msg = e.getMessage() != null ? e.getMessage() : "Error submitting rating";
            HttpStatus status = msg.contains("Not authorized") ? HttpStatus.FORBIDDEN
                    : msg.contains("not found") ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
            return ResponseEntity.status(status).body(Map.of("error", msg));
        }
    }

    @GetMapping("/worker/{workerId}")
    public ResponseEntity<?> getWorkerRatings(@PathVariable Long workerId) {
        Optional<User> workerOpt = userRepository.findById(workerId);
        if (workerOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Worker not found"));
        }
        User worker = workerOpt.get();

        // Only what a rating means to a reader: no user records, contact details or job addresses.
        List<Map<String, Object>> ratings = ratingRepository.findByReviewee(worker).stream()
                .map(r -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("id", r.getId());
                    m.put("score", r.getScore());
                    m.put("comment", r.getComment());
                    m.put("reviewerName", r.getReviewer().getName());
                    m.put("jobTitle", r.getJob().getTitle());
                    m.put("createdAt", r.getCreatedAt());
                    return m;
                })
                .toList();
        Double avg = ratingRepository.averageScoreFor(worker);

        Map<String, Object> response = new HashMap<>();
        response.put("ratings", ratings);
        response.put("averageRating", avg != null ? avg : 0.0);
        response.put("totalRatings", ratings.size());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/job/{jobId}/can-rate")
    public ResponseEntity<?> canRateJob(@PathVariable Long jobId) {
        try {
            User currentUser = authService.getCurrentUser();
            return ResponseEntity.ok(Map.of("canRate", ratingService.canRate(jobId, currentUser)));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthorized"));
        }
    }
}
