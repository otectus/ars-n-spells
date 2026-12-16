package com.otectus.arsnspells.network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Splits and reassembles complete affinity snapshots across bounded wire chunks so full
 * client resyncs never silently truncate or publish partial school maps.
 */
public final class AffinitySnapshotAssembler {
    public static final int MAX_ID_LENGTH = 256;
    public static final int MAX_LEVEL = 100;
    public static final int CHUNK_SIZE = 256;
    public static final int MAX_PARTS = 64;

    public record Part(int snapshotId, int partIndex, int totalParts, Map<String, Integer> entries) {}

    private int activeSnapshotId;
    private int expectedParts;
    private final Map<Integer, Map<String, Integer>> receivedParts = new HashMap<>();

    public static List<Part> split(int snapshotId, Map<String, Integer> levels) {
        TreeMap<String, Integer> clean = new TreeMap<>();
        if (levels != null) {
            levels.forEach((key, level) -> {
                if (key == null || key.isEmpty() || key.length() > MAX_ID_LENGTH || level == null || level <= 0) {
                    return;
                }
                clean.put(key, Math.min(MAX_LEVEL, level));
            });
        }
        if (clean.isEmpty()) {
            return List.of(new Part(snapshotId, 0, 1, Map.of()));
        }
        int totalEntries = clean.size();
        int totalParts = (totalEntries + CHUNK_SIZE - 1) / CHUNK_SIZE;
        if (totalParts > MAX_PARTS) {
            throw new IllegalArgumentException(
                "Affinity snapshot exceeds maximum wire capacity (" + totalEntries + " > " + (CHUNK_SIZE * MAX_PARTS) + ")");
        }
        List<Part> parts = new ArrayList<>(totalParts);
        Map<String, Integer> current = new LinkedHashMap<>();
        int partIndex = 0;
        for (Map.Entry<String, Integer> entry : clean.entrySet()) {
            current.put(entry.getKey(), entry.getValue());
            if (current.size() == CHUNK_SIZE) {
                parts.add(new Part(snapshotId, partIndex++, totalParts, Map.copyOf(current)));
                current = new LinkedHashMap<>();
            }
        }
        if (!current.isEmpty()) {
            parts.add(new Part(snapshotId, partIndex, totalParts, Map.copyOf(current)));
        }
        return List.copyOf(parts);
    }

    public synchronized Optional<Map<String, Integer>> accept(int snapshotId, int partIndex, int totalParts,
                                                            Map<String, Integer> entries) {
        if (totalParts < 1 || totalParts > MAX_PARTS || partIndex < 0 || partIndex >= totalParts
                || entries == null || entries.size() > CHUNK_SIZE) {
            return Optional.empty();
        }
        if (expectedParts == 0 || snapshotId != activeSnapshotId || totalParts != expectedParts) {
            receivedParts.clear();
            activeSnapshotId = snapshotId;
            expectedParts = totalParts;
        }
        Map<String, Integer> clean = new LinkedHashMap<>();
        entries.forEach((key, level) -> {
            if (key == null || key.isEmpty() || key.length() > MAX_ID_LENGTH || level == null) {
                return;
            }
            clean.put(key, Math.max(0, Math.min(MAX_LEVEL, level)));
        });
        receivedParts.put(partIndex, Map.copyOf(clean));
        if (receivedParts.size() < expectedParts) {
            return Optional.empty();
        }
        Map<String, Integer> merged = new LinkedHashMap<>();
        for (int i = 0; i < expectedParts; i++) {
            Map<String, Integer> part = receivedParts.get(i);
            if (part == null) {
                return Optional.empty();
            }
            merged.putAll(part);
        }
        reset();
        return Optional.of(Map.copyOf(merged));
    }

    public synchronized void reset() {
        receivedParts.clear();
        expectedParts = 0;
    }
}
