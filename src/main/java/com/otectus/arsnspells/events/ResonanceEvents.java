package com.otectus.arsnspells.events;

import com.otectus.arsnspells.augmentation.ResonanceManager;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.network.PacketHandler;
import com.otectus.arsnspells.network.ResonanceSyncPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.SubscribeEvent;

public class ResonanceEvents {
    // ANS-24: periodic offline cleanup is owned solely by StateEvictionHandler.onServerTick
    // (once per 1,200 server ticks) so Iron's-loaded worlds never run a duplicate sweep.

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!event.getEntity().level().isClientSide()
            
            && event.getEntity() instanceof ServerPlayer player) {
            double before = ResonanceManager.cachedResonance(player);
            ResonanceManager.computeResonance(player);
            double after = ResonanceManager.getResonance(player);
            if (after != before) {
                CapabilityResyncHandler.syncResonanceIfChanged(player, true);
            }
        }
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // ANS-24: deduplicated login resonance snapshot shared with CapabilityResyncHandler.
            CapabilityResyncHandler.syncResonanceIfChanged(player, false);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ResonanceManager.clear(event.getEntity());
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        ResonanceManager.clearAll();
    }
}
