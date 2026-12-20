package com.gigfinder.service;

import com.gigfinder.model.Job;
import com.gigfinder.model.Rating;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.JobStatus;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.repository.RatingRepository;
import com.gigfinder.repository.WorkerProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * The one place ratings are created, used by both /api/jobs/{id}/rating and
 * /api/ratings/job/{id}. The two people on a completed job may each rate the other once.
 */
@Service
@RequiredArgsConstructor
public class RatingService {

    private final RatingRepository ratingRepository;
    private final JobRepository jobRepository;
    private final WorkerProfileRepository workerProfileRepository;

    @Transactional
    public Rating rate(Long jobId, User reviewer, Integer score, String comment) {
        if (score == null || score < 1 || score > 5) {
            throw new RatingException("Score must be between 1 and 5");
        }
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new RuntimeException("Job not found"));
        if (job.getStatus() != JobStatus.COMPLETED) {
            throw new RatingException("Job cannot be rated - not completed yet");
        }

        User reviewee = otherParty(job, reviewer);
        if (reviewee == null) {
            throw new RuntimeException("Not authorized to rate this job");
        }
        if (ratingRepository.existsByJobIdAndReviewerId(jobId, reviewer.getId())) {
            throw new RatingException("You have already rated this job");
        }

        Rating rating;
        try {
            rating = ratingRepository.saveAndFlush(Rating.builder()
                    .job(job)
                    .reviewer(reviewer)
                    .reviewee(reviewee)
                    .score(score)
                    .comment(comment)
                    .createdAt(LocalDateTime.now())
                    .build());
        } catch (DataIntegrityViolationException e) {
            // Two simultaneous submissions: the unique (job, reviewer) constraint caught it.
            throw new RatingException("You have already rated this job");
        }

        refreshWorkerAverage(reviewee);
        return rating;
    }

    public boolean canRate(Long jobId, User user) {
        Job job = jobRepository.findById(jobId).orElse(null);
        return job != null
                && job.getStatus() == JobStatus.COMPLETED
                && otherParty(job, user) != null
                && !ratingRepository.existsByJobIdAndReviewerId(jobId, user.getId());
    }

    /** The person the user would be rating on this job, or null if they weren't on it. */
    private static User otherParty(Job job, User user) {
        User client = job.getClient() != null ? job.getClient().getUser() : null;
        User worker = job.getWorker();
        if (client != null && client.getId().equals(user.getId())) {
            return worker;
        }
        if (worker != null && worker.getId().equals(user.getId())) {
            return client;
        }
        return null;
    }

    /** Recomputes from all stored ratings, so the average can't drift or double-count. */
    private void refreshWorkerAverage(User reviewee) {
        workerProfileRepository.findByUser(reviewee).ifPresent(profile -> {
            Double avg = ratingRepository.averageScoreFor(reviewee);
            profile.setRatingAvg(avg == null ? null
                    : BigDecimal.valueOf(avg).setScale(2, RoundingMode.HALF_UP));
            workerProfileRepository.save(profile);
        });
    }

    public static class RatingException extends RuntimeException {
        public RatingException(String message) {
            super(message);
        }
    }
}
