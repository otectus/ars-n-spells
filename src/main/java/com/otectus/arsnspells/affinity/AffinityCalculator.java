package com.otectus.arsnspells.affinity;

/**
 * Single authoritative affinity damage-bonus curve shared by {@link AffinityBonuses} (ANS-28).
 */
public class AffinityCalculator {
    /** Damage bonus contribution per affinity level (0.5% per level, clamped to [0, 0.50]). */
    public static float getDamageBonus(String schoolKey, int level) {
        int clamped = Math.max(0, Math.min(100, level));
        return clamped * 0.005f;
    }

    /**
     * Dormant opposing-school penalty helper retained only for public API compatibility (ANS-28).
     * Opposing-school penalties are intentionally inactive; do not rely on this in gameplay.
     */
    @Deprecated(since = "3.5.1")
    public static float getPenalty(String schoolKey, int level) {
        return Math.max(0, Math.min(100, level)) * 0.01f;
    }
}
