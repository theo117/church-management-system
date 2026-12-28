package com.churchmanagement.api.security;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/** Counts recent attempts in memory. Counts are per server and reset on restart. */
@Component
public class AttemptLimiter {

    private static final int CLEANUP_SIZE = 10_000;

    private record Attempts(int count, long resetAt) {}

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();

    public boolean isBlocked(String key, int limit) {
        Attempts current = attempts.get(key);
        return current != null && current.resetAt() > System.currentTimeMillis()
                && current.count() >= limit;
    }

    public void record(String key, Duration window) {
        long now = System.currentTimeMillis();
        if (attempts.size() > CLEANUP_SIZE) {
            attempts.values().removeIf(entry -> entry.resetAt() <= now);
        }
        attempts.compute(key, (ignored, current) -> current == null || current.resetAt() <= now
                ? new Attempts(1, now + window.toMillis())
                : new Attempts(current.count() + 1, current.resetAt()));
    }

    /** Records an attempt and returns whether it is still within the limit. */
    public boolean tryAcquire(String key, int limit, Duration window) {
        if (isBlocked(key, limit)) {
            return false;
        }
        record(key, window);
        return true;
    }

    public void clear(String key) {
        attempts.remove(key);
    }
}
