package com.otectus.arsnspells.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/**
 * Optional Chronomancy bridge via reflection (never hard-links Chronomancy classes).
 * Lets ANS respect Chronomancy World Stop mana-regeneration freezes across native Ars tick
 * and Source Jar synergy paths while keeping Rift Heart / caster exemptions intact.
 */
public final class ChronomancyCompat {
    private static volatile boolean resolved;
    private static volatile Method serverRateMethod;

    private ChronomancyCompat() {}

    public static boolean isManaRegenFrozen(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return false;
        if (!ModList.get().isLoaded("chronomancy")) return false;
        Method method = resolve();
        if (method == null) return false;
        try {
            Object value = method.invoke(null, serverPlayer);
            if (value instanceof Number rate) {
                return rate.doubleValue() <= 1.0e-4;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return false;
        }
        return false;
    }

    private static Method resolve() {
        if (resolved) return serverRateMethod;
        synchronized (ChronomancyCompat.class) {
            if (resolved) return serverRateMethod;
            try {
                Class<?> rateClass = Class.forName("com.chronomancy.temporal.TemporalPlayerRate", false,
                    ChronomancyCompat.class.getClassLoader());
                serverRateMethod = rateClass.getMethod("server", ServerPlayer.class);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                serverRateMethod = null;
            }
            resolved = true;
            return serverRateMethod;
        }
    }
}
