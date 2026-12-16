package com.otectus.arsnspells.glyph.catalog;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BundledCatalogsTest {

    @Test
    void indexExistsAndDefaultsToEmptyWhenNoAddonsOrOverridesArePresent() {
        try (InputStream in = BundledCatalogs.class.getResourceAsStream(BundledCatalogs.INDEX_RESOURCE)) {
            assertNotNull(in, BundledCatalogs.INDEX_RESOURCE + " must ship on the classpath");
        } catch (Exception e) {
            fail("Could not read bundled catalog index", e);
        }
        List<ImportedGlyphCatalog.Manifest> active = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            modId -> false,
            null,
            null,
            null);
        assertTrue(active.isEmpty(), "no bundled catalog should activate when no addon or opt-in is enabled");
    }

    @Test
    void addonCatalogsActivateOnlyWhenModLoadedAndConfigOrPropertyOverridesApply(@TempDir Path tempDir) throws Exception {
        List<ImportedGlyphCatalog.Manifest> addonOnly = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            "wind_spellbooks"::equals,
            null,
            null,
            null);
        assertEquals(List.of("ars_n_spells/bundled_catalogs/wind_spellbooks.json"),
            addonOnly.stream().map(ImportedGlyphCatalog.Manifest::source).toList());
        assertFalse(addonOnly.get(0).required(), "bundled addon catalogs must stay non-required for SAVE-01 retention");

        Path config = tempDir.resolve("bundled_catalogs.json");
        Files.writeString(config, "{\"enable\":[\"irons_envelope_15\"],\"disable\":[\"wind_spellbooks\"]}", StandardCharsets.UTF_8);
        List<ImportedGlyphCatalog.Manifest> configOverridden = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            "wind_spellbooks"::equals,
            config,
            null,
            null);
        assertEquals(List.of("ars_n_spells/bundled_catalogs/irons_envelope_15.json"),
            configOverridden.stream().map(ImportedGlyphCatalog.Manifest::source).toList());

        List<ImportedGlyphCatalog.Manifest> propOverridden = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            "wind_spellbooks"::equals,
            config,
            "chronomancy",
            "irons_envelope_15");
        assertEquals(List.of("ars_n_spells/bundled_catalogs/chronomancy.json"),
            propOverridden.stream().map(ImportedGlyphCatalog.Manifest::source).toList());
    }

    @Test
    void malformedConfigFallsBackGracefully(@TempDir Path tempDir) throws Exception {
        Path badConfig = tempDir.resolve("bundled_catalogs.json");
        Files.writeString(badConfig, "{not valid json", StandardCharsets.UTF_8);
        List<ImportedGlyphCatalog.Manifest> recovered = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            "darkermagic"::equals,
            badConfig,
            null,
            null);
        assertEquals(List.of("ars_n_spells/bundled_catalogs/darkermagic.json"),
            recovered.stream().map(ImportedGlyphCatalog.Manifest::source).toList());
    }

    @Test
    void corePlusAllBundledCatalogsAssembleCleanlyWithinLoaderCaps() throws Exception {
        String coreJson = Files.readString(com.otectus.arsnspells.TestPaths.of("src/main/resources/ans_glyph_catalog/irons_spellbooks.json"));
        List<ImportedGlyphCatalog.Manifest> all = new ArrayList<>();
        all.add(new ImportedGlyphCatalog.Manifest("ans_glyph_catalog/irons_spellbooks.json", coreJson, true));
        List<ImportedGlyphCatalog.Manifest> bundled = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            modId -> true,
            null,
            "irons_envelope_15",
            null);
        assertEquals(12, bundled.size(), "expected all 12 NeoForge bundled catalogs");
        all.addAll(bundled);

        ImportedGlyphCatalog assembled = ImportedGlyphCatalog.assemble(all, ImportedGlyphCatalog.ledger());
        assertTrue(assembled.errors().isEmpty(), "errors: " + assembled.errors());
        assertTrue(assembled.entries().size() <= ImportedGlyphCatalog.MAX_SPELLS);
        assertTrue(assembled.variantCount() <= ImportedGlyphCatalog.MAX_VARIANTS);
        assertEquals(15, assembled.entry(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "firebolt")).registeredMax());
        assertNotNull(assembled.entry(ResourceLocation.fromNamespaceAndPath("wind_spellbooks", "wind_blade")));
        assertNotNull(assembled.entry(ResourceLocation.fromNamespaceAndPath("chronomancy", "temporal_stasis_beam")));
        assertNotNull(assembled.entry(ResourceLocation.fromNamespaceAndPath("discerning_the_eldritch", "silence")));
        assertEquals(10, assembled.entry(ResourceLocation.fromNamespaceAndPath("hazennstuff", "syringe_barrage")).registeredMax());
        assertEquals(10, assembled.entry(ResourceLocation.fromNamespaceAndPath("legendary_spellbooks", "annihilation_arrow")).registeredMax());
        assertNull(assembled.entry(ResourceLocation.fromNamespaceAndPath("legendary_spellbooks", "annihilation_geyser")));
        assertNotNull(assembled.restricted(ResourceLocation.fromNamespaceAndPath("legendary_spellbooks", "annihilation_geyser")));
        assertNotNull(assembled.restricted(ResourceLocation.fromNamespaceAndPath("alshanex_familiars", "switcheroo")));
    }
}
