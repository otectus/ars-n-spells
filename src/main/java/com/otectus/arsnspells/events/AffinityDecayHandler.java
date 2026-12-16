package com.otectus.arsnspells.events;

import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.data.AffinityData;
import com.otectus.arsnspells.network.AffinitySyncPacket;
import com.otectus.arsnspells.network.PacketHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Periodically decays player affinity levels when no spells of that school
 * are being cast. Implementation of {@code enable_affinity_decay} that, prior
 * to 1.9.0, was promised by config but never actually implemented.
 *
 * <p>Decay timing uses persisted online-player ticks ({@link AffinityData#advanceDecayTicks})
 * rather than {@code player.tickCount % interval}, so multiple short sessions accumulate
 * toward the same interval (excluding offline time) without resetting on reconnect or respawn.
 *
 * <p>Iron's-independent: registered unconditionally.
 */
public class AffinityDecayHandler {

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (!AnsConfig.ENABLE_AFFINITY_SYSTEM.get() || !AnsConfig.ENABLE_AFFINITY_DECAY.get()) {
            return;
        }
        int interval = AnsConfig.AFFINITY_DECAY_INTERVAL_TICKS.get();
        if (interval <= 0) {
            return;
        }
        double rate = AnsConfig.AFFINITY_DECAY_RATE.get();
        if (rate <= 0.0) {
            return;
        }

        player.getCapability(AffinityData.AFFINITY_DATA).ifPresent(data -> {
            int elapsed = data.advanceDecayTicks(interval);
            if (elapsed <= 0) {
                return;
            }
            // Per-day rate prorated by actual online ticks accumulated since the last decay step.
            double perInterval = rate * (elapsed / 24000.0);
            if (perInterval <= 0.0) {
                return;
            }
            for (String type : data.getAllLevels().keySet()) {
                int level = data.getLevel(type);
                if (level <= 0) {
                    data.clearDecayRemainder(type);
                    continue;
                }
                int decay = data.accrueDecay(type, level * perInterval);
                if (decay <= 0) {
                    continue;
                }
                int newLevel = Math.max(0, level - decay);
                data.setLevel(type, newLevel);
                if (newLevel <= 0) {
                    data.clearDecayRemainder(type);
                }
                PacketHandler.sendToClient(new AffinitySyncPacket(type, newLevel), player);
            }
        });
    }
}
