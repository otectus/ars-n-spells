package com.otectus.arsnspells.compat.jei;

import com.otectus.arsnspells.spell.irons.ArsCrossProxyHiding;
import io.redspace.ironsspellbooks.jei.ArcaneAnvilJeiRecipe;
import io.redspace.ironsspellbooks.jei.ArcaneAnvilRecipeCategory;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Hides Iron's Arcane Anvil recipes that were generated from ANS's internal proxy spells.
 *
 * <p><b>All coupling to Iron's non-API JEI classes lives here</b>, behind a single method the
 * plugin calls inside a try/catch. {@code ArcaneAnvilJeiRecipe} and
 * {@code ArcaneAnvilRecipeCategory} are internal to Iron's, not part of its published API, so
 * this is the one spot that has to be revisited if Iron's reshapes its JEI integration. Both
 * types, and the members used below, are byte-identical in Iron's 3.15.0 and 3.16.2.
 *
 * <p>Recipes are classified by their <em>displayed item stacks</em> rather than by reading the
 * recipe's {@code spell} field, which is package-private and would need reflection. The public
 * {@code getRecipeItems()} accessor gives the same answer through supported means.
 */
final class IronsProxyRecipeHider {

    private IronsProxyRecipeHider() {}

    /**
     * Hide every Arcane Anvil recipe whose displayed stacks are ANS proxy scrolls.
     *
     * <p>Iron's {@code getAffinityAttuneRecipes} maps one recipe per enabled spell with no
     * craftability filter, which is what surfaces the eight {@code ars_cross_*} entries. The
     * scroll-merge recipes happen to come out empty for the proxies (max level 1 gives an
     * empty level range), but they are covered by the same test rather than relying on that.
     *
     * @return how many recipes were hidden
     */
    static int hideProxyRecipes(IJeiRuntime runtime) {
        IRecipeManager recipeManager = runtime.getRecipeManager();
        RecipeType<ArcaneAnvilJeiRecipe> type = ArcaneAnvilRecipeCategory.ARCANE_ANVIL_RECIPE_RECIPE_TYPE;

        List<ArcaneAnvilJeiRecipe> ghosts = recipeManager.createRecipeLookup(type)
            .get()
            .filter(IronsProxyRecipeHider::isProxyRecipe)
            .toList();

        if (ghosts.isEmpty()) {
            return 0;
        }
        recipeManager.hideRecipes(type, ghosts);
        return ghosts.size();
    }

    /**
     * True when a recipe's inputs or outputs consist of ANS proxy scrolls.
     *
     * <p>Requires at least one proxy stack and no genuine spell stack, so a recipe that merely
     * happens to involve an unrelated scroll is never hidden.
     */
    private static boolean isProxyRecipe(ArcaneAnvilJeiRecipe recipe) {
        var items = recipe.getRecipeItems();
        int state = scanStacks(items.a(), 0);
        if (state < 0) return false;
        state = scanStacks(items.b(), state);
        if (state < 0) return false;
        state = scanStacks(items.c(), state);
        return state > 0;
    }

    /** Returns -1 if any genuine spell container is present, 1 if at least one proxy was seen, or {@code state} unchanged. */
    private static int scanStacks(List<ItemStack> stacks, int state) {
        if (stacks == null || stacks.isEmpty()) {
            return state;
        }
        for (int i = 0, n = stacks.size(); i < n; i++) {
            ItemStack stack = stacks.get(i);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            if (ArsCrossProxyHiding.isProxyOnlyStack(stack)) {
                state = 1;
            } else if (ArsCrossProxyHiding.isSpellContainerStack(stack)) {
                return -1;
            }
        }
        return state;
    }
}
