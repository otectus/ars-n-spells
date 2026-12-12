package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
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
 * Dedicated Forge 1.20.1 survival-acceptance GameTests for Alshanex's Familiars ({@code alshanex_familiars}).
 * Verifies restricted familiar spells register zero glyphs / refuse at Press, and Forge Sound spells work.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class AlshanexFamiliarsGameTests {
    static final String MODID = "alshanex_familiars";
    private static final String BATCH = "ans_alshanex_familiars";

    private AlshanexFamiliarsGameTests() {}

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().restricted(id("fire_fist")).isEmpty()) {
            helper.fail("Alshanex's Familiars is loaded, but bundled catalog alshanex_familiars did not activate "
                + "(check ars_n_spells/bundled_catalogs/alshanex_familiars.json and config/ars_n_spells/bundled_catalogs.json)");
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
    public static void alshanexLoaded_catalogRestrictionsAndSoundFlow(GameTestHelper helper) {
        if (skip(helper)) return;
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.get();
        helper.assertTrue(IronsSchoolAttributes.power("familiarslib:sound") != null, "Sound school attribute resolves");

        GlyphPressBlockEntity restrictPress = GlyphPressGameTests.place(helper);
        GlyphPressGameTests.load(helper, restrictPress, GlyphPressGameTests.scroll("alshanex_familiars:fire_fist", 1),
            GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(10));
        restrictPress.addSource(10000);
        for (String restricted : List.of("end_mayhem", "fire_fist", "ice_age", "ice_chamber", "megido", "summon_shadows")) {
            ResourceLocation spellId = id(restricted);
            helper.assertTrue(catalog.levelsOf(spellId).isEmpty(), restricted + " registers zero player glyphs");
            helper.assertTrue(catalog.restricted(spellId).isPresent(), restricted + " is marked restricted");
            ServerPlayer player = GlyphPressGameTests.player(helper, "alsh_rest_" + restricted);
            restrictPress.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, GlyphPressGameTests.scroll(spellId.toString(), 1));
            GlyphPressPlan plan = restrictPress.plan(player);
            helper.assertTrue(!plan.ok() && plan.reason() == GlyphPressPlan.Reason.RESTRICTED_UPSTREAM,
                restricted + " scroll refuses with RESTRICTED_UPSTREAM, got " + plan.reason());
        }

        // Survival flow on sound spell music_bolt + owned bird summon
        ServerPlayer player = CastPolicyGameTests.caster(helper, "alsh_sound");
        ServerPlayer birdPlayer = CastPolicyGameTests.caster(helper, "alsh_bird");
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper, new net.minecraft.core.BlockPos(3, 2, 1));
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll("alshanex_familiars:music_bolt", 1),
            GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(4));
        press.addSource(6000);
        GlyphPressPlan plan = press.plan(player);
        helper.assertTrue(plan.ok() && GlyphPressGameTests.isGlyph(plan.output(), "alshanex_familiars:music_bolt", 1),
            "Music Bolt I plans cleanly: " + plan.reason());
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "press starts");

        Pig pig = pig(helper, new Vec3(4.2, 2.0, 2.5));
        Vec3 birdSpot = helper.absoluteVec(new Vec3(3.5, 2.0, 3.8));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(!press.working()
                && GlyphPressGameTests.isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT),
                "alshanex_familiars:music_bolt", 1), "Music Bolt I crafted"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player).orElseThrow(IllegalStateException::new);
                helper.assertTrue(cap.knowsGlyph(glyph("music_bolt", 1)), "player learns Music Bolt I");

                player.moveTo(pig.position().subtract(1.8, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(player, pig.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(helper, player, new Spell(MethodTouch.INSTANCE, glyph("music_bolt", 1)));
                birdPlayer.moveTo(birdSpot.subtract(1.5, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(birdPlayer, birdSpot.subtract(0.0, 0.2, 0.0));
                ImportedGlyphGameTests.cast(helper, birdPlayer, new Spell(MethodTouch.INSTANCE, glyph("birds_spell", 1)));
                IronsProxyCastDriver.tickUntilCastEnds(birdPlayer);

                AABB birdBox = new AABB(birdSpot, birdSpot).inflate(8.0);
                List<Mob> birds = helper.getLevel().getEntitiesOfClass(Mob.class,
                    birdBox,
                    m -> "alshanex_familiars:blue_bird".equals(ForgeRegistries.ENTITY_TYPES.getKey(m.getType()).toString()));
                helper.assertTrue(!birds.isEmpty(), "Birds Spell summons Blue Bird allies");
                helper.assertTrue(birds.stream().allMatch(b -> b.getTarget() != birdPlayer), "summoned Blue Birds never target caster");
                helper.assertTrue(IronsGlyphTestSupport.summonsOwnedBy(birdPlayer, birdBox) > 0,
                    "Birds Spell registers Blue Bird ownership in SummonManager");
                birds.forEach(Mob::discard);
            })
            .thenExecuteAfter(25, () -> {
                helper.assertTrue(pig.getHealth() < 200.0f, "Music Bolt I damaged pig: " + pig.getHealth());
                helper.succeed();
            })
            .thenSucceed();
    }
}
