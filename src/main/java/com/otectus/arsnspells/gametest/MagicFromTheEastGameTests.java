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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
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

/**
 * Dedicated Forge 1.20.1 survival-acceptance GameTests for Magic From The East ({@code iss_magicfromtheeast}).
 * Verifies Symmetry and Spirit independently (school attributes, equipment modifiers, survival scroll press -> cast).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class MagicFromTheEastGameTests {
    static final String MODID = "iss_magicfromtheeast";
    private static final String BATCH = "ans_magicfromtheeast";

    private MagicFromTheEastGameTests() {}

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().levelsOf(id("jade_bullet")).isEmpty()) {
            helper.fail("Magic From The East is loaded, but bundled catalog iss_magicfromtheeast did not activate "
                + "(check ars_n_spells/bundled_catalogs/iss_magicfromtheeast.json and config/ars_n_spells/bundled_catalogs.json)");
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
    public static void mfeLoaded_symmetryAndSpiritSchoolsAndEquipmentScaleIndependently(GameTestHelper helper) {
        if (skip(helper)) return;
        Attribute symPow = IronsSchoolAttributes.power("iss_magicfromtheeast:symmetry");
        Attribute symRes = IronsSchoolAttributes.resistance("iss_magicfromtheeast:symmetry");
        Attribute sprPow = IronsSchoolAttributes.power("iss_magicfromtheeast:spirit");
        Attribute sprRes = IronsSchoolAttributes.resistance("iss_magicfromtheeast:spirit");
        helper.assertTrue(symPow != null && symRes != null, "Symmetry power and resistance attributes resolve");
        helper.assertTrue(sprPow != null && sprRes != null, "Spirit power and resistance attributes resolve");
        helper.assertTrue(!symPow.equals(sprPow), "Symmetry and Spirit power attributes are distinct");

        ServerPlayer player = CastPolicyGameTests.caster(helper, "mfe_equip");
        double baseSym = player.getAttribute(symPow).getValue();
        double baseSpr = player.getAttribute(sprPow).getValue();

        Item taoistChest = ForgeRegistries.ITEMS.getValue(id("taoist_chestplate"));
        Item onmyojiChest = ForgeRegistries.ITEMS.getValue(id("onmyoji_chestplate"));
        helper.assertTrue(taoistChest != null && taoistChest != net.minecraft.world.item.Items.AIR
                && onmyojiChest != null && onmyojiChest != net.minecraft.world.item.Items.AIR,
            "Taoist & Onmyoji chestplates registered");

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
            prev.getAttributeModifiers(EquipmentSlot.CHEST).forEach((attr, mod) -> {
                var inst = player.getAttribute(attr);
                if (inst != null) inst.removeModifier(mod.getId());
            });
        }
        player.setItemSlot(EquipmentSlot.CHEST, next);
        next.getAttributeModifiers(EquipmentSlot.CHEST).forEach((attr, mod) -> {
            var inst = player.getAttribute(attr);
            if (inst != null) {
                inst.removeModifier(mod.getId());
                inst.addTransientModifier(mod);
            }
        });
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void mfeLoaded_symmetryAndSpiritSurvivalScrollPressAndCast(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastPolicyGameTests.caster(helper, "mfe_cast");
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);

        // Press Symmetry scroll: jade_bullet
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll("iss_magicfromtheeast:jade_bullet", 1),
            GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(4));
        press.addSource(6000);
        GlyphPressPlan plan = press.plan(player);
        helper.assertTrue(plan.ok() && GlyphPressGameTests.isGlyph(plan.output(), "iss_magicfromtheeast:jade_bullet", 1),
            "Jade Bullet I plans cleanly: " + plan.reason());
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "press starts");

        ServerPlayer ashCaster = CastPolicyGameTests.caster(helper, "mfe_ash");
        ServerPlayer soulCaster = CastPolicyGameTests.caster(helper, "mfe_soul");
        Pig symTarget = pig(helper, new Vec3(4.2, 2.0, 0.8));
        Pig sprTarget = pig(helper, new Vec3(4.2, 2.0, 3.5));
        Vec3 summonSpot = helper.absoluteVec(new Vec3(1.5, 2.0, 4.2));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(!press.working()
                && GlyphPressGameTests.isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT),
                "iss_magicfromtheeast:jade_bullet", 1), "Jade Bullet I glyph completes"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player).orElseThrow(IllegalStateException::new);
                helper.assertTrue(cap.knowsGlyph(glyph("jade_bullet", 1)), "player learns Jade Bullet I");

                // Cast Symmetry projectile
                player.moveTo(symTarget.position().subtract(1.8, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(player, symTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(helper, player, new Spell(MethodTouch.INSTANCE, glyph("jade_bullet", 1)));

                // Cast Spirit ranged (soul_catalyst) before summoning Ashigaru Squad orthogonally so summons never block aim
                soulCaster.moveTo(sprTarget.position().subtract(1.8, 0.0, 0.0));
                TouchRegressionGameTests.aimAt(soulCaster, sprTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(helper, soulCaster, new Spell(MethodTouch.INSTANCE, glyph("soul_catalyst", 1)));
                IronsProxyCastDriver.tickUntilCastEnds(soulCaster);

                ashCaster.moveTo(helper.absoluteVec(new Vec3(1.5, 2.0, 2.7)));
                TouchRegressionGameTests.aimAt(ashCaster, summonSpot.subtract(0.0, 0.2, 0.0));
                ImportedGlyphGameTests.cast(helper, ashCaster, new Spell(MethodTouch.INSTANCE, glyph("ashigaru_squad", 1)));
                IronsProxyCastDriver.tickUntilCastEnds(ashCaster);
            })
            .thenExecuteAfter(25, () -> {
                helper.assertTrue(symTarget.getHealth() < 200.0f, "Symmetry Jade Bullet damaged target: " + symTarget.getHealth());
                helper.assertTrue(sprTarget.getHealth() < 200.0f, "Spirit Soul Catalyst damaged target: " + sprTarget.getHealth());
                List<Mob> summons = helper.getLevel().getEntitiesOfClass(Mob.class,
                    new AABB(summonSpot, summonSpot).inflate(10.0),
                    m -> ForgeRegistries.ENTITY_TYPES.getKey(m.getType()).getNamespace().equals(MODID));
                helper.assertTrue(!summons.isEmpty(), "Ashigaru Squad summoned Spirit allies");
                helper.assertTrue(summons.stream().allMatch(m -> m.getTarget() != ashCaster), "Spirit allies do not target caster");
                summons.forEach(Mob::discard);
                helper.succeed();
            })
            .thenSucceed();
    }
}
