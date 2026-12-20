package com.gigfinder.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import com.gigfinder.model.Job;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.JobStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface JobRepository extends JpaRepository<Job, Long>, JpaSpecificationExecutor<Job> {
    List<Job> findByStatus(JobStatus status);
    List<Job> findByCategoryId(Long categoryId);
    List<Job> findByStatusOrderByCreatedAtDesc(JobStatus status);
    
    /** Jobs in a lat/lng box, located by the job's own coordinates or else its client's. */
    @Query("SELECT j FROM Job j JOIN j.client c " +
           "WHERE COALESCE(j.locationLat, c.locationLat) BETWEEN :minLat AND :maxLat " +
           "AND COALESCE(j.locationLng, c.locationLng) BETWEEN :minLon AND :maxLon " +
           "AND j.status = :status")
    List<Job> findByLocationWithinBounds(
        @Param("minLat") double minLat, 
        @Param("maxLat") double maxLat,
        @Param("minLon") double minLon, 
        @Param("maxLon") double maxLon,
        @Param("status") JobStatus status);
    List<Job> findByClientUser(User user);

    long countByStatusIn(java.util.Collection<JobStatus> statuses);

    long countByWorkerAndStatus(User worker, JobStatus status);

    List<Job> findByProofPhotoUrl(String proofPhotoUrl);
    List<Job> findByPhotosJsonContaining(String fileUrl);

    /** Where jobs were posted since a date: the job's own coordinates, else its client's saved location. */
    @Query("SELECT COALESCE(j.locationLat, c.locationLat), COALESCE(j.locationLng, c.locationLng) " +
           "FROM Job j JOIN j.client c WHERE j.createdAt >= :since")
    List<Object[]> findJobCoordinatesSince(@Param("since") LocalDateTime since);

    /** Jobs a worker has accepted (any status after OPEN), newest first. */
    List<Job> findByWorkerOrderByCreatedAtDesc(User worker);
    
    @Query("SELECT COUNT(j) FROM Job j WHERE j.status = :status")
    Long countByStatus(@Param("status") String status);
    
    @Query("SELECT COUNT(j) FROM Job j WHERE j.createdAt >= :startTime")
    Long countJobsPostedToday(@Param("startTime") LocalDateTime startTime);
    
    @Query("SELECT COUNT(j) FROM Job j WHERE j.status = 'COMPLETED' AND j.createdAt >= :startTime")
    Long countJobsCompletedToday(@Param("startTime") LocalDateTime startTime);
    
    @Query("SELECT COUNT(j) FROM Job j WHERE j.createdAt BETWEEN :startTime AND :endTime")
    Long countByCreatedAtBetween(@Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);
    
    @Query("SELECT COUNT(j) FROM Job j WHERE j.status = 'COMPLETED' AND j.createdAt BETWEEN :startTime AND :endTime")
    Long countCompletedJobsBetween(@Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);
    
    @Query("SELECT c.name FROM Job j JOIN j.category c GROUP BY c.name ORDER BY COUNT(j) DESC LIMIT 1")
    String findMostPopularCategory();

    /** Loads a job with a row lock, so two workers can't accept it at the same time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM Job j WHERE j.id = :id")
    Optional<Job> findByIdForUpdate(@Param("id") Long id);
}
