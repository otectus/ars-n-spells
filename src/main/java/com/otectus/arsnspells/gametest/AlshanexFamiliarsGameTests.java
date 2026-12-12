package com.otectus.arsnspells.gametest;

import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.glyph.catalog.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Dedicated NeoForge 1.21.1 acceptance GameTests for Alshanex's Familiars v5.1 ({@code alshanex_familiars}).
 * Every spell in v5.1 is upstream-restricted (familiar-only or FamiliarSpellbook-only) and registers zero player glyphs.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class AlshanexFamiliarsGameTests {
    static final String MODID = "alshanex_familiars";
    private static final String BATCH = "ans_alshanex_familiars";

    private AlshanexFamiliarsGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().restricted(id("switcheroo")) == null) {
            helper.fail("Alshanex's Familiars is loaded, but bundled catalog alshanex_familiars did not activate "
                + "(check ars_n_spells/bundled_catalogs/alshanex_familiars.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void alshanexLoaded_catalogRestrictionsAndSoundFlow(GameTestHelper helper) {
        if (skip(helper)) return;
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.get();
        GlyphPressBlockEntity press = GlyphPressGameTests.press(helper);
        GlyphPressGameTests.load(press, IronGlyphBridges.get().scrollStack(id("switcheroo"), 1), 1, 10);
        GlyphPressGameTests.fillSource(press, 10000);
        for (String restricted : List.of("end_mayhem", "fire_fist", "ice_age", "ice_chamber", "megido", "summon_shadows", "switcheroo")) {
            ResourceLocation spellId = id(restricted);
            helper.assertTrue(catalog.entry(spellId) == null, restricted + " registers zero player glyphs");
            helper.assertTrue(catalog.restricted(spellId) != null, restricted + " is marked restricted");
            ServerPlayer player = GlyphPressGameTests.player(helper, "alsh_rest_" + restricted);
            press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, IronGlyphBridges.get().scrollStack(spellId, 1));
            var plan = press.plan(player);
            helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.RESTRICTED_UPSTREAM,
                restricted + " scroll refuses with RESTRICTED_UPSTREAM, got " + plan.reason());
        }
        helper.succeed();
    }
}
