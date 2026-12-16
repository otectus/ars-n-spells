package com.otectus.arsnspells.mixin.ars;

import com.hollingsworth.arsnouveau.common.event.ManaCapEvents;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.otectus.arsnspells.bridge.ArsRegenTickScope;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.spongepowered.asm.mixin.Mixin;

/** Ars 5.13.1.1400 playerOnTick(PlayerTickEvent.Pre) owns the native ManaCap.addMana(D)D regen call. */
@Mixin(value = ManaCapEvents.class, remap = false)
public abstract class MixinManaRegenTick {

    @WrapMethod(method = "playerOnTick", require = 1, allow = 1)
    private static void arsnspells$scopeRegenTick(PlayerTickEvent.Pre event, Operation<Void> original) {
        Player player = event == null ? null : event.getEntity();
        if (player != null && !player.level().isClientSide()
                && com.otectus.arsnspells.compat.ChronomancyCompat.isManaRegenFrozen(player)) {
            return;
        }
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
