package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.perk.PerkAttributes;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.otectus.arsnspells.glyph.runtime.GlyphOutcome;
import com.otectus.arsnspells.glyph.runtime.GlyphSessions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.compat.IronsSchoolAttributes;
import com.otectus.arsnspells.data.AttachmentTypes;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.ImportedGlyphRegistration;
import com.otectus.arsnspells.glyph.ImportedIronEffect;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.behavior.Dormancy;
import com.otectus.arsnspells.glyph.behavior.GlyphBehavior;
import com.otectus.arsnspells.glyph.catalog.CatalogEntry;
import com.otectus.arsnspells.glyph.catalog.GlyphCoverageVerifier;
import com.otectus.arsnspells.glyph.catalog.ImportedGlyphCatalog;
import com.otectus.arsnspells.glyph.recipe.GlyphPressPlan;
import com.otectus.arsnspells.network.GlyphPressActionPayload;
import com.otectus.arsnspells.util.SchoolResolver;
import com.otectus.arsnspells.util.SpellSchoolId;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 3.4.7: Hazen 'n Stuff ({@code hazennstuff}) on NeoForge 1.21.1. Hazen 'n Stuff has no spells on 1.20.1
 * (its Forge "Watered Down Edition" registers equipment only), so these have no Forge counterpart.
 *
 * <p>Every catalogued spell also runs at its lowest and highest level in
 * {@code ImportedGlyphSmokeGameTests} ({@code glyph_smoke_hazennstuff_<spell>}); these scenarios cover what
 * that sweep cannot: registry coverage, the add-on schools, Hazen's own Ars mana compat on its armour,
 * school-power scaling through the glyph path, affinity on an add-on school, the survival Press, and
 * upstream learning.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class HazenNStuffGameTests {
    static final String MODID = "hazennstuff";
    private static final String BATCH = "ans_hazennstuff";
    private static final Logger LOGGER = LoggerFactory.getLogger("ArsNSpells/GlyphSmoke");
    private static final String RADIANCE = "hazentouvelib:radiance";
    private static final String SHADOW = "hazentouvelib:shadow";
    private static final String COSMIC = "hazentouvelib:cosmic";
    private static final String HYDRO = "aces_spell_utils:hydro";

    private HazenNStuffGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().entry(id("syringe_barrage")) == null) {
            helper.fail("Hazen 'n Stuff is loaded, but bundled catalog hazennstuff did not activate "
                + "(check ars_n_spells/bundled_catalogs/hazennstuff.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistration.effect(new ImportedGlyphKey(id(spell), level));
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.get(id(path));
    }

    /** Every live Hazen spell is catalogued, and every catalogued level is registered and available. */
    @GameTest(template = "platform", batch = BATCH)
    public static void hnsLoaded_catalogCoversEveryRegisteredSpellAndLevel(GameTestHelper helper) {
        if (skip(helper)) return;
        GlyphCoverageVerifier.Result coverage = GlyphCoverageVerifier.verifyLoaded(Set.of(MODID));
        helper.assertTrue(coverage.ok(), "hazennstuff coverage: missing=" + coverage.missingFromCatalog()
            + " stale=" + coverage.staleCatalogEntries() + " overlap=" + coverage.overlapProblems());
        helper.assertTrue(coverage.restrictedCount() == 0, "no Hazen spell is restricted: " + coverage.restrictedCount());
        List<String> problems = new ArrayList<>();
        Set<String> live = new HashSet<>();
        for (var spell : IronGlyphBridges.get().inventory()) {
            if (!spell.spellId().startsWith(MODID + ":") || spell.none() || spell.ansProxy()) continue;
            live.add(spell.spellId());
            CatalogEntry entry = ImportedGlyphCatalog.get().entry(ResourceLocation.parse(spell.spellId()));
            if (entry == null || !entry.supported()) {
                problems.add(spell.spellId() + " not supported");
                continue;
            }
            if (!entry.school().toString().equals(spell.school())) {
                problems.add(spell.spellId() + " catalogued school " + entry.school() + " but live " + spell.school());
            }
            if (entry.minLevel() > spell.minLevel() || entry.maxLevel() < spell.maxLevel()) {
                problems.add(spell.spellId() + " catalogues " + entry.minLevel() + ".." + entry.maxLevel()
                    + " but Iron's allows " + spell.minLevel() + ".." + spell.maxLevel());
            }
            for (int level = spell.minLevel(); level <= spell.maxLevel(); level++) {
                ImportedGlyphKey key = new ImportedGlyphKey(entry.spellId(), level);
                if (ImportedGlyphRegistration.effect(key) == null) {
                    problems.add(key + " has no registered glyph");
                    continue;
                }
                Dormancy dormancy = GlyphBehavior.variant(key).dormancy();
                if (dormancy != Dormancy.AVAILABLE) problems.add(key + " is " + dormancy);
            }
            // The catalog reserves ids up to X for every spell; those above the spell's own maximum stay dormant.
            for (int level = spell.maxLevel() + 1; level <= entry.registeredMax(); level++) {
                ImportedGlyphKey key = new ImportedGlyphKey(entry.spellId(), level);
                if (ImportedGlyphRegistration.effect(key) == null) {
                    problems.add(key + " has no registered glyph");
                    continue;
                }
                Dormancy dormancy = GlyphBehavior.variant(key).dormancy();
                if (dormancy != Dormancy.LEVEL_ABOVE_SERVER_MAX) problems.add(key + " above the maximum is " + dormancy);
            }
            if (entry.registeredMax() != 10) problems.add(entry.spellId() + " reserves ids to " + entry.registeredMax() + ", not X");
        }
        helper.assertTrue(!live.isEmpty(), "Hazen 'n Stuff registers spells");
        helper.assertTrue(problems.isEmpty(), "Hazen glyph problems: " + problems);
        helper.succeed();
    }

    /**
     * Radiance, Shadow, Cosmic (HazentouveLib) and Hydro (Ace's Spell Utils) are upstream schools: their own
     * power and resistance attributes resolve, an imported glyph keeps its namespaced school, and no built-in
     * Iron's school is substituted for it.
     */
    @GameTest(template = "platform", batch = BATCH)
    public static void hnsLoaded_addonSchoolsResolveWithTheirOwnAttributes(GameTestHelper helper) {
        if (skip(helper)) return;
        Set<Holder<Attribute>> powers = new HashSet<>();
        for (String school : List.of(RADIANCE, SHADOW, COSMIC, HYDRO)) {
            Holder<Attribute> power = IronsSchoolAttributes.power(school);
            helper.assertTrue(power != null && IronsSchoolAttributes.resistance(school) != null,
                school + " power and resistance attributes resolve");
            powers.add(power);
            helper.assertTrue(IronsSchoolAttributes.displayName(school) != null, school + " has an upstream display name");
        }
        helper.assertTrue(powers.size() == 4, "the four add-on schools have distinct power attributes");
        String[][] samples = {{"syringe_barrage", RADIANCE}, {"arcane_cards", SHADOW}, {"cosmic_bolt", COSMIC}, {"water_bolt", HYDRO},
            {"thorn_chakram", "irons_spellbooks:nature"}};
        for (String[] sample : samples) {
            ImportedIronEffect effect = glyph(sample[0], 1);
            helper.assertTrue(SchoolResolver.resolveKeys(effect).equals(List.of(sample[1])),
                sample[0] + " resolves to " + sample[1] + ": " + SchoolResolver.resolveKeys(effect));
        }
        helper.assertTrue(SchoolResolver.resolve(glyph("syringe_barrage", 1)) == SpellSchoolId.GENERIC,
            "Radiance has no built-in projection: no built-in school's bonuses are substituted");
        helper.assertTrue(SchoolResolver.resolve(glyph("thorn_chakram", 1)) == SpellSchoolId.NATURE,
            "a Hazen spell in a core school keeps that school's built-in projection");
        helper.succeed();
    }

    /** Hazen's school armour raises its own school's power and no other. */
    @GameTest(template = "platform", batch = BATCH)
    public static void hnsLoaded_schoolArmourRaisesOnlyItsSchool(GameTestHelper helper) {
        if (skip(helper)) return;
        Holder<Attribute> radiance = IronsSchoolAttributes.power(RADIANCE);
        Holder<Attribute> shadow = IronsSchoolAttributes.power(SHADOW);
        ServerPlayer player = CastReviewGameTests.caster(helper, "hns_equip");
        double baseRadiance = player.getAttributeValue(radiance);
        double baseShadow = player.getAttributeValue(shadow);
        Item radiant = item("radiant_crystal_chestplate");
        Item jester = item("shadow_jester_chestplate");
        helper.assertTrue(radiant != Items.AIR && jester != Items.AIR, "Radiant Crystal and Shadow Jester chestplates registered");

        equipChest(player, new ItemStack(radiant));
        helper.assertTrue(player.getAttributeValue(radiance) > baseRadiance, "Radiant Crystal raises Radiance power");
        helper.assertTrue(Math.abs(player.getAttributeValue(shadow) - baseShadow) < 1.0e-6, "Radiant Crystal leaves Shadow power");

        equipChest(player, new ItemStack(jester));
        helper.assertTrue(player.getAttributeValue(shadow) > baseShadow, "Shadow Jester raises Shadow power");
        helper.assertTrue(Math.abs(player.getAttributeValue(radiance) - baseRadiance) < 1.0e-6,
            "swapping to Shadow Jester takes the Radiance bonus off");

        equipChest(player, ItemStack.EMPTY);
        helper.assertTrue(Math.abs(player.getAttributeValue(shadow) - baseShadow) < 1.0e-6, "unequipping restores Shadow power");
        helper.succeed();
    }

    /**
     * Hazen's own Ars Nouveau compat puts Ars max mana (+120 per piece) on armour that also carries Iron's max
     * mana. Under the default {@code iss_primary} pool, the capacity is ANS's documented rule applied once:
     * {@code max(Ars max, Iron's own max + Ars gear)}. Unequipping leaves no ANS modifier behind.
     */
    @GameTest(template = "platform", batch = BATCH)
    public static void hnsLoaded_armourArsManaCountsOnceInTheSharedPool(GameTestHelper helper) {
        if (skip(helper)) return;
        Item chest = item("infestation_chestplate");
        helper.assertTrue(chest != Items.AIR, "Infestation chestplate registered");
        ItemStack stack = new ItemStack(chest);
        double[] gear = new double[2];
        stack.forEachModifier(EquipmentSlot.CHEST, (attribute, modifier) -> {
            if (modifier.operation() != AttributeModifier.Operation.ADD_VALUE) return;
            if (attribute.equals(PerkAttributes.MAX_MANA)) gear[0] += modifier.amount();
            if (attribute.equals(io.redspace.ironsspellbooks.api.registry.AttributeRegistry.MAX_MANA)) gear[1] += modifier.amount();
        });
        helper.assertTrue(gear[0] > 0, "Hazen's Ars compat adds Ars max mana to the chestplate: " + gear[0]);
        helper.assertTrue(gear[1] > 0, "the chestplate also carries Iron's max mana: " + gear[1]);

        ManaCapacityGameTests.Loaded.inIssPrimary(1.0, () -> {
            var player = ManaCapacityGameTests.Loaded.player(helper, "hns_infest");
            double bareIrons = ManaCapacityGameTests.Loaded.ironsOwn(player);
            double bareArs = ManaCapacityGameTests.Loaded.arsReal(player);
            player.setItemSlot(EquipmentSlot.CHEST, stack.copy());
            ManaCapacityGameTests.Loaded.settle(player);
            double arsMax = ManaCapacityGameTests.Loaded.arsReal(player);
            double ironsOwn = ManaCapacityGameTests.Loaded.ironsOwn(player);
            ManaCapacityGameTests.Loaded.equal(helper, bareArs + gear[0], arsMax, "Ars counts the Hazen Ars bonus once");
            ManaCapacityGameTests.Loaded.equal(helper, bareIrons + gear[1] * ManaCapacityGameTests.Loaded.amplification(player),
                ironsOwn, "Iron's counts the Hazen Iron's bonus once");
            double expected = ManaCapacityGameTests.Loaded.issPrimaryCapacity(arsMax, ironsOwn,
                ManaCapacityGameTests.Loaded.amplification(player), gear[0], 1.0);
            ManaCapacityGameTests.Loaded.assertCapacity(helper, player, expected, "ISS_PRIMARY with Infestation");

            player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            ManaCapacityGameTests.Loaded.settle(player);
            ManaCapacityGameTests.Loaded.assertCapacity(helper, player,
                ManaCapacityGameTests.Loaded.issPrimaryCapacity(bareArs, bareIrons, 1.0, 0.0, 1.0),
                "ISS_PRIMARY after unequipping Infestation");
        });
        helper.succeed();
    }

    /**
     * A Radiance glyph cast through Ars scales with the caster's Radiance power exactly as a native cast does,
     * and trains the caster's affinity under the namespaced Radiance key.
     */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 200)
    public static void hnsLoaded_radianceGlyphScalesWithRadiancePowerAndTrainsItsAffinity(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer plain = CastReviewGameTests.caster(helper, "hns_rad_plain");
        ServerPlayer boosted = CastReviewGameTests.caster(helper, "hns_rad_boost");
        var radiance = boosted.getAttribute(IronsSchoolAttributes.power(RADIANCE));
        ResourceLocation boost = ResourceLocation.fromNamespaceAndPath("ans_gametest", "hns_radiance_boost");
        radiance.removeModifier(boost);
        radiance.addTransientModifier(new AttributeModifier(boost, 1.0, AttributeModifier.Operation.ADD_VALUE));
        int affinityBefore = boosted.getData(AttachmentTypes.AFFINITY.get()).getLevel(RADIANCE);

        Pig plainTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 0.8));
        Pig boostedTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 3.8));
        float plainStart = plainTarget.getHealth();
        float boostedStart = boostedTarget.getHealth();

        plain.moveTo(plainTarget.position().subtract(1.8, 0.0, 0.0));
        ImportedGlyphGameTests.aim(plain, plainTarget.getBoundingBox().getCenter());
        ImportedGlyphGameTests.cast(plain, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("syringe_barrage", 1)));
        boosted.moveTo(boostedTarget.position().subtract(1.8, 0.0, 0.0));
        ImportedGlyphGameTests.aim(boosted, boostedTarget.getBoundingBox().getCenter());
        ImportedGlyphGameTests.cast(boosted, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("syringe_barrage", 1)));

        helper.runAfterDelay(60, () -> {
            float plainDamage = plainStart - plainTarget.getHealth();
            float boostedDamage = boostedStart - boostedTarget.getHealth();
            radiance.removeModifier(boost);
            helper.assertTrue(plainDamage > 0, "the imported Syringe Barrage hits its target: " + plainDamage);
            helper.assertTrue(boostedDamage > plainDamage,
                "+1.0 Radiance power raises the glyph's damage: " + plainDamage + " vs " + boostedDamage);
            int affinityAfter = boosted.getData(AttachmentTypes.AFFINITY.get()).getLevel(RADIANCE);
            helper.assertTrue(affinityAfter > affinityBefore,
                "the cast trains Radiance affinity under " + RADIANCE + ": " + affinityBefore + " -> " + affinityAfter);
            plainTarget.discard();
            boostedTarget.discard();
            helper.succeed();
        });
    }

    /**
     * The survival route: an Iron's scroll of a Hazen spell is pressed into its glyph, learned and cast. Soul
     * Seekers keeps Hazen's {@code requires_learning}: the Press refuses an unlearned caster.
     */
    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 450)
    public static void hnsLoaded_survivalScrollPressLearnCastAndUpstreamLearning(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer player = CastReviewGameTests.caster(helper, "hns_press");
        GlyphPressBlockEntity learning = GlyphPressGameTests.press(helper);
        ImportedGlyphKey seekers = new ImportedGlyphKey(id("soul_seekers"), 1);
        GlyphPressGameTests.load(learning, IronGlyphBridges.get().scrollStack(id("soul_seekers"), 1), 1,
            GlyphBehavior.current().variant(seekers).pressGems());
        GlyphPressGameTests.fillSource(learning, 8000);
        helper.assertTrue(learning.plan(player).reason() == GlyphPressPlan.Reason.NOT_LEARNED,
            "an unlearned caster may not press Soul Seekers: " + learning.plan(player).reason());
        IronsProxyCastDriver.learnSpell(player, "hazennstuff:soul_seekers");
        helper.assertTrue(learning.plan(player).reason() == GlyphPressPlan.Reason.OK,
            "Soul Seekers plans once learned: " + learning.plan(player).reason());
        learning.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, ItemStack.EMPTY);

        GlyphPressBlockEntity press = GlyphPressGameTests.press(helper);
        ImportedGlyphKey chakram = new ImportedGlyphKey(id("thorn_chakram"), 1);
        GlyphPressGameTests.load(press, IronGlyphBridges.get().scrollStack(id("thorn_chakram"), 1), 1,
            GlyphBehavior.current().variant(chakram).pressGems());
        GlyphPressGameTests.fillSource(press, 8000);
        helper.assertTrue(press.plan(player).reason() == GlyphPressPlan.Reason.OK,
            "Thorn Chakram I plans cleanly: " + press.plan(player).reason());
        GlyphPressGameTests.request(player, GlyphPressGameTests.open(player, press), GlyphPressActionPayload.ACTION_INSCRIBE);

        Pig target = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 3.8));
        float start = target.getHealth();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT)
                .is(ImportedGlyphRegistration.effect(chakram).getGlyph()), "Thorn Chakram I glyph pressed"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(player);
                helper.assertTrue(cap.knowsGlyph(glyph("thorn_chakram", 1)), "the player learns Thorn Chakram I");
                player.moveTo(target.position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(player, target.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(player, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("thorn_chakram", 1)));
            })
            .thenExecuteAfter(40, () -> {
                helper.assertTrue(target.getHealth() < start, "the pressed Thorn Chakram damages its target: " + target.getHealth());
                target.discard();
            })
            .thenSucceed();
    }

    /**
     * A Hazen spellbook ({@code energized_core_spellbook}, an Iron's {@code SpellBook}) takes an Ars spell bound
     * by the ritual route exactly like an Iron's book: one sidecar entry, one proxy pool id, and the bound
     * entry casts from the Hazen book with its observable effect (a hurt caster is healed).
     */
    @GameTest(template = "platform", batch = "ans_hazennstuff_bind")
    public static void hnsLoaded_aHazenSpellbookBindsAndCastsAnArsSpell(GameTestHelper helper) {
        if (skip(helper)) return;
        Item bookItem = item("energized_core_spellbook");
        helper.assertTrue(bookItem != Items.AIR, "Energized Core Spellbook registered");
        ServerPlayer player = IronsInscriptionTableGameTests.scenarioPlayer(helper, "hns_bind");
        ItemStack carrier = com.otectus.arsnspells.spell.ArsSpellExportUtil.createIronsScrollCarrier(
            new Spell(MethodSelf.INSTANCE, com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal.INSTANCE),
            "Hazen Heal", "arcane", "spark");
        helper.assertTrue(!carrier.isEmpty(), "export yields an Iron's scroll carrier");
        ItemStack book = new ItemStack(bookItem);
        var result = com.otectus.arsnspells.spell.IronsSpellbookBinder.bind(player, carrier, book,
            com.otectus.arsnspells.spell.IronsSpellbookBinder.Caller.RITUAL);
        helper.assertTrue(result.wasAdded(), "the ritual route binds into the Hazen spellbook: " + result);
        var sidecar = com.otectus.arsnspells.spell.CrossModSpellComponents.get(book);
        helper.assertTrue(sidecar.size() == 1, "exactly one ANS entry in the Hazen book, found " + sidecar.size());
        Set<Integer> pool = com.otectus.arsnspells.spell.CrossModSpellComponents.usedProxyPoolIds(sidecar);
        helper.assertTrue(pool.size() == 1, "one proxy pool id allocated, got " + pool);
        player.setGameMode(GameType.CREATIVE);
        player.setHealth(10.0f);
        helper.assertTrue(IronsTableDriver.castBoundProxyFromMainHand(player, book, pool.iterator().next()),
            "Iron's initiates the bound proxy cast from the Hazen spellbook");
        helper.assertTrue(player.getHealth() > 10.0f, "the spell bound in the Hazen book heals its caster: " + player.getHealth());
        helper.succeed();
    }

    /**
     * Amplify and Dampen move a Hazen glyph along Hazen's own levels: Amplify adds at most two levels
     * ({@code GlyphArithmetic.MAX_AMPLIFY_LEVELS}) and never past Hazen's maximum (IX takes one, X none), II
     * accepts Dampen while I does not, and a cast of I with two Amplify runs at level III and hits harder than
     * a plain cast of I.
     */
    @GameTest(template = "platform", batch = "ans_hazennstuff_augment", timeoutTicks = 200)
    public static void hnsLoaded_amplifyAndDampenMoveAHazenGlyphAlongItsLevels(GameTestHelper helper) {
        if (skip(helper)) return;
        var amplify = com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify.INSTANCE;
        var dampen = com.hollingsworth.arsnouveau.common.spell.augment.AugmentDampen.INSTANCE;
        CatalogEntry entry = ImportedGlyphCatalog.get().entry(id("syringe_barrage"));
        helper.assertTrue(entry != null && entry.minLevel() == 1 && entry.maxLevel() == 10, "Syringe Barrage spans I..X: " + entry);
        int[] limits = {glyph("syringe_barrage", 1).getAugmentLimit(amplify.getRegistryName()),
            glyph("syringe_barrage", 9).getAugmentLimit(amplify.getRegistryName()),
            glyph("syringe_barrage", 10).getAugmentLimit(amplify.getRegistryName())};
        helper.assertTrue(limits[0] == 2 && limits[1] == 1 && limits[2] == 0,
            "Amplify limits for Syringe Barrage I, IX, X are 2, 1, 0: " + java.util.Arrays.toString(limits));
        helper.assertTrue(!glyph("syringe_barrage", 1).compatibleAugments.contains(dampen)
            && glyph("syringe_barrage", 2).compatibleAugments.contains(dampen), "Dampen applies above level I only");

        ServerPlayer plain = CastReviewGameTests.caster(helper, "hns_aug_plain");
        ServerPlayer amplified = CastReviewGameTests.caster(helper, "hns_aug_amp");
        ServerPlayer dampened = CastReviewGameTests.caster(helper, "hns_aug_damp");
        for (ServerPlayer p : List.of(plain, amplified, dampened)) GlyphSessions.clearOutcomes(p.getUUID());
        Pig plainTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 0.8));
        Pig amplifiedTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 2.5));
        Pig dampenedTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 4.2));
        castAt(plain, plainTarget, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("syringe_barrage", 1)));
        castAt(amplified, amplifiedTarget, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("syringe_barrage", 1), amplify, amplify));
        castAt(dampened, dampenedTarget, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("syringe_barrage", 5), dampen));

        helper.runAfterDelay(60, () -> {
            helper.assertTrue(appliedAt(plain, 1), "plain Syringe Barrage I runs at level 1: " + GlyphSessions.outcomes(plain.getUUID()));
            helper.assertTrue(appliedAt(amplified, 3), "Syringe Barrage I + Amplify x2 runs at level 3: " + GlyphSessions.outcomes(amplified.getUUID()));
            helper.assertTrue(appliedAt(dampened, 4), "Syringe Barrage V + Dampen runs at level 4: " + GlyphSessions.outcomes(dampened.getUUID()));
            float plainDamage = 500.0f - plainTarget.getHealth();
            float amplifiedDamage = 500.0f - amplifiedTarget.getHealth();
            helper.assertTrue(plainDamage > 0, "plain Syringe Barrage I damages its target: " + plainDamage);
            helper.assertTrue(amplifiedDamage > plainDamage, "Amplify raises the native level and so the damage: "
                + plainDamage + " vs " + amplifiedDamage);
            helper.assertTrue(dampenedTarget.getHealth() < 500.0f, "the dampened cast still damages its target");
            helper.succeed();
        });
    }

    /**
     * Hazen's weapons raise their own spells by one level while held in either hand (the Thorn Chakram adds a
     * level to Thorn Chakram) through Iron's {@code ModifySpellLevelEvent}, but Hazen registers those listeners
     * with {@code @EventBusSubscriber(Dist.CLIENT)}: they exist only on a physical client (single player, LAN
     * host), never on a dedicated server, for native casts and glyphs alike. An imported glyph resolves its
     * level through Iron's own {@code getLevelFor} once per occurrence, so it gets exactly what a native cast
     * gets on the same side. This checks that parity on the GameTest server: with the weapon held, the glyph is
     * priced and cast at the level Iron's itself resolves for that caster.
     */
    @GameTest(template = "platform", batch = "ans_hazennstuff_weapon", timeoutTicks = 200)
    public static void hnsLoaded_heldWeaponLevelBonusFollowsIronsOwnLevelRule(GameTestHelper helper) {
        if (skip(helper)) return;
        Item weapon = item("thorn_chakram");
        helper.assertTrue(weapon != Items.AIR, "the Thorn Chakram weapon is registered");
        ServerPlayer armed = CastReviewGameTests.caster(helper, "hns_wpn_armed");
        GlyphSessions.clearOutcomes(armed.getUUID());
        armed.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(weapon));
        var bridge = IronGlyphBridges.get();
        int nativeLevel = bridge.levelFor(id("thorn_chakram"), 1, armed);
        boolean clientSide = net.neoforged.fml.loading.FMLEnvironment.dist.isClient();
        helper.assertTrue(nativeLevel == (clientSide ? 2 : 1), "Iron's resolves Thorn Chakram I held with the weapon to level "
            + nativeLevel + " on the " + net.neoforged.fml.loading.FMLEnvironment.dist + " side");
        Pig target = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 2.5));
        castAt(armed, target, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("thorn_chakram", 1)));
        String price = "Iron's price " + bridge.manaCost(id("thorn_chakram"), nativeLevel);
        helper.runAfterDelay(60, () -> {
            var outcomes = GlyphSessions.outcomes(armed.getUUID());
            armed.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            helper.assertTrue(outcomes.stream().anyMatch(o -> o.spell().equals(id("thorn_chakram"))
                    && o.outcome() == GlyphOutcome.EFFECT_APPLIED && o.detail().contains(price)),
                "the glyph is priced at Iron's own level " + nativeLevel + " (" + price + "): " + outcomes);
            helper.assertTrue(target.getHealth() < 500.0f, "the glyph hits its target");
            helper.succeed();
        });
    }

    private static void castAt(ServerPlayer caster, Pig target, Spell spell) {
        caster.moveTo(target.position().subtract(1.8, 0.0, 0.0));
        ImportedGlyphGameTests.aim(caster, target.getBoundingBox().getCenter());
        ImportedGlyphGameTests.cast(caster, spell);
    }

    private static boolean appliedAt(ServerPlayer caster, int level) {
        return GlyphSessions.outcomes(caster.getUUID()).stream().anyMatch(o -> o.spell().equals(id("syringe_barrage"))
            && o.level() == level && o.outcome() == GlyphOutcome.EFFECT_APPLIED);
    }

    /**
     * Removal: with Hazen 'n Stuff uninstalled from a world that used it, the retained copy of the catalog
     * ANS kept ({@code config/ars_n_spells/retained_glyph_catalogs/hazennstuff@*.json}) keeps every Hazen glyph
     * id registered and dormant ("package missing"), so spells and knowledge that name them still decode.
     * Runs only in that state (Hazen absent, its retained copy present: a world first run with
     * {@code -PwithHazenNStuff}, then without); every other profile records a skip.
     */
    @GameTest(template = "platform", batch = BATCH)
    public static void hnsRemoved_retainedIdentitiesStayRegisteredDormantAndDecodable(GameTestHelper helper) {
        CatalogEntry syringe = ImportedGlyphCatalog.get().entry(id("syringe_barrage"));
        boolean removedState = !net.neoforged.fml.ModList.get().isLoaded(MODID) && syringe != null;
        if (!removedState) {
            ScenarioReport.skipped("hazennstuff_removed", "HazenNStuffGameTests#hnsRemoved_retainedIdentitiesStayRegisteredDormantAndDecodable");
            helper.succeed();
            return;
        }
        ScenarioReport.executed("HazenNStuffGameTests#hnsRemoved_retainedIdentitiesStayRegisteredDormantAndDecodable");
        List<String> problems = new ArrayList<>();
        int identities = 0;
        for (CatalogEntry entry : ImportedGlyphCatalog.get().entries()) {
            if (!MODID.equals(entry.spellId().getNamespace())) continue;
            if (!entry.retired() || !entry.sourceCatalog().startsWith(
                    com.otectus.arsnspells.glyph.catalog.RetainedCatalogs.SOURCE_PREFIX)) {
                problems.add(entry.spellId() + " not retired from a retained copy: " + entry.sourceCatalog());
            }
            for (int level = entry.minLevel(); level <= entry.registeredMax(); level++) {
                ImportedGlyphKey key = new ImportedGlyphKey(entry.spellId(), level);
                identities++;
                if (ImportedGlyphRegistration.effect(key) == null) { problems.add(key + " unregistered"); continue; }
                Dormancy state = GlyphBehavior.variant(key).dormancy();
                if (state != Dormancy.PACKAGE_MISSING) problems.add(key + " is " + state);
            }
        }
        helper.assertTrue(identities == 380, "all 380 Hazen glyph ids stay registered, found " + identities);
        helper.assertTrue(problems.isEmpty(), "every retained Hazen identity is dormant for PACKAGE_MISSING: " + problems);
        Spell stored = ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("syringe_barrage", 3));
        var encoded = Spell.CODEC.codec().encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, stored).result().orElseThrow();
        Spell decoded = Spell.CODEC.codec().parse(net.minecraft.nbt.NbtOps.INSTANCE, encoded).result().orElseThrow();
        helper.assertTrue(decoded.unsafeList().size() == 2 && decoded.unsafeList().get(1) == glyph("syringe_barrage", 3),
            "a stored spell naming a Hazen glyph decodes whole while the package is missing: " + decoded.unsafeList());
        helper.succeed();
    }

    /** Damage and impact events per entity UUID, for failure messages (the sweep's diagnostics). */
    private static final java.util.Map<java.util.UUID, List<String>> EVENTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile boolean eventsRecorded;

    private static synchronized void recordEvents() {
        if (eventsRecorded) return;
        eventsRecorded = true;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, true,
            net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent.class, e -> note(e.getEntity(),
                "incoming " + e.getAmount() + " " + e.getSource().getMsgId() + " from "
                    + (e.getSource().getDirectEntity() == null ? "-" : e.getSource().getDirectEntity().getType().toShortString())
                    + (e.isCanceled() ? " CANCELED" : "")));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post.class,
            e -> note(e.getEntity(), "dealt " + e.getNewDamage()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, true,
            net.neoforged.neoforge.event.entity.ProjectileImpactEvent.class, e -> {
                var hit = e.getRayTraceResult();
                note(e.getProjectile(), "impact " + hit.getType() + (hit instanceof net.minecraft.world.phys.EntityHitResult eh
                    ? " " + eh.getEntity().getType().toShortString() : "") + (e.isCanceled() ? " CANCELED" : ""));
            });
    }

    private static Vec3 parse(String vec) {
        String[] xyz = vec.replaceAll("[()]", "").split(",\\s*");
        return new Vec3(Double.parseDouble(xyz[0]), Double.parseDouble(xyz[1]), Double.parseDouble(xyz[2]));
    }

    private static void note(Entity entity, String what) {
        if (entity instanceof ServerPlayer) return;
        List<String> list = EVENTS.computeIfAbsent(entity.getUUID(), u -> java.util.Collections.synchronizedList(new ArrayList<>()));
        if (list.size() < 12) list.add(entity.tickCount + ":" + what);
    }

    /** What a sweep scenario must observe in the world, beyond the runtime's own outcome record. */
    private enum Observation { TARGET_DAMAGED, CASTER_MOVED, SUMMONED, CASTER_EFFECT, PROJECTILE_DEFLECTED, LAUNCHED }

    /**
     * Where the caster and the target stand, how high above the target's centre the caster aims, and whether
     * the glyph is delivered by an Ars projectile (beyond Touch reach). Most spells run at the shared sweep
     * spots: caster at STAND, the target two blocks ahead, aimed at its centre, by Touch. Measured exceptions,
     * each also true of the spell cast natively:
     * <ul>
     *   <li>Cosmic Bolt and Razorblade Typhoon fired steeply down at a target two blocks away do not register
     *   the hit natively either (a native cast at that range left the pig untouched; across the platform
     *   diagonal it hit), so they cross the diagonal, delivered by an Ars projectile.</li>
     *   <li>Trident Jetstream spawns its tridents about a block below the caster's eye, so aimed at a target's
     *   centre they meet the floor first; the caster aims a block high, across the diagonal.</li>
     *   <li>Dazzling Obliteration spawns its petalblades three blocks to the caster's left, inside the
     *   harness's barrier wall from the middle of the 5x5 platform, and they keep the pitch the caster aims
     *   with, so aimed down at a nearby target they dive into the floor before their homing turns them. The
     *   caster stands in a corner looking along the edge (the blades start three blocks in), and the target
     *   stands on a one-block pedestal at the caster's eye level. Even so their turning circle is wider than
     *   the platform, so this spell's observation is the launched blade, not damage.</li>
     * </ul>
     */
    private record Setup(Vec3 caster, Vec3 target, double aimRaise, boolean arsProjectile) {}

    private static Setup setup(CatalogEntry entry) {
        Vec3 corner = new Vec3(0.5, 2.0, 0.5), opposite = new Vec3(4.5, 2.0, 4.5);
        return switch (entry.spellId().getPath()) {
            case "cosmic_bolt", "razorblade_typhoon" -> new Setup(corner, opposite, 0.0, true);
            case "trident_jetstream" -> new Setup(corner, opposite, 1.0, false);
            case "dazzling_obliteration" -> new Setup(opposite, new Vec3(2.0, 3.0, 4.5), 0.0, false);
            default -> new Setup(ImportedGlyphGameTests.STAND, ImportedGlyphGameTests.TARGET, 0.0, false);
        };
    }

    private static Observation observation(CatalogEntry entry) {
        String path = entry.spellId().getPath();
        if ("moonkissed".equals(path)) return Observation.CASTER_EFFECT;
        if ("parry".equals(path)) return Observation.PROJECTILE_DEFLECTED;
        // Its petalblades turn too wide for the 5x5 platform (see setup), so the harness proves the launch:
        // a caster-owned petalblade from Hazen's own onCast, flying at the target.
        if ("dazzling_obliteration".equals(path)) return Observation.LAUNCHED;
        String adapter = entry.adapter().toString();
        if ("ars_n_spells:teleport".equals(adapter)) return Observation.CASTER_MOVED;
        if ("ars_n_spells:summon".equals(adapter)) return Observation.SUMMONED;
        return Observation.TARGET_DAMAGED;
    }

    /**
     * The {@code glyph_smoke_hazennstuff_*} runner (see {@link ImportedGlyphSmokeGameTests#ADDON_SWEEP_CATALOGS}).
     * The glyph is cast through a real Ars spellbook by a survival caster, and the scenario passes only when
     * the runtime records the effect (or a completed channel) and the world shows it: a sturdy pig in front
     * loses health, the caster is displaced, a Hazen entity appears, the caster gains Moonkissed, or an
     * incoming arrow is re-owned by the caster (Parry).
     */
    static void observedSmoke(GameTestHelper helper, CatalogEntry entry, int level, String scenario) {
        // Generated only while Hazen 'n Stuff is loaded and its catalog entry exists, so no OptionalModGate
        // (a generated test has no @GameTest method for it to name).
        ScenarioReport.executed("ImportedGlyphSmokeGameTests#" + scenario);
        ImportedIronEffect effect = ImportedGlyphRegistration.effect(new ImportedGlyphKey(entry.spellId(), level));
        helper.assertTrue(GlyphBehavior.variant(effect.key()).dormancy() == Dormancy.AVAILABLE,
            entry.spellId() + " level " + level + " must be available, got " + GlyphBehavior.variant(effect.key()).dormancy());
        ServerPlayer player = ImportedGlyphGameTests.caster(helper, scenario, GameType.SURVIVAL);
        ImportedGlyphGameTests.fund(player);
        if (entry.requiresLearning()) IronsProxyCastDriver.learnSpell(player, entry.spellId().toString());
        GlyphSessions.clearOutcomes(player.getUUID());

        Observation observation = observation(entry);
        // Hazen drops some spells from above the target (Shooting Star); the harness's barrier ceiling would
        // stop them, so open the sky over the platform. GameTest clears 20 blocks above each structure.
        for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) for (int y = 4; y <= 14; y++)
            helper.setBlock(new net.minecraft.core.BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR);
        IronsProxyCastDriver.recordTeleports();
        recordEvents();
        IronsProxyCastDriver.forgetTeleport(player.getUUID());
        Setup setup = setup(entry);
        player.moveTo(helper.absoluteVec(setup.caster()));
        Vec3 start = player.position();
        Pig pig = null;
        Arrow arrow = null;
        AABB around = new AABB(helper.absoluteVec(Vec3.ZERO), helper.absoluteVec(new Vec3(8, 6, 8))).inflate(8);
        Set<java.util.UUID> before = new HashSet<>();
        Spell spell;
        switch (observation) {
            case CASTER_MOVED -> {
                // The floor two blocks ahead, under the harness ceiling (as in the base sweep).
                ImportedGlyphGameTests.aim(player, helper.absoluteVec(new Vec3(3.5, 2.0, 2.5)));
                spell = new Spell(MethodTouch.INSTANCE, effect);
            }
            case SUMMONED -> {
                helper.getLevel().getEntities((Entity) null, around, e -> MODID.equals(
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace())).forEach(e -> before.add(e.getUUID()));
                ImportedGlyphGameTests.aim(player, helper.absoluteVec(new Vec3(3.5, 2.0, 2.5)));
                spell = new Spell(MethodTouch.INSTANCE, effect);
            }
            case CASTER_EFFECT -> spell = new Spell(MethodSelf.INSTANCE, effect);
            default -> {
                if (setup.target().y > 2.0) {
                    helper.setBlock(net.minecraft.core.BlockPos.containing(setup.target()).below(),
                        net.minecraft.world.level.block.Blocks.POLISHED_ANDESITE);
                }
                pig = CastReviewGameTests.sturdyPig(helper, setup.target());
                ImportedGlyphGameTests.aim(player, pig.getBoundingBox().getCenter().add(0, setup.aimRaise(), 0));
                if (observation == Observation.PROJECTILE_DEFLECTED) {
                    // Parry takes the projectiles within 0.85 (dot) of the caster's facing, measured from the
                    // caster's centre: an arrow hanging level with it, just ahead, aimed straight at.
                    Vec3 at = player.getBoundingBox().getCenter().add(1.2, 0, 0);
                    arrow = new Arrow(EntityType.ARROW, helper.getLevel());
                    arrow.setOwner(pig);
                    arrow.setNoGravity(true);
                    arrow.moveTo(at.x, at.y, at.z);
                    arrow.setDeltaMovement(Vec3.ZERO);
                    helper.getLevel().addFreshEntity(arrow);
                    player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                        new Vec3(at.x, player.getEyeY(), at.z));
                    player.setYHeadRot(player.getYRot());
                }
                spell = new Spell(entry.target() == CatalogEntry.TargetKind.SELF ? MethodSelf.INSTANCE
                    : setup.arsProjectile() ? com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile.INSTANCE : MethodTouch.INSTANCE, effect);
            }
        }
        ImportedGlyphGameTests.cast(player, spell);

        final Pig target = pig;
        final Arrow incoming = arrow;
        // Diagnostics: every Hazen entity seen near the test, with where it first and last was.
        java.util.Map<java.util.UUID, String[]> seenEntities = new java.util.LinkedHashMap<>();
        java.util.Map<java.util.UUID, Entity> seenRefs = new java.util.LinkedHashMap<>();
        helper.succeedWhen(() -> {
            for (Entity e : helper.getLevel().getEntities((Entity) null, around, e -> MODID.equals(
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace()))) {
                String pos = helper.relativeVec(e.position()).toString();
                if (seenRefs.putIfAbsent(e.getUUID(), e) == null) {
                    Vec3 from = e.position(), to = from.add(e.getDeltaMovement());
                    var clip = helper.getLevel().clip(new net.minecraft.world.level.ClipContext(from, to,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, e));
                    note(e, "probe age=" + e.tickCount + " clip=" + clip.getType() + (clip.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                        ? " " + helper.relativePos(clip.getBlockPos()) + " " + helper.getLevel().getBlockState(clip.getBlockPos()) : "")
                        + " path-entities=" + helper.getLevel().getEntities(e, e.getBoundingBox().expandTowards(e.getDeltaMovement()).inflate(0.3))
                            .stream().map(x -> x.getType().toShortString() + "@" + helper.relativeVec(x.position())).toList()
                        + " owner=" + (e instanceof net.minecraft.world.entity.projectile.Projectile pr && pr.getOwner() != null ? pr.getOwner().getType().toShortString() : "-"));
                }
                seenEntities.computeIfAbsent(e.getUUID(), u -> new String[] {
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), pos, pos })[2] = pos;
            }
            var outcomes = GlyphSessions.outcomes(player.getUUID()).stream()
                .filter(o -> o.spell().equals(entry.spellId())).toList();
            boolean done = outcomes.stream().anyMatch(o -> entry.channelled() ? o.outcome() == GlyphOutcome.COMPLETED
                : o.outcome() == GlyphOutcome.EFFECT_APPLIED);
            helper.assertTrue(done, entry.spellId() + " (" + entry.adapter() + ", " + entry.target() + ") must "
                + (entry.channelled() ? "complete its channel" : "apply its effect") + "; outcomes so far: " + outcomes);
            String seen = switch (observation) {
                case TARGET_DAMAGED -> {
                    helper.assertTrue(!target.isAlive() || target.getHealth() < target.getMaxHealth(),
                        entry.spellId() + " level " + level + " must damage the pig in front of the caster; health "
                            + target.getHealth() + "/" + target.getMaxHealth() + "; Hazen entities seen (first -> last, relative): "
                            + seenEntities.entrySet().stream().map(s -> s.getValue()[0] + " " + s.getValue()[1] + " -> " + s.getValue()[2]
                                + " removed=" + seenRefs.get(s.getKey()).getRemovalReason() + " age=" + seenRefs.get(s.getKey()).tickCount
                                + " v=" + seenRefs.get(s.getKey()).getDeltaMovement() + " events=" + EVENTS.get(s.getKey())).toList()
                            + "; pig events=" + EVENTS.get(target.getUUID()));
                    yield "pig health " + target.getHealth() + "/" + target.getMaxHealth();
                }
                case CASTER_MOVED -> {
                    // A harness player's connection drops teleports, so the evidence is the teleport Iron's own
                    // Utils.handleSpellTeleport requested for the caster (its SpellTeleportEvent).
                    Vec3 requested = IronsProxyCastDriver.lastTeleport(player.getUUID());
                    helper.assertTrue(requested != null, entry.spellId() + " level " + level + " must teleport the caster");
                    double moved = requested.distanceTo(start);
                    helper.assertTrue(moved > 0.5, entry.spellId() + " level " + level + " must send the caster somewhere else; "
                        + "requested " + requested + " from " + start);
                    yield "caster teleport requested " + String.format(java.util.Locale.ROOT, "%.2f", moved) + " blocks";
                }
                case SUMMONED -> {
                    var fresh = helper.getLevel().getEntities((Entity) null, around, e -> MODID.equals(
                        BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace()) && !before.contains(e.getUUID()));
                    helper.assertTrue(!fresh.isEmpty(), entry.spellId() + " level " + level + " must bring a Hazen entity into the world");
                    yield "summoned " + fresh.stream().map(e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()).distinct().toList();
                }
                case CASTER_EFFECT -> {
                    var holder = BuiltInRegistries.MOB_EFFECT.getHolder(id("moonkissed")).orElseThrow();
                    helper.assertTrue(player.hasEffect(holder), entry.spellId() + " level " + level + " must give the caster Moonkissed");
                    yield "caster has " + holder.getRegisteredName() + " amplifier " + player.getEffect(holder).getAmplifier();
                }
                case LAUNCHED -> {
                    var flown = seenEntities.entrySet().stream().filter(s -> seenRefs.get(s.getKey())
                            instanceof net.minecraft.world.entity.projectile.Projectile pr && pr.getOwner() == player)
                        .filter(s -> parse(s.getValue()[1]).distanceTo(parse(s.getValue()[2])) >= 2.0).map(s -> s.getValue()[0]).toList();
                    helper.assertTrue(!flown.isEmpty(), entry.spellId() + " level " + level
                        + " must launch a caster-owned Hazen projectile that flies at least two blocks; seen "
                        + seenEntities.values().stream().map(s -> s[0] + " " + s[1] + " -> " + s[2]).toList());
                    yield "launched " + flown;
                }
                case PROJECTILE_DEFLECTED -> {
                    helper.assertTrue(incoming.getOwner() == player, entry.spellId() + " level " + level
                        + " must take ownership of the incoming arrow; owner " + incoming.getOwner());
                    yield "arrow re-owned by the caster, speed " + String.format(java.util.Locale.ROOT, "%.2f", incoming.getDeltaMovement().length());
                }
            };
            LOGGER.info("[GlyphSmoke] spell={} level={} adapter={} target={} result=PASS observed=\"{}\" outcomes={}", entry.spellId(),
                level, entry.adapter().getPath(), entry.target(), seen, outcomes);
        });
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
}
