package com.gigfinder.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * One-time passwords keyed by phone number.
 *
 * Codes are never returned to API callers. They expire, allow a limited number of
 * guesses, and cannot be re-requested for the same number until a cooldown passes.
 * Until an SMS provider is wired in, codes can be written to the server log for local
 * development by setting app.otp.log-codes=true.
 */
@Service
@Slf4j
public class OtpService {

    static final Duration TTL = Duration.ofMinutes(5);
    static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    static final int MAX_ATTEMPTS = 5;

    private final Map<String, OtpEntry> otpStorage = new ConcurrentHashMap<>();
    private final Clock clock;
    private final boolean logCodes;
    private final Supplier<String> codeGenerator;

    @Autowired
    public OtpService(@Value("${app.otp.log-codes:false}") boolean logCodes) {
        this(Clock.systemUTC(), logCodes, secureSixDigitCodes());
    }

    OtpService(Clock clock, boolean logCodes, Supplier<String> codeGenerator) {
        this.clock = clock;
        this.logCodes = logCodes;
        this.codeGenerator = codeGenerator;
    }

    private static Supplier<String> secureSixDigitCodes() {
        SecureRandom random = new SecureRandom();
        return () -> String.format("%06d", random.nextInt(1_000_000));
    }

    /**
     * Creates a new code for the number and delivers it.
     *
     * @throws OtpCooldownException if a code was issued for this number too recently
     */
    public void generateOtp(String phoneNumber) {
        Instant now = clock.instant();
        String otp = codeGenerator.get();

        otpStorage.compute(phoneNumber, (phone, existing) -> {
            if (existing != null && now.isBefore(existing.issuedAt().plus(RESEND_COOLDOWN))) {
                throw new OtpCooldownException();
            }
            return new OtpEntry(otp, now, now.plus(TTL), 0);
        });

        // TODO: send the code by SMS here.
        if (logCodes) {
            log.info("[dev] OTP for {}: {}", phoneNumber, otp);
        }
    }

    /**
     * Checks a code. A correct code is consumed; a wrong one uses up an attempt, and the
     * code is discarded once it expires or runs out of attempts.
     */
    public boolean verifyOtp(String phoneNumber, String otp) {
        if (phoneNumber == null || otp == null) {
            return false;
        }
        Instant now = clock.instant();
        boolean[] matched = {false};

        otpStorage.computeIfPresent(phoneNumber, (phone, entry) -> {
            if (!now.isBefore(entry.expiresAt())) {
                return null;
            }
            if (constantTimeEquals(entry.code(), otp)) {
                matched[0] = true;
                return null;
            }
            int attempts = entry.attempts() + 1;
            return attempts >= MAX_ATTEMPTS ? null : entry.withAttempts(attempts);
        });

        return matched[0];
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    private record OtpEntry(String code, Instant issuedAt, Instant expiresAt, int attempts) {
        OtpEntry withAttempts(int newAttempts) {
            return new OtpEntry(code, issuedAt, expiresAt, newAttempts);
        }
    }

    public static class OtpCooldownException extends RuntimeException {
        public OtpCooldownException() {
            super("Please wait before requesting another OTP");
        }
    }
}
