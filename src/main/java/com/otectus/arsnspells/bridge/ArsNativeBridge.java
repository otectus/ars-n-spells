package com.otectus.arsnspells.bridge;

import com.hollingsworth.arsnouveau.common.capability.ManaCap;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.config.AnsConfig;
import net.minecraft.world.entity.player.Player;

/**
 * Reads and writes Ars Nouveau's mana pool via Ars 5.x's
 * {@link CapabilityRegistry#getMana(net.minecraft.world.entity.LivingEntity)}
 * accessor. The underlying {@link ManaCap} still uses NeoForge entity
 * capabilities on Ars 5.x (not attachments), so consumption / regen flow
 * through the same {@code getCurrentMana} / {@code setMana} / {@code addMana}
 * / {@code removeMana} / {@code getMaxMana} surface that
 * {@code MixinManaCapability} also intercepts.
 *
 * Recursion is handled by MixinManaCapability's {@code arsnspells$inBridgeCall}
 * thread-local guard: when this bridge is the active bridge (ARS_PRIMARY)
 * the mixin's HEAD intercepts no-op so native ManaCap behavior wins.
 */
public class ArsNativeBridge implements IManaBridge {
    @Override public java.util.Optional<PoolReading> readCheckedPool(Player player) {
        if (player == null) return java.util.Optional.empty();
        try {
            ManaCap cap = CapabilityRegistry.getMana(player);
            if (cap == null) return java.util.Optional.empty();
            PoolReading reading = new PoolReading(cap.getCurrentMana(), cap.getMaxMana());
            return reading.isValid() ? java.util.Optional.of(reading) : java.util.Optional.empty();
        } catch (RuntimeException | LinkageError failure) {
            return java.util.Optional.empty();
        }
    }
    @Override public double transactionMana(Player player) {
        if (player == null) throw new IllegalStateException("Ars mana unavailable");
        return java.util.Objects.requireNonNull(CapabilityRegistry.getMana(player), "Ars mana unavailable").getCurrentMana();
    }
    @Override public double transactionMax(Player player) {
        if (player == null) throw new IllegalStateException("Ars mana unavailable");
        return java.util.Objects.requireNonNull(CapabilityRegistry.getMana(player), "Ars mana unavailable").getMaxMana();
    }
    @Override public boolean transactionDebit(Player player, double amount) {
        var cap = java.util.Objects.requireNonNull(CapabilityRegistry.getMana(player), "Ars mana unavailable");
        if (cap.getCurrentMana() < amount) return false;
        cap.removeMana(amount);
        return true;
    }
    @Override public void transactionCredit(Player player, double amount) {
        java.util.Objects.requireNonNull(CapabilityRegistry.getMana(player), "Ars mana unavailable").addMana(amount);
    }



    @Override
    public float getMana(Player player) {
        if (player == null) return 0.0f;
        ManaCap cap = CapabilityRegistry.getMana(player);
        return cap != null ? (float) cap.getCurrentMana() : 0.0f;
    }

    @Override
    public void setMana(Player player, float amount) {
        if (player == null || player.level().isClientSide()) return;
        ManaCap cap = CapabilityRegistry.getMana(player);
        if (cap == null) return;
        cap.setMana(amount);
    }

    /**
     * Atomic add. Overriding this matters: {@link IManaBridge}'s default is
     * {@code setMana(getMana() + amount)}, and every refund path in the mod - the SEPARATE
     * rollback and the cross-cast pre-pay compensation - runs through here. A get-then-set
     * loses any regen that lands between the two, which is the race ANS-CRIT-003 was filed
     * against. {@code ManaCap.addMana} is Ars's own atomic add.
     */
    @Override
    public void addMana(Player player, float amount) {
        if (player == null || player.level().isClientSide() || amount == 0.0f) return;
        ManaCap cap = CapabilityRegistry.getMana(player);
        if (cap == null) return;
        cap.addMana(amount);
    }

    @Override
    public boolean consumeMana(Player player, float amount) {
        if (player == null || player.level().isClientSide()) return false;
        if (amount <= 0.0f) return true;
        ManaCap cap = CapabilityRegistry.getMana(player);
        if (cap == null) return false;
        double current = cap.getCurrentMana();
        if (current < amount) {
            return false;
        }
        cap.removeMana(amount);
        return true;
    }

    @Override
    public float getMaxMana(Player player) {
        if (player == null) {
            return safeDefaultMax();
        }
        ManaCap cap = CapabilityRegistry.getMana(player);
        return cap != null ? cap.getMaxMana() : safeDefaultMax();
    }

    @Override
    public String getBridgeType() {
        return "ARS_NATIVE";
    }

    private static float safeDefaultMax() {
        try {
            return AnsConfig.DEFAULT_MAX_MANA.get().floatValue();
        } catch (Exception e) {
            return 100.0f;
        }
    }
}
