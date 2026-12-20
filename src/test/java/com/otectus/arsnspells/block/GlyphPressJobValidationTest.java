package com.otectus.arsnspells.block;

import com.otectus.arsnspells.glyph.recipe.GlyphMappingSnapshot;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-10 regression tests for strict Forge Glyph Press saved-job validation:
 * oversized reservations are never clamped into a paid job, out-of-range durations/progress
 * and violated phase invariants are rejected, and recoverReservation only refunds validated amounts.
 */
class GlyphPressJobValidationTest {

    private static CompoundTag validRunningJobTag() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", UUID.randomUUID());
        tag.putUUID("starter", UUID.randomUUID());
        tag.putString("fingerprint", "abc123fingerprint");
        tag.putString("glyph", "ars_n_spells:glyph_iron_fireball_1");
        tag.putInt("source_cost", 1000);
        tag.putInt("duration", 200);
        tag.putInt("catalysts", 2);
        tag.putInt("reserved_source", 1000);
        tag.putInt("progress", 50);
        tag.putString("pause", GlyphPressBlockEntity.Pause.NONE.name());
        tag.putString("mapping_digest", "digest");
        tag.putInt("school_color", 0xFF7A2E);
        tag.putString("terms", "ars_n_spells:glyph_iron_fireball_1|tier=1|source=1000|ticks=200|catalyst=c:gems/sourcex2");
        return tag;
    }

    @Test
    void validSavedJobParsesCleanlyAndPreservesLegacyNullTerms() {
        CompoundTag tag = validRunningJobTag();
        assertNotNull(GlyphPressBlockEntity.parseValidatedJob(tag));

        tag.remove("terms");
        assertNotNull(GlyphPressBlockEntity.parseValidatedJob(tag),
            "Legacy 3.4.0 saves without terms string must still load for numeric verification");
    }

    @Test
    void oversizedReservationIsRejectedAndNeverMintsSource() {
        CompoundTag tag = validRunningJobTag();
        tag.putInt("reserved_source", 2500); // > source_cost (1000)

        assertThrows(IllegalArgumentException.class,
            () -> GlyphPressBlockEntity.parseValidatedJob(tag),
            "Oversized reservation must NOT be clamped to source_cost");
        assertEquals(0, GlyphPressBlockEntity.recoverReservation(tag),
            "Invalid oversized reservation must recover 0 Source");
    }

    @Test
    void invalidDurationProgressAndPhaseInvariantsAreRejected() {
        CompoundTag zeroDuration = validRunningJobTag();
        zeroDuration.putInt("duration", 0);
        assertThrows(IllegalArgumentException.class, () -> GlyphPressBlockEntity.parseValidatedJob(zeroDuration));

        CompoundTag hugeDuration = validRunningJobTag();
        hugeDuration.putInt("duration", GlyphMappingSnapshot.MAX_DURATION_TICKS + 1);
        assertThrows(IllegalArgumentException.class, () -> GlyphPressBlockEntity.parseValidatedJob(hugeDuration));

        CompoundTag progressWithoutFullReserve = validRunningJobTag();
        progressWithoutFullReserve.putInt("reserved_source", 500);
        progressWithoutFullReserve.putInt("progress", 10);
        assertThrows(IllegalArgumentException.class, () -> GlyphPressBlockEntity.parseValidatedJob(progressWithoutFullReserve));
        assertEquals(500, GlyphPressBlockEntity.recoverReservation(progressWithoutFullReserve),
            "Validated partial reservation on a rejected job must be recoverable once");

        CompoundTag prematureOutputBlocked = validRunningJobTag();
        prematureOutputBlocked.putInt("progress", 100);
        prematureOutputBlocked.putString("pause", GlyphPressBlockEntity.Pause.OUTPUT_BLOCKED.name());
        assertThrows(IllegalArgumentException.class, () -> GlyphPressBlockEntity.parseValidatedJob(prematureOutputBlocked));

        CompoundTag awaitingSourceWithProgress = validRunningJobTag();
        awaitingSourceWithProgress.putInt("progress", 1);
        awaitingSourceWithProgress.putString("pause", GlyphPressBlockEntity.Pause.AWAITING_SOURCE.name());
        assertThrows(IllegalArgumentException.class, () -> GlyphPressBlockEntity.parseValidatedJob(awaitingSourceWithProgress));
    }

    @Test
    void wrongTypedFieldsAreRejected() {
        CompoundTag wrongTermsType = validRunningJobTag();
        wrongTermsType.putInt("terms", 42);
        assertThrows(IllegalArgumentException.class, () -> GlyphPressBlockEntity.parseValidatedJob(wrongTermsType));

        CompoundTag wrongSourceType = validRunningJobTag();
        wrongSourceType.putString("source_cost", "1000");
        assertThrows(IllegalArgumentException.class, () -> GlyphPressBlockEntity.parseValidatedJob(wrongSourceType));
    }
}
