package com.gigfinder.service;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handover codes that prove the client agreed a job is done. The client reads the code
 * in their dashboard and tells the worker, who enters it to complete the job.
 *
 * Codes live in memory. If the server restarts, the client is simply shown a new one.
 * Too many wrong guesses discard the code, and a new one is made the next time the
 * client opens it.
 */
@Service
public class JobCompletionCodeService {

    static final int MAX_ATTEMPTS = 5;

    private final Map<Long, Entry> codes = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    /** The job's current code, creating one if there is none. */
    public String getOrCreate(Long jobId) {
        return codes.computeIfAbsent(jobId,
                id -> new Entry(String.format("%06d", random.nextInt(1_000_000)), 0)).code();
    }

    /** Checks a code. A wrong guess uses up an attempt; the right one is kept until {@link #clear}. */
    public boolean verify(Long jobId, String code) {
        if (code == null) {
            return false;
        }
        boolean[] matched = {false};
        codes.computeIfPresent(jobId, (id, entry) -> {
            if (MessageDigest.isEqual(entry.code().getBytes(StandardCharsets.UTF_8),
                                      code.trim().getBytes(StandardCharsets.UTF_8))) {
                matched[0] = true;
                return entry;
            }
            int attempts = entry.attempts() + 1;
            return attempts >= MAX_ATTEMPTS ? null : new Entry(entry.code(), attempts);
        });
        return matched[0];
    }

    public void clear(Long jobId) {
        codes.remove(jobId);
    }

    private record Entry(String code, int attempts) {}
}
