package com.gigfinder.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class OtpServiceTest {

    private static final String PHONE = "9000000001";
    private static final String CODE = "123456";

    private MutableClock clock;
    private OtpService otpService;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        otpService = new OtpService(clock, false, () -> CODE);
    }

    @Test
    void acceptsCorrectCodeOnce() {
        otpService.generateOtp(PHONE);

        assertTrue(otpService.verifyOtp(PHONE, CODE));
        assertFalse(otpService.verifyOtp(PHONE, CODE), "a code must not be reusable");
    }

    @Test
    void rejectsExpiredCode() {
        otpService.generateOtp(PHONE);
        clock.advance(OtpService.TTL);

        assertFalse(otpService.verifyOtp(PHONE, CODE));
    }

    @Test
    void discardsCodeAfterTooManyWrongGuesses() {
        otpService.generateOtp(PHONE);
        for (int i = 0; i < OtpService.MAX_ATTEMPTS; i++) {
            assertFalse(otpService.verifyOtp(PHONE, "000000"));
        }

        assertFalse(otpService.verifyOtp(PHONE, CODE), "the right code must fail once attempts run out");
    }

    @Test
    void enforcesResendCooldown() {
        otpService.generateOtp(PHONE);

        assertThrows(OtpService.OtpCooldownException.class, () -> otpService.generateOtp(PHONE));

        clock.advance(OtpService.RESEND_COOLDOWN);
        assertDoesNotThrow(() -> otpService.generateOtp(PHONE));
    }

    @Test
    void rejectsMissingValues() {
        otpService.generateOtp(PHONE);

        assertFalse(otpService.verifyOtp(PHONE, null));
        assertFalse(otpService.verifyOtp(null, CODE));
        assertFalse(otpService.verifyOtp("9999999999", CODE));
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
