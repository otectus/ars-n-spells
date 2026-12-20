package com.otectus.arsnspells.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Mixin config plugin to conditionally apply optional-dependency mixins while never suppressing
 * required Ars Nouveau injections (ANS-30).
 *
 * <p>All early probes are strictly class-resource-only ({@code getResource("...class")}) so no
 * target class is loaded before downstream mixin configs prepare.
 */
public class ArsNSpellsMixinPlugin implements IMixinConfigPlugin {
    /** Mirrors {@code CastProbe.PROPERTY}; a mixin plugin must not load mod classes. */
    static final String CAST_PROBE_PROPERTY = "ans.gametest.castProbe";

    private boolean ironsPresent;
    private boolean ironsUtilsPresent = true;
    private boolean ironsMagicManagerPresent = true;
    private boolean ironsScrollPresent = true;
    private boolean ironsInscriptionTablePresent = true;
    private boolean ironsInscriptionResultSlotPresent = true;
    private boolean ironsInscriptionScreenPresent = true;
    private boolean ironsManaBarOverlayPresent = true;
    private boolean ironsSpellWheelOverlayPresent = true;
    private boolean ironsSpellBarOverlayPresent = true;
    private boolean raycastBuilderPresent;
    private boolean ironsJeiAnvilPresent;

    private boolean sanctifiedPresent;
    private boolean covenantSpellEventsPresent = true;
    private boolean covenantOverlayPresent = true;

    private boolean arsManaCapEventsPresent = true;
    private boolean arsItemButtonPresent = true;

    private boolean illageAndSpillagePresent;
    private boolean darkerMagicArmorPresent;
    private boolean arsCurioSpellbookPresent;
    private boolean curioBookSyncPacketPresent = true;

    @Override
    public void onLoad(String mixinPackage) {
        loadWithProbeForTesting(ArsNSpellsMixinPlugin::resourceExists);
    }

