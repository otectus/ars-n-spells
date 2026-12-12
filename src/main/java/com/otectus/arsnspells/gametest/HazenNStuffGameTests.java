package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.otectus.arsnspells.compat.IronsSchoolAttributes;
import com.otectus.arsnspells.glyph.ImportedGlyphCatalog;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 3.4.7: Hazen 'n Stuff on Forge 1.20.1. The only Forge build is the "Watered Down Edition" (1.1.2), which
 * registers equipment only: armour, SpellLib staves and weapons whose modifiers are Iron's built-in attributes
 * (max mana, school and generic spell power, cooldown and cast-time reduction, resistance). It has no spells,
 * no schools and no Ars compat, so ANS ships no Hazen catalog on Forge and the gear reaches ANS through the
 * same Iron's attributes as any other Iron's gear. The NeoForge 1.21.1 build is a different mod surface (38
 * spells, three schools, Ars mana compat) with its own tests; none of these names exist there.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class HazenNStuffGameTests {
    static final String MODID = "hazennstuff";
    private static final String BATCH = "ans_hazennstuff";
    private static final String FIRE = "irons_spellbooks:fire";
    private static final String ICE = "irons_spellbooks:ice";
    private static final String HOLY = "irons_spellbooks:holy";

    private HazenNStuffGameTests() {}

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (!net.minecraftforge.fml.ModList.get().isLoaded("irons_spellbooks")) {
            helper.fail("Hazen 'n Stuff links Iron's Spellbooks; run this profile with an Iron's runtime");
            return true;
        }
        return false;
    }

    private static Item item(String path) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(MODID, path));
        return item == null ? Items.AIR : item;
    }

    /** The summed ADDITION amount of {@code attribute} on {@code stack} in {@code slot}. */
    private static double added(ItemStack stack, EquipmentSlot slot, Attribute attribute) {
        double sum = 0;
        for (Map.Entry<Attribute, AttributeModifier> e : stack.getAttributeModifiers(slot).entries()) {
            if (e.getKey() == attribute && e.getValue().getOperation() == AttributeModifier.Operation.ADDITION) {
                sum += e.getValue().getAmount();
            }
        }
        return sum;
    }

    /** The summed amount of every {@code attribute} modifier on {@code stack} in {@code slot}, whatever its operation. */
    private static double carried(ItemStack stack, EquipmentSlot slot, Attribute attribute) {
        double sum = 0;
        for (Map.Entry<Attribute, AttributeModifier> e : stack.getAttributeModifiers(slot).entries()) {
            if (e.getKey() == attribute) sum += e.getValue().getAmount();
        }
        return sum;
    }

    /** The first Hazen chestplate with Fire power and no Ice power (the Pyromancer material). */
    private static ItemStack fireChest() {
        Attribute fire = IronsSchoolAttributes.power(FIRE);
        Attribute ice = IronsSchoolAttributes.power(ICE);
        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
            if (!MODID.equals(entry.getKey().location().getNamespace())) continue;
            ItemStack stack = new ItemStack(entry.getValue());
            if (carried(stack, EquipmentSlot.CHEST, fire) > 0 && carried(stack, EquipmentSlot.CHEST, ice) == 0) return stack;
        }
        return ItemStack.EMPTY;
    }

    /** Equip {@code next} in {@code slot} and apply its modifiers now (a harness player is not ticked). */
    private static void equip(ServerPlayer player, EquipmentSlot slot, ItemStack next) {
        ItemStack prev = player.getItemBySlot(slot);
        if (!prev.isEmpty()) {
            prev.getAttributeModifiers(slot).forEach((attr, mod) -> {
                var inst = player.getAttribute(attr);
                if (inst != null) inst.removeModifier(mod.getId());
            });
        }
        player.setItemSlot(slot, next);
        next.getAttributeModifiers(slot).forEach((attr, mod) -> {
            var inst = player.getAttribute(attr);
            if (inst != null) {
                inst.removeModifier(mod.getId());
                inst.addTransientModifier(mod);
            }
        });
    }

    private static Pig sturdyPig(GameTestHelper helper, Vec3 at) {
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, at);
        var max = pig.getAttribute(Attributes.MAX_HEALTH);
        if (max != null) max.setBaseValue(500.0);
        pig.setHealth(500.0f);
        return pig;
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void hnsWateredDown_registersEquipmentButNoSpellsSchoolsOrCatalog(GameTestHelper helper) {
        if (skip(helper)) return;
        for (String path : List.of("infestation_chestplate", "grimoire_staff", "divine_scepter", "ionic_splitter")) {
            helper.assertTrue(item(path) != Items.AIR, "Hazen 'n Stuff registers " + MODID + ":" + path);
        }
        List<ResourceLocation> hazenSpells = new ArrayList<>();
        for (ResourceLocation key : io.redspace.ironsspellbooks.api.registry.SpellRegistry.REGISTRY.get().getKeys()) {
            if (MODID.equals(key.getNamespace())) hazenSpells.add(key);
        }
        helper.assertTrue(hazenSpells.isEmpty(), "the Watered Down Edition registers no Iron's spells: " + hazenSpells);
        List<ResourceLocation> hazenGlyphs = new ArrayList<>();
        for (ResourceLocation spell : ImportedGlyphCatalog.get().spells()) {
            if (MODID.equals(spell.getNamespace())) hazenGlyphs.add(spell);
        }
        helper.assertTrue(hazenGlyphs.isEmpty(), "no imported glyph names a Hazen spell on Forge: " + hazenGlyphs);
        helper.assertTrue(HazenNStuffGameTests.class.getClassLoader()
                .getResource("ars_n_spells/bundled_catalogs/" + MODID + ".json") == null,
            "the Forge jar bundles no Hazen catalog (the NeoForge catalog describes a different mod surface)");
        helper.succeed();
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void hnsWateredDown_schoolArmourAndStavesRaiseOnlyTheirSchool(GameTestHelper helper) {
        if (skip(helper)) return;
        Attribute fire = IronsSchoolAttributes.power(FIRE);
        Attribute ice = IronsSchoolAttributes.power(ICE);
        Attribute holy = IronsSchoolAttributes.power(HOLY);
        helper.assertTrue(fire != null && ice != null && holy != null, "Iron's Fire, Ice and Holy power attributes resolve");
        ServerPlayer player = CastPolicyGameTests.caster(helper, "hns_wd_school");
        double baseFire = player.getAttributeValue(fire);
        double baseIce = player.getAttributeValue(ice);
        double baseHoly = player.getAttributeValue(holy);

        ItemStack chest = fireChest();
        helper.assertTrue(!chest.isEmpty(), "a Hazen chestplate carries Fire power without Ice power");
        double chestFire = carried(chest, EquipmentSlot.CHEST, fire);
        equip(player, EquipmentSlot.CHEST, chest);
        helper.assertTrue(player.getAttributeValue(fire) > baseFire,
            chest.getItem() + " raises Fire power: " + baseFire + " -> " + player.getAttributeValue(fire) + " (item +" + chestFire + ")");
        helper.assertTrue(Math.abs(player.getAttributeValue(ice) - baseIce) < 1.0e-6, chest.getItem() + " leaves Ice power unchanged");
        equip(player, EquipmentSlot.CHEST, ItemStack.EMPTY);
        helper.assertTrue(Math.abs(player.getAttributeValue(fire) - baseFire) < 1.0e-6, "unequipping restores Fire power");

        ItemStack scepter = new ItemStack(item("divine_scepter"));
        helper.assertTrue(carried(scepter, EquipmentSlot.MAINHAND, holy) > 0, "the Divine Scepter carries Holy power in the main hand");
        equip(player, EquipmentSlot.MAINHAND, scepter);
        helper.assertTrue(player.getAttributeValue(holy) > baseHoly, "holding the Divine Scepter raises Holy power");
        helper.assertTrue(Math.abs(player.getAttributeValue(fire) - baseFire) < 1.0e-6, "the Divine Scepter leaves Fire power unchanged");
        equip(player, EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        helper.succeed();
    }

    @GameTest(template = "platform", batch = BATCH)
    public static void hnsWateredDown_armourIronsManaCountsOnceInTheSharedPool(GameTestHelper helper) {
        if (skip(helper)) return;
        ItemStack stack = new ItemStack(item("infestation_chestplate"));
        helper.assertTrue(!stack.isEmpty(), "Infestation chestplate registered");
        double ironsGear = added(stack, EquipmentSlot.CHEST, ManaCapacityGameTests.Loaded.ironsMaxAttribute());
        double arsGear = added(stack, EquipmentSlot.CHEST, ManaCapacityGameTests.Loaded.arsMaxAttribute());
        helper.assertTrue(ironsGear > 0, "the chestplate carries Iron's max mana: " + ironsGear);
        helper.assertTrue(arsGear == 0, "the Watered Down Edition adds no Ars max mana: " + arsGear);

        ManaCapacityGameTests.Loaded.inIssPrimary(1.0, () -> {
            var player = ManaCapacityGameTests.Loaded.player(helper, "hns_wd_infest");
            double bareIrons = ManaCapacityGameTests.Loaded.ironsOwn(player);
            double bareArs = ManaCapacityGameTests.Loaded.arsReal(player);
            player.setItemSlot(EquipmentSlot.CHEST, stack.copy());
            ManaCapacityGameTests.Loaded.settle(player);
            double arsMax = ManaCapacityGameTests.Loaded.arsReal(player);
            double ironsOwn = ManaCapacityGameTests.Loaded.ironsOwn(player);
            double amp = ManaCapacityGameTests.Loaded.amplification(player);
            ManaCapacityGameTests.Loaded.equal(helper, bareArs, arsMax, "Hazen gear leaves the Ars maximum alone");
            ManaCapacityGameTests.Loaded.equal(helper, bareIrons + ironsGear * amp, ironsOwn, "Iron's counts the Hazen bonus once");
            ManaCapacityGameTests.Loaded.assertCapacity(helper, player,
                ManaCapacityGameTests.Loaded.issPrimaryCapacity(arsMax, ironsOwn, amp, 0.0, 1.0), "ISS_PRIMARY with Infestation");

            player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            ManaCapacityGameTests.Loaded.settle(player);
            ManaCapacityGameTests.Loaded.assertCapacity(helper, player,
                ManaCapacityGameTests.Loaded.issPrimaryCapacity(bareArs, bareIrons, 1.0, 0.0, 1.0),
                "ISS_PRIMARY after unequipping Infestation");
        });
        helper.succeed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 200)
    public static void hnsWateredDown_fireArmourScalesAnImportedFireGlyph(GameTestHelper helper) {
        if (skip(helper)) return;
        ItemStack chest = fireChest();
        helper.assertTrue(!chest.isEmpty(), "a Hazen chestplate carries Fire power");
        ServerPlayer plain = CastPolicyGameTests.caster(helper, "hns_wd_plain");
        ServerPlayer armoured = CastPolicyGameTests.caster(helper, "hns_wd_armour");
        equip(armoured, EquipmentSlot.CHEST, chest);
        Pig plainTarget = sturdyPig(helper, new Vec3(4.2, 2.0, 0.8));
        Pig armouredTarget = sturdyPig(helper, new Vec3(4.2, 2.0, 3.8));

        plain.moveTo(plainTarget.position().subtract(1.8, 0.0, 0.0));
        TouchRegressionGameTests.aimAt(plain, plainTarget.getBoundingBox().getCenter());
        ImportedGlyphGameTests.cast(helper, plain, new Spell(MethodTouch.INSTANCE, ImportedGlyphGameTests.glyph("irons_spellbooks:firebolt", 1)));
        armoured.moveTo(armouredTarget.position().subtract(1.8, 0.0, 0.0));
        TouchRegressionGameTests.aimAt(armoured, armouredTarget.getBoundingBox().getCenter());
        ImportedGlyphGameTests.cast(helper, armoured, new Spell(MethodTouch.INSTANCE, ImportedGlyphGameTests.glyph("irons_spellbooks:firebolt", 1)));

        helper.runAfterDelay(60, () -> {
            float plainDamage = 500.0f - plainTarget.getHealth();
            float armouredDamage = 500.0f - armouredTarget.getHealth();
            equip(armoured, EquipmentSlot.CHEST, ItemStack.EMPTY);
            helper.assertTrue(plainDamage > 0, "the imported Firebolt hits its target: " + plainDamage);
            helper.assertTrue(armouredDamage > plainDamage, chest.getItem()
                + " raises the imported Firebolt's damage through Iron's own Fire power: " + plainDamage + " vs " + armouredDamage);
            plainTarget.discard();
            armouredTarget.discard();
            helper.succeed();
        });
    }
}
