package com.otectus.arsnspells.glyph.recipe;

import java.util.List;
import java.util.function.Supplier;

/** Holds only the recipe list for the viewer's current behavior and tag state. */
public final class ViewerRecipeSet<R> {
    private List<R> recipes;

    public synchronized List<R> current(Supplier<List<R>> build) {
        if (recipes == null) recipes = List.copyOf(build.get());
        return recipes;
    }

    public synchronized void invalidate() {
        recipes = null;
    }

    public synchronized int retained() {
        return recipes == null ? 0 : recipes.size();
    }
}
