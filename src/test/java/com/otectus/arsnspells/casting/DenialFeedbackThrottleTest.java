package com.otectus.arsnspells.casting;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DenialFeedbackThrottleTest {

    @AfterEach
    void cleanup() {
        DenialFeedbackThrottle.clearAll();
    }

    @Test
    void throttlesRepeatedDenialsUntilWindowElapses() {
        UUID player = UUID.randomUUID();
        long window = DenialFeedbackThrottle.DEFAULT_WINDOW_MS;

        assertTrue(DenialFeedbackThrottle.allow(player, "irons_spellbooks:fireball", "INSUFFICIENT_RESOURCE", window, 1000L));
        assertFalse(DenialFeedbackThrottle.allow(player, "irons_spellbooks:fireball", "INSUFFICIENT_RESOURCE", window, 1050L));
        assertFalse(DenialFeedbackThrottle.allow(player, "irons_spellbooks:fireball", "INSUFFICIENT_RESOURCE", window, 3499L));
        assertTrue(DenialFeedbackThrottle.allow(player, "irons_spellbooks:fireball", "INSUFFICIENT_RESOURCE", window, 3500L));
    }

    @Test
    void isolatesByPlayerSpellAndReasonAndClearsOnSuccess() {
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        long window = DenialFeedbackThrottle.DEFAULT_WINDOW_MS;

        assertTrue(DenialFeedbackThrottle.allow(playerA, "irons_spellbooks:fireball", "INSUFFICIENT_RESOURCE", window, 1000L));
        assertTrue(DenialFeedbackThrottle.allow(playerA, "irons_spellbooks:icicle", "INSUFFICIENT_RESOURCE", window, 1050L));
        assertTrue(DenialFeedbackThrottle.allow(playerA, "irons_spellbooks:fireball", "ADAPTER_UNAVAILABLE", window, 1050L));
        assertTrue(DenialFeedbackThrottle.allow(playerB, "irons_spellbooks:fireball", "INSUFFICIENT_RESOURCE", window, 1050L));

        assertFalse(DenialFeedbackThrottle.allow(playerA, "irons_spellbooks:fireball", "INSUFFICIENT_RESOURCE", window, 1200L));
        DenialFeedbackThrottle.clear(playerA);
        assertTrue(DenialFeedbackThrottle.allow(playerA, "irons_spellbooks:fireball", "INSUFFICIENT_RESOURCE", window, 1200L));
        assertFalse(DenialFeedbackThrottle.allow(playerB, "irons_spellbooks:fireball", "INSUFFICIENT_RESOURCE", window, 1200L));
    }
}
