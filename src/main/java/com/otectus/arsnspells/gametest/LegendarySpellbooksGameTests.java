package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.casting.PaymentTimeline;
import com.otectus.arsnspells.compat.IronsSchoolAttributes;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistration;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.behavior.GlyphBehavior;
import com.otectus.arsnspells.glyph.catalog.CatalogEntry;
import com.otectus.arsnspells.glyph.catalog.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import com.otectus.arsnspells.network.GlyphPressActionPayload;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Dedicated NeoForge 1.21.1 survival-acceptance GameTests for Legendary Spellbooks (0.4.0).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class LegendarySpellbooksGameTests {
    static final String MODID = "legendary_spellbooks";
    private static final String BATCH = "ans_legendary_spellbooks";

    private LegendarySpellbooksGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().entry(id("annihilation_arrow")) == null) {
            helper.fail("Legendary Spellbooks is loaded, but bundled catalog legendary_spellbooks did not activate "
                + "(check ars_n_spells/bundled_catalogs/legendary_spellbooks.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistration.effect(new ImportedGlyphKey(id(spell), level));
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void legendaryLoaded_catalogVerdictAndSchoolsMatch(GameTestHelper helper) {
        if (skip(helper)) return;
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.get();
        helper.assertTrue(IronsSchoolAttributes.power("legendary_spellbooks:annihilation") != null,
            "annihilation power attribute resolves");
        helper.assertTrue(IronsSchoolAttributes.resistance("legendary_spellbooks:annihilation") != null,
            "annihilation resistance attribute resolves");

        long supportedCount = catalog.entries().stream()
            .filter(entry -> MODID.equals(entry.spellId().getNamespace()) && entry.executable())
            .count();
        helper.assertTrue(supportedCount == 29, "expected 29 executable Legendary Spellbooks spells, got " + supportedCount);

        CatalogEntry arrow = catalog.entry(id("annihilation_arrow"));
        helper.assertTrue(arrow != null && arrow.executable() && arrow.school().equals(id("annihilation")),
            "annihilation_arrow is annihilation and executable");
        CatalogEntry flameEater = catalog.entry(id("flame_eater"));
        helper.assertTrue(flameEater != null && flameEater.executable()
            && flameEater.school().toString().equals("irons_spellbooks:fire"),
            "flame_eater is fire and executable");
        CatalogEntry tornado = catalog.entry(id("tornado"));
        helper.assertTrue(tornado != null && tornado.executable()
            && tornado.school().toString().equals("irons_spellbooks:lightning"),
            "tornado is lightning and executable");
        CatalogEntry fossilized = catalog.entry(id("fossilized_fury"));
        helper.assertTrue(fossilized != null && fossilized.executable()
            && fossilized.school().toString().equals("irons_spellbooks:nature"),
            "fossilized_fury is nature and executable");

        ResourceLocation geyser = id("annihilation_geyser");
        helper.assertTrue(catalog.entry(geyser) == null, "annihilation_geyser registers zero player glyphs");
        helper.assertTrue(catalog.restricted(geyser) != null, "annihilation_geyser is marked restricted");
        GlyphPressBlockEntity restrictPress = GlyphPressGameTests.press(helper);
        GlyphPressGameTests.load(restrictPress, IronGlyphBridges.get().scrollStack(geyser, 1), 1, 10);
        GlyphPressGameTests.fillSource(restrictPress, 10000);
        ServerPlayer player = GlyphPressGameTests.player(helper, "leg_rest_geyser");
        var plan = restrictPress.plan(player);
        helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.RESTRICTED_UPSTREAM,
            "annihilation_geyser scroll must refuse with RESTRICTED_UPSTREAM, got " + plan.reason());
        GlyphPressGameTests.clear(restrictPress);
        helper.succeed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 400)
    public static void legendaryLoaded_annihilationPressLearnAndCast(GameTestHelper helper) {
        if (skip(helper)) return;
        GlyphPressBlockEntity press = GlyphPressGameTests.press(helper);
        ServerPlayer player = CastReviewGameTests.caster(helper, "leg_survival");
        ImportedGlyphKey arrowKey = new ImportedGlyphKey(id("annihilation_arrow"), 1);
        GlyphPressGameTests.load(press, IronGlyphBridges.get().scrollStack(id("annihilation_arrow"), 1), 1,
            GlyphBehavior.current().variant(arrowKey).pressGems());
        GlyphPressGameTests.fillSource(press, 8000);
        var plan = press.plan(player);
        helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.OK,
            "Annihilation Arrow I plans cleanly, got " + plan.reason());
        GlyphPressGameTests.request(player, GlyphPressGameTests.open(player, press), GlyphPressActionPayload.ACTION_INSCRIBE);

        Pig target = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 2.5));
        target.setNoAi(true);
        float startHp = target.getHealth();

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT)
                .is(ImportedGlyphRegistration.effect(arrowKey).getGlyph()), "Annihilation Arrow I glyph completes"))
            .thenExecute(() -> {
                ItemStack glyphStack = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, glyphStack);
                glyphStack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player);
                ImportedIronEffect arrow = glyph("annihilation_arrow", 1);
                helper.assertTrue(cap.knowsGlyph(arrow), "player learns Annihilation Arrow I");

                PaymentTimeline.clear(player.getUUID());
                player.moveTo(target.position().subtract(2.2, 0.0, 0.0));
                ImportedGlyphGameTests.aim(player, target.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, arrow));
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodSelf.INSTANCE, glyph("glacier_eruption", 1)));
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodSelf.INSTANCE, glyph("cloud_rail", 1)));
            })
            .thenExecuteAfter(60, () -> {
                helper.assertTrue(target.getHealth() < startHp,
                    "Legendary Spellbooks glyph damages target pig: hp=" + target.getHealth() + " start=" + startHp);
                helper.assertTrue(PaymentTimeline.entries(player.getUUID()).stream()
                    .filter(e -> e.kind() == PaymentTimeline.Kind.COMMIT).count() >= 3,
                    "all three Legendary Spellbooks glyphs commit payment cleanly");
            })
            .thenSucceed();
    }
}
