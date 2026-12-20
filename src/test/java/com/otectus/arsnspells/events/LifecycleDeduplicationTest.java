package com.otectus.arsnspells.events;

import com.otectus.arsnspells.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-24 regression tests on NeoForge:
 * 1) Single 1,200-tick resonance offline sweep (owned solely by StateEvictionHandler).
 * 2) Login + deferred tick-1 snapshot deduplication emits unchanged snapshots once and resends
 *    only when state actually changes (or on forced respawn/mode-change sync).
 * 3) ISS_PRIMARY EquipmentIntegration reconciliation threads one EquipmentSnapshot instead of
 *    scanning armor/enchantments/curios three times.
 */
class LifecycleDeduplicationTest {

    @Test
    void resonanceOfflineSweepIsOwnedOnlyByStateEvictionHandler() throws IOException {
        String resonanceSrc = Files.readString(TestPaths.of(
            "src/main/java/com/otectus/arsnspells/events/ResonanceEvents.java"));
        String evictionSrc = Files.readString(TestPaths.of(
            "src/main/java/com/otectus/arsnspells/events/StateEvictionHandler.java"));

        assertFalse(resonanceSrc.contains("cleanupOfflinePlayers"),
            "ResonanceEvents must not duplicate StateEvictionHandler's 1200-tick offline sweep (ANS-24)");
        assertTrue(evictionSrc.contains("ResonanceManager.cleanupOfflinePlayers"),
            "StateEvictionHandler must remain the single owner of the 1200-tick offline sweep");
    }

    @Test
    void loginSnapshotDeduplicationSkipsUnchangedResendsAndHonorsForce() {
        CapabilityResyncHandler.SentState state = new CapabilityResyncHandler.SentState();
        Map<String, Integer> aff1 = Map.of("irons_spellbooks:fire", 12);
        long[] cd1 = new long[] { 0L, 250L };

        // Initial login sends every snapshot once.
        assertTrue(CapabilityResyncHandler.shouldSendAffinity(state, aff1, false));
        assertTrue(CapabilityResyncHandler.shouldSendCooldowns(state, cd1, false));
        assertTrue(CapabilityResyncHandler.shouldSendResonance(state, 1.0f, false));

        // Duplicate login listener or unchanged tick-1 deferred pass sends ZERO redundant packets.
        assertFalse(CapabilityResyncHandler.shouldSendAffinity(state, aff1, false));
        assertFalse(CapabilityResyncHandler.shouldSendCooldowns(state, cd1.clone(), false));
        assertFalse(CapabilityResyncHandler.shouldSendResonance(state, 1.0f, false));

        // Changed resonance after gear settles DOES resend resonance only.
        assertTrue(CapabilityResyncHandler.shouldSendResonance(state, 1.45f, false));
        assertFalse(CapabilityResyncHandler.shouldSendResonance(state, 1.45f, false));

        // Forced resync (respawn / dimension change / mode switch) always sends.
        assertTrue(CapabilityResyncHandler.shouldSendAffinity(state, aff1, true));
        assertTrue(CapabilityResyncHandler.shouldSendCooldowns(state, cd1, true));
        assertTrue(CapabilityResyncHandler.shouldSendResonance(state, 1.45f, true));
    }

    @Test
    void applyArsBonusesToIronsUsesSingleEquipmentSnapshot() throws IOException {
        String src = Files.readString(TestPaths.of(
            "src/main/java/com/otectus/arsnspells/equipment/EquipmentIntegration.java"));
        int start = src.indexOf("public static void applyArsBonusesToIrons(");
        assertTrue(start > 0);
        int end = src.indexOf("public static float arsTransferableMaxMana(", start);
        assertTrue(end > start);
        String body = src.substring(start, end);
        assertTrue(body.contains("EquipmentSnapshot snapshot = equipment(player);"),
            "applyArsBonusesToIrons must take one EquipmentSnapshot per reconciliation");
        assertTrue(body.contains("arsGearBonus(player, snapshot)"),
            "applyArsBonusesToIrons must pass snapshot into arsGearBonus");
        assertTrue(body.contains("arsTransferableMaxMana(player, snapshot)"),
            "applyArsBonusesToIrons must pass snapshot into arsTransferableMaxMana");
        assertTrue(body.contains("applyArsRegenBonusFromGear(player, gearBonus[1], conversionRate)"),
            "applyArsBonusesToIrons must reuse gearBonus[1] for regen instead of rescanning");
    }
}
