package com.otectus.arsnspells.events;

import com.otectus.arsnspells.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-CRIT-005 - the Source Jar scan must never force a synchronous chunk load.
 *
 * <p>The scan reads a 9x4x9 block volume. With no loaded-chunk check, a player near an
 * unloaded chunk border - login, teleport, any chunk streaming - stalled the server thread
 * inside {@code ServerChunkCache.getChunkBlocking}. That was the reported world-load deadlock.
 */
class RegenSynergyHandlerChunkGuardTest {

    private static String source() throws IOException {
        return Files.readString(
            TestPaths.of("src/main/java/com/otectus/arsnspells/events/RegenSynergyHandler.java"));
    }

    @Test
    void scan_isGuardedByChunkLoadCheck() throws IOException {
        String src = source();
        assertTrue(src.contains("areScanChunksLoaded"),
            "the handler must check chunk-loaded state before scanning (ANS-CRIT-005)");
        assertTrue(src.contains("hasChunk"),
            "the guard must use the non-loading hasChunk lookup, not getChunk (ANS-CRIT-005)");
    }

    @Test
    void guardIsEvaluatedBeforeTheScan() throws IOException {
        String src = source();
        int tickIdx = src.indexOf("public void onPlayerTick");
        assertTrue(tickIdx > 0, "the player tick handler must exist");
        int guardIdx = src.indexOf("areScanChunksLoaded(level, pos", tickIdx);
        int scanCallIdx = src.indexOf("scanForSourceJar(level, pos", tickIdx);
        assertTrue(guardIdx > 0 && scanCallIdx > guardIdx,
            "the tick must evaluate areScanChunksLoaded before invoking the scan");
    }

    @Test
    void aSkippedScanDoesNotPoisonTheCache() throws IOException {
        // ANS-25: an unloaded-chunk skip caches ONLY a bounded negative unloadedRetry entry
        // (retry delay <= min(scanInterval, 5) ticks, nearSource = false) instead of pinning a
        // full-interval negative or paying from a stale positive.
        String src = source();
        int tickIdx = src.indexOf("public void onPlayerTick");
        assertTrue(tickIdx > 0, "the player tick handler must exist");
        int elseIdx = src.indexOf("scansSkippedUnloaded.incrementAndGet()", tickIdx);
        assertTrue(elseIdx > 0, "the skipped-scan branch must be counted");
        int methodEnd = src.indexOf("\n    }", elseIdx);
        String branch = src.substring(elseIdx, methodEnd);
        assertTrue(branch.contains("unloadedRetryDelay("),
            "the chunk-unloaded branch must bound retries with unloadedRetryDelay (ANS-25)");
        assertTrue(branch.contains("false, true,"),
            "the chunk-unloaded branch must record nearSource=false and unloadedRetry=true");
        assertTrue(branch.contains("nearSource = false;"),
            "the chunk-unloaded branch must never pay from a stale positive hit");
    }
}
