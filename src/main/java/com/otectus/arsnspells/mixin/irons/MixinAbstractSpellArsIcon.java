package com.otectus.arsnspells.mixin.irons;

import com.otectus.arsnspells.client.icons.CarrierRenderContext;
import com.otectus.arsnspells.spell.CrossCastNbt;
import com.otectus.arsnspells.spell.irons.ArsCrossProxySpell;
import com.otectus.arsnspells.spell.irons.ProxyCarrierResolver;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Client-only: substitutes the per-spell custom name and nature-themed icon for
 * Ars cross-cast proxy spells in Iron's native spell wheel / bar / tooltips (ANS-08).
 *
 * <p>Resolution order:
 * <ol>
 *   <li>Active {@link CarrierRenderContext.Scope} (tooltip stack, wheel option, or spell-bar option).
 *       An explicit scoped stack or slot is authoritative: a miss or duplicate yields the neutral fallback
 *       rather than falling back to a different book.</li>
 *   <li>Actual selected HUD slot from {@code ClientMagicData.getSpellSelectionManager().getSelection()}.
 *       An explicit stale/ambiguous slot stays unresolved.</li>
 *   <li>Context-free fallback via {@link ProxyCarrierResolver#unambiguous} ONLY when no render scope
 *       and no slot information exist.</li>
 * </ol>
 */
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class MixinAbstractSpellArsIcon {

    @Inject(method = "getDisplayName", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void arsnspells$displayName(Player player, CallbackInfoReturnable<MutableComponent> cir) {
        if (!((Object) this instanceof ArsCrossProxySpell proxy)) {
            return;
        }
        CompoundTag entry = arsnspells$entry(player, proxy.getPoolId());
        if (entry != null) {
            String name = entry.getString(CrossCastNbt.TAG_CUSTOM_NAME);
            if (name != null && !name.isEmpty()) {
                cir.setReturnValue(Component.literal(name));
            }
        }
    }

    @Inject(method = "getSpellIconResource", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void arsnspells$icon(CallbackInfoReturnable<ResourceLocation> cir) {
        if (!((Object) this instanceof ArsCrossProxySpell proxy)) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        CompoundTag entry = player == null ? null : arsnspells$entry(player, proxy.getPoolId());
        String symbol = entry == null ? "" : entry.getString(CrossCastNbt.TAG_ICON_SYMBOL);
        String nature = entry == null ? "" : entry.getString(CrossCastNbt.TAG_NATURE);
        cir.setReturnValue(com.otectus.arsnspells.client.icons.SpellIconRegistry.INSTANCE.resolve(symbol, nature));
    }

    private static CompoundTag arsnspells$entry(Player player, int poolId) {
        if (player == null) {
            return null;
        }
        // 1. Lexically scoped tooltip / wheel-option / spell-bar-option context is authoritative.
        CarrierRenderContext.Scope scope = CarrierRenderContext.currentScope();
        if (scope != null) {
            if (scope.stack() != null) {
                ProxyCarrierResolver.Carrier carrier = ProxyCarrierResolver.from(scope.stack(), poolId);
                return carrier == null ? null : carrier.entry();
            }
            if (scope.slot() != null && !scope.slot().isEmpty()) {
                ProxyCarrierResolver.Carrier carrier = ProxyCarrierResolver.inSelectionSlot(player, scope.slot(), poolId);
                return carrier == null ? null : carrier.entry();
            }
            // Explicit empty/stale render scope: render neutral icon rather than guessing another book.
            return null;
        }

        // 2. HUD rendering (cast bar / active spell): use the actual currently selected slot.
        String selectedSlot = arsnspells$actualSelectedSlot(poolId);
        if (selectedSlot != null) {
            // Explicit slot is authoritative: stale/empty/ambiguous stays unresolved (neutral icon).
            ProxyCarrierResolver.Carrier carrier = ProxyCarrierResolver.inSelectionSlot(player, selectedSlot, poolId);
            return carrier == null ? null : carrier.entry();
        }

        // 3. Fallback ONLY when no render scope and no slot information exist.
        ProxyCarrierResolver.Carrier carrier = ProxyCarrierResolver.unambiguous(player, poolId);
        return carrier == null ? null : carrier.entry();
    }

    /** The actual selected HUD slot when that selection matches {@code poolId}, or null if no slot info exists. */
    private static String arsnspells$actualSelectedSlot(int poolId) {
        try {
            var manager = io.redspace.ironsspellbooks.player.ClientMagicData.getSpellSelectionManager();
            if (manager == null) {
                return null;
            }
            var selected = manager.getSelection();
            if (selected != null && selected.spellData != null
                && selected.spellData.getSpell() instanceof ArsCrossProxySpell listed
                && listed.getPoolId() == poolId
                && selected.slot != null && !selected.slot.isEmpty()) {
                return selected.slot;
            }
        } catch (RuntimeException | LinkageError unavailable) {
            // Cosmetic: an Iron's API change degrades to the unambiguous lookup.
        }
        return null;
    }
}
