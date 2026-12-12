package com.otectus.arsnspells.client.glyph;

import net.minecraft.world.item.ItemStack;

/** Lets Ars Nouveau's ingredient widget defer its displayed stack to the book's tooltip pass. */
public interface GlyphIngredientTooltipHost {
    void ans$queueIngredientTooltip(ItemStack stack);
}
