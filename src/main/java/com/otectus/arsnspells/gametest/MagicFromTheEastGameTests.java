package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Dedicated NeoForge 1.21.1 survival-acceptance GameTests for Magic From The East ({@code iss_magicfromtheeast}).
 * Verifies Symmetry and Spirit independently (school attributes, equipment modifiers, survival scroll press -> cast).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class MagicFromTheEastGameTests {
    static final String MODID = "iss_magicfromtheeast";
    private static final String BATCH = "ans_magicfromtheeast";

    private MagicFromTheEastGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().entry(id("jade_bullet")) == null) {
            helper.fail("Magic From The East is loaded, but bundled catalog iss_magicfromtheeast did not activate "
                + "(check ars_n_spells/bundled_catalogs/iss_magicfromtheeast.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistration.effect(new ImportedGlyphKey(id(spell), level));
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void mfeLoaded_symmetryAndSpiritSchoolsAndEquipmentScaleIndependently(GameTestHelper helper) {
        if (skip(helper)) return;
        var symPow = IronsSchoolAttributes.power("iss_magicfromtheeast:symmetry");
        var symRes = IronsSchoolAttributes.resistance("iss_magicfromtheeast:symmetry");
        var sprPow = IronsSchoolAttributes.power("iss_magicfromtheeast:spirit");
        var sprRes = IronsSchoolAttributes.resistance("iss_magicfromtheeast:spirit");
        helper.assertTrue(symPow != null && symRes != null, "Symmetry power and resistance attributes resolve");
        helper.assertTrue(sprPow != null && sprRes != null, "Spirit power and resistance attributes resolve");
        helper.assertTrue(!symPow.equals(sprPow), "Symmetry and Spirit power attributes are distinct");

        ServerPlayer player = CastReviewGameTests.caster(helper, "mfe_equip");
        double baseSym = player.getAttribute(symPow).getValue();
        double baseSpr = player.getAttribute(sprPow).getValue();

        Item taoistChest = BuiltInRegistries.ITEM.get(id("taoist_chestplate"));
        Item onmyojiChest = BuiltInRegistries.ITEM.get(id("onmyoji_chestplate"));
        helper.assertTrue(taoistChest != Items.AIR && onmyojiChest != Items.AIR, "Taoist & Onmyoji chestplates registered");

        equipChest(player, new ItemStack(taoistChest));
        helper.assertTrue(player.getAttribute(symPow).getValue() > baseSym, "Taoist Chestplate raises Symmetry power");
        helper.assertTrue(Math.abs(player.getAttribute(sprPow).getValue() - baseSpr) < 1.0e-6, "Taoist Chestplate leaves Spirit power unchanged");

        equipChest(player, new ItemStack(onmyojiChest));
        helper.assertTrue(player.getAttribute(sprPow).getValue() > baseSpr, "Onmyoji raises Spirit power");
        helper.assertTrue(Math.abs(player.getAttribute(symPow).getValue() - baseSym) < 1.0e-6, "Onmyoji leaves Symmetry power unchanged");
        helper.succeed();
    }

    private static void equipChest(ServerPlayer player, ItemStack next) {
        ItemStack prev = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!prev.isEmpty()) {
            prev.forEachModifier(EquipmentSlot.CHEST, (attr, mod) -> {
                var inst = player.getAttribute(attr);
                if (inst != null) inst.removeModifier(mod.id());
            });
        }
        player.setItemSlot(EquipmentSlot.CHEST, next);
        next.forEachModifier(EquipmentSlot.CHEST, (attr, mod) -> {
            var inst = player.getAttribute(attr);
            if (inst != null) {
                inst.removeModifier(mod.id());
                inst.addTransientModifier(mod);
            }
        });
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void mfeLoaded_symmetryAndSpiritSurvivalScrollPressAndCast(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastReviewGameTests.caster(helper, "mfe_cast");
        GlyphPressBlockEntity press = GlyphPressGameTests.press(helper);
        ImportedGlyphKey jadeKey = new ImportedGlyphKey(id("jade_bullet"), 1);

        GlyphPressGameTests.load(press, IronGlyphBridges.get().scrollStack(id("jade_bullet"), 1), 1,
            GlyphBehavior.current().variant(jadeKey).pressGems());
        GlyphPressGameTests.fillSource(press, 6000);
        var plan = press.plan(player);
        helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.OK, "Jade Bullet I plans cleanly: " + plan.reason());
        GlyphPressGameTests.request(player, GlyphPressGameTests.open(player, press), GlyphPressActionPayload.ACTION_INSCRIBE);

        ServerPlayer ashCaster = CastReviewGameTests.caster(helper, "mfe_ash");
        ServerPlayer soulCaster = CastReviewGameTests.caster(helper, "mfe_soul");
        Pig symTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 0.8));
        Pig sprTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 3.5));
        float symStart = symTarget.getHealth();
        float sprStart = sprTarget.getHealth();
        Vec3 summonSpot = helper.absoluteVec(new Vec3(1.5, 2.0, 4.2));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT)
                .is(ImportedGlyphRegistration.effect(jadeKey).getGlyph()), "Jade Bullet I glyph completes"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player);
                helper.assertTrue(cap.knowsGlyph(glyph("jade_bullet", 1)), "player learns Jade Bullet I");

                IronsProxyCastDriver.learnSpell(player, "iss_magicfromtheeast:jade_bullet");
                IronsProxyCastDriver.learnSpell(ashCaster, "iss_magicfromtheeast:ashigaru_squad");
                IronsProxyCastDriver.learnSpell(soulCaster, "iss_magicfromtheeast:soul_catalyst");

                player.moveTo(symTarget.position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(player, symTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("jade_bullet", 1)));

                soulCaster.moveTo(sprTarget.position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(soulCaster, sprTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(soulCaster, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("soul_catalyst", 1)));

                ashCaster.moveTo(helper.absoluteVec(new Vec3(1.5, 2.0, 2.7)));
                ImportedGlyphGameTests.aim(ashCaster, summonSpot.subtract(0.0, 0.2, 0.0));
                ImportedGlyphGameTests.cast(ashCaster, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("ashigaru_squad", 1)));
            })
            .thenExecuteAfter(45, () -> {
                helper.assertTrue(symTarget.getHealth() < symStart, "Symmetry Jade Bullet damaged target: " + symTarget.getHealth());
                helper.assertTrue(sprTarget.getHealth() < sprStart, "Spirit Soul Catalyst damaged target: " + sprTarget.getHealth());
                List<Mob> summons = helper.getLevel().getEntitiesOfClass(Mob.class,
                    new AABB(summonSpot, summonSpot).inflate(10.0),
                    m -> BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getNamespace().equals(MODID));
                helper.assertTrue(!summons.isEmpty(), "Ashigaru Squad summoned Spirit allies");
                helper.assertTrue(summons.stream().allMatch(m -> m.getTarget() != ashCaster), "Spirit allies do not target caster");
                summons.forEach(Mob::discard);
            })
            .thenSucceed();
    }
}
