package com.otectus.arsnspells.glyph.catalog;

import com.otectus.arsnspells.glyph.GlyphTestFixtures;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Startup catalog parsing: identities, determinism, and refusal of anything malformed or unimplemented. */
class ImportedGlyphCatalogTest {

    @Test
    void supportedSpellsGetOneIdentityPerLevel() {
        ImportedGlyphCatalog catalog = GlyphTestFixtures.catalog();
        assertTrue(catalog.errors().isEmpty(), catalog.errors().toString());
        assertEquals(4, catalog.entries().size());
        // 3.4.1: an unsupported spell keeps its identities registered (dormant), so a status change
        // can never remove an id that a world may already store.
        int storm = catalog.entry(GlyphTestFixtures.STORM).registeredMax() - catalog.entry(GlyphTestFixtures.STORM).minLevel() + 1;
        assertEquals(3 + 2 + 1 + storm, catalog.variantCount(), "every catalogued level of every status is registered");
        assertEquals(new ImportedGlyphKey(GlyphTestFixtures.FIREBOLT, 2),
            catalog.keyForPart(new ImportedGlyphKey(GlyphTestFixtures.FIREBOLT, 2).partId()));
        assertEquals(new ImportedGlyphKey(GlyphTestFixtures.STORM, 1),
            catalog.keyForPart(new ImportedGlyphKey(GlyphTestFixtures.STORM, 1).partId()), "the unsupported spell is registered, dormant");
    }

    @Test
    void hashIsDeterministicAndContentSensitive() {
        String manifest = GlyphTestFixtures.manifest();
        assertEquals(ImportedGlyphCatalog.fromManifests(Map.of("a", manifest)).hash(),
            ImportedGlyphCatalog.fromManifests(Map.of("b", manifest)).hash(), "the source name does not change the content hash");
        String changed = manifest.replace("\"max_level\": 3, \"rarity\": [\"COMMON\", \"UNCOMMON\", \"RARE\"], \"default_tier\": [1, 2, 2]",
            "\"max_level\": 2, \"rarity\": [\"COMMON\", \"UNCOMMON\"], \"default_tier\": [1, 2]");
        assertNotEquals(ImportedGlyphCatalog.fromManifests(Map.of("a", manifest)).hash(),
            ImportedGlyphCatalog.fromManifests(Map.of("a", changed)).hash(), "a different level range is a different catalog");
    }

    @Test
    void malformedEntriesAndUnknownAdaptersAreRefused() {
        String bad = """
            {"schema_version": 1, "spells": [
              {"spell": "addon:boom", "name": "Boom", "school": "addon:fire", "cast_type": "INSTANT", "min_level": 1,
               "max_level": 1, "rarity": ["COMMON"], "default_tier": [1], "adapter": "addon:custom", "target": "self"},
              {"spell": "addon:gap", "name": "Gap", "school": "addon:fire", "cast_type": "INSTANT", "min_level": 1,
               "max_level": 2, "rarity": ["COMMON"], "default_tier": [1], "adapter": "ars_n_spells:self", "target": "self"},
              {"spell": "addon:tier", "name": "Tier", "school": "addon:fire", "cast_type": "INSTANT", "min_level": 1,
               "max_level": 1, "rarity": ["COMMON"], "default_tier": [4], "adapter": "ars_n_spells:self", "target": "self"}
            ]}""";
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.fromManifests(Map.of("addon", bad));
        assertEquals(0, catalog.entries().size(), "an invalid optional manifest is rejected whole");
        assertEquals(1, catalog.errors().size(), catalog.errors().toString());
        String reasons = catalog.errors().get(0);
        // 3.4.1 review CATALOG-02: strict messages name the field and the value found.
        assertTrue(reasons.contains("addon:custom") && reasons.contains("'rarity'") && reasons.contains("'default_tier' entry")
            && reasons.contains("(found 4)"), reasons);
        ImportedGlyphCatalog future = ImportedGlyphCatalog.fromManifests(Map.of("future", "{\"schema_version\": 3, \"spells\": []}"));
        assertEquals(1, future.errors().size(), "a future schema is reported and registers nothing");
    }

    @Test
    void aDuplicateSpellKeepsTheFirstManifestInSortedOrder() {
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.fromManifests(Map.of("b_second", GlyphTestFixtures.manifest(),
            "a_first", GlyphTestFixtures.manifest()));
        assertEquals("a_first", catalog.entry(GlyphTestFixtures.FIREBOLT).sourceCatalog());
        // 3.4.1: re-declaring a spell with the same adapter is harmless (it may only extend the
        // registered levels); only a reassigning declaration is an error.
        assertTrue(catalog.errors().isEmpty(), "an identical re-declaration is not a conflict: " + catalog.errors());
    }

