package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * Dedicated Forge 1.20.1 survival-acceptance GameTests for Illage and Spellage ({@code ias_spellbooks}).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class IllageAndSpellageGameTests {
    static final String MODID = "ias_spellbooks";
    private static final String BATCH = "ans_ias_spellbooks";

    private IllageAndSpellageGameTests() {}

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().levelsOf(id("handemic")).isEmpty()) {
            helper.fail("Illage and Spellage is loaded, but bundled catalog ias_spellbooks did not activate "
                + "(check ars_n_spells/bundled_catalogs/ias_spellbooks.json and config/ars_n_spells/bundled_catalogs.json)");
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
    public static void iasLoaded_survivalScrollPressLearnAndCastEffects(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastPolicyGameTests.caster(helper, "ias_cast");
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);

        // Press venomous_reborn scroll cleanly in survival (enforces requires_learning gate first)
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll("ias_spellbooks:venomous_reborn", 1),
            GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(10));
        press.addSource(10000);
        GlyphPressPlan unlearnedPlan = press.plan(player);
        helper.assertTrue(!unlearnedPlan.ok() && unlearnedPlan.reason() == GlyphPressPlan.Reason.REQUIRES_LEARNING,
            "Venomous Reborn requires learning before inscription: " + unlearnedPlan.reason());
        IronsGlyphTestSupport.learn(player, "ias_spellbooks:venomous_reborn");
        GlyphPressPlan plan = press.plan(player);
        helper.assertTrue(plan.ok() && GlyphPressGameTests.isGlyph(plan.output(), "ias_spellbooks:venomous_reborn", 1),
            "Venomous Reborn I plans cleanly after learning: " + plan.reason());
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "press starts");

        ServerPlayer handCaster = CastPolicyGameTests.caster(helper, "ias_hand");
        ServerPlayer hordeCaster = CastPolicyGameTests.caster(helper, "ias_horde");
        ServerPlayer snackCaster = CastPolicyGameTests.caster(helper, "ias_snack");
        Pig target = pig(helper, new Vec3(4.5, 2.0, 2.5));
        Vec3 summonSpot = helper.absoluteVec(new Vec3(3.5, 2.0, 4.5));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(!press.working()
                && GlyphPressGameTests.isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT),
                "ias_spellbooks:venomous_reborn", 1), "Venomous Reborn I glyph crafted"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player).orElseThrow(IllegalStateException::new);
                helper.assertTrue(cap.knowsGlyph(glyph("venomous_reborn", 1)), "player learns Venomous Reborn I");

                // Cast owned summon at spot & aimed attack at pig (tick each LONG cast sequentially)
                handCaster.moveTo(summonSpot.subtract(1.5, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(handCaster, summonSpot.subtract(0.0, 0.2, 0.0));
                ImportedGlyphGameTests.cast(helper, handCaster, new Spell(MethodTouch.INSTANCE, glyph("handemic", 1)));
                IronsProxyCastDriver.tickUntilCastEnds(handCaster);

                hordeCaster.moveTo(target.position().subtract(1.8, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(hordeCaster, target.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(helper, hordeCaster, new Spell(MethodTouch.INSTANCE, glyph("hellish_horde", 1)));
                IronsProxyCastDriver.tickUntilCastEnds(hordeCaster);

                ImportedGlyphGameTests.cast(helper, snackCaster, new Spell(MethodSelf.INSTANCE, glyph("snack_attack", 1)));
                IronsProxyCastDriver.tickUntilCastEnds(snackCaster);
            })
            .thenExecuteAfter(120, () -> {
                List<Mob> hands = helper.getLevel().getEntitiesOfClass(Mob.class,
                    new AABB(handCaster.blockPosition()).inflate(10.0),
                    m -> "ias_spellbooks:summoned_spirit_hand".equals(ForgeRegistries.ENTITY_TYPES.getKey(m.getType()).toString()));
                helper.assertTrue(!hands.isEmpty(), "Handemic spawned Summoned Spirit Hand");
                helper.assertTrue(hands.stream().allMatch(h -> h.getTarget() != handCaster), "Spirit Hand never targets caster");
                helper.assertTrue(target.getHealth() < 200.0f
                    || !helper.getLevel().getEntities((Entity) null, target.getBoundingBox().inflate(8.0),
                    e -> {
                        var k = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
                        return k.getNamespace().equals("illageandspillage") || k.getNamespace().equals(MODID);
                    }).isEmpty(),
                    "Hellish Horde attacked/spawned spirits near target");
                hands.forEach(Mob::discard);
                helper.succeed();
            })
            .thenSucceed();
    }
}
