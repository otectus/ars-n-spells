package com.otectus.arsnspells.mixin.irons;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.otectus.arsnspells.client.icons.CarrierRenderContext;
import com.otectus.arsnspells.spell.irons.ProxyCarrierResolver;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.gui.overlays.SpellBarOverlay;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Client-only: scopes each drawn Iron's spell-bar slot to its exact {@code SelectionOption}
 * slot and resolved stack around {@code getSpellIconResource}, always popping in {@code finally} (ANS-08).
 */
@Mixin(value = SpellBarOverlay.class, remap = false)
public abstract class MixinSpellBarOverlayIconContext {

    @Unique
    private int arsnspells$barOptionCursor;

    @WrapMethod(method = "render", require = 0)
    private void arsnspells$resetSpellBarCursor(ForgeGui gui, GuiGraphics guiGraphics, float partialTick,
                                                int screenWidth, int screenHeight, Operation<Void> original) {
        arsnspells$barOptionCursor = 0;
        try {
            original.call(gui, guiGraphics, partialTick, screenWidth, screenHeight);
        } finally {
            arsnspells$barOptionCursor = 0;
        }
    }

    @WrapOperation(
        method = "render",
        at = @At(value = "INVOKE",
            target = "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getSpellIconResource()Lnet/minecraft/resources/ResourceLocation;"),
        require = 0
    )
    private ResourceLocation arsnspells$scopeSpellBarIcon(AbstractSpell spell, Operation<ResourceLocation> original) {
        int index = arsnspells$barOptionCursor++;
        String slot = null;
        try {
            SpellSelectionManager manager = ClientMagicData.getSpellSelectionManager();
            if (manager != null) {
                List<SpellSelectionManager.SelectionOption> all = manager.getAllSpells();
                if (all != null && index >= 0 && index < all.size()) {
                    SpellSelectionManager.SelectionOption option = all.get(index);
                    if (option != null) {
                        slot = option.slot;
                    }
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            slot = null;
        }
        Player player = Minecraft.getInstance().player;
        ItemStack stack = (slot == null || player == null) ? null : ProxyCarrierResolver.resolveSlotStack(player, slot);
        CarrierRenderContext.pushSlot(slot, stack == null || stack.isEmpty() ? null : stack);
        try {
            return original.call(spell);
        } finally {
            CarrierRenderContext.pop();
        }
    }
}