    @Test
    void theShippedCatalogParsesCleanly() throws Exception {
        String shipped = Files.readString(com.otectus.arsnspells.TestPaths.of("src/main/resources/ans_glyph_catalog/irons_spellbooks.json"));
        ImportedGlyphCatalog catalog = ImportedGlyphCatalog.fromManifests(Map.of("irons_spellbooks", shipped));
        assertTrue(catalog.errors().isEmpty(), catalog.errors().toString());
        assertEquals(111, catalog.entries().size());
        // 777 default levels plus reserved levels up to 10 for every spell.
        assertEquals(1110, catalog.variantCount());
        for (CatalogEntry entry : catalog.entries()) assertTrue(entry.registeredMax() >= 10, entry.spellId() + " reserves the level-10 envelope");
    }

    @Test
    void restrictedEntriesRegisterZeroIdsCanPromoteAndAreVerifiedForCoverage() {
        String v1 = """
            {"schema_version": 2, "catalog": "addon", "catalog_version": "1.0", "spells": [
              {"spell": "addon:castable", "name": "Castable", "school": "irons_spellbooks:fire", "cast_type": "INSTANT",
               "levels": {"min": 1, "default_max": 2, "registered_max": 10}, "rarity": ["COMMON", "UNCOMMON"],
               "tier": [1, 2], "adapter": "ars_n_spells:projectile", "target": "any", "adapter_version": 1}
            ], "restricted": [
              {"spell": "addon:familiar", "reason": "familiar_only"}
            ]}""";
        String noRestricted = """
            {"schema_version": 2, "catalog": "addon", "catalog_version": "1.0", "spells": [
              {"spell": "addon:castable", "name": "Castable", "school": "irons_spellbooks:fire", "cast_type": "INSTANT",
               "levels": {"min": 1, "default_max": 2, "registered_max": 10}, "rarity": ["COMMON", "UNCOMMON"],
               "tier": [1, 2], "adapter": "ars_n_spells:projectile", "target": "any", "adapter_version": 1}
            ]}""";
        ImportedGlyphCatalog parsed = ImportedGlyphCatalog.fromManifests(Map.of("v1", v1));
        assertTrue(parsed.errors().isEmpty(), parsed.errors().toString());
        assertEquals(10, parsed.variantCount());
        assertNull(parsed.entry(ResourceLocation.parse("addon:familiar")));
        assertEquals("familiar_only", parsed.restricted(ResourceLocation.parse("addon:familiar")).reason());
        assertEquals(ImportedGlyphCatalog.fromManifests(Map.of("v1", noRestricted)).hash(), parsed.hash());

        String collision = v1.replace("\"addon:castable\"", "\"addon:familiar\"");
        ImportedGlyphCatalog rejected = ImportedGlyphCatalog.fromManifests(Map.of("bad", collision));
        assertEquals(1, rejected.errors().size());
        assertEquals(0, rejected.entries().size());

        String promotedManifest = """
            {"schema_version": 2, "catalog": "addon", "catalog_version": "1.1", "spells": [
              {"spell": "addon:familiar", "name": "Familiar", "school": "irons_spellbooks:fire", "cast_type": "INSTANT",
               "levels": {"min": 1, "default_max": 2, "registered_max": 10}, "rarity": ["COMMON", "UNCOMMON"],
               "tier": [1, 2], "adapter": "ars_n_spells:self", "target": "self", "adapter_version": 1}
            ]}""";
        ImportedGlyphCatalog promoted = ImportedGlyphCatalog.assemble(java.util.List.of(
            new ImportedGlyphCatalog.Manifest("a_v1", v1, false),
            new ImportedGlyphCatalog.Manifest("b_v2", promotedManifest, false)), java.util.Set.of());
        assertTrue(promoted.errors().isEmpty(), promoted.errors().toString());
        assertNull(promoted.restricted(ResourceLocation.parse("addon:familiar")));
        assertEquals(10, promoted.entry(ResourceLocation.parse("addon:familiar")).registeredMax());

        ImportedGlyphCatalog retainedOnly = ImportedGlyphCatalog.fromManifests(Map.of("retained", RetainedCatalogs.identityOnly(v1)));
        assertTrue(retainedOnly.restrictedSpells().isEmpty());
        assertEquals("retired", retainedOnly.entry(ResourceLocation.parse("addon:castable")).status());

        var coverage = GlyphCoverageVerifier.verify(parsed, java.util.List.of(
            new SpellInventoryEntry("addon:castable", "irons_spellbooks:fire", "INSTANT", 1, 2,
                java.util.List.of("COMMON", "UNCOMMON"), java.util.List.of(10, 20), java.util.List.of(0, 0),
                20, 0, false, true, true, true, false, false, "Castable", ""),
            new SpellInventoryEntry("addon:familiar", "irons_spellbooks:fire", "INSTANT", 1, 1,
                java.util.List.of("COMMON"), java.util.List.of(10), java.util.List.of(0),
                20, 0, false, true, false, false, false, false, "Familiar", ""),
            new SpellInventoryEntry("irons_spellbooks:none", "irons_spellbooks:none", "INSTANT", 0, 0,
                java.util.List.of(), java.util.List.of(), java.util.List.of(),
                0, 0, false, false, false, false, true, false, "None", "")
        ), java.util.Set.of("addon"));
        assertTrue(coverage.ok());
        assertEquals(1, coverage.cataloguedCount());
        assertEquals(1, coverage.restrictedCount());
    }
}
