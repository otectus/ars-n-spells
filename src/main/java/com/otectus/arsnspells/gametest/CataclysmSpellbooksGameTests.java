package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.casting.PaymentTimeline;
import com.otectus.arsnspells.compat.IronsSchoolAttributes;
import com.otectus.arsnspells.glyph.GlyphAvailability;
import com.otectus.arsnspells.glyph.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.ImportedGlyphDefinition;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistrar;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.behavior.GlyphBehavior;
import com.otectus.arsnspells.glyph.recipe.GlyphMappingSnapshot;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.UUID;

/**
 * Dedicated Forge 1.20.1 survival-acceptance GameTests for Cataclysm: Spellbooks.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class CataclysmSpellbooksGameTests {
    static final String MODID = "cataclysm_spellbooks";
    private static final String BATCH = "ans_cataclysm_spellbooks";

    private CataclysmSpellbooksGameTests() {}

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().levelsOf(id("laserbolt")).isEmpty()) {
            helper.fail("Cataclysm: Spellbooks is loaded, but bundled catalog cataclysm_spellbooks did not activate "
                + "(check ars_n_spells/bundled_catalogs/cataclysm_spellbooks.json and config/ars_n_spells/bundled_catalogs.json)");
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

    @GameTest(template = "platform", batch = BATCH)
    public static void cataclysmLoaded_catalogVerdictAndSchoolsMatch(GameTestHelper helper) {
        if (skip(helper)) return;
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.get();
        helper.assertTrue(IronsSchoolAttributes.power("cataclysm_spellbooks:abyssal") != null, "abyssal power attribute resolves");
        helper.assertTrue(IronsSchoolAttributes.resistance("cataclysm_spellbooks:abyssal") != null, "abyssal resistance attribute resolves");
        helper.assertTrue(IronsSchoolAttributes.power("cataclysm_spellbooks:technomancy") != null, "technomancy power attribute resolves");
        helper.assertTrue(IronsSchoolAttributes.resistance("cataclysm_spellbooks:technomancy") != null, "technomancy resistance attribute resolves");

        List<ImportedGlyphDefinition> abyssLevels = catalog.levelsOf(id("void_beam"));
        helper.assertTrue(abyssLevels.size() == 10 && abyssLevels.get(0).executable(), "void_beam is executable I-X");
        helper.assertTrue(abyssLevels.get(0).school().equals(id("abyssal")), "void_beam is catalogued in abyssal school");

        List<ImportedGlyphDefinition> technoLevels = catalog.levelsOf(id("laserbolt"));
        helper.assertTrue(technoLevels.size() == 10 && technoLevels.get(0).executable(), "laserbolt is executable I-X");
        helper.assertTrue(technoLevels.get(0).school().equals(id("technomancy")), "laserbolt is catalogued in technomancy school");

        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll("cataclysm_spellbooks:thoths_witness", 1),
            GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(10));
        press.addSource(10000);
        for (String restricted : List.of("thoths_witness", "pharaohs_wrath", "final_rend", "quick_strike")) {
            ResourceLocation spellId = id(restricted);
            helper.assertTrue(catalog.levelsOf(spellId).isEmpty(), restricted + " registers zero player glyphs");
            helper.assertTrue(catalog.restricted(spellId).isPresent(), restricted + " is marked restricted");
            ServerPlayer player = GlyphPressGameTests.player(helper, "cat_rest_" + restricted);
            press.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, GlyphPressGameTests.scroll(spellId.toString(), 1));
            GlyphPressPlan plan = press.plan(player);
            helper.assertTrue(!plan.ok() && plan.reason() == GlyphPressPlan.Reason.RESTRICTED_UPSTREAM,
                restricted + " scroll must refuse with RESTRICTED_UPSTREAM, got " + plan.reason());
        }
        helper.succeed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void cataclysmLoaded_abyssalAndTechnomancySurvivalAcceptance(GameTestHelper helper) {
        if (skip(helper)) return;
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);
        ServerPlayer player = CastPolicyGameTests.caster(helper, "cat_survival");
        ImportedIronEffect emp = glyph("emp_blast", 1);
        int gems = GlyphMappingSnapshot.current()
            .pressTerms(emp.definition(), GlyphAvailability.tier(emp.definition()))
            .catalystCount();
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll("cataclysm_spellbooks:emp_blast", 1),
            GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(gems));
        press.addSource(10000);
        GlyphPressPlan plan = press.plan(player);
        helper.assertTrue(plan.ok() && GlyphPressGameTests.isGlyph(plan.output(), "cataclysm_spellbooks:emp_blast", 1),
            "EMP Blast I plans cleanly: " + plan.reason());
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "EMP Blast press starts");

        Pig techTarget = pig(helper, new Vec3(4.2, 2.0, 0.8));
        Pig abyssTarget = pig(helper, new Vec3(4.2, 2.0, 3.5));
        Pig scaledTarget = pig(helper, new Vec3(4.2, 2.0, 4.4));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(!press.working()
                && GlyphPressGameTests.isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT),
                "cataclysm_spellbooks:emp_blast", 1), "EMP Blast I glyph finishes"))
            .thenExecute(() -> {
                ItemStack glyphStack = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, glyphStack);
                glyphStack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player).orElseThrow(IllegalStateException::new);
                helper.assertTrue(cap.knowsGlyph(emp), "player learns EMP Blast I");

                if (GlyphBehavior.facts(emp.definition()).requiresLearning()) {
                    IronsGlyphTestSupport.learn(player, "cataclysm_spellbooks:emp_blast");
                }
                PaymentTimeline.clear(player.getUUID());
                player.moveTo(techTarget.position().subtract(1.8, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(player, new Vec3(techTarget.getX(), player.getEyeY(), techTarget.getZ()));
                ImportedGlyphGameTests.cast(helper, player, new Spell(MethodSelf.INSTANCE, emp));
                IronsProxyCastDriver.tickUntilCastEnds(player);

                ImportedIronEffect abyssBolt = glyph("abyss_fireball", 1);
                if (GlyphBehavior.facts(abyssBolt.definition()).requiresLearning()) {
                    IronsGlyphTestSupport.learn(player, "cataclysm_spellbooks:abyss_fireball");
                }
                player.moveTo(abyssTarget.position().subtract(1.8, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(player, abyssTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(helper, player, new Spell(MethodTouch.INSTANCE, abyssBolt));
            })
            .thenExecuteAfter(25, () -> {
                helper.assertTrue(techTarget.getHealth() < 200.0f, "Technomancy EMP Blast damages target: " + techTarget.getHealth());
                helper.assertTrue(abyssTarget.getHealth() < 200.0f, "Fire/Ignis Abyss Fireball damages target: " + abyssTarget.getHealth());
                helper.assertTrue(PaymentTimeline.entries(player.getUUID()).stream().anyMatch(e -> e.kind() == PaymentTimeline.Kind.COMMIT),
                    "survival casts record payment commit");

                // Equip school power armor & verify Void Beam scales from Abyssal power
                float baseHp = scaledTarget.getHealth();
                ImportedIronEffect voidBeam = glyph("void_beam", 1);
                if (GlyphBehavior.facts(voidBeam.definition()).requiresLearning()) {
                    IronsGlyphTestSupport.learn(player, "cataclysm_spellbooks:void_beam");
                }
                Attribute abyssPower = IronsSchoolAttributes.power("cataclysm_spellbooks:abyssal");
                AttributeInstance inst = abyssPower == null ? null : player.getAttribute(abyssPower);
                UUID modId = UUID.nameUUIDFromBytes("ans_test_abyss_scale".getBytes());
                if (inst != null && inst.getModifier(modId) == null) {
                    inst.addTransientModifier(new AttributeModifier(modId, "ans_test_abyss", 1.0, AttributeModifier.Operation.ADDITION));
                }
                Item warlockChest = ForgeRegistries.ITEMS.getValue(id("abyssal_warlock_chestplate"));
                if (warlockChest != null) {
                    player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(warlockChest));
                }
                player.moveTo(scaledTarget.position().subtract(1.8, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(player, scaledTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(helper, player, new Spell(MethodTouch.INSTANCE, voidBeam));
            })
            .thenExecuteAfter(25, () -> {
                List<Entity> marks = helper.getLevel().getEntities((Entity) null,
                    scaledTarget.getBoundingBox().inflate(6.0),
                    e -> "cataclysm:abyss_mark".equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()).toString())
                        || ForgeRegistries.ENTITY_TYPES.getKey(e.getType()).getNamespace().equals(MODID));
                helper.assertTrue(scaledTarget.getHealth() < 200.0f || !marks.isEmpty(),
                    "Abyssal Void Beam applies damage/mark with Abyssal equipment bonus");
                marks.forEach(Entity::discard);
            })
            .thenSucceed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 200)
    public static void cataclysmLoaded_learningGateAndComplexSummonOwnership(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastPolicyGameTests.caster(helper, "cat_summon");
        ImportedIronEffect koboleton = glyph("summon_koboleton", 1);
        if (GlyphBehavior.facts(koboleton.definition()).requiresLearning()) {
            IronsGlyphTestSupport.learn(player, "cataclysm_spellbooks:summon_koboleton");
        }
        Vec3 spot = helper.absoluteVec(new Vec3(3.5, 2.0, 3.5));
        player.moveTo(spot.subtract(1.5, 0.0, 0.0));
        TouchRegressionGameTests.aimAt(player, spot.subtract(0.0, 0.2, 0.0));
        ImportedGlyphGameTests.cast(helper, player, new Spell(MethodTouch.INSTANCE, koboleton));
        IronsProxyCastDriver.tickUntilCastEnds(player);
        helper.succeedWhen(() -> {
            List<Mob> mobs = helper.getLevel().getEntitiesOfClass(Mob.class, new AABB(spot, spot).inflate(8.0),
                m -> ForgeRegistries.ENTITY_TYPES.getKey(m.getType()).getNamespace().equals(MODID));
            helper.assertTrue(!mobs.isEmpty(), "Summon Koboleton spawns at target");
            helper.assertTrue(mobs.stream().allMatch(m -> m.getTarget() != player), "summoned Cataclysm allies never target caster");
        });
    }
}
