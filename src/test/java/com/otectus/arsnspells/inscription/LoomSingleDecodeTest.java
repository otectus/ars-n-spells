package com.otectus.arsnspells.inscription;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-32 regression tests: Spell Loom resolves one validated spell per planning/apply operation,
 * never invokes {@code orElseThrow()} on a second read, and converts throwing readers into a
 * clean empty refusal.
 */
class LoomSingleDecodeTest {

    @Test
    void decodeOnceSafely_invokesReaderExactlyOnceAndReturnsValue() {
        AtomicInteger calls = new AtomicInteger();
        Optional<String> decoded = LoomInscription.decodeOnceSafely("copy", input -> {
            calls.incrementAndGet();
            return Optional.of("spell:" + input);
        });
        assertEquals(1, calls.get());
        assertEquals(Optional.of("spell:copy"), decoded);
    }

    @Test
    void decodeOnceSafely_convertsRuntimeExceptionAndNullIntoEmpty() {
        AtomicInteger calls = new AtomicInteger();
        Optional<String> threw = LoomInscription.decodeOnceSafely("copy", input -> {
            calls.incrementAndGet();
            throw new IllegalStateException("mutated caster");
        });
        assertEquals(1, calls.get());
        assertTrue(threw.isEmpty());
        assertTrue(LoomInscription.decodeOnceSafely("copy", input -> null).isEmpty());
        assertTrue(LoomInscription.decodeOnceSafely(null, input -> Optional.of("x")).isEmpty());
    }

    @Test
    void loomInscriptionHasNoUncheckedOrElseThrowOnSourceDecode() throws IOException {
        String src = Files.readString(com.otectus.arsnspells.TestPaths.of(
            "src/main/java/com/otectus/arsnspells/inscription/LoomInscription.java"));
        assertTrue(!src.contains(".orElseThrow("),
            "LoomInscription must never use unchecked .orElseThrow() after a second decode (ANS-32)");
        assertTrue(src.contains("loom.inventoryRevision()"),
            "LoomInscription.apply must recheck inventoryRevision before mutating slots (ANS-32)");
        assertTrue(src.contains("exactSlotEquals("),
            "LoomInscription.apply must recheck exact slot snapshots before mutating slots (ANS-32)");
    }
}
