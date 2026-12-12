package com.otectus.arsnspells.mixin.irons;

import com.otectus.arsnspells.spell.CrossCastNbt;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import com.otectus.arsnspells.spell.irons.ArsCrossProxySpell;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Client-only: substitutes the per-spell custom name and nature-themed icon for
 * Ars cross-cast proxy spells in Iron's native spell wheel / bar / tooltips. The
 * data is read from the casting book's {@code arsnspells:cross_spells} sidecar,
 * keyed by the proxy's pool id.
 *
 * <p>Both injects use {@code require = 0}: these are cosmetic overrides, so a
 * signature change in a future Iron's version should degrade to the static
 * fallback rather than crash the client.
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
        // Player-chosen icon symbol wins; nature is the fallback. The symbol is
        // whitelisted against ICON_SYMBOLS so unknown NBT can't resolve to a
        // missing texture (purple checkerboard in the wheel).
        String symbol = entry == null ? "" : entry.getString(CrossCastNbt.TAG_ICON_SYMBOL);
        String nature = entry == null ? "" : entry.getString(CrossCastNbt.TAG_NATURE);
        cir.setReturnValue(com.otectus.arsnspells.client.icons.SpellIconRegistry.INSTANCE.resolve(symbol, nature));
    }

    private static CompoundTag arsnspells$entry(Player player, int poolId) {
        if (player == null) {
            return null;
        }
        var hovered = com.otectus.arsnspells.client.icons.CarrierRenderContext.current();
        if (hovered != null) {
            var carrier = com.otectus.arsnspells.spell.irons.ProxyCarrierResolver.from(hovered, poolId);
            return carrier == null ? null : carrier.entry();
        }
        // The wheel, the spell bar and the cast HUD draw the entry Iron's selection lists: name
        // the carrier by that entry's slot before falling back to an unambiguous carried book.
        var carrier = com.otectus.arsnspells.spell.irons.ProxyCarrierResolver.inSelectionSlot(
            player, arsnspells$selectionSlot(poolId), poolId);
        if (carrier == null) carrier = com.otectus.arsnspells.spell.irons.ProxyCarrierResolver.unambiguous(player, poolId);
        return carrier == null ? null : carrier.entry();
    }

    /** The selection slot of the local player's wheel entry for this proxy, or null. */
    private static String arsnspells$selectionSlot(int poolId) {
        try {
            var manager = io.redspace.ironsspellbooks.player.ClientMagicData.getSpellSelectionManager();
            if (manager == null) return null;
            for (var option : manager.getAllSpells()) {
                if (option != null && option.spellData != null
                    && option.spellData.getSpell() instanceof ArsCrossProxySpell listed && listed.getPoolId() == poolId) {
                    return option.slot;
                }
            }
        } catch (RuntimeException | LinkageError unavailable) {
            // Cosmetic: an Iron's API change degrades to the unambiguous lookup.
        }
        return null;
    }

    private static CompoundTag arsnspells$entryFrom(ItemStack stack, int poolId) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()
            || !IronsBookBindingUtil.isIronsSpellBook(stack)) {
            return null;
        }
        return CrossCastNbt.findEntryByProxyPoolId(stack.getTag(), poolId);
    }
}
