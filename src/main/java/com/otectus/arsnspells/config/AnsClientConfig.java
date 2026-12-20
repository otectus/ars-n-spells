package com.otectus.arsnspells.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import java.util.List;

/** Local display only. Forge corrects invalid TOML values to the default and logs the correction. */
public final class AnsClientConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.ConfigValue<String> MODE;
    private static final ForgeConfigSpec.BooleanValue HIDE_IRONS_SPELL_BAR;
    /** The default of {@link #hideIronsSpellBarInArsBooks()}; also what the personal screen's Reset restores. */
    public static final boolean DEFAULT_HIDE_IRONS_SPELL_BAR = true;
    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("spellbook");
        MODE = builder.comment("How converted Iron's spells (imported Iron's glyphs) appear in your Ars spellbook.",
            "grouped: a library with one entry per spell; flat: individual available levels; hidden: hide imported browsing.",
            "Your learned glyphs, saved spells, and casting are preserved.",
            "This does not control the spells of an Iron's spellbook you wear or hold: see hide_irons_spell_bar_in_ars_books.")
            .defineInList("iron_glyph_display_mode", "grouped", List.of("grouped", "flat", "hidden"));
        HIDE_IRONS_SPELL_BAR = builder.comment(
                "Hide Iron's Spellbooks' spell bar (the row of spells from the Iron's spellbook you wear in the",
                "Curios spellbook slot) while an Ars Nouveau spell book editor, its glyph library, or its radial menu is open.",
                "Only this client's screen changes: Iron's spells, its spell wheel and its casting keys work exactly as before",
                "once the Ars screen closes. Everywhere else Iron's own spellBarDisplay client setting decides.")
            .define("hide_irons_spell_bar_in_ars_books", DEFAULT_HIDE_IRONS_SPELL_BAR);
        builder.pop();
        SPEC = builder.build();
    }
    private AnsClientConfig() {}

    public static DisplayMode mode() { return SPEC.isLoaded() ? DisplayMode.parse(MODE.get()) : DisplayMode.GROUPED; }
    public static void setMode(DisplayMode mode) {
        MODE.set(mode.id());
        MODE.save();
    }

    public static boolean hideIronsSpellBarInArsBooks() {
        return SPEC.isLoaded() ? HIDE_IRONS_SPELL_BAR.get() : DEFAULT_HIDE_IRONS_SPELL_BAR;
    }

    public static void setHideIronsSpellBarInArsBooks(boolean hide) {
        HIDE_IRONS_SPELL_BAR.set(hide);
        HIDE_IRONS_SPELL_BAR.save();
    }

    public static boolean isServerSpec(ModConfig config) {
        return config.getType() == ModConfig.Type.SERVER
            && (config.getSpec() == AnsConfig.SPEC || config.getSpec() == AnsConfig.MIGRATING_SPEC);
    }
}
