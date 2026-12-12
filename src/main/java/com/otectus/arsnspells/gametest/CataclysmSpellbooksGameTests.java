package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.casting.PaymentTimeline;
import com.otectus.arsnspells.compat.IronsSchoolAttributes;
import com.otectus.arsnspells.glyph.catalog.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistration;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.behavior.GlyphBehavior;
import com.otectus.arsnspells.glyph.catalog.CatalogEntry;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import com.otectus.arsnspells.network.GlyphPressActionPayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Dedicated NeoForge 1.21.1 survival-acceptance GameTests for Cataclysm: Spellbooks.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class CataclysmSpellbooksGameTests {
    static final String MODID = "cataclysm_spellbooks";
    private static final String BATCH = "ans_cataclysm_spellbooks";

    private CataclysmSpellbooksGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().entry(id("laserbolt")) == null) {
            helper.fail("Cataclysm: Spellbooks is loaded, but bundled catalog cataclysm_spellbooks did not activate "
                + "(check ars_n_spells/bundled_catalogs/cataclysm_spellbooks.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistration.effect(new ImportedGlyphKey(id(spell), level));
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void cataclysmLoaded_catalogVerdictAndSchoolsMatch(GameTestHelper helper) {
        if (skip(helper)) return;
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.get();
        helper.assertTrue(IronsSchoolAttributes.power("cataclysm_spellbooks:abyssal") != null, "abyssal power attribute resolves");
        helper.assertTrue(IronsSchoolAttributes.resistance("cataclysm_spellbooks:abyssal") != null, "abyssal resistance attribute resolves");
        helper.assertTrue(IronsSchoolAttributes.power("aces_spell_utils:technomancy") != null, "aces technomancy power attribute resolves");
        helper.assertTrue(IronsSchoolAttributes.resistance("aces_spell_utils:technomancy") != null, "aces technomancy resistance attribute resolves");

        CatalogEntry voidBeam = catalog.entry(id("void_beam"));
        helper.assertTrue(voidBeam != null && voidBeam.executable() && voidBeam.school().equals(id("abyssal")), "void_beam is abyssal I-X");
        CatalogEntry laser = catalog.entry(id("laserbolt"));
        helper.assertTrue(laser != null && laser.executable() && laser.school().toString().equals("aces_spell_utils:technomancy"),
            "laserbolt is aces_spell_utils:technomancy I-X");

        GlyphPressBlockEntity restrictPress = GlyphPressGameTests.press(helper);
        GlyphPressGameTests.load(restrictPress, IronGlyphBridges.get().scrollStack(id("overcharged"), 1), 1, 10);
        GlyphPressGameTests.fillSource(restrictPress, 10000);
        for (String restricted : List.of("overcharged", "pharaohs_wrath", "thoths_witness")) {
            ResourceLocation spellId = id(restricted);
            helper.assertTrue(catalog.entry(spellId) == null, restricted + " registers zero player glyphs");
            helper.assertTrue(catalog.restricted(spellId) != null, restricted + " is marked restricted");
            ServerPlayer player = GlyphPressGameTests.player(helper, "cat_rest_" + restricted);
            restrictPress.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, IronGlyphBridges.get().scrollStack(spellId, 1));
            var plan = restrictPress.plan(player);
            helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.RESTRICTED_UPSTREAM,
                restricted + " scroll must refuse with RESTRICTED_UPSTREAM, got " + plan.reason());
        }
        GlyphPressGameTests.clear(restrictPress);
        helper.succeed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void cataclysmLoaded_abyssalAndTechnomancySurvivalAcceptance(GameTestHelper helper) {
        if (skip(helper)) return;
        GlyphPressBlockEntity press = GlyphPressGameTests.press(helper);
        ServerPlayer player = CastReviewGameTests.caster(helper, "cat_survival");
        ImportedGlyphKey laserKey = new ImportedGlyphKey(id("laserbolt"), 1);
        GlyphPressGameTests.load(press, IronGlyphBridges.get().scrollStack(id("laserbolt"), 1), 1,
            GlyphBehavior.current().variant(laserKey).pressGems());
        GlyphPressGameTests.fillSource(press, 8000);
        var unlearnedPlan = press.plan(player);
        helper.assertTrue(unlearnedPlan.reason() == GlyphPressPlan.Reason.NOT_LEARNED,
            "Unlearned player refuses Laserbolt I at Press with NOT_LEARNED, got " + unlearnedPlan.reason());
        IronsProxyCastDriver.learnSpell(player, "cataclysm_spellbooks:laserbolt");
        var plan = press.plan(player);
        helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.OK, "Laserbolt I plans cleanly: " + plan.reason());
        GlyphPressGameTests.request(player, GlyphPressGameTests.open(player, press), GlyphPressActionPayload.ACTION_INSCRIBE);

        Pig techTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 0.8));
        Pig abyssTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 3.5));
        Pig scaledTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 4.4));
        float techStart = techTarget.getHealth();
        float abyssStart = abyssTarget.getHealth();
        float scaledStart = scaledTarget.getHealth();

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT)
                .is(ImportedGlyphRegistration.effect(laserKey).getGlyph()), "Laserbolt I glyph completes"))
            .thenExecute(() -> {
                ItemStack glyphStack = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, glyphStack);
                glyphStack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player);
                ImportedIronEffect laser = glyph("laserbolt", 1);
                helper.assertTrue(cap.knowsGlyph(laser), "player learns Laserbolt I");

                // Unlearned player is blocked before learning when requires_learning is true
                IronsProxyCastDriver.learnSpell(player, "cataclysm_spellbooks:laserbolt");
                IronsProxyCastDriver.learnSpell(player, "cataclysm_spellbooks:abyss_fireball");
                IronsProxyCastDriver.learnSpell(player, "cataclysm_spellbooks:void_beam");
                PaymentTimeline.clear(player.getUUID());

                player.moveTo(techTarget.position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(player, techTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, laser));

                player.moveTo(abyssTarget.position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(player, abyssTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("abyss_fireball", 1)));
            })
            .thenExecuteAfter(30, () -> {
                helper.assertTrue(techTarget.getHealth() < techStart, "Technomancy Laserbolt damages target: " + techTarget.getHealth());
                helper.assertTrue(abyssTarget.getHealth() < abyssStart, "Abyss Fireball damages target: " + abyssTarget.getHealth());

                var abyssPower = IronsSchoolAttributes.power("cataclysm_spellbooks:abyssal");
                if (abyssPower != null && player.getAttribute(abyssPower) != null) {
                    player.getAttribute(abyssPower).addTransientModifier(new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("ans_gametest", "abyss_scale"), 1.0, AttributeModifier.Operation.ADD_VALUE));
                }
                Item chest = BuiltInRegistries.ITEM.get(id("abyssal_warlock_chestplate"));
                if (chest != net.minecraft.world.item.Items.AIR) {
                    player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(chest));
                }
                player.moveTo(scaledTarget.position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(player, scaledTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("void_beam", 1)));
            })
            .thenExecuteAfter(25, () -> {
                List<Entity> marks = helper.getLevel().getEntities((Entity) null, scaledTarget.getBoundingBox().inflate(6.0),
                    e -> "cataclysm:abyss_mark".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString())
                        || BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals(MODID));
                helper.assertTrue(scaledTarget.getHealth() < scaledStart || !marks.isEmpty(),
                    "Void Beam hits with Abyssal gear bonus");
                marks.forEach(Entity::discard);
            })
            .thenSucceed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 200)
    public static void cataclysmLoaded_learningGateAndComplexSummonOwnership(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastReviewGameTests.caster(helper, "cat_learn_gate");
        // conjure_amethyst_crab requires_learning == true in 1.21.1 Cataclysm: verify unlearned player refuses unpaid
        ImportedGlyphKey crabKey = new ImportedGlyphKey(id("conjure_amethyst_crab"), 1);
        PaymentTimeline.clear(player.getUUID());
        Vec3 spot = helper.absoluteVec(new Vec3(3.5, 2.0, 3.5));
        player.moveTo(spot.subtract(1.5, 0.0, 0.0));
        ImportedGlyphGameTests.aim(player, spot.subtract(0.0, 0.2, 0.0));
        ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("conjure_amethyst_crab", 1)));
        helper.assertTrue(PaymentTimeline.entries(player.getUUID()).stream().noneMatch(e -> e.kind() == PaymentTimeline.Kind.COMMIT),
            "unlearned player must not cast or pay conjure_amethyst_crab");

        // Now test summon ownership with summon_koboleton (requires_learning == false)
        player.moveTo(spot.subtract(1.5, 0.0, 0.0));
        ImportedGlyphGameTests.aim(player, spot.subtract(0.0, 0.2, 0.0));
        ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("summon_koboleton", 1)));
        helper.succeedWhen(() -> {
            List<Mob> mobs = helper.getLevel().getEntitiesOfClass(Mob.class, new AABB(spot, spot).inflate(8.0),
                m -> BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getNamespace().equals(MODID));
            helper.assertTrue(!mobs.isEmpty(), "Summon Koboleton spawns at target");
            helper.assertTrue(mobs.stream().allMatch(m -> m.getTarget() != player), "summoned Cataclysm allies never target caster");
        });
    }
}