    /** Test seam allowing unit tests to verify every gate against simulated classpaths. */
    public void loadWithProbeForTesting(Predicate<String> probe) {
        // CRITICAL: do NOT classload these targets — other mods' mixins need them
        // un-loaded until the mixin processor reaches their config. getResource on
        // the .class path is the only safe probe inside an IMixinConfigPlugin.
        ironsPresent = probe.test("io/redspace/ironsspellbooks/api/spells/AbstractSpell.class")
            && probe.test("io/redspace/ironsspellbooks/api/magic/MagicData.class");
        ironsUtilsPresent = probe.test("io/redspace/ironsspellbooks/api/util/Utils.class");
        ironsMagicManagerPresent = probe.test("io/redspace/ironsspellbooks/capabilities/magic/MagicManager.class");
        ironsScrollPresent = probe.test("io/redspace/ironsspellbooks/item/Scroll.class");
        ironsInscriptionTablePresent = probe.test("io/redspace/ironsspellbooks/gui/inscription_table/InscriptionTableMenu.class");
        ironsInscriptionResultSlotPresent = probe.test("io/redspace/ironsspellbooks/gui/inscription_table/InscriptionTableMenu$5.class");
        ironsInscriptionScreenPresent = probe.test("io/redspace/ironsspellbooks/gui/inscription_table/InscriptionTableScreen.class");
        ironsManaBarOverlayPresent = probe.test("io/redspace/ironsspellbooks/gui/overlays/ManaBarOverlay.class");
        ironsSpellWheelOverlayPresent = probe.test("io/redspace/ironsspellbooks/gui/overlays/SpellWheelOverlay.class");
        ironsSpellBarOverlayPresent = probe.test("io/redspace/ironsspellbooks/gui/overlays/SpellBarOverlay.class");
        raycastBuilderPresent = probe.test("io/redspace/ironsspellbooks/api/util/RaycastBuilder.class");
        ironsJeiAnvilPresent = probe.test("io/redspace/ironsspellbooks/jei/ArcaneAnvilRecipeMaker.class")
            && probe.test("mezz/jei/api/IModPlugin.class");

        sanctifiedPresent = probe.test("net/llenzzz/covenant_of_the_seven/CovenantOfTheSeven.class");
        covenantSpellEventsPresent = probe.test("net/llenzzz/covenant_of_the_seven/events/ISSSpellEvents.class");
        covenantOverlayPresent = probe.test("net/llenzzz/covenant_of_the_seven/gui/ResourceBarOverlay.class");

        arsManaCapEventsPresent = probe.test("com/hollingsworth/arsnouveau/common/capability/ManaCapEvents.class");
        arsItemButtonPresent = probe.test("com/hollingsworth/arsnouveau/client/gui/buttons/ItemButton.class")
            && probe.test("com/hollingsworth/arsnouveau/client/gui/book/GlyphUnlockMenu.class");

        illageAndSpillagePresent = probe.test("com/yellowbrossproductions/illageandspillage/IllageAndSpillage.class");
        darkerMagicArmorPresent = probe.test("net/rev/darkermagic/item/WardenMageArmorItem.class");
        arsCurioSpellbookPresent = probe.test("com/codex/arscuriospellbook/network/CurioSpellbookActionPacket.class");
        curioBookSyncPacketPresent = probe.test("com/codex/arscuriospellbook/network/CurioBookSyncPacket.class");
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // GameTest-only dev-dist workarounds and cast probe.
        if (mixinClassName.endsWith("MixinCastProbe")) {
            return ironsPresent && Boolean.getBoolean(CAST_PROBE_PROPERTY);
        }
        if (mixinClassName.endsWith("MixinIllageSpillageDevDist")) {
            return illageAndSpillagePresent && Boolean.getBoolean(CAST_PROBE_PROPERTY);
        }
        if (mixinClassName.endsWith("MixinDarkerMagicArmorDevDist")) {
            return darkerMagicArmorPresent && Boolean.getBoolean(CAST_PROBE_PROPERTY);
        }
        if (mixinClassName.endsWith("MixinCurioBookSyncPacketDevDist")) {
            return arsCurioSpellbookPresent && curioBookSyncPacketPresent && Boolean.getBoolean(CAST_PROBE_PROPERTY);
        }

        // Optional Ars Curio Spellbook integration.
        if (mixinClassName.endsWith("MixinCurioSpellbookActionPacket")) {
            return arsCurioSpellbookPresent;
        }

        // Optional Covenant of the Seven integrations — matched to exact target classes.
        if (mixinClassName.endsWith("MixinSanctifiedAbstractSpell")) {
            return ironsPresent && sanctifiedPresent;
        }
        if (mixinClassName.endsWith("MixinCovenantSpellEvents") || mixinClassName.endsWith("MixinCovenantAuraReceipt")) {
            return ironsPresent && sanctifiedPresent && covenantSpellEventsPresent;
        }
        if (mixinClassName.endsWith("MixinResourceBarOverlay")) {
            return sanctifiedPresent && covenantOverlayPresent;
        }

        // Optional Ars-target mixins in compat.mixins.json.
        if (mixinClassName.endsWith("MixinArsPotionEffects")) {
            return ironsPresent && arsManaCapEventsPresent;
        }
        if (mixinClassName.endsWith("MixinItemButtonIngredientTooltip")) {
            return arsItemButtonPresent;
        }

        // Optional Iron's Spellbooks mixins — matched to exact target classes.
        if (mixinClassName.endsWith("MixinIronsAimHelpers")) {
            return ironsPresent && ironsUtilsPresent;
        }
        if (mixinClassName.endsWith("MixinIronsRaycastBuilder")) {
            return ironsPresent && raycastBuilderPresent;
        }
        if (mixinClassName.endsWith("MixinIronsArcaneAnvilRecipeMaker")) {
            return ironsPresent && ironsJeiAnvilPresent;
        }
        if (mixinClassName.endsWith("MixinIronsCastTicker") || mixinClassName.endsWith("MixinIronsManaRegen")) {
            return ironsPresent && ironsMagicManagerPresent;
        }
        if (mixinClassName.endsWith("MixinScrollItem")) {
            return ironsPresent && ironsScrollPresent;
        }
        if (mixinClassName.endsWith("MixinInscriptionTableMenu")) {
            return ironsPresent && ironsInscriptionTablePresent;
        }
        if (mixinClassName.endsWith("MixinInscriptionResultSlot")) {
            return ironsPresent && ironsInscriptionResultSlotPresent;
        }
        if (mixinClassName.endsWith("MixinInscriptionTableScreen")) {
            return ironsPresent && ironsInscriptionScreenPresent;
        }
        if (mixinClassName.endsWith("MixinIronsManaBarVisibility")) {
            return ironsPresent && ironsManaBarOverlayPresent;
        }
        if (mixinClassName.endsWith("MixinSpellWheelOverlayIconContext")) {
            return ironsPresent && ironsSpellWheelOverlayPresent;
        }
        if (mixinClassName.endsWith("MixinSpellBarOverlayIconContext")) {
            return ironsPresent && ironsSpellBarOverlayPresent;
        }
        if (mixinClassName.endsWith("MixinClipContextGlyph")
            || mixinClassName.endsWith("MixinIronsSpellDamage")
            || mixinClassName.endsWith("MixinIronsMagicDataMana")
            || mixinClassName.endsWith("MixinIronsCastValidation")
            || mixinClassName.endsWith("MixinIronsCastPayment")
            || mixinClassName.endsWith("MagicDataAccessor")
            || mixinClassName.endsWith("MixinAbstractSpellArsIcon")
            || mixinClassName.endsWith("MixinItemStackIconContext")) {
            return ironsPresent;
        }

        // Required Ars Nouveau mixins in ars_n_spells.mixins.json are never suppressed:
        // missing required hooks must surface as an incompatible-dependency error rather
        // than silently producing a fake green launch.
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

    private static boolean resourceExists(String classFilePath) {
        return ArsNSpellsMixinPlugin.class.getClassLoader().getResource(classFilePath) != null;
    }
}
