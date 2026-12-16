package com.otectus.arsnspells.mixin.ars;

import com.hollingsworth.arsnouveau.common.event.ManaCapEvents;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.otectus.arsnspells.bridge.ArsRegenTickScope;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Names the window in which Ars Nouveau runs its native mana regeneration tick (audit V06).
 * Wraps the whole invocation with try/finally so an exception inside any handler leaves
 * {@link ArsRegenTickScope} clean on the thread.
 */
@Mixin(value = ManaCapEvents.class, remap = false)
public abstract class MixinManaRegenTick {

    @WrapMethod(method = "playerOnTick", require = 1, allow = 1)
    private static void arsnspells$scopeRegenTick(TickEvent.PlayerTickEvent event, Operation<Void> original) {
        Player player = event == null ? null : event.player;
        if (player != null) {
            ArsRegenTickScope.enter(player.getUUID());
        }
        try {
            original.call(event);
        } finally {
            ArsRegenTickScope.exit();
        }
    }
}
