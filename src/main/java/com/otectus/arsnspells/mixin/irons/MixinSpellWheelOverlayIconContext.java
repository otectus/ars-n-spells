package com.otectus.arsnspells.mixin.irons;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.otectus.arsnspells.client.icons.CarrierRenderContext;
import com.otectus.arsnspells.spell.irons.ProxyCarrierResolver;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.gui.overlays.SpellWheelOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Client-only: scopes each drawn Iron's spell-wheel option to its exact {@code SelectionOption}
 * slot and resolved stack around {@code getDisplayName} and {@code getSpellIconResource}, always
 * popping in {@code finally} (ANS-08).
 */
@Mixin(value = SpellWheelOverlay.class, remap = false)
public abstract class MixinSpellWheelOverlayIconContext {

    @Unique
    private String arsnspells$activeOptionSlot;

    @WrapMethod(method = "render", require = 0)
    private void arsnspells$clearWheelOptionOnExit(ForgeGui gui, GuiGraphics guiGraphics, float partialTick,
                                                   int screenWidth, int screenHeight, Operation<Void> original) {
        arsnspells$activeOptionSlot = null;
        try {
            original.call(gui, guiGraphics, partialTick, screenWidth, screenHeight);
        } finally {
            arsnspells$activeOptionSlot = null;
        }
    }

    @WrapOperation(
        method = "render",
        at = @At(value = "INVOKE",
            target = "Lio/redspace/ironsspellbooks/api/magic/SpellSelectionManager;getSpellData(I)Lio/redspace/ironsspellbooks/api/spells/SpellData;"),
        require = 0
    )
    private SpellData arsnspells$captureWheelOptionSlot(SpellSelectionManager manager, int index,
                                                        Operation<SpellData> original) {
        SpellSelectionManager.SelectionOption option = manager == null ? null : manager.getSpellSlot(index);
        arsnspells$activeOptionSlot = option == null ? null : option.slot;
        return original.call(manager, index);
    }

    @WrapOperation(
        method = "render",
        at = @At(value = "INVOKE",
            target = "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getDisplayName(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/network/chat/MutableComponent;"),
        require = 0
    )
    private MutableComponent arsnspells$scopeWheelDisplayName(AbstractSpell spell, Player player,
                                                              Operation<MutableComponent> original) {
        String slot = arsnspells$activeOptionSlot;
        ItemStack stack = slot == null ? null : ProxyCarrierResolver.resolveSlotStack(player, slot);
        CarrierRenderContext.pushSlot(slot, stack == null || stack.isEmpty() ? null : stack);
        try {
            return original.call(spell, player);
        } finally {
            CarrierRenderContext.pop();
        }
    }

    @WrapOperation(
        method = "render",
        at = @At(value = "INVOKE",
            target = "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getSpellIconResource()Lnet/minecraft/resources/ResourceLocation;"),
        require = 0
    )
    private ResourceLocation arsnspells$scopeWheelIcon(AbstractSpell spell, Operation<ResourceLocation> original) {
        String slot = arsnspells$activeOptionSlot;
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
