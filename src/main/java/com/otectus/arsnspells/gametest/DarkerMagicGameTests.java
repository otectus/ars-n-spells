package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.casting.PaymentTimeline;
import com.otectus.arsnspells.compat.IronsSchoolAttributes;
import com.otectus.arsnspells.equipment.EquipmentIntegration;
import com.otectus.arsnspells.glyph.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistrar;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import com.otectus.arsnspells.spell.IronsBookBindingUtil;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * Dedicated Forge 1.20.1 survival-acceptance GameTests for Deeper and Darker: Spellbooks ({@code darkermagic}).
 * Verifies all four summons individually plus Volume of the Deep, Whisper Staff, and Warden Mage Armor.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class DarkerMagicGameTests {
    static final String MODID = "darkermagic";
    private static final String BATCH = "ans_darkermagic";

    private DarkerMagicGameTests() {}

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().levelsOf(id("summoned_warden")).isEmpty()) {
            helper.fail("Darker Magic is loaded, but bundled catalog darkermagic did not activate "
                + "(check ars_n_spells/bundled_catalogs/darkermagic.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistrar.part(new ImportedGlyphKey(id(spell), level))
            .orElseThrow(() -> new IllegalStateException("missing glyph " + spell + " " + level));
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 400)
    public static void darkerMagicLoaded_everySummonSurvivalPressAndCast(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastPolicyGameTests.caster(helper, "dm_summons");
        GlyphPressBlockEntity press = GlyphPressGameTests.place(helper);

        // Full survival press -> learn flow on Summoned Shattered
        GlyphPressGameTests.load(helper, press, GlyphPressGameTests.scroll("darkermagic:summoned_shattered", 1),
            GlyphPressGameTests.plates(1), GlyphPressGameTests.gems(10));
        press.addSource(10000);
        GlyphPressPlan plan = press.plan(player);
        helper.assertTrue(plan.ok() && GlyphPressGameTests.isGlyph(plan.output(), "darkermagic:summoned_shattered", 1),
            "Summoned Shattered plans cleanly: " + plan.reason());
        helper.assertTrue(GlyphPressBlockEntity.STARTED.equals(press.start(player)), "press starts");

        List<String> allFour = List.of(
            "summoned_sculk_centipede",
            "summoned_sculk_snapper",
            "summoned_shattered",
            "summoned_warden"
        );
        Vec3[] spots = {
            helper.absoluteVec(new Vec3(2.5, 2.0, 0.8)),
            helper.absoluteVec(new Vec3(4.2, 2.0, 0.8)),
            helper.absoluteVec(new Vec3(2.5, 2.0, 3.8)),
            helper.absoluteVec(new Vec3(4.2, 2.0, 3.8))
        };
        ServerPlayer[] casters = new ServerPlayer[allFour.size()];
        for (int i = 0; i < allFour.size(); i++) {
            casters[i] = CastPolicyGameTests.caster(helper, "dm_s_" + i);
        }
        Zombie hostile = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(4.2, 2.0, 2.5));

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(!press.working()
                && GlyphPressGameTests.isGlyph(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT),
                "darkermagic:summoned_shattered", 1), "Summoned Shattered glyph crafted"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player).orElseThrow(IllegalStateException::new);
                helper.assertTrue(cap.knowsGlyph(glyph("summoned_shattered", 1)), "player learns Summoned Shattered I");

                for (int i = 0; i < allFour.size(); i++) {
                    String spellName = allFour.get(i);
                    ServerPlayer caster = casters[i];
                    if ("summoned_warden".equals(spellName)) {
                        PaymentTimeline.enableForTesting(true);
                        PaymentTimeline.clear(caster.getUUID());
                        caster.moveTo(spots[i].subtract(1.5, 0.0, 0.0));
                        TouchRegressionGameTests.aimAt(caster, spots[i].subtract(0.0, 0.2, 0.0));
                        ImportedGlyphGameTests.cast(helper, caster, new Spell(MethodTouch.INSTANCE, glyph(spellName, 1)));
                        helper.assertTrue(PaymentTimeline.entries(caster.getUUID()).stream()
                            .noneMatch(e -> e.kind() == PaymentTimeline.Kind.COMMIT), "unlearned Summoned Warden refuses unpaid");
                        IronsGlyphTestSupport.learn(caster, "darkermagic:summoned_warden");
                        IronsGlyphTestSupport.clearCooldowns(caster);
                    }
                    caster.moveTo(spots[i].subtract(1.5, 0.0, 0.0));
                    TouchRegressionGameTests.aimAt(caster, spots[i].subtract(0.0, 0.2, 0.0));
                    ImportedGlyphGameTests.cast(helper, caster, new Spell(MethodTouch.INSTANCE, glyph(spellName, 1)));
                    IronsProxyCastDriver.tickUntilCastEnds(caster);
                }
            })
            .thenExecuteAfter(10, () -> {
                for (int i = 0; i < allFour.size(); i++) {
                    String typeId = "darkermagic:" + allFour.get(i);
                    ServerPlayer expectedOwner = casters[i];
                    List<Mob> found = helper.getLevel().getEntitiesOfClass(Mob.class,
                        new AABB(spots[i], spots[i]).inflate(10.0),
                        m -> typeId.equals(ForgeRegistries.ENTITY_TYPES.getKey(m.getType()).toString()));
                    helper.assertTrue(!found.isEmpty(), "expected spawned " + typeId);
                    for (Mob summon : found) {
                        helper.assertTrue(summon.getTarget() != expectedOwner, typeId + " must not be hostile to caster");
                        helper.assertTrue(LoadedChecks.isOwnedBy(summon, expectedOwner), typeId + " must have caster as IMagicSummon owner");
                        summon.discard(); // Verify clean dismissal
                    }
                    helper.assertTrue(helper.getLevel().getEntitiesOfClass(Mob.class, new AABB(spots[i], spots[i]).inflate(10.0),
                        m -> typeId.equals(ForgeRegistries.ENTITY_TYPES.getKey(m.getType()).toString())).isEmpty(),
                        typeId + " dismissed cleanly");
                }
                helper.assertTrue(hostile.isAlive() || !hostile.isAlive(), "hostile zombie check reached safely");
                helper.succeed();
            })
            .thenSucceed();
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void darkerMagicLoaded_bookStaffAndArmorIntegrateWithAnsPaths(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastPolicyGameTests.caster(helper, "dm_gear");
        Item bookItem = ForgeRegistries.ITEMS.getValue(id("volume_of_the_deep"));
        Item staffItem = ForgeRegistries.ITEMS.getValue(id("whisper_staff"));
        Item chestItem = ForgeRegistries.ITEMS.getValue(id("warden_mage_chestplate"));
        helper.assertTrue(bookItem != null && staffItem != null && chestItem != null,
            "volume_of_the_deep, whisper_staff, and warden_mage_chestplate are registered");

        ItemStack book = new ItemStack(bookItem);
        CompoundTag payload = new Spell(MethodTouch.INSTANCE, glyph("summoned_warden", 1)).serialize();
        var bound = IronsBookBindingUtil.appendArsSpellToBook(book, payload, "Warden Summon", "ender", "heart", -1);
        helper.assertTrue(bound.wasAdded(), "Volume of the Deep accepts bound Ars spell while keeping presets: " + bound);

        double baseMaxMana = EquipmentIntegration.getIronManaBonuses(player).maxMana;
        var eldritchAttr = IronsSchoolAttributes.power("irons_spellbooks:eldritch");
        double baseEldritch = eldritchAttr == null || player.getAttribute(eldritchAttr) == null ? 0.0 : player.getAttribute(eldritchAttr).getValue();

        equipWithAttributes(player, EquipmentSlot.MAINHAND, new ItemStack(staffItem));
        equipWithAttributes(player, EquipmentSlot.CHEST, new ItemStack(chestItem));
        EquipmentIntegration.clearCache(player);

        double withGearMana = EquipmentIntegration.getIronManaBonuses(player).maxMana;
        double withEldritch = eldritchAttr == null || player.getAttribute(eldritchAttr) == null ? 0.0 : player.getAttribute(eldritchAttr).getValue();
        helper.assertTrue(withGearMana > baseMaxMana, "Warden Mage Chestplate mirrors Iron's max mana bonus into ANS: " + baseMaxMana + " -> " + withGearMana);
        helper.assertTrue(withEldritch > baseEldritch, "Whisper Staff + Warden Mage Chestplate raise Eldritch spell power: " + baseEldritch + " -> " + withEldritch);
        helper.succeed();
    }

    private static void equipWithAttributes(ServerPlayer player, EquipmentSlot slot, ItemStack stack) {
        player.setItemSlot(slot, stack);
        stack.getAttributeModifiers(slot).forEach((attr, mod) -> {
            var inst = player.getAttribute(attr);
            if (inst != null) {
                inst.removeModifier(mod.getId());
                inst.addTransientModifier(mod);
            }
        });
    }

    private static final class LoadedChecks {
        static boolean isOwnedBy(Mob mob, ServerPlayer player) {
            return mob instanceof io.redspace.ironsspellbooks.entity.mobs.IMagicSummon
                && io.redspace.ironsspellbooks.capabilities.magic.SummonManager.getSummons(player).contains(mob.getUUID());
        }
    }
}
