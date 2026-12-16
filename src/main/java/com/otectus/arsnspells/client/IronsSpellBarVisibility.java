package com.otectus.arsnspells.client;

import com.hollingsworth.arsnouveau.client.gui.book.GuiSpellBook;
import com.hollingsworth.arsnouveau.client.gui.book.InfinityGuiSpellBook;
import com.hollingsworth.arsnouveau.client.gui.radial_menu.GuiRadialMenu;
import com.hollingsworth.arsnouveau.common.items.SpellBook;
import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.client.glyph.GlyphLibraryScreen;
import com.otectus.arsnspells.client.glyph.PersonalDisplayScreen;
import com.otectus.arsnspells.config.AnsClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps Iron's spell bar out of Ars Nouveau's spell book screens (personal option
 * {@code hide_irons_spell_bar_in_ars_books}).
 *
 * <p>Iron's draws its spell bar, the spells of the Iron's spellbook worn in the Curios spellbook
 * slot, as a HUD layer, and Minecraft draws the HUD underneath every open screen. So the spells of
 * a worn Iron's book stayed on screen beside the Ars spell book editor, its glyph library and its
 * radial menu, where nothing on them can be used, and no personal display mode could remove them:
 * those modes govern only converted (imported) Iron's glyphs. This handler cancels that one Iron's
 * layer while such a screen is open and nothing else: not the wheel, the cast bar, the mana bar,
 * nor the bar once the screen is closed, and it never touches spell data or selection.
 */
@Mod.EventBusSubscriber(modid = ArsNSpells.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class IronsSpellBarVisibility {
    /** Iron's registers its spell bar overlay as {@code irons_spellbooks:spell_bar}. */
    static final String IRONS_NAMESPACE = "irons_spellbooks";
    static final String SPELL_BAR_PATH = "spell_bar";
    private static long hiddenFrames;

    /** Which kind of screen is open, as far as this rule cares. */
    public enum Surface { NONE, ARS_BOOK, OTHER }

    private IronsSpellBarVisibility() {}

    /** Pure rule: hide only Iron's spell bar, only over an Ars spell book screen, only when the player wants it. */
    public static boolean hides(boolean option, String overlayNamespace, String overlayPath, Surface surface) {
        return option && surface == Surface.ARS_BOOK && isSpellBar(overlayNamespace, overlayPath);
    }

    static boolean isSpellBar(String namespace, String path) {
        return IRONS_NAMESPACE.equals(namespace) && SPELL_BAR_PATH.equals(path);
    }

    /** How many overlay frames this client has hidden; read by the opt-in visibility probe. */
    public static long hiddenFrames() { return hiddenFrames; }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderOverlay(RenderGuiOverlayEvent.Pre event) {
        ResourceLocation id = event.getOverlay().id();
        // Every other overlay returns here, before any config or screen read.
        if (!isSpellBar(id.getNamespace(), id.getPath())) return;
        Minecraft mc = Minecraft.getInstance();
        if (hides(AnsClientConfig.hideIronsSpellBarInArsBooks(), id.getNamespace(), id.getPath(), surface(mc.screen, mc.player))) {
            event.setCanceled(true);
            hiddenFrames++;
        }
    }

    /** Ars's two spell book editors (and any subclass), ANS's library over them, and the book's radial menu. */
    public static boolean hasArsSpellBook(Player player) {
        if (player == null) return false;
        return player.getMainHandItem().getItem() instanceof SpellBook
            || player.getOffhandItem().getItem() instanceof SpellBook
            || com.otectus.arsnspells.compat.curios.CuriosAccess.hasEquippedArsSpellBook(player);
    }

    public static Surface surface(Screen screen, Player player) {
        if (screen == null) return Surface.NONE;
        if (screen instanceof GuiSpellBook || screen instanceof InfinityGuiSpellBook || screen instanceof GlyphLibraryScreen)
            return Surface.ARS_BOOK;
        if (screen instanceof PersonalDisplayScreen personal && personal.overSpellBook()) return Surface.ARS_BOOK;
        if (screen instanceof GuiRadialMenu<?>)
            return surface(screen, hasArsSpellBook(player));
        return Surface.OTHER;
    }

    static Surface surface(Screen screen, boolean hasArsSpellBook) {
        if (screen == null) return Surface.NONE;
        if (screen instanceof GuiSpellBook || screen instanceof InfinityGuiSpellBook || screen instanceof GlyphLibraryScreen)
            return Surface.ARS_BOOK;
        if (screen instanceof PersonalDisplayScreen personal && personal.overSpellBook()) return Surface.ARS_BOOK;
        if (screen instanceof GuiRadialMenu<?>)
            return radialMenuSurface(hasArsSpellBook);
        return Surface.OTHER;
    }

    static Surface radialMenuSurface(boolean hasArsSpellBook) {
        return hasArsSpellBook ? Surface.ARS_BOOK : Surface.OTHER;
    }
}
