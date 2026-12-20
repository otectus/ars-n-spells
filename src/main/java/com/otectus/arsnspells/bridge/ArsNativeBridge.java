package com.otectus.arsnspells.bridge;

import com.hollingsworth.arsnouveau.api.mana.IManaCap;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.util.ManaUtil;
import net.minecraft.world.entity.player.Player;

public class ArsNativeBridge implements IManaBridge {
    @Override public java.util.Optional<PoolReading> readCheckedPool(Player player) {
        if (player == null) return java.util.Optional.empty();
        try {
            IManaCap cap = ManaUtil.getNativeMana(player).orElse(null);
            if (cap == null) return java.util.Optional.empty();
            PoolReading reading = new PoolReading(cap.getCurrentMana(), cap.getMaxMana());
            return reading.isValid() ? java.util.Optional.of(reading) : java.util.Optional.empty();
        } catch (RuntimeException | LinkageError failure) {
            return java.util.Optional.empty();
        }
    }
    @Override public double transactionMana(Player player) {
        if (player == null) throw new IllegalStateException("Ars mana unavailable");
        return ManaUtil.getNativeMana(player).orElseThrow(() -> new IllegalStateException("Ars mana unavailable")).getCurrentMana();
    }
    @Override public double transactionMax(Player player) {
        if (player == null) throw new IllegalStateException("Ars mana unavailable");
        return ManaUtil.getNativeMana(player).orElseThrow(() -> new IllegalStateException("Ars mana unavailable")).getMaxMana();
    }
    @Override public boolean transactionDebit(Player player, double amount) {
        var cap = ManaUtil.getNativeMana(player).orElseThrow(() -> new IllegalStateException("Ars mana unavailable"));
        if (cap.getCurrentMana() < amount) return false;
        cap.removeMana(amount);
        return true;
    }
    @Override public void transactionCredit(Player player, double amount) {
        ManaUtil.getNativeMana(player).orElseThrow(() -> new IllegalStateException("Ars mana unavailable")).addMana(amount);
    }

    @Override
    public float getMana(Player player) {
        // Unifying to float as per IManaBridge signature
        return ManaUtil.getNativeMana(player).map(cap -> (float)cap.getCurrentMana()).orElse(0.0f);
    }

    @Override
    public void setMana(Player player, float amount) {
        if (player == null || player.level().isClientSide()) return;
        ManaUtil.getNativeMana(player).ifPresent(cap -> cap.setMana((double)amount));
    }

    @Override
    public boolean consumeMana(Player player, float amount) {
        if (player == null || player.level().isClientSide()) return false;
        return ManaUtil.getNativeMana(player).map(cap -> {
            if (cap.getCurrentMana() >= (double)amount) {
                cap.removeMana((double)amount);
                return true;
            }
            return false;
        }).orElse(false);
    }

    @Override
    public void addMana(Player player, float amount) {
        if (player == null || player.level().isClientSide() || amount == 0.0f) return;
        // IManaCap.addMana is the atomic add — do NOT route through get+set or
        // we lose concurrent regen between the read and the write.
        ManaUtil.getNativeMana(player).ifPresent(cap -> cap.addMana((double) amount));
    }

    @Override
    public float getMaxMana(Player player) {
        return ManaUtil.getNativeMana(player).map(cap -> (float)cap.getMaxMana())
            .orElse(AnsConfig.DEFAULT_MAX_MANA.get().floatValue());
    }

    @Override
    public String getBridgeType() { return "ARS_NATIVE"; }
}