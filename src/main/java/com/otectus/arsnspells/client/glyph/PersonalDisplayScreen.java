package com.otectus.arsnspells.client.glyph;

import com.otectus.arsnspells.config.AnsClientConfig;
import com.otectus.arsnspells.config.DisplayMode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import static com.otectus.arsnspells.client.glyph.BrowserController.tr;

/**
 * A separate local draft, also usable before the player joins a world. It holds two independent
 * personal choices: how converted (imported) Iron's glyphs appear, and whether the spell bar of a
 * worn Iron's spellbook is drawn over Ars spell book screens.
 */
public final class PersonalDisplayScreen extends Screen {
    private final boolean overSpellBook;
    private DisplayMode original = AnsClientConfig.mode();
    private DisplayMode draft = original;
    private boolean originalSpellBar = AnsClientConfig.hideIronsSpellBarInArsBooks();
    private boolean draftSpellBar = originalSpellBar;
    private Button mode, spellBar;
    public PersonalDisplayScreen() { this(false); }
    /** @param overSpellBook opened from the glyph library, layered over an Ars spell book editor */
    public PersonalDisplayScreen(boolean overSpellBook) { super(tr("personal")); this.overSpellBook = overSpellBook; }
    public boolean overSpellBook() { return overSpellBook; }

    @Override protected void init() {
        int x = (width - panelWidth()) / 2 + 10, y = height / 2, w = panelWidth() - 20;
        mode = addRenderableWidget(Button.builder(label(), b -> {
            draft = DisplayMode.values()[(draft.ordinal() + 1) % DisplayMode.values().length];
            b.setMessage(label());
        }).bounds(x, y - 48, w, 20).tooltip(Tooltip.create(tr("exception"))).build());
        spellBar = addRenderableWidget(Button.builder(spellBarLabel(), b -> {
            draftSpellBar = !draftSpellBar;
            b.setMessage(spellBarLabel());
        }).bounds(x, y - 24, w, 20).tooltip(Tooltip.create(tr("spell_bar.tooltip"))).build());
        int third = (w - 4) / 3;
        addRenderableWidget(Button.builder(tr("reset"), b -> {
                draft = DisplayMode.GROUPED;
                draftSpellBar = AnsClientConfig.DEFAULT_HIDE_IRONS_SPELL_BAR;
                mode.setMessage(label());
                spellBar.setMessage(spellBarLabel());
            }).bounds(x, y + 62, third, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
            .bounds(x + third + 2, y + 62, third, 20).build());
        addRenderableWidget(Button.builder(tr("apply"), b -> {
                AnsClientConfig.setMode(draft);
                AnsClientConfig.setHideIronsSpellBarInArsBooks(draftSpellBar);
                onClose();
            }).bounds(x + third * 2 + 4, y + 62, w - third * 2 - 4, 20).build());
    }

    @Override public void tick() {
        // An external edit (the TOML file, another screen) replaces a value the player has not touched.
        DisplayMode current = AnsClientConfig.mode();
        if (current != original) {
            if (draft == original) { draft = current; mode.setMessage(label()); }
            original = current;
        }
        boolean currentSpellBar = AnsClientConfig.hideIronsSpellBarInArsBooks();
        if (currentSpellBar != originalSpellBar) {
            if (draftSpellBar == originalSpellBar) { draftSpellBar = currentSpellBar; spellBar.setMessage(spellBarLabel()); }
            originalSpellBar = currentSpellBar;
        }
    }
    private Component label() { return tr("mode_button", tr("mode." + draft.id())); }
    private Component spellBarLabel() { return tr("spell_bar", tr(draftSpellBar ? "spell_bar.hidden" : "spell_bar.shown")); }
    private int panelWidth() { return Math.min(330, width - 12); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { BrowserPlatform.pop(); }

    /** The underlying editor is already rendered by NeoForge's GUI layer stack. */
    @Override public void renderBackground(GuiGraphics graphics, int mx, int my, float frame) {}

    @Override public void render(GuiGraphics g, int mx, int my, float frame) {
        int w = panelWidth(), x = (width - w) / 2, y = height / 2;
        g.fill(0, 0, width, height, 0x77000000);
        GlyphLibraryScreen.paper(g, x, y - 80, w, 170);
        g.drawCenteredString(font, title, width / 2, y - 66, 0xFFF4E7BB);
        int lineY = y + 2;
        for (var line : font.split(tr("description"), w - 24)) {
            g.drawString(font, line, x + 12, lineY, 0xFF352819, false);
            lineY += font.lineHeight + 1;
        }
        for (var line : font.split(tr("exception"), w - 24)) {
            g.drawString(font, line, x + 12, lineY + 3, 0xFF4E3922, false);
            lineY += font.lineHeight + 1;
        }
        super.render(g, mx, my, frame);
    }
}
