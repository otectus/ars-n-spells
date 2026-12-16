package com.otectus.arsnspells.mixin;

import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.objectweb.asm.tree.ClassNode;

import java.util.List;
import java.util.Set;

/**
 * Mixin config plugin to conditionally apply Iron's Spellbooks mixins
 * when the dependency is present on the classpath.
 */
public class ArsNSpellsMixinPlugin implements IMixinConfigPlugin {
    /** Mirrors {@code CastProbe.PROPERTY}; a mixin plugin must not load mod classes. */
    static final String CAST_PROBE_PROPERTY = "ans.gametest.castProbe";
    private boolean ironsPresent;
    private boolean sanctifiedPresent;
    /** 3.4.0: Iron's 3.16.x has RaycastBuilder; 3.15.0 does not. */
    private boolean raycastBuilderPresent;
    /** ArcaneAnvilRecipeMaker is only loaded when Iron's JEI integration and JEI are present. */
    private boolean ironsJeiAnvilPresent;
    /** GameTest userdev workaround target for Illage and Spillage 1.2.8. */
    private boolean illageAndSpillagePresent;
    /** GameTest dedicated-server workaround target for Deeper and Darker: Spellbooks 1.4.0. */
    private boolean darkerMagicArmorPresent;
    private boolean arsCurioSpellbookPresent;

