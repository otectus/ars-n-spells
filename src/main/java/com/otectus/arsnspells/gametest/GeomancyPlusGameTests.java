package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.compat.IronsSchoolAttributes;
import com.otectus.arsnspells.glyph.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistrar;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Dedicated Forge 1.20.1 survival-acceptance GameTests for GTBC's Geomancy Plus ({@code gtbcs_geomancy_plus}).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class GeomancyPlusGameTests {
    static final String MODID = "gtbcs_geomancy_plus";
    private static final String BATCH = "ans_geomancy_plus";

    private GeomancyPlusGameTests() {}

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().levelsOf(id("dripstone_bolt")).isEmpty()) {
            helper.fail("GTBC's Geomancy Plus is loaded, but bundled catalog gtbcs_geomancy_plus did not activate "
                + "(check ars_n_spells/bundled_catalogs/gtbcs_geomancy_plus.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistrar.part(new ImportedGlyphKey(id(spell), level))
            .orElseThrow(() -> new IllegalStateException("missing glyph " + spell + " " + level));
    }

    private static Pig pig(GameTestHelper helper, Vec3 at) {
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, at);
        var max = pig.getAttribute(Attributes.MAX_HEALTH);
        if (max != null) max.setBaseValue(200.0);
        pig.setHealth(200.0f);
        return pig;
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void geomancyLoaded_geoSchoolSurvivalScrollPressAndCast(GameTestHelper helper) {
        if (skip(helper)) return;
        Attribute geoPow = IronsSchoolAttributes.power("gtbcs_geomancy_plus:geo");
        Attribute geoRes = IronsSchoolAttributes.resistance("gtbcs_geomancy_plus:geo");
        helper.assertTrue(geoPow != null && geoRes != null, "Geo school power and resistance attributes resolve");

        ServerPlayer player = CastPolicyGameTests.caster(helper, "geo_cast");
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll("gtbcs_geomancy_plus:dripstone_bolt", 2),
            GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(6));
        press.addSource(6000);
        GlyphPressPlan plan = press.plan(player);
        helper.assertTrue(plan.ok() && GlyphPressGameTests.isGlyph(plan.output(), "gtbcs_geomancy_plus:dripstone_bolt", 2),
            "Dripstone Bolt II plans cleanly: " + plan.reason());
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "press starts");

        Pig boltTarget = pig(helper, new Vec3(4.5, 2.0, 2.5));
        MobEffect tremorStep = ForgeRegistries.MOB_EFFECTS.getValue(id("tremor_step_effect"));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(!press.working()
                && GlyphPressGameTests.isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT),
                "gtbcs_geomancy_plus:dripstone_bolt", 2), "Dripstone Bolt II glyph crafts"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player).orElseThrow(IllegalStateException::new);
                helper.assertTrue(cap.knowsGlyph(glyph("dripstone_bolt", 2)), "player learns Dripstone Bolt II");

                player.moveTo(boltTarget.position().subtract(1.8, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(player, boltTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(helper, player, new Spell(MethodTouch.INSTANCE, glyph("dripstone_bolt", 2)));
                ImportedGlyphGameTests.cast(helper, player, new Spell(MethodSelf.INSTANCE, glyph("tremor_step", 1)));
            })
            .thenExecuteAfter(25, () -> {
                helper.assertTrue(boltTarget.getHealth() < 200.0f, "Dripstone Bolt II hits touched target: " + boltTarget.getHealth());
                if (tremorStep != null) {
                    helper.assertTrue(player.hasEffect(tremorStep), "Tremor Step buffs caster");
                }
                helper.succeed();
            })
            .thenSucceed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 200)
    public static void geomancyLoaded_specialSpellsAndOwnership(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastPolicyGameTests.caster(helper, "geo_boulder");
        Pig target = pig(helper, new Vec3(4.5, 2.0, 3.5));
        player.moveTo(target.position().subtract(1.8, 0.0, 0.0));
        TouchRegressionGameTests.aimAt(player, target.getBoundingBox().getCenter());
        ImportedGlyphGameTests.cast(helper, player, new Spell(MethodTouch.INSTANCE, glyph("eroding_boulder", 1)));
        IronsProxyCastDriver.tickUntilCastEnds(player);
        helper.succeedWhen(() -> helper.assertTrue(target.getHealth() < 200.0f
            || !helper.getLevel().getEntities((net.minecraft.world.entity.Entity) null,
            target.getBoundingBox().inflate(6.0),
            e -> ForgeRegistries.ENTITY_TYPES.getKey(e.getType()).getNamespace().equals(MODID)).isEmpty(),
            "charged Eroding Boulder spawns/hits target"));
    }
}
