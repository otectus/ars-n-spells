package com.otectus.arsnspells.bridge;

import net.minecraft.world.entity.player.Player;

/**
 * Bridge to an underlying mana pool (Ars Nouveau native cap or Iron's MagicData).
 *
 * <p>Mana values are exchanged as {@code float} to match the Iron's API; this loses
 * precision against Ars's native {@code double} for pool values above ~16.7M. Modpack
 * authors should keep configured max-mana ceilings well below that range.
 *
 * <p>All methods are expected to be called from the server main thread. Implementations
 * are not required to be thread-safe; see {@code BridgeManager.consumeManaForMode} for
 * the canonical dual-cost coordination point.
 */
public interface IManaBridge {
    /** Checked balance + ceiling read on a single bridge route (ANS-11). */
    record PoolReading(double current, double max) {
        public boolean isValid() {
            return Double.isFinite(current) && Double.isFinite(max) && max > 0.0;
        }
    }

    /**
     * Checked, same-route read of balance and ceiling. Returns empty when the backing
     * capability/attribute is missing, throws, or produces a non-finite balance or invalid
     * ceiling ({@code <= 0} or non-finite). Never fabricates a fallback zero or configured default.
     */
    default java.util.Optional<PoolReading> readCheckedPool(Player player) {
        if (player == null) {
            return java.util.Optional.empty();
        }
        try {
            double current = transactionMana(player);
            double max = transactionMax(player);
            PoolReading reading = new PoolReading(current, max);
            return reading.isValid() ? java.util.Optional.of(reading) : java.util.Optional.empty();
        } catch (RuntimeException | LinkageError failure) {
            return java.util.Optional.empty();
        }
    }

    float getMana(Player player);
    default double transactionMana(Player player) { return getMana(player); }
    default double transactionMax(Player player) { return getMaxMana(player); }
    default boolean transactionDebit(Player player, double amount) { return consumeMana(player, (float) amount); }
    default void transactionCredit(Player player, double amount) { addMana(player, (float) amount); }

    void setMana(Player player, float amount);
    boolean consumeMana(Player player, float amount);

    /**
     * Compensating add — used to refund a previous {@link #consumeMana} without
     * clobbering concurrent regen/buffs. Default implementation is the naive
     * {@code setMana(getMana + amount)} which is racy; impls should override with
     * an atomic add operation when the backing API supports one.
     */
    default void addMana(Player player, float amount) {
        if (player == null || amount == 0.0f) return;
        setMana(player, getMana(player) + amount);
    }

    float getMaxMana(Player player);
    String getBridgeType();
}