    @Override
    public void onLoad(String mixinPackage) {
        // CRITICAL: do NOT classload these targets — other mods' mixins need them
        // un-loaded until the mixin processor reaches their config. getResource on
        // the .class path is the only safe probe inside an IMixinConfigPlugin.
        //
        // Earlier this method called Class.forName(name, false, loader); even with
        // initialize=false the JVM still classloads the target, which broke
        // mixins.covenant_of_the_seven.json:irons_spellbooks.AbstractSpellMixin —
        // Covenant's AbstractSpellMixin could not transform AbstractSpell because
        // our probe had already loaded it. See `MixinTargetAlreadyLoadedException`
        // in latest.log of the deployment where this crash was observed.
        ironsPresent = resourceExists("io/redspace/ironsspellbooks/api/spells/AbstractSpell.class")
            && resourceExists("io/redspace/ironsspellbooks/api/magic/MagicData.class");
        // ANS-HIGH-009: probe the Covenant-of-the-Seven main class. The mod that
        // people call "Sanctified Legacy" is actually published as
        // `covenant_of_the_seven` (mod ID) with main class
        // `net.llenzzz.covenant_of_the_seven.CovenantOfTheSeven`. Same
        // classpath-only probe as the Iron's-class checks above — must not
        // classload.
        sanctifiedPresent = resourceExists("net/llenzzz/covenant_of_the_seven/CovenantOfTheSeven.class");
        raycastBuilderPresent = resourceExists("io/redspace/ironsspellbooks/api/util/RaycastBuilder.class");
        ironsJeiAnvilPresent = resourceExists("io/redspace/ironsspellbooks/jei/ArcaneAnvilRecipeMaker.class")
            && resourceExists("mezz/jei/api/IModPlugin.class");
        illageAndSpillagePresent = resourceExists("com/yellowbrossproductions/illageandspillage/IllageAndSpillage.class");
        darkerMagicArmorPresent = resourceExists("net/rev/darkermagic/item/WardenMageArmorItem.class");
        arsCurioSpellbookPresent = resourceExists("com/codex/arscuriospellbook/network/CurioSpellbookActionPacket.class");
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // GameTest-only stand-in for another mod inside Iron's mana block. Never applied in a
        // normal game: only the GameTest run configuration sets the property.
        if (mixinClassName.endsWith("MixinCastProbe")) {
            return ironsPresent && Boolean.getBoolean(CAST_PROBE_PROPERTY);
        }
        if (mixinClassName.endsWith("MixinIllageSpillageDevDist")) {
            return illageAndSpillagePresent && Boolean.getBoolean(CAST_PROBE_PROPERTY);
        }
        if (mixinClassName.endsWith("MixinDarkerMagicArmorDevDist")) {
            return darkerMagicArmorPresent && Boolean.getBoolean(CAST_PROBE_PROPERTY);
        }
        if (mixinClassName.endsWith("MixinCurioSpellbookActionPacket")) {
            return arsCurioSpellbookPresent;
        }
        if (mixinClassName.endsWith("MixinCurioBookSyncPacketDevDist")) {
            return arsCurioSpellbookPresent && Boolean.getBoolean(CAST_PROBE_PROPERTY);
        }
        // ANS-HIGH-009: MixinSanctifiedAbstractSpell needs BOTH Iron's (to load AbstractSpell)
        // AND Sanctified Legacy (which adds the canBeCraftedBy method). Without Sanctified,
        // require=0 saves us, but the explicit gate documents the intent and is robust to
        // future refactors that might add a require=1 inject.
        if (mixinClassName.endsWith("MixinSanctifiedAbstractSpell")) {
            return ironsPresent && sanctifiedPresent;
        }
        // Covenant's native ISSSpellEvents handlers are optional, but when they
        // are present they would independently zero Iron's mana and debit LP or
        // aura.  The 3.3.0 transaction path owns those decisions, so apply the
        // compatibility seam only when both optional mods are actually present.
        if (mixinClassName.endsWith("MixinCovenantSpellEvents") || mixinClassName.endsWith("MixinCovenantAuraReceipt")) {
            return ironsPresent && sanctifiedPresent;
        }
        // MixinResourceBarOverlay targets Covenant's ResourceBarOverlay (the actual
        // player-HUD overlay class — the prior MixinAuraContainerOverlay attempt
        // targeted the wrong class and silently no-op'd). The target won't exist
        // on a Covenant-less install, so gate on sanctifiedPresent.
        if (mixinClassName.endsWith("MixinResourceBarOverlay")) {
            return sanctifiedPresent;
        }
        // ANS 3.0.1: MixinArsPotionEffects targets an Ars class (so it isn't caught
        // by the Irons* gate below) but its bytecode references Iron's
        // AttributeRegistry — on an Iron's-less install the mixin pre-processor
        // dies with ClassMetadataNotFoundException and Ars Nouveau fails to load.
        // The inject is also only meaningful when Iron's is primary, so gating on
        // ironsPresent loses nothing.
        if (mixinClassName.endsWith("MixinArsPotionEffects")) {
            return ironsPresent;
        }
        // ANS-CRIT-001: MixinIronsCastValidation and MagicDataAccessor were missing
        // from this gated list — both directly target Iron's classes, so on an
        // Iron's-less server the mixin loader was crashing with NoClassDefFoundError.
        if (mixinClassName.endsWith("MixinIronsRaycastBuilder")) {
            return ironsPresent && raycastBuilderPresent;
        }
        if (mixinClassName.endsWith("MixinIronsArcaneAnvilRecipeMaker")) {
            return ironsPresent && ironsJeiAnvilPresent;
        }
        if (mixinClassName.endsWith("MixinIronsAimHelpers")
            || mixinClassName.endsWith("MixinClipContextGlyph")
            || mixinClassName.endsWith("MixinIronsSpellDamage")
            || mixinClassName.endsWith("MixinIronsMagicDataMana")
            || mixinClassName.endsWith("MixinIronsManaBarVisibility")
            || mixinClassName.endsWith("MixinIronsCastValidation")
            || mixinClassName.endsWith("MixinIronsCastPayment")
            || mixinClassName.endsWith("MixinIronsCastTicker")
            || mixinClassName.endsWith("MixinIronsManaRegen")
            || mixinClassName.endsWith("MagicDataAccessor")
            || mixinClassName.endsWith("MixinScrollItem")
            || mixinClassName.endsWith("MixinInscriptionTableMenu")
            || mixinClassName.endsWith("MixinInscriptionResultSlot")
            || mixinClassName.endsWith("MixinInscriptionTableScreen")
            || mixinClassName.endsWith("MixinAbstractSpellArsIcon")
            || mixinClassName.endsWith("MixinItemStackIconContext")) {
            return ironsPresent;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
        // No-op
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        // No-op
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        // No-op
    }

    /**
     * Probe a class file's existence on the classpath WITHOUT classloading it.
     *
     * <p>We used to call {@code Class.forName(name, false, loader)} here, but even
     * with {@code initialize=false} the JVM still classloads the target. That
     * broke other mods' mixin preparation when our probe ran inside {@code onLoad}
     * — any subsequent mixin targeting the probed class would fail with
     * {@code MixinTargetAlreadyLoadedException}. Specifically
     * {@code mixins.covenant_of_the_seven.json:irons_spellbooks.AbstractSpellMixin}
     * could not transform {@code AbstractSpell} after our probe touched it.
     *
     * <p>{@code getResource} on a {@code .class} path checks the classpath manifest
     * only — it never invokes the classloader's resolution step, so the target
     * stays un-loaded and downstream mixins can still attach.
     */
    private static boolean resourceExists(String classFilePath) {
        return ArsNSpellsMixinPlugin.class.getClassLoader().getResource(classFilePath) != null;
    }
}
