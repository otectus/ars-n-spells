package com.otectus.arsnspells.events;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Syncs a player's full affinity snapshot when they join, sharing the chunked snapshot path
 * with {@link CapabilityResyncHandler}.
 */
public class AffinitySyncOnLoginHandler {

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CapabilityResyncHandler.syncAffinityIfChanged(player, false);
    }
}
