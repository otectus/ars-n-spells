package com.otectus.arsnspells.casting;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-23 regression tests: debug PaymentTimeline evicts per-player history on logout,
 * clears all histories on server stop across worlds, and drains retained entries when
 * debug recording is turned off.
 */
class PaymentTimelineEvictionTest {

    @AfterEach
    void tearDown() {
        PaymentTimeline.enableForTesting(false);
        PaymentTimeline.clearAll();
    }

    @Test
    void evictsPerPlayerOnLogoutAndAllOnServerStopAndDebugOff() {
        PaymentTimeline.enableForTesting(true);
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        PaymentTimeline.record(p1, 10L, PaymentTimeline.Kind.DEBIT, "spell_a", "cost=10");
        PaymentTimeline.record(p1, 12L, PaymentTimeline.Kind.REFUND, "spell_a", "logout_cancel");
        PaymentTimeline.record(p2, 11L, PaymentTimeline.Kind.DEBIT, "spell_b", "cost=20");
        assertEquals(2, PaymentTimeline.trackedPlayerCount());

        // Logout of p1 clears only p1 after final releases are recorded.
        PaymentTimeline.clear(p1);
        assertTrue(PaymentTimeline.entries(p1).isEmpty());
        assertEquals(1, PaymentTimeline.entries(p2).size());
        assertEquals(1, PaymentTimeline.trackedPlayerCount());

        // Debug turned off drains retained history.
        PaymentTimeline.enableForTesting(false);
        PaymentTimeline.onConfigChanged();
        assertEquals(0, PaymentTimeline.trackedPlayerCount());
        assertTrue(PaymentTimeline.entries(p2).isEmpty());

        // Second world in the same JVM starts clean after clearAll.
        PaymentTimeline.enableForTesting(true);
        UUID world2Player = UUID.randomUUID();
        PaymentTimeline.record(world2Player, 1L, PaymentTimeline.Kind.EMISSION, "glyph", "ok");
        assertEquals(1, PaymentTimeline.trackedPlayerCount());
        PaymentTimeline.clearAll();
        assertEquals(0, PaymentTimeline.trackedPlayerCount());
    }
}
