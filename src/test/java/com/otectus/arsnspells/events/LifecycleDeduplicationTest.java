package com.otectus.arsnspells.events;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-24 regression tests on Forge: ResonanceEvents no longer runs a duplicate 1,200-tick
 * offline cleanup sweep alongside StateEvictionHandler.
 */
class LifecycleDeduplicationTest {

    @Test
    void resonanceOfflineSweepIsOwnedOnlyByStateEvictionHandler() throws IOException {
        String resonanceSrc = Files.readString(Paths.get(
            "src/main/java/com/otectus/arsnspells/events/ResonanceEvents.java"));
        String evictionSrc = Files.readString(Paths.get(
            "src/main/java/com/otectus/arsnspells/events/StateEvictionHandler.java"));

        assertFalse(resonanceSrc.contains("cleanupOfflinePlayers"),
            "ResonanceEvents must not duplicate StateEvictionHandler's 1200-tick offline sweep (ANS-24)");
        assertTrue(evictionSrc.contains("ResonanceManager.cleanupOfflinePlayers"),
            "StateEvictionHandler must remain the single owner of the 1200-tick offline sweep");
    }
}
