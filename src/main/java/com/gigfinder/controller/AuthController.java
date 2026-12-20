package com.gigfinder.controller;

import com.gigfinder.dto.LoginDTO;
import com.gigfinder.dto.RegisterDTO;
import com.gigfinder.model.ClientProfile;
import com.gigfinder.model.User;
import com.gigfinder.model.WorkerProfile;
import com.gigfinder.model.enums.Role;
import com.gigfinder.model.enums.VerificationStatus;
import com.gigfinder.repository.ClientProfileRepository;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.repository.WorkerProfileRepository;
import com.gigfinder.service.OtpService;
import com.gigfinder.util.JwtUtil;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {

    private static final Set<Role> SELF_REGISTER_ROLES = Set.of(Role.CLIENT, Role.WORKER);
    private static final Set<Role> OTP_LOGIN_ROLES = Set.of(Role.CLIENT, Role.WORKER);
    private static final Pattern PHONE_PATTERN = Pattern.compile("^\\+?[0-9]{10,15}$");

    private final UserRepository userRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final WorkerProfileRepository workerProfileRepository;
    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;
    private final OtpService otpService;

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterDTO dto) {
        // Public signup is only for clients and workers. Never trust the requested role:
        // otherwise anyone could register as ADMIN.
        if (!SELF_REGISTER_ROLES.contains(dto.getRole())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error","Registration failed",
                                 "message","Role must be CLIENT or WORKER"));
        }

        try {
            // Check if email already exists
            Optional<User> existingUser = userRepository.findByEmail(dto.getEmail());
            if (existingUser.isPresent()) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Map.of("error","Registration failed",
                                     "message","Email already exists: " + dto.getEmail()));
            }

            if (userRepository.findByPhone(dto.getPhone()).isPresent()) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Map.of("error","Registration failed",
                                     "message","Phone number already registered"));
            }

            // 1) Create and save USER
            User user = User.builder()
                    .name(dto.getName())
                    .email(dto.getEmail())
                    .phone(dto.getPhone())
                    .passwordHash(passwordEncoder.encode(dto.getPassword()))
                    .role(dto.getRole())  // Checked against SELF_REGISTER_ROLES above
                    .build();

            User savedUser = userRepository.save(user);

            // 2) Create appropriate profile based on role
            if (dto.getRole() == Role.CLIENT) {
                ClientProfile clientProfile = ClientProfile.builder()
                        .user(savedUser)
                        .address(dto.getAddress() != null && !dto.getAddress().isBlank()
                                ? dto.getAddress() : "N/A")
                        .preferredPaymentMethod(null)
                        .locationLat(dto.getLocationLat())
                        .locationLng(dto.getLocationLng())
                        .build();
                clientProfileRepository.save(clientProfile);
            } else if (dto.getRole() == Role.WORKER) {
                VerificationStatus status = VerificationStatus.PENDING;
                if ("BASIC".equals(dto.getVerificationType())) {
                    status = VerificationStatus.PENDING_BASIC;
                } else if ("FULL".equals(dto.getVerificationType())) {
                    status = VerificationStatus.PENDING_FULL;
                }
                
                WorkerProfile workerProfile = WorkerProfile.builder()
                        .user(savedUser)
                        .skills("")
                        .radiusKm(dto.getRadiusKm() != null ? dto.getRadiusKm() : 5)
                        .verificationStatus(status)
                        .locationLat(dto.getLocationLat())
                        .locationLng(dto.getLocationLng())
                        .aadhaarNumber(dto.getAadhaarNumber())
                        .panNumber(dto.getPanNumber())
                        .address(dto.getAddress())
                        .build();
                workerProfileRepository.save(workerProfile);
            }

            // Response
            Map<String, Object> response = new HashMap<>();
            response.put("id", savedUser.getId());
            response.put("name", savedUser.getName());
            response.put("email", savedUser.getEmail());
            response.put("role", savedUser.getRole().name());
            response.put("message", "User registered successfully");

            return ResponseEntity.status(HttpStatus.CREATED).body(response);

        } catch (Exception e) {
            log.error("Registration failed", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error","Registration failed",
                                 "message","Registration failed. Please try again."));
        }
    }

    /** Field validation errors (e.g. short password) as {"error", "message"} like the rest of this API. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .findFirst()
                .orElse("Invalid request");
        return ResponseEntity.badRequest().body(Map.of("error", "Invalid request", "message", message));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginDTO dto) {
        try {
            User user = userRepository.findByEmail(dto.getEmail()).orElse(null);

            if (user == null || user.getPasswordHash() == null
                    || !passwordEncoder.matches(dto.getPassword(), user.getPasswordHash())) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error","Authentication failed","message","Invalid email or password"));
            }

            if (Boolean.TRUE.equals(user.getBanned())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error","Authentication failed","message","This account has been suspended"));
            }

            String token = jwtUtil.generateToken(user.getEmail(), user.getRole().name());

            return ResponseEntity.ok(
                    Map.of(
                        "token", token,
                        "user", Map.of("id", user.getId(),"name", user.getName(),"email", user.getEmail(),"role", user.getRole().name()),
                        "message", "Login successful"
                    )
            );

        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error","Login failed","message","Invalid email or password"));
        }
    }

    /**
     * Sends a login code to the phone of an existing account. The response is the same
     * whether or not the number belongs to an account, and never contains the code.
     */
    @PostMapping("/send-otp")
    public ResponseEntity<?> sendOtp(@RequestBody Map<String, String> request) {
        String phoneNumber = request.get("phoneNumber");
        if (!isValidPhone(phoneNumber)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid phone number"));
        }

        if (findOtpLoginUser(phoneNumber).isPresent()) {
            try {
                otpService.generateOtp(phoneNumber);
            } catch (OtpService.OtpCooldownException e) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(Map.of("error", e.getMessage()));
            }
        }

        return ResponseEntity.ok(Map.of(
                "message", "If an account exists for this number, an OTP has been sent"));
    }

    /**
     * Logs in an existing client or worker by phone. OTP login never creates accounts
     * (new users register with an email, which every authenticated request relies on)
     * and is not available for admin accounts.
     */
    @PostMapping("/verify-otp")
    public ResponseEntity<?> verifyOtp(@RequestBody Map<String, String> request) {
        String phoneNumber = request.get("phoneNumber");
        String otp = request.get("otp");

        if (!isValidPhone(phoneNumber) || !otpService.verifyOtp(phoneNumber, otp)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid or expired OTP"));
        }

        Optional<User> userOpt = findOtpLoginUser(phoneNumber);
        if (userOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid or expired OTP"));
        }
        User user = userOpt.get();

        String token = jwtUtil.generateToken(user.getEmail(), user.getRole().name());

        // HashMap, not Map.of: Map.of rejects null values (e.g. a missing phone).
        Map<String, Object> userBody = new HashMap<>();
        userBody.put("id", user.getId());
        userBody.put("name", user.getName());
        userBody.put("email", user.getEmail());
        userBody.put("phone", user.getPhone());
        userBody.put("role", user.getRole().name());

        return ResponseEntity.ok(Map.of(
                "token", token,
                "user", userBody,
                "message", "Login successful"));
    }

    /** Accounts that may log in by OTP: clients and workers that have an email. */
    private Optional<User> findOtpLoginUser(String phoneNumber) {
        return userRepository.findByPhone(phoneNumber)
                .filter(u -> OTP_LOGIN_ROLES.contains(u.getRole()))
                .filter(u -> !Boolean.TRUE.equals(u.getBanned()))
                .filter(u -> u.getEmail() != null && !u.getEmail().isBlank());
    }

    private static boolean isValidPhone(String phoneNumber) {
        return phoneNumber != null && PHONE_PATTERN.matcher(phoneNumber).matches();
    }
}
