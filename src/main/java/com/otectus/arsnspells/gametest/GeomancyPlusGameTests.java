package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.compat.IronsSchoolAttributes;
import com.otectus.arsnspells.glyph.catalog.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistration;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.behavior.GlyphBehavior;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import com.otectus.arsnspells.network.GlyphPressActionPayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Dedicated NeoForge 1.21.1 survival-acceptance GameTests for GTBC's Geomancy Plus ({@code gtbcs_geomancy_plus}).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class GeomancyPlusGameTests {
    static final String MODID = "gtbcs_geomancy_plus";
    private static final String BATCH = "ans_geomancy_plus";

    private GeomancyPlusGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().entry(id("dripstone_bolt")) == null) {
            helper.fail("GTBC's Geomancy Plus is loaded, but bundled catalog gtbcs_geomancy_plus did not activate "
                + "(check ars_n_spells/bundled_catalogs/gtbcs_geomancy_plus.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistration.effect(new ImportedGlyphKey(id(spell), level));
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void geomancyLoaded_geoSchoolSurvivalScrollPressAndCast(GameTestHelper helper) {
        if (skip(helper)) return;
        var geoPow = IronsSchoolAttributes.power("gtbcs_geomancy_plus:geo");
        var geoRes = IronsSchoolAttributes.resistance("gtbcs_geomancy_plus:geo");
        helper.assertTrue(geoPow != null && geoRes != null, "Geo school power and resistance attributes resolve");

        ServerPlayer player = CastReviewGameTests.caster(helper, "geo_cast");
        GlyphPressBlockEntity press = GlyphPressGameTests.press(helper);
        ImportedGlyphKey boltKey = new ImportedGlyphKey(id("dripstone_bolt"), 2);
        GlyphPressGameTests.load(press, IronGlyphBridges.get().scrollStack(id("dripstone_bolt"), 2), 1,
            GlyphBehavior.current().variant(boltKey).pressGems());
        GlyphPressGameTests.fillSource(press, 6000);
        var plan = press.plan(player);
        helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.OK, "Dripstone Bolt II plans cleanly: " + plan.reason());
        GlyphPressGameTests.request(player, GlyphPressGameTests.open(player, press), GlyphPressActionPayload.ACTION_INSCRIBE);

        Pig boltTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 3.8));
        float boltStart = boltTarget.getHealth();
        MobEffect tremorStep = BuiltInRegistries.MOB_EFFECT.get(id("tremor_step_effect"));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT)
                .is(ImportedGlyphRegistration.effect(boltKey).getGlyph()), "Dripstone Bolt II glyph crafts"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player);
                helper.assertTrue(cap.knowsGlyph(glyph("dripstone_bolt", 2)), "player learns Dripstone Bolt II");

                player.moveTo(boltTarget.position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(player, boltTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("dripstone_bolt", 2)));
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodSelf.INSTANCE, glyph("tremor_step", 1)));
            })
            .thenExecuteAfter(25, () -> {
                helper.assertTrue(boltTarget.getHealth() < boltStart, "Dripstone Bolt II hits touched target: " + boltTarget.getHealth());
                if (tremorStep != null) {
                    var holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(tremorStep);
                    helper.assertTrue(player.hasEffect(holder), "Tremor Step buffs caster");
                }
            })
            .thenSucceed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 200)
    public static void geomancyLoaded_specialSpellsAndOwnership(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastReviewGameTests.caster(helper, "geo_boulder");
        Pig target = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 3.5));
        float startHp = target.getHealth();
        player.moveTo(target.position().subtract(1.8, 0.0, 0.0));
        ImportedGlyphGameTests.aim(player, target.getBoundingBox().getCenter());
        ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("eroding_boulder", 1)));
        helper.succeedWhen(() -> helper.assertTrue(target.getHealth() < startHp
            || !helper.getLevel().getEntities((Entity) null, target.getBoundingBox().inflate(6.0),
            e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals(MODID)).isEmpty(),
            "charged Eroding Boulder spawns/hits target"));
    }
}
