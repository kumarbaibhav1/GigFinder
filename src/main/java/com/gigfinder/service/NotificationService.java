package com.gigfinder.service;

import com.gigfinder.model.Notification;
import com.gigfinder.model.User;
import com.gigfinder.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class NotificationService {
    
    private final SimpMessagingTemplate messagingTemplate;
    private final NotificationRepository notificationRepository;

    /** Saves a notification for the bell and pushes it to the user's live topic. */
    public void notify(User user, String type, String title, String message, Map<String, Object> data) {
        notificationRepository.save(Notification.builder()
                .user(user)
                .title(title)
                .message(message)
                .readStatus(false)
                .createdAt(LocalDateTime.now())
                .build());
        Map<String, Object> payload = new HashMap<>(data);
        payload.put("title", title);
        payload.put("message", message);
        sendJobNotification(user.getId(), type, payload);
    }
    
    public void sendJobNotification(Long userId, String type, Map<String, Object> data) {
        messagingTemplate.convertAndSend("/topic/user/" + userId, Map.of(
            "type", type,
            "data", data,
            "timestamp", System.currentTimeMillis()
        ));
    }
    
    public void sendJobAccepted(Long clientId, Long jobId, String workerName) {
        sendJobNotification(clientId, "JOB_ACCEPTED", Map.of(
            "jobId", jobId,
            "workerName", workerName,
            "message", "Your job has been accepted by " + workerName
        ));
    }
    
    public void sendJobStarted(Long clientId, Long jobId) {
        sendJobNotification(clientId, "JOB_STARTED", Map.of(
            "jobId", jobId,
            "message", "Work has started on your job"
        ));
    }
    
    public void sendJobCompleted(Long clientId, Long jobId) {
        sendJobNotification(clientId, "JOB_COMPLETED", Map.of(
            "jobId", jobId,
            "message", "Your job has been completed"
        ));
    }
    
    public void sendNewJobAvailable(Long workerId, Long jobId, String jobTitle) {
        sendJobNotification(workerId, "NEW_JOB", Map.of(
            "jobId", jobId,
            "jobTitle", jobTitle,
            "message", "New job available: " + jobTitle
        ));
    }
}
