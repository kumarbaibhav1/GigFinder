package com.gigfinder.controller;

import com.gigfinder.dto.ContactMessageDTO;
import com.gigfinder.model.ContactMessage;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.ContactMessageStatus;
import com.gigfinder.repository.ContactMessageRepository;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.util.RateLimiter;
import com.gigfinder.util.SecurityUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Contact page: anyone can send a message, admins read them in the admin panel
 * ("Messages") and answer by email.
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class ContactController {

    /** Messages one address may send per hour. */
    static final int MESSAGES_PER_HOUR = 5;

    private final ContactMessageRepository contactMessageRepository;
    private final UserRepository userRepository;
    private final RateLimiter rateLimiter;

    @PostMapping("/api/contact")
    public ResponseEntity<?> send(@Valid @RequestBody ContactMessageDTO dto, HttpServletRequest request) {
        // Behind nginx this is the visitor's address (server.forward-headers-strategy).
        if (!rateLimiter.tryAcquire("contact:" + request.getRemoteAddr(), MESSAGES_PER_HOUR, Duration.ofHours(1))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "You have sent several messages already. Please try again in an hour."));
        }
        // The hidden "website" field is only filled in by bots: accept, but don't keep it.
        if (dto.getWebsite() != null && !dto.getWebsite().isBlank()) {
            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("message", "Message sent"));
        }
        String username = SecurityUtil.getCurrentUsername();
        User sender = username == null ? null : userRepository.findByEmail(username).orElse(null);
        ContactMessage saved = contactMessageRepository.save(ContactMessage.builder()
                .name(dto.getName().trim())
                .email(dto.getEmail().trim())
                .subject(dto.getSubject() == null || dto.getSubject().isBlank() ? "(no subject)" : dto.getSubject().trim())
                .message(dto.getMessage().trim())
                .user(sender)
                .build());
        log.info("Contact message {} received", saved.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("message", "Message sent", "id", saved.getId()));
    }

    @GetMapping("/api/admin/contact-messages")
    public ResponseEntity<?> list(@RequestParam(defaultValue = "NEW") String status) {
        List<ContactMessage> messages;
        if ("ALL".equalsIgnoreCase(status)) {
            messages = contactMessageRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 200));
        } else {
            ContactMessageStatus wanted;
            try {
                wanted = ContactMessageStatus.valueOf(status.toUpperCase());
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().body(Map.of("error", "status must be NEW, HANDLED or ALL"));
            }
            messages = contactMessageRepository.findByStatusOrderByCreatedAtDesc(wanted, PageRequest.of(0, 200));
        }
        return ResponseEntity.ok(messages.stream().map(ContactController::toView).toList());
    }

    @GetMapping("/api/admin/contact-messages/count")
    public Map<String, Long> countNew() {
        return Map.of("new", contactMessageRepository.countByStatus(ContactMessageStatus.NEW));
    }

    @PutMapping("/api/admin/contact-messages/{id}/status")
    public ResponseEntity<?> setStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        ContactMessageStatus status;
        try {
            status = ContactMessageStatus.valueOf(String.valueOf(body.get("status")).toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "status must be NEW or HANDLED"));
        }
        ContactMessage message = contactMessageRepository.findById(id).orElse(null);
        if (message == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Message not found"));
        }
        message.setStatus(status);
        if (status == ContactMessageStatus.HANDLED) {
            message.setHandledAt(LocalDateTime.now());
            message.setHandledBy(userRepository.findByEmail(SecurityUtil.getCurrentUsername()).orElse(null));
        } else {
            message.setHandledAt(null);
            message.setHandledBy(null);
        }
        return ResponseEntity.ok(toView(contactMessageRepository.save(message)));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> invalid(MethodArgumentNotValidException e) {
        FieldError first = e.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
        String message = first != null ? first.getDefaultMessage() : "Please check the form";
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    private static Map<String, Object> toView(ContactMessage m) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", m.getId());
        view.put("name", m.getName());
        view.put("email", m.getEmail());
        view.put("subject", m.getSubject());
        view.put("message", m.getMessage());
        view.put("status", m.getStatus());
        view.put("createdAt", m.getCreatedAt());
        view.put("handledAt", m.getHandledAt());
        view.put("handledBy", m.getHandledBy() != null ? m.getHandledBy().getName() : null);
        if (m.getUser() != null) {
            view.put("userId", m.getUser().getId());
            view.put("userRole", m.getUser().getRole());
        }
        return view;
    }
}
