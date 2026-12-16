package com.otectus.arsnspells.casting;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-(player, spell, reason) cooldown for cast denial messages and logs so holding cast with
 * insufficient resources emits one clear feedback per burst instead of action-bar and log spam.
 */
public final class DenialFeedbackThrottle {
    public static final long DEFAULT_WINDOW_MS = 2500L;
    private static final long EVICT_AFTER_MS = 60_000L;
    private static final int MAX_ENTRIES = 1024;

    private record Key(UUID playerId, String spellId, String reason) {}

    private static final Map<Key, Long> LAST_SHOWN_MS = new ConcurrentHashMap<>();

    private DenialFeedbackThrottle() {}

    public static boolean allow(UUID playerId, String spellId, String reason) {
        return allow(playerId, spellId, reason, DEFAULT_WINDOW_MS, System.currentTimeMillis());
    }

    public static boolean allow(UUID playerId, String spellId, String reason, long windowMs, long nowMs) {
        if (playerId == null) {
            return true;
        }
        String safeSpell = spellId == null ? "" : spellId;
        String safeReason = reason == null ? "" : reason;
        Key key = new Key(playerId, safeSpell, safeReason);
        Long previous = LAST_SHOWN_MS.get(key);
        if (previous != null && nowMs - previous < windowMs) {
            return false;
        }
        if (LAST_SHOWN_MS.size() >= MAX_ENTRIES) {
            long cutoff = nowMs - EVICT_AFTER_MS;
            LAST_SHOWN_MS.entrySet().removeIf(entry -> entry.getValue() < cutoff);
            if (LAST_SHOWN_MS.size() >= MAX_ENTRIES) {
                LAST_SHOWN_MS.clear();
            }
        }
        LAST_SHOWN_MS.put(key, nowMs);
        return true;
    }

    public static void clear(UUID playerId) {
        if (playerId == null) {
            return;
        }
        LAST_SHOWN_MS.keySet().removeIf(key -> Objects.equals(key.playerId(), playerId));
    }

    public static void clearAll() {
        LAST_SHOWN_MS.clear();
    }
}
