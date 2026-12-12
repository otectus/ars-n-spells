package com.otectus.arsnspells.mixin.irons;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.otectus.arsnspells.spell.irons.ArsCrossProxyRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Client-only: excludes ANS's internal {@code ars_cross_*} proxy spells before Iron's
 * {@code ArcaneAnvilRecipeMaker} constructs Arcane Anvil JEI recipes for every enabled spell.
 *
 * <p>Hiding them afterwards via {@code IRecipeManager.hideRecipes} triggers an expensive JEI
 * runtime recipe index rebuild (~12s in large packs). Filtering upstream avoids constructing the
 * ghost recipes in the first place while {@code IronsProxyRecipeHider} stays as a fast fallback.
 */
@Mixin(targets = "io.redspace.ironsspellbooks.jei.ArcaneAnvilRecipeMaker", remap = false)
public abstract class MixinIronsArcaneAnvilRecipeMaker {

    @WrapOperation(
        method = {"getScrollRecipes", "getAffinityAttuneRecipes"},
        at = @At(
            value = "INVOKE",
            target = "Lio/redspace/ironsspellbooks/api/registry/SpellRegistry;getEnabledSpells()Ljava/util/List;"
        ),
        require = 0,
        remap = false
    )
    private static List<AbstractSpell> arsnspells$excludeProxySpells(Operation<List<AbstractSpell>> original) {
        List<AbstractSpell> spells = original.call();
        if (spells == null || spells.isEmpty()) {
            return spells;
        }
        return spells.stream()
            .filter(spell -> spell != null && ArsCrossProxyRegistry.poolIdOf(spell.getSpellResource()) < 0)
            .toList();
    }
}
