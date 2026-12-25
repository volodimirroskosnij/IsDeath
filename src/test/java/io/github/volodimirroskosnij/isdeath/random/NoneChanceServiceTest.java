package io.github.volodimirroskosnij.isdeath.random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NoneChanceServiceTest {

    @Test
    void constantsMatchSpecification() {
        assertEquals(1, NoneChanceService.BASE_PERCENT);
        assertEquals(10, NoneChanceService.MAX_PERCENT);
        assertEquals(1, NoneChanceService.JOIN_INCREMENT_PERCENT);
    }

    @Test
    void clampPercentRespectsLowerAndUpperBounds() {
        assertEquals(1, NoneChanceService.clampPercent(-5));
        assertEquals(1, NoneChanceService.clampPercent(0));
        assertEquals(1, NoneChanceService.clampPercent(1));
        assertEquals(6, NoneChanceService.clampPercent(6));
        assertEquals(10, NoneChanceService.clampPercent(10));
        assertEquals(10, NoneChanceService.clampPercent(99));
    }

    @Test
    void isEvenJoinTimestampRequiresAllFourPartsEven() {
        assertTrue(NoneChanceService.isEvenJoinTimestamp(LocalDateTime.of(2026, 12, 1, 14, 22, 8, 42_000_000)));
        assertTrue(NoneChanceService.isEvenJoinTimestamp(LocalDateTime.of(2026, 12, 1, 0, 0, 0, 0)));

        // Odd hour
        assertFalse(NoneChanceService.isEvenJoinTimestamp(LocalDateTime.of(2026, 12, 1, 15, 22, 8, 42_000_000)));
        // Odd minute
        assertFalse(NoneChanceService.isEvenJoinTimestamp(LocalDateTime.of(2026, 12, 1, 14, 23, 8, 42_000_000)));
        // Odd second
        assertFalse(NoneChanceService.isEvenJoinTimestamp(LocalDateTime.of(2026, 12, 1, 14, 22, 9, 42_000_000)));
        // Odd millisecond
        assertFalse(NoneChanceService.isEvenJoinTimestamp(LocalDateTime.of(2026, 12, 1, 14, 22, 8, 43_000_000)));

        long epochEven = LocalDateTime.of(2026, 12, 1, 20, 40, 12, 600_000_000)
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli();
        assertTrue(NoneChanceService.isEvenJoinTimestamp(epochEven, ZoneOffset.UTC));
    }

    @Test
    void shouldRollNoneMatchesExpectedRateRoughly() {
        int baseHits = 0;
        int maxHits = 0;
        long baseTime = 1_796_150_000_000L;
        for (int i = 0; i < 4000; i++) {
            UUID uuid = new UUID(i * 19L + 3L, i * 43L + 11L);
            long t = baseTime + (i * 997L);
            if (NoneChanceService.shouldRollNone(t, uuid, i, 64, -i, NoneChanceService.BASE_PERCENT)) {
                baseHits++;
            }
            if (NoneChanceService.shouldRollNone(t, uuid, i, 64, -i, NoneChanceService.MAX_PERCENT)) {
                maxHits++;
            }
        }
        assertTrue(baseHits >= 15 && baseHits <= 80, "Expected ~1% (40 hits), got " + baseHits);
        assertTrue(maxHits >= 320 && maxHits <= 480, "Expected ~10% (400 hits), got " + maxHits);
    }
}
