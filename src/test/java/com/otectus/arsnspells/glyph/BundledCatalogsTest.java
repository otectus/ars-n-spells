package com.otectus.arsnspells.glyph;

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
        List<ImportedGlyphCatalog.Source> active = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            modId -> false,
            null,
            null,
            null);
        assertTrue(active.isEmpty(), "no bundled catalog should activate when no addon or opt-in is enabled");
    }

    @Test
    void addonCatalogsActivateOnlyWhenModLoadedAndConfigOrPropertyOverridesApply(@TempDir Path tempDir) throws Exception {
        List<ImportedGlyphCatalog.Source> addonOnly = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            "wind_spellbooks"::equals,
            null,
            null,
            null);
        assertEquals(List.of("ars_n_spells/bundled_catalogs/wind_spellbooks.json"),
            addonOnly.stream().map(ImportedGlyphCatalog.Source::name).toList());
        assertFalse(addonOnly.get(0).required(), "bundled addon catalogs must stay non-required for SAVE-01 retention");

        Path config = tempDir.resolve("bundled_catalogs.json");
        Files.writeString(config, "{\"enable\":[\"irons_envelope_15\"],\"disable\":[\"wind_spellbooks\"]}", StandardCharsets.UTF_8);
        List<ImportedGlyphCatalog.Source> configOverridden = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            "wind_spellbooks"::equals,
            config,
            null,
            null);
        assertEquals(List.of("ars_n_spells/bundled_catalogs/irons_envelope_15.json"),
            configOverridden.stream().map(ImportedGlyphCatalog.Source::name).toList());

        List<ImportedGlyphCatalog.Source> propOverridden = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            "wind_spellbooks"::equals,
            config,
            "cataclysm_spellbooks",
            "irons_envelope_15");
        assertEquals(List.of("ars_n_spells/bundled_catalogs/cataclysm_spellbooks.json"),
            propOverridden.stream().map(ImportedGlyphCatalog.Source::name).toList());
    }

    @Test
    void malformedConfigFallsBackGracefully(@TempDir Path tempDir) throws Exception {
        Path badConfig = tempDir.resolve("bundled_catalogs.json");
        Files.writeString(badConfig, "{not valid json", StandardCharsets.UTF_8);
        List<ImportedGlyphCatalog.Source> recovered = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            "darkermagic"::equals,
            badConfig,
            null,
            null);
        assertEquals(List.of("ars_n_spells/bundled_catalogs/darkermagic.json"),
            recovered.stream().map(ImportedGlyphCatalog.Source::name).toList());
    }

    @Test
    void corePlusAllBundledCatalogsAssembleCleanlyWithinLoaderCaps() throws Exception {
        List<ImportedGlyphCatalog.Source> all = new ArrayList<>();
        all.add(new ImportedGlyphCatalog.Source("ars_n_spells" + ImportedGlyphCatalog.RESOURCE,
            ImportedGlyphCatalogTest.bundled(), true));
        List<ImportedGlyphCatalog.Source> bundled = BundledCatalogs.discover(
            BundledCatalogs.class::getResourceAsStream,
            modId -> true,
            null,
            "irons_envelope_15",
            null);
        assertEquals(11, bundled.size(), "expected all 11 Forge bundled catalogs");
        all.addAll(bundled);

        ImportedGlyphCatalog assembled = ImportedGlyphCatalog.assemble(all, ImportedGlyphCatalog.ledger());
        for (ImportedGlyphCatalog.SourceReport report : assembled.sources()) {
            assertTrue(report.errors().isEmpty(), report.name() + " errors: " + report.errors());
        }
        assertTrue(assembled.spells().size() <= ImportedGlyphCatalog.MAX_SPELLS);
        assertTrue(assembled.size() <= ImportedGlyphCatalog.MAX_VARIANTS);
        assertEquals(15, assembled.registeredMax(new ResourceLocation("irons_spellbooks", "firebolt")));
        assertFalse(assembled.levelsOf(new ResourceLocation("wind_spellbooks", "wind_blade")).isEmpty());
        assertFalse(assembled.levelsOf(new ResourceLocation("cataclysm_spellbooks", "laserbolt")).isEmpty());
        assertFalse(assembled.levelsOf(new ResourceLocation("ias_spellbooks", "handemic")).isEmpty());
        assertFalse(assembled.levelsOf(new ResourceLocation("dacxirons", "acid_ball_spell")).isEmpty());
        assertFalse(assembled.levelsOf(new ResourceLocation("legendary_spellbooks", "annihilation_arrow")).isEmpty());
        assertTrue(assembled.levelsOf(new ResourceLocation("legendary_spellbooks", "annihilation_geyser")).isEmpty());
    }
}
