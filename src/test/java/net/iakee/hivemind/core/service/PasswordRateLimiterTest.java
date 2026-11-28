package net.iakee.hivemind.core.service;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordRateLimiterTest {
    @Test
    void enforcesCooldownAfterThresholdAndResetsOnSuccess() {
        AtomicLong now = new AtomicLong(1_000L);
        HiveManagementService.PasswordRateLimiter limiter = new HiveManagementService.PasswordRateLimiter(now::get);
        UUID player = UUID.randomUUID();
        UUID other = UUID.randomUUID();

        // First two failures do not lock out yet.
        assertEquals(0L, limiter.recordFailure(player));
        assertEquals(0L, limiter.remainingCooldownMs(player));
        assertEquals(0L, limiter.recordFailure(player));
        assertEquals(0L, limiter.remainingCooldownMs(player));

        // Third failure triggers base cooldown and blocks immediate retries.
        long firstCooldown = limiter.recordFailure(player);
        assertEquals(HiveManagementService.BASE_PASSWORD_COOLDOWN_MS, firstCooldown);
        assertEquals(firstCooldown, limiter.remainingCooldownMs(player));
        assertEquals(0L, limiter.remainingCooldownMs(other), "Rate limit must be isolated per player");

        // Rapid retries during cooldown do not spam notices.
        assertFalse(limiter.shouldNotifyRateLimit(player));
        now.addAndGet(HiveManagementService.RATE_LIMIT_NOTICE_INTERVAL_MS);
        assertTrue(limiter.shouldNotifyRateLimit(player));

        // After cooldown expires, subsequent threshold failures back off exponentially.
        now.set(1_000L + firstCooldown + 1L);
        assertEquals(0L, limiter.remainingCooldownMs(player));
        assertEquals(0L, limiter.recordFailure(player));
        assertEquals(0L, limiter.recordFailure(player));
        long secondCooldown = limiter.recordFailure(player);
        assertEquals(HiveManagementService.BASE_PASSWORD_COOLDOWN_MS * 2L, secondCooldown);

        // Successful join clears failure counter and backoff level.
        now.addAndGet(secondCooldown + 1L);
        limiter.recordSuccess(player);
        assertEquals(0L, limiter.remainingCooldownMs(player));
        assertEquals(0L, limiter.recordFailure(player));
    }
}
