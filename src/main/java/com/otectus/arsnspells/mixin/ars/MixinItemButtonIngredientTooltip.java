package com.otectus.arsnspells.mixin.ars;

import com.hollingsworth.arsnouveau.client.gui.book.GlyphUnlockMenu;
import com.hollingsworth.arsnouveau.client.gui.buttons.ItemButton;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.otectus.arsnspells.client.glyph.GlyphIngredientTooltipHost;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ItemButton.class, remap = false)
public abstract class MixinItemButtonIngredientTooltip {
    @Shadow public GlyphUnlockMenu parent;

    @ModifyExpressionValue(method = {"render", "m_88315_"}, at = @At(value = "INVOKE",
        target = "Lcom/hollingsworth/arsnouveau/client/gui/GuiUtils;isMouseInRelativeRange(IIIIII)Z"))
    private boolean ans$deferIngredientTooltip(boolean hovered, @Local ItemStack stack) {
        if (hovered && parent instanceof GlyphIngredientTooltipHost host) {
            // Keep the exact alternative already chosen for the icon. Render it as an item
            // tooltip after the recipe widgets, with the screen's bounds and stack context.
            host.ans$queueIngredientTooltip(stack);
            return false;
        }
        return hovered;
    }
}
