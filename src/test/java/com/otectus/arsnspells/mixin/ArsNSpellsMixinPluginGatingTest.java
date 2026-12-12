package com.otectus.arsnspells.mixin;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-CRIT-001 — verifies that {@link ArsNSpellsMixinPlugin#shouldApplyMixin} now gates
 * {@code MixinIronsCastValidation} and {@code MagicDataAccessor} on Iron's presence.
 * Prior to the fix, both fell through to the unconditional {@code return true} path,
 * causing {@code NoClassDefFoundError} at mixin apply on Iron's-less servers.
 */
class ArsNSpellsMixinPluginGatingTest {

    private static ArsNSpellsMixinPlugin newPluginWithIronsPresent(boolean ironsPresent) throws Exception {
        ArsNSpellsMixinPlugin plugin = new ArsNSpellsMixinPlugin();
        Field f = ArsNSpellsMixinPlugin.class.getDeclaredField("ironsPresent");
        f.setAccessible(true);
        f.setBoolean(plugin, ironsPresent);
        return plugin;
    }

    @Test
    void mixinIronsCastValidation_isGatedOnIronsAbsence() throws Exception {
        ArsNSpellsMixinPlugin plugin = newPluginWithIronsPresent(false);
        boolean apply = plugin.shouldApplyMixin(
            "io.redspace.ironsspellbooks.api.spells.AbstractSpell",
            "com.otectus.arsnspells.mixin.irons.MixinIronsCastValidation");
        assertFalse(apply, "MixinIronsCastValidation must NOT apply when Iron's is absent");
    }

    @Test
    void mixinIronsCastValidation_appliesWhenIronsPresent() throws Exception {
        ArsNSpellsMixinPlugin plugin = newPluginWithIronsPresent(true);
        boolean apply = plugin.shouldApplyMixin(
            "io.redspace.ironsspellbooks.api.spells.AbstractSpell",
            "com.otectus.arsnspells.mixin.irons.MixinIronsCastValidation");
        assertTrue(apply, "MixinIronsCastValidation must apply when Iron's is present");
    }

    @Test
    void magicDataAccessor_isGatedOnIronsAbsence() throws Exception {
        ArsNSpellsMixinPlugin plugin = newPluginWithIronsPresent(false);
        boolean apply = plugin.shouldApplyMixin(
            "io.redspace.ironsspellbooks.api.magic.MagicData",
            "com.otectus.arsnspells.mixin.irons.MagicDataAccessor");
        assertFalse(apply, "MagicDataAccessor must NOT apply when Iron's is absent");
    }

    @Test
    void magicDataAccessor_appliesWhenIronsPresent() throws Exception {
        ArsNSpellsMixinPlugin plugin = newPluginWithIronsPresent(true);
        boolean apply = plugin.shouldApplyMixin(
            "io.redspace.ironsspellbooks.api.magic.MagicData",
            "com.otectus.arsnspells.mixin.irons.MagicDataAccessor");
        assertTrue(apply, "MagicDataAccessor must apply when Iron's is present");
    }

    @Test
    void existingIronsGatedMixins_stillGate() throws Exception {
        ArsNSpellsMixinPlugin plugin = newPluginWithIronsPresent(false);
        String[] gatedSuffixes = {
            "MixinIronsSpellDamage",
            "MixinIronsMagicDataMana",
            "MixinIronsCastTicker",
            "MixinIronsManaRegen",
            "MixinScrollItem",
            "MixinSanctifiedAbstractSpell",
            "MixinClipContextGlyph",
        };
        for (String suffix : gatedSuffixes) {
            String fqn = "com.otectus.arsnspells.mixin.irons." + suffix;
            assertFalse(plugin.shouldApplyMixin("any.target", fqn),
                suffix + " must NOT apply when Iron's is absent (regression check)");
        }
    }

    @Test
    void castProbeAppliesOnlyWithTheGameTestPropertyAndIrons() throws Exception {
        // MixinCastProbe stands in for another mod inside Iron's mana block during GameTests.
        // It must never apply in a normal game, and never without Iron's.
        String target = "io.redspace.ironsspellbooks.api.spells.AbstractSpell";
        String mixin = "com.otectus.arsnspells.mixin.gametest.MixinCastProbe";
        String property = "ans.gametest.castProbe";
        String previous = System.getProperty(property);
        try {
            System.clearProperty(property);
            assertFalse(newPluginWithIronsPresent(true).shouldApplyMixin(target, mixin),
                "the GameTest cast probe must not apply without its property");
            System.setProperty(property, "true");
            assertTrue(newPluginWithIronsPresent(true).shouldApplyMixin(target, mixin),
                "the GameTest cast probe applies when the GameTest run sets its property");
            assertFalse(newPluginWithIronsPresent(false).shouldApplyMixin(target, mixin),
                "the GameTest cast probe targets Iron's and must not apply without it");
        } finally {
            if (previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @Test
    void darkerMagicArmorDevDistAppliesOnlyWithGameTestPropertyAndModPresent() throws Exception {
        String target = "net.rev.darkermagic.item.WardenMageArmorItem";
        String mixin = "com.otectus.arsnspells.mixin.gametest.MixinDarkerMagicArmorDevDist";
        String property = "ans.gametest.castProbe";
        Field darkerField = ArsNSpellsMixinPlugin.class.getDeclaredField("darkerMagicArmorPresent");
        darkerField.setAccessible(true);
        String previous = System.getProperty(property);
        try {
            System.clearProperty(property);
            ArsNSpellsMixinPlugin presentNoProp = newPluginWithIronsPresent(false);
            darkerField.setBoolean(presentNoProp, true);
            assertFalse(presentNoProp.shouldApplyMixin(target, mixin),
                "the GameTest DarkerMagic dist workaround must not apply without its property");

            System.setProperty(property, "true");
            ArsNSpellsMixinPlugin presentWithProp = newPluginWithIronsPresent(false);
            darkerField.setBoolean(presentWithProp, true);
            assertTrue(presentWithProp.shouldApplyMixin(target, mixin),
                "the GameTest DarkerMagic dist workaround applies when present under GameTest");

            ArsNSpellsMixinPlugin absentWithProp = newPluginWithIronsPresent(false);
            darkerField.setBoolean(absentWithProp, false);
            assertFalse(absentWithProp.shouldApplyMixin(target, mixin),
                "the GameTest DarkerMagic dist workaround must not apply when DarkerMagic is absent");
        } finally {
            if (previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @Test
    void illageSpillageDevDistAppliesOnlyWithGameTestPropertyAndModPresent() throws Exception {
        String target = "com.yellowbrossproductions.illageandspillage.IllageAndSpillage";
        String mixin = "com.otectus.arsnspells.mixin.gametest.MixinIllageSpillageDevDist";
        String property = "ans.gametest.castProbe";
        Field illageField = ArsNSpellsMixinPlugin.class.getDeclaredField("illageAndSpillagePresent");
        illageField.setAccessible(true);
        String previous = System.getProperty(property);
        try {
            System.clearProperty(property);
            ArsNSpellsMixinPlugin presentNoProp = newPluginWithIronsPresent(false);
            illageField.setBoolean(presentNoProp, true);
            assertFalse(presentNoProp.shouldApplyMixin(target, mixin),
                "the GameTest Illage dist workaround must not apply without its property");

            System.setProperty(property, "true");
            ArsNSpellsMixinPlugin presentWithProp = newPluginWithIronsPresent(false);
            illageField.setBoolean(presentWithProp, true);
            assertTrue(presentWithProp.shouldApplyMixin(target, mixin),
                "the GameTest Illage dist workaround applies when present under GameTest");

            ArsNSpellsMixinPlugin absentWithProp = newPluginWithIronsPresent(false);
            illageField.setBoolean(absentWithProp, false);
            assertFalse(absentWithProp.shouldApplyMixin(target, mixin),
                "the GameTest Illage dist workaround must not apply when Illage and Spillage is absent");
        } finally {
            if (previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @Test
    void manaBarVisibilityAppliesOnlyWhenIronsIsPresent() throws Exception {
        String target = "io.redspace.ironsspellbooks.gui.overlays.ManaBarOverlay";
        String mixin = "com.otectus.arsnspells.mixin.irons.MixinIronsManaBarVisibility";
        assertFalse(newPluginWithIronsPresent(false).shouldApplyMixin(target, mixin));
        assertTrue(newPluginWithIronsPresent(true).shouldApplyMixin(target, mixin));
    }

    @Test
    void arcaneAnvilRecipeMaker_requiresIronsAndJei() throws Exception {
        String target = "io.redspace.ironsspellbooks.jei.ArcaneAnvilRecipeMaker";
        String mixin = "com.otectus.arsnspells.mixin.irons.MixinIronsArcaneAnvilRecipeMaker";
        Field jeiField = ArsNSpellsMixinPlugin.class.getDeclaredField("ironsJeiAnvilPresent");
        jeiField.setAccessible(true);

        ArsNSpellsMixinPlugin neither = newPluginWithIronsPresent(false);
        jeiField.setBoolean(neither, false);
        assertFalse(neither.shouldApplyMixin(target, mixin));

        ArsNSpellsMixinPlugin ironsOnly = newPluginWithIronsPresent(true);
        jeiField.setBoolean(ironsOnly, false);
        assertFalse(ironsOnly.shouldApplyMixin(target, mixin));

        ArsNSpellsMixinPlugin both = newPluginWithIronsPresent(true);
        jeiField.setBoolean(both, true);
        assertTrue(both.shouldApplyMixin(target, mixin));
    }

    @Test
    void arsMixinsAlwaysApply() throws Exception {
        ArsNSpellsMixinPlugin plugin = newPluginWithIronsPresent(false);
        String[] arsMixins = {
            "com.otectus.arsnspells.mixin.ars.MixinManaCapability",
            "com.otectus.arsnspells.mixin.ars.MixinSpellResolverMana",
            "com.otectus.arsnspells.mixin.ars.MixinSpellResolverPreCast",
            "com.otectus.arsnspells.mixin.ars.MixinSpellResolverContext",
        };
        for (String fqn : arsMixins) {
            assertTrue(plugin.shouldApplyMixin("any.target", fqn),
                fqn + " must apply unconditionally (Ars is a hard dependency)");
        }
    }

    @Test
    void mixinArsPotionEffects_isGatedOnIronsAbsence() throws Exception {
        // ANS 3.0.1: targets an Ars class but its bytecode references Iron's
        // AttributeRegistry — un-gated it crashed Iron's-less servers at boot
        // (ClassMetadataNotFoundException while transforming ManaCapEvents,
        // taking Ars Nouveau down with it). The inject is only meaningful when
        // Iron's is primary, so nothing is lost by gating.
        ArsNSpellsMixinPlugin plugin = newPluginWithIronsPresent(false);
        assertFalse(plugin.shouldApplyMixin(
                "com.hollingsworth.arsnouveau.common.event.ManaCapEvents",
                "com.otectus.arsnspells.mixin.ars.MixinArsPotionEffects"),
            "MixinArsPotionEffects must NOT apply when Iron's is absent");
    }

    @Test
    void mixinArsPotionEffects_appliesWhenIronsPresent() throws Exception {
        ArsNSpellsMixinPlugin plugin = newPluginWithIronsPresent(true);
        assertTrue(plugin.shouldApplyMixin(
                "com.hollingsworth.arsnouveau.common.event.ManaCapEvents",
                "com.otectus.arsnspells.mixin.ars.MixinArsPotionEffects"),
            "MixinArsPotionEffects must apply when Iron's is present");
    }

    @Test
    void resourceExists_returnsFalseForNonexistentResource() throws Exception {
        // Probe a guaranteed-absent .class path to confirm the probe is exception-safe.
        java.lang.reflect.Method probe = ArsNSpellsMixinPlugin.class
            .getDeclaredMethod("resourceExists", String.class);
        probe.setAccessible(true);
        boolean result = (boolean) probe.invoke(null,
            "com/example/definitely/not/a/real/Class.class");
        assertFalse(result,
            "resourceExists must return false for a non-existent .class path");
    }

    @Test
    void resourceExists_returnsTrueForJavaLangObject() throws Exception {
        // Sanity probe: java.lang.Object's .class file is on every Java classpath.
        java.lang.reflect.Method probe = ArsNSpellsMixinPlugin.class
            .getDeclaredMethod("resourceExists", String.class);
        probe.setAccessible(true);
        boolean result = (boolean) probe.invoke(null, "java/lang/Object.class");
        assertTrue(result, "resourceExists must return true for java/lang/Object.class");
    }
}
