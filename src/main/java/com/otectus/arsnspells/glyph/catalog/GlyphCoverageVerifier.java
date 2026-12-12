package com.otectus.arsnspells.glyph.catalog;

import com.otectus.arsnspells.glyph.IronGlyphBridges;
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
        return verify(ImportedGlyphCatalog.get(), IronGlyphBridges.get().inventory(), namespaces);
    }

    public static Result verify(ImportedGlyphCatalog catalog, Collection<SpellInventoryEntry> liveSpells,
                                Set<String> namespaces) {
        Set<ResourceLocation> liveIds = new HashSet<>();
        List<String> missing = new ArrayList<>();
        List<String> overlaps = new ArrayList<>();
        int catalogued = 0;
        int restricted = 0;
        for (SpellInventoryEntry spell : liveSpells) {
            if (spell.none() || spell.ansProxy()) continue;
            ResourceLocation spellId = ResourceLocation.tryParse(spell.spellId());
            if (spellId == null) {
                missing.add(spell.spellId());
                continue;
            }
            if (!namespaces.isEmpty() && !namespaces.contains(spellId.getNamespace())) continue;
            liveIds.add(spellId);
            boolean inSpells = catalog.entry(spellId) != null;
            boolean inRestricted = catalog.restricted(spellId) != null;
            if (inSpells && inRestricted) {
                overlaps.add(spell.spellId());
            } else if (inSpells) {
                catalogued++;
            } else if (inRestricted) {
                restricted++;
            } else {
                missing.add(spell.spellId());
            }
        }
        List<String> stale = new ArrayList<>();
        for (CatalogEntry entry : catalog.entries()) {
            if (!namespaces.isEmpty() && !namespaces.contains(entry.spellId().getNamespace())) continue;
            if (!"retired".equals(entry.status()) && !liveIds.contains(entry.spellId())) {
                stale.add(entry.spellId().toString());
            }
        }
        for (ResourceLocation spellId : catalog.restrictedSpells().keySet()) {
            if (!namespaces.isEmpty() && !namespaces.contains(spellId.getNamespace())) continue;
            if (catalog.entry(spellId) != null) {
                overlaps.add(spellId.toString());
            }
            if (!liveIds.contains(spellId)) {
                stale.add(spellId.toString());
            }
        }
        return new Result(catalogued, restricted, missing, stale, overlaps);
    }
}
