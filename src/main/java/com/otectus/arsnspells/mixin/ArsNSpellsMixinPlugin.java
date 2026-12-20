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
    /** Iron's 1.21.1-3.15.5+ has RaycastBuilder; 3.15.0..3.15.4 use Utils.internalRaycastForEntity. */
    private boolean raycastBuilderPresent;
    private boolean ironsJeiAnvilPresent;
    private boolean arsItemButtonPresent = true;

    @Override
    public void onLoad(String mixinPackage) {
        loadWithProbeForTesting(ArsNSpellsMixinPlugin::resourceExists);
    }

    /** Test seam allowing unit tests to verify every gate against simulated classpaths. */
    public void loadWithProbeForTesting(Predicate<String> probe) {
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
        arsItemButtonPresent = probe.test("com/hollingsworth/arsnouveau/client/gui/buttons/ItemButton.class")
            && probe.test("com/hollingsworth/arsnouveau/client/gui/book/GlyphUnlockMenu.class");
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // GameTest-only stand-in for another mod inside Iron's mana block.
        if (mixinClassName.endsWith("MixinCastProbe")) {
            return ironsPresent && Boolean.getBoolean(CAST_PROBE_PROPERTY);
        }

        // Optional client-only Ars tooltip deferral in compat.mixins.json.
        if (mixinClassName.endsWith("MixinItemButtonIngredientTooltip")) {
            return arsItemButtonPresent;
        }

        // Optional Iron's Spellbooks mixins — each matched strictly to its actual target class.
        if (mixinClassName.endsWith("MixinRaycastBuilderGlyph")) {
            return ironsPresent && raycastBuilderPresent;
        }
        if (mixinClassName.endsWith("MixinUtilsTargetBlockGlyph")) {
            return ironsPresent && ironsUtilsPresent;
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
        if (mixinClassName.endsWith("MixinIronsSpellPowerResonance")
            || mixinClassName.endsWith("MixinIronsMagicDataMana")
            || mixinClassName.endsWith("MixinIronsCastValidation")
            || mixinClassName.endsWith("MixinIronsCastPayment")
            || mixinClassName.endsWith("MagicDataAccessor")
            || mixinClassName.endsWith("MixinAbstractSpellArsIcon")
            || mixinClassName.endsWith("MixinItemStackIconContext")
            || mixinClassName.endsWith("MixinClipContextGlyph")) {
            return ironsPresent;
        }

        // Required Ars Nouveau mixins in ars_n_spells.mixins.json (including ManaCap,
        // ManaCapEvents, SpellResolver, StandardSpellValidator, AbstractAugment, and
        // the client spell-book browser hooks) are NEVER suppressed to fake a green launch.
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

    private static boolean resourceExists(String resourcePath) {
        return ArsNSpellsMixinPlugin.class.getClassLoader().getResource(resourcePath) != null;
    }
}
