package com.otectus.arsnspells.gametest;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.capability.IPlayerCap;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.otectus.arsnspells.block.GlyphPressBlockEntity;
import com.otectus.arsnspells.casting.PaymentTimeline;
import com.otectus.arsnspells.compat.DiscerningEldritchCompat;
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
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;

/**
 * Dedicated NeoForge 1.21.1 survival-acceptance GameTests for Discerning The Eldritch ({@code discerning_the_eldritch}).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class DiscerningTheEldritchGameTests {
    static final String MODID = "discerning_the_eldritch";
    private static final String BATCH = "ans_discerning_the_eldritch";

    private DiscerningTheEldritchGameTests() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static boolean skip(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, MODID)) return true;
        if (ImportedGlyphCatalog.get().entry(id("silence")) == null) {
            helper.fail("Discerning The Eldritch is loaded, but bundled catalog discerning_the_eldritch did not activate "
                + "(check ars_n_spells/bundled_catalogs/discerning_the_eldritch.json and config/ars_n_spells/bundled_catalogs.json)");
            return true;
        }
        return false;
    }

    private static ImportedIronEffect glyph(String spell, int level) {
        return ImportedGlyphRegistration.effect(new ImportedGlyphKey(id(spell), level));
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 550)
    public static void dteLoaded_schoolsSilenceAcrossAllEntryPointsAndRestrictedRituals(GameTestHelper helper) {
        if (skip(helper)) return;
        helper.assertTrue(IronsSchoolAttributes.power("discerning_the_eldritch:ritual") != null, "ritual power attribute resolves");
        helper.assertTrue(IronsSchoolAttributes.resistance("discerning_the_eldritch:ritual") != null, "ritual resistance attribute resolves");

        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.get();
        GlyphPressBlockEntity restrictPress = GlyphPressGameTests.press(helper);
        GlyphPressGameTests.load(restrictPress, IronGlyphBridges.get().scrollStack(id("soul_slice"), 1), 1, 10);
        GlyphPressGameTests.fillSource(restrictPress, 10000);
        for (String restricted : List.of("call_ascended_one", "conjure_gaoler", "libras_judgement",
            "ravenous_revenant", "soul_set_ablaze", "soul_slice", "zealous_harbinger")) {
            ResourceLocation spellId = id(restricted);
            helper.assertTrue(catalog.entry(spellId) == null && catalog.restricted(spellId) != null,
                restricted + " is restricted with zero player glyphs");
            ServerPlayer p = GlyphPressGameTests.player(helper, "dte_r_" + restricted);
            restrictPress.getItems().setStackInSlot(GlyphPressBlockEntity.SLOT_SCROLL, IronGlyphBridges.get().scrollStack(spellId, 1));
            var plan = restrictPress.plan(p);
            helper.assertTrue(plan.reason() == GlyphPressPlan.Reason.RESTRICTED_UPSTREAM,
                restricted + " refuses with RESTRICTED_UPSTREAM: " + plan.reason());
        }

        // Survival press -> learn -> cast Silence on a world target, then verify Silenced player blocks Ars + imported casts
        ServerPlayer caster = CastReviewGameTests.caster(helper, "dte_caster");
        ServerPlayer victim = CastReviewGameTests.caster(helper, "dte_victim");
        Pig silenceTarget = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 3.8));
        GlyphPressBlockEntity press = GlyphPressGameTests.press(helper);
        ImportedGlyphKey silenceKey = new ImportedGlyphKey(id("silence"), 1);

        GlyphPressGameTests.load(press, IronGlyphBridges.get().scrollStack(id("silence"), 1), 1,
            GlyphBehavior.current().variant(silenceKey).pressGems());
        GlyphPressGameTests.fillSource(press, 8000);
        var unlearnedPlan = press.plan(caster);
        helper.assertTrue(unlearnedPlan.reason() == GlyphPressPlan.Reason.NOT_LEARNED,
            "Unlearned caster refuses Silence I at Press with NOT_LEARNED, got " + unlearnedPlan.reason());
        IronsProxyCastDriver.learnSpell(caster, "discerning_the_eldritch:silence");
        var readyPlan = press.plan(caster);
        helper.assertTrue(readyPlan.reason() == GlyphPressPlan.Reason.OK, "Silence I plans cleanly after learning: " + readyPlan.reason());
        GlyphPressGameTests.request(caster, GlyphPressGameTests.open(caster, press), GlyphPressActionPayload.ACTION_INSCRIBE);

        MobEffect silenceMob = BuiltInRegistries.MOB_EFFECT.get(id("silence_potion_effect"));
        helper.assertTrue(silenceMob != null, "discerning_the_eldritch:silence_potion_effect registered");

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT)
                .is(ImportedGlyphRegistration.effect(silenceKey).getGlyph()), "Silence I glyph crafted"))
            .thenExecute(() -> {
                ItemStack crafted = press.getItems().getStackInSlot(GlyphPressBlockEntity.SLOT_OUTPUT).copy();
                caster.setItemInHand(InteractionHand.MAIN_HAND, crafted);
                crafted.use(helper.getLevel(), caster, InteractionHand.MAIN_HAND);
                IPlayerCap cap = CapabilityRegistry.getPlayerDataCap(caster);
                helper.assertTrue(cap.knowsGlyph(glyph("silence", 1)), "caster learns Silence I");

                IronsProxyCastDriver.learnSpell(caster, "discerning_the_eldritch:silence");
                caster.moveTo(silenceTarget.position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(caster, silenceTarget.getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(caster, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("silence", 1)));
            })
            .thenWaitUntil(() -> helper.assertTrue(DiscerningEldritchCompat.isSilenced(silenceTarget),
                "target receives Silence via imported cast"))
            .thenExecute(() -> {
                silenceTarget.discard();
                var silenceHolder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(silenceMob);
                victim.addEffect(new MobEffectInstance(silenceHolder, 200, 0));
                helper.assertTrue(DiscerningEldritchCompat.isSilenced(victim), "Silence effect active on victim");

                Spell nativeArs = new Spell().add(MethodSelf.INSTANCE).add(EffectHeal.INSTANCE);
                SpellResolver nativeResolver = new SpellResolver(new SpellContext(helper.getLevel(), nativeArs, victim, null));
                helper.assertTrue(!nativeResolver.canCast(victim), "Silence blocks native Ars SpellResolver.canCast");

                Spell importedSpell = ImportedGlyphGameTests.spell(MethodSelf.INSTANCE, glyph("abracadabra", 1));
                SpellResolver importedResolver = new SpellResolver(new SpellContext(helper.getLevel(), importedSpell, victim, null));
                helper.assertTrue(!importedResolver.canCast(victim), "Silence blocks imported glyph SpellResolver.canCast");

                PaymentTimeline.clear(victim.getUUID());
                ImportedGlyphGameTests.cast(victim, importedSpell);
                helper.assertTrue(PaymentTimeline.entries(victim.getUUID()).stream().noneMatch(e -> e.kind() == PaymentTimeline.Kind.COMMIT),
                    "Silence blocks imported glyph cast unpaid");

                victim.removeEffect(silenceHolder);
                helper.assertTrue(!DiscerningEldritchCompat.isSilenced(victim), "clearing Silence restores casting");
                helper.assertTrue(nativeResolver.canCast(victim), "native Ars SpellResolver.canCast succeeds after clearing Silence");
            })
            .thenSucceed();
    }

    @GameTest(template = "platform", batch = BATCH, timeoutTicks = 250)
    public static void dteLoaded_esotericEdgeReadsHeldWeaponAndExorcismPreservesInsanityRule(GameTestHelper helper) {
        if (skip(helper)) return;
        ServerPlayer emptyPlayer = CastReviewGameTests.caster(helper, "dte_edge_empty");
        ServerPlayer armedPlayer = CastReviewGameTests.caster(helper, "dte_edge_sword");
        IronsProxyCastDriver.learnSpell(emptyPlayer, "discerning_the_eldritch:esoteric_edge");
        IronsProxyCastDriver.learnSpell(armedPlayer, "discerning_the_eldritch:esoteric_edge");

        Pig pigEmpty = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 2.5));
        float emptyStart = pigEmpty.getHealth();
        emptyPlayer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        emptyPlayer.moveTo(pigEmpty.position().subtract(1.8, 0.0, 0.0));
        ImportedGlyphGameTests.aim(emptyPlayer, pigEmpty.getBoundingBox().getCenter());
        ImportedGlyphGameTests.cast(emptyPlayer, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("esoteric_edge", 1)));

        // Exorcism without insanity refuses unpaid via canBeCastedBy
        ServerPlayer sane = CastReviewGameTests.caster(helper, "dte_exorcism");
        IronsProxyCastDriver.learnSpell(sane, "discerning_the_eldritch:exorcism");
        AttachmentType<?> insanityMeter = NeoForgeRegistries.ATTACHMENT_TYPES.get(id("insanity_meter"));
        AttachmentType<?> isInsane = NeoForgeRegistries.ATTACHMENT_TYPES.get(id("is_insane"));
        helper.assertTrue(insanityMeter != null && isInsane != null, "DTE insanity attachments registered");
        sane.getData(insanityMeter);
        sane.getData(isInsane);
        helper.assertTrue(sane.hasData(insanityMeter) && sane.hasData(isInsane), "sane player has zero-insanity attachments initialized");
        PaymentTimeline.clear(sane.getUUID());
        ImportedGlyphGameTests.cast(sane, ImportedGlyphGameTests.spell(MethodSelf.INSTANCE, glyph("exorcism", 1)));

        float[] emptyDmg = new float[1];
        Pig[] pigArmed = new Pig[1];
        float[] armedStart = new float[1];

        helper.startSequence()
            .thenExecuteAfter(20, () -> {
                emptyDmg[0] = emptyStart - pigEmpty.getHealth();
                AABB cleanupBox = new AABB(pigEmpty.blockPosition()).inflate(16.0);
                pigEmpty.discard();
                helper.getLevel().getEntities((Entity) null, cleanupBox,
                    e -> "discerning_the_eldritch:esoteric_edge".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()))
                    .forEach(Entity::discard);

                pigArmed[0] = CastReviewGameTests.sturdyPig(helper, new Vec3(4.2, 2.0, 2.5));
                armedStart[0] = pigArmed[0].getHealth();
                ItemStack swordStack = new ItemStack(Items.NETHERITE_SWORD);
                armedPlayer.setItemSlot(EquipmentSlot.MAINHAND, swordStack);
                swordStack.forEachModifier(EquipmentSlot.MAINHAND, (attr, mod) -> {
                    var inst = armedPlayer.getAttribute(attr);
                    if (inst != null) {
                        inst.removeModifier(mod.id());
                        inst.addTransientModifier(mod);
                    }
                });
                armedPlayer.moveTo(pigArmed[0].position().subtract(1.8, 0.0, 0.0));
                ImportedGlyphGameTests.aim(armedPlayer, pigArmed[0].getBoundingBox().getCenter());
                ImportedGlyphGameTests.cast(armedPlayer, ImportedGlyphGameTests.spell(MethodTouch.INSTANCE, glyph("esoteric_edge", 1)));
            })
            .thenExecuteAfter(20, () -> {
                float armedDmg = armedStart[0] - pigArmed[0].getHealth();
                AABB cleanupBox = new AABB(pigArmed[0].blockPosition()).inflate(16.0);
                pigArmed[0].discard();
                helper.getLevel().getEntities((Entity) null, cleanupBox,
                    e -> "discerning_the_eldritch:esoteric_edge".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()))
                    .forEach(Entity::discard);
                helper.assertTrue(armedDmg > emptyDmg[0] && emptyDmg[0] > 0.0f,
                    "Esoteric Edge scales with held weapon damage (armed=" + armedDmg + " vs empty=" + emptyDmg[0] + ")");
                helper.assertTrue(PaymentTimeline.entries(sane.getUUID()).stream()
                        .noneMatch(e -> e.kind() == PaymentTimeline.Kind.COMMIT && e.label().startsWith("glyph:")),
                    "Exorcism refuses glyph payment when caster has no insanity");
                CastReviewGameTests.assertNetImportedDebit(helper, sane, 0.0);
            })
            .thenSucceed();
    }
}
