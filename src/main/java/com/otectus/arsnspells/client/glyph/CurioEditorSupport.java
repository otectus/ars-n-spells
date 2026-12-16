package com.otectus.arsnspells.client.glyph;

import com.otectus.arsnspells.compat.curios.CuriosAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Curios-equipped Ars spellbook detection and ownership helpers for the 1.21.1 Glyph Library
 * editor host.
 */
public final class CurioEditorSupport {
    public static final String ARS_SPELLBOOK_SCREEN_CLASS =
        "com.hollingsworth.arsnouveau.client.gui.book.GuiSpellBook";
    public static final String CURIO_SPELLBOOK_SCREEN_CLASS =
        "com.codex.arscuriospellbook.client.CurioSpellBookScreen";

    private CurioEditorSupport() {}

    public static boolean isCurioSpellBookEditorClass(String className) {
        return CURIO_SPELLBOOK_SCREEN_CLASS.equals(className);
    }

    public static boolean isSupportedEditorClass(String className) {
        return ARS_SPELLBOOK_SCREEN_CLASS.equals(className)
            || isCurioSpellBookEditorClass(className);
    }

    public static boolean matchesLiveCurio(ItemStack worn, ItemStack sessionIdentity, ItemStack currentScreenBook) {
        if (worn == null || worn.isEmpty()) {
            return false;
        }
        boolean matchesSession = sessionIdentity != null
            && !sessionIdentity.isEmpty()
            && ItemStack.matches(worn, sessionIdentity);
        boolean matchesScreen = currentScreenBook != null
            && !currentScreenBook.isEmpty()
            && ItemStack.matches(worn, currentScreenBook);
        return matchesSession || matchesScreen;
    }

    public static ItemStack advanceCurioIdentityIfSynced(
            Player player,
            String slotId,
            int slotIndex,
            ItemStack sessionIdentity,
            ItemStack currentScreenBook) {
        if (player == null || slotId == null || slotIndex < 0
                || currentScreenBook == null || currentScreenBook.isEmpty()) {
            return sessionIdentity;
        }
        if (sessionIdentity != null && ItemStack.matches(currentScreenBook, sessionIdentity)) {
            return sessionIdentity;
        }
        ItemStack worn = CuriosAccess.getCurioStack(player, slotId, slotIndex);
        if (!worn.isEmpty() && ItemStack.matches(worn, currentScreenBook)) {
            return currentScreenBook.copy();
        }
        return sessionIdentity;
    }
}
