package com.otectus.arsnspells.glyph;

import com.otectus.arsnspells.compat.irons.glyph.IronGlyphBridge;
import com.otectus.arsnspells.compat.irons.glyph.IronGlyphBridges;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reconciles live registered Iron's Spells / add-on spells against the assembled
 * {@link ImportedGlyphCatalog} ({@code spells} and {@code restricted}), ensuring every non-empty,
 * non-proxy spell in the requested namespaces is explicitly accounted for.
 */
public final class GlyphCoverageVerifier {
    private GlyphCoverageVerifier() {}

    public record Result(int cataloguedCount, int restrictedCount, List<String> missingFromCatalog,
                         List<String> staleCatalogEntries, List<String> overlapProblems) {
        public Result {
            missingFromCatalog = List.copyOf(missingFromCatalog);
            staleCatalogEntries = List.copyOf(staleCatalogEntries);
            overlapProblems = List.copyOf(overlapProblems);
        }

        public boolean ok() {
            return missingFromCatalog.isEmpty() && staleCatalogEntries.isEmpty() && overlapProblems.isEmpty();
        }

        public void assertComplete() {
            if (ok()) return;
            throw new IllegalStateException("Glyph coverage mismatch: missingFromCatalog=" + missingFromCatalog
                + ", staleCatalogEntries=" + staleCatalogEntries + ", overlapProblems=" + overlapProblems);
        }
    }

    public static Result verifyLoaded(Set<String> namespaces) {
        return verify(ImportedGlyphCatalog.get(), IronGlyphBridges.get().nativeSpells(), namespaces);
    }

    public static Result verify(ImportedGlyphCatalog catalog, Collection<IronGlyphBridge.NativeSpell> liveSpells,
                                Set<String> namespaces) {
        Set<ResourceLocation> liveIds = new HashSet<>();
        List<String> missing = new ArrayList<>();
        List<String> overlaps = new ArrayList<>();
        int catalogued = 0;
        int restricted = 0;
        for (IronGlyphBridge.NativeSpell spell : liveSpells) {
            if (spell.none() || spell.proxy()) continue;
            if (!namespaces.isEmpty() && !namespaces.contains(spell.id().getNamespace())) continue;
            liveIds.add(spell.id());
            boolean inSpells = !catalog.levelsOf(spell.id()).isEmpty();
            boolean inRestricted = catalog.restricted(spell.id()).isPresent();
            if (inSpells && inRestricted) {
                overlaps.add(spell.id().toString());
            } else if (inSpells) {
                catalogued++;
            } else if (inRestricted) {
                restricted++;
            } else {
                missing.add(spell.id().toString());
            }
        }
        List<String> stale = new ArrayList<>();
        for (ResourceLocation spellId : catalog.spells()) {
            if (!namespaces.isEmpty() && !namespaces.contains(spellId.getNamespace())) continue;
            List<ImportedGlyphDefinition> levels = catalog.levelsOf(spellId);
            if (!levels.isEmpty() && !levels.get(0).retired() && !liveIds.contains(spellId)) {
                stale.add(spellId.toString());
            }
        }
        for (ResourceLocation spellId : catalog.restrictedSpells().keySet()) {
            if (!namespaces.isEmpty() && !namespaces.contains(spellId.getNamespace())) continue;
            if (!catalog.levelsOf(spellId).isEmpty()) {
                overlaps.add(spellId.toString());
            }
            if (!liveIds.contains(spellId)) {
                stale.add(spellId.toString());
            }
        }
        return new Result(catalogued, restricted, missing, stale, overlaps);
    }
}
