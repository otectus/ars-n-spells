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
    /** Iron's 1.21.1-3.15.5+ has RaycastBuilder; 3.15.0..3.15.4 do not. */
    private boolean raycastBuilderPresent;
    /** ArcaneAnvilRecipeMaker is only loaded when Iron's JEI integration and JEI are present. */
    private boolean ironsJeiAnvilPresent;
    private boolean arsManaCapPresent;
    private boolean arsSpellResolverPresent;
    private boolean arsGlyphEditorPresent;

    @Override
    public void onLoad(String mixinPackage) {
        ironsPresent = resourceExists("io/redspace/ironsspellbooks/api/spells/AbstractSpell.class")
            && resourceExists("io/redspace/ironsspellbooks/api/magic/MagicData.class");
        raycastBuilderPresent = resourceExists("io/redspace/ironsspellbooks/api/util/RaycastBuilder.class");
        ironsJeiAnvilPresent = resourceExists("io/redspace/ironsspellbooks/jei/ArcaneAnvilRecipeMaker.class")
            && resourceExists("mezz/jei/api/IModPlugin.class");
        // Ars is a required dependency, but its version range is wide ([5.0.0,)),
        // so a future restructure could remove these targets. Probe them too so the
        // Ars-side mixins fail soft (skip) instead of crashing mod load on a class
        // rename. (require=0 on each inject covers method drift; this covers class drift.)
        arsManaCapPresent = resourceExists("com/hollingsworth/arsnouveau/common/capability/ManaCap.class")
            && resourceExists("com/hollingsworth/arsnouveau/common/capability/ManaData.class");
        arsSpellResolverPresent = resourceExists("com/hollingsworth/arsnouveau/api/spell/SpellResolver.class");
        arsGlyphEditorPresent = resourceExists("com/hollingsworth/arsnouveau/client/gui/book/GuiSpellBook.class")
            && resourceExists("com/hollingsworth/arsnouveau/client/gui/book/GlyphFormatter.class");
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
        if (mixinClassName.endsWith("MixinRaycastBuilderGlyph")) {
            return ironsPresent && raycastBuilderPresent;
        }
        if (mixinClassName.endsWith("MixinIronsArcaneAnvilRecipeMaker")) {
            return ironsPresent && ironsJeiAnvilPresent;
        }
        // ANS-CRIT-001: every mixin that names an Iron's class in its @Mixin target or
        // its own bytecode must be listed here. MixinIronsCastValidation and
        // MagicDataAccessor were once missing from this list, and an Iron's-less
        // dedicated server crashed in the mixin loader with NoClassDefFoundError before
        // any of the runtime gates could help.
        if (mixinClassName.endsWith("MixinIronsSpellPowerResonance")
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
            || mixinClassName.endsWith("MixinItemStackIconContext")
            || mixinClassName.endsWith("MixinUtilsTargetBlockGlyph")
            || mixinClassName.endsWith("MixinClipContextGlyph")) {
            return ironsPresent;
        }
        if (mixinClassName.endsWith("MixinManaCapability")) {
            return arsManaCapPresent;
        }
        if (mixinClassName.endsWith("MixinGuiSpellBookGlyphBrowser")
            || mixinClassName.endsWith("MixinGlyphUnlockMenuBrowser")
            || mixinClassName.endsWith("MixinCraftingButtonImportedWarning")) {
            return arsGlyphEditorPresent;
        }
        if (mixinClassName.endsWith("MixinSpellResolverMana")
            || mixinClassName.endsWith("MixinSpellResolverPreCast")) {
            return arsSpellResolverPresent;
        }
        // 3.4.0 imported-glyph hooks: Ars is required, so these apply wherever Ars's classes are.
        if (mixinClassName.endsWith("MixinStandardSpellValidator")
            || mixinClassName.endsWith("MixinImportedAugmentCost")
            || mixinClassName.endsWith("MixinManaCapGlyphBonus")) {
            return arsSpellResolverPresent;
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

    private static boolean resourceExists(String resourcePath) {
        return ArsNSpellsMixinPlugin.class.getClassLoader().getResource(resourcePath) != null;
    }
}
