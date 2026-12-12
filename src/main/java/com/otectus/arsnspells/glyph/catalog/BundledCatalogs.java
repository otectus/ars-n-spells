package com.otectus.arsnspells.glyph.catalog;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Discovers optional imported-glyph catalogs bundled inside the main {@code ars_n_spells} jar under
 * {@code /ars_n_spells/bundled_catalogs/}.
 *
 * <p>Addon catalogs declare {@code when_mod_loaded} and activate automatically only when that addon mod
 * is installed. Extensions with {@code when_mod_loaded: null} (such as {@code irons_envelope_15}) stay
 * off by default and can be toggled on via {@code config/ars_n_spells/bundled_catalogs.json} or the
 * {@value #ENABLE_PROPERTY} JVM property. All activated entries are emitted with {@code required = false}
 * so {@link RetainedCatalogs} archives them and protects existing worlds if an addon is later removed.
 */
public final class BundledCatalogs {
    private static final Logger LOGGER = LoggerFactory.getLogger(BundledCatalogs.class);

    public static final String INDEX_RESOURCE = "/ars_n_spells/bundled_catalogs/index.json";
    public static final String CONFIG_FILE = "ars_n_spells/bundled_catalogs.json";
    public static final String ENABLE_PROPERTY = "ans.bundledCatalogs";
    public static final String DISABLE_PROPERTY = "ans.disableBundledCatalogs";

    private record Entry(String name, String resource, @Nullable String whenModLoaded, Set<String> verifiedVersions,
                         @Nullable String inventoryIronsVersion) {}

    private BundledCatalogs() {}

    /** Discovers active bundled catalogs from classpath resources, loaded mods, optional config, and JVM flags. */
    public static List<ImportedGlyphCatalog.Manifest> discover() {
        return discover(
            BundledCatalogs.class::getResourceAsStream,
            BundledCatalogs::isModLoaded,
            configPath(),
            System.getProperty(ENABLE_PROPERTY),
            System.getProperty(DISABLE_PROPERTY),
            BundledCatalogs::installedVersion);
    }

    /** Returns {@code true} when {@code name} is explicitly listed in {@value #ENABLE_PROPERTY}. */
    public static boolean requestedByProperty(String name) {
        return parseCsv(System.getProperty(ENABLE_PROPERTY)).contains(name);
    }

    static List<ImportedGlyphCatalog.Manifest> discover(
            Function<String, InputStream> resources,
            Predicate<String> modLoaded,
            @Nullable Path configFile,
            @Nullable String enableProp,
            @Nullable String disableProp) {
        return discover(resources, modLoaded, configFile, enableProp, disableProp, null);
    }

    static List<ImportedGlyphCatalog.Manifest> discover(
            Function<String, InputStream> resources,
            Predicate<String> modLoaded,
            @Nullable Path configFile,
            @Nullable String enableProp,
            @Nullable String disableProp,
            @Nullable Function<String, String> version) {
        String indexJson = readOptionalResource(resources, INDEX_RESOURCE);
        if (indexJson == null) {
            return List.of();
        }
        List<Entry> entries = parseIndex(indexJson);
        Set<String> knownNames = new LinkedHashSet<>();
        for (Entry entry : entries) {
            knownNames.add(entry.name());
        }

        Set<String> configEnable = new LinkedHashSet<>();
        Set<String> configDisable = new LinkedHashSet<>();
        readConfig(configFile, configEnable, configDisable);

        Set<String> propEnable = parseCsv(enableProp);
        Set<String> propDisable = parseCsv(disableProp);

        warnUnknown(knownNames, configEnable, CONFIG_FILE + " enable");
        warnUnknown(knownNames, configDisable, CONFIG_FILE + " disable");
        warnUnknown(knownNames, propEnable, "-D" + ENABLE_PROPERTY);
        warnUnknown(knownNames, propDisable, "-D" + DISABLE_PROPERTY);

        List<ImportedGlyphCatalog.Manifest> active = new ArrayList<>();
        for (Entry entry : entries) {
            boolean enabled = isEnabled(entry, modLoaded, configEnable, configDisable, propEnable, propDisable);
            if (!enabled) {
                continue;
            }
            String resourcePath = entry.resource().startsWith("/") ? entry.resource() : "/" + entry.resource();
            String manifestJson = readRequiredResource(resources, resourcePath);
            String installed = entry.whenModLoaded() == null || version == null ? null : version.apply(entry.whenModLoaded());
            if (version != null && entry.whenModLoaded() != null && !entry.verifiedVersions().contains(installed == null ? "" : installed)) {
                LOGGER.warn("[ImportedGlyphs] Catalog {} has no verified adapter for {} {} (verified {}; inventory captured with Iron's {}). Identities stay dormant.",
                    entry.name(), entry.whenModLoaded(), installed == null ? "absent" : installed,
                    entry.verifiedVersions(), entry.inventoryIronsVersion());
                active.add(new ImportedGlyphCatalog.Manifest(RetainedCatalogs.SOURCE_PREFIX + entry.resource(),
                    RetainedCatalogs.identityOnly(manifestJson), false));
                continue;
            }
            active.add(new ImportedGlyphCatalog.Manifest(entry.resource(), manifestJson, false));
            LOGGER.info("[ImportedGlyphs] activated bundled catalog '{}' ({})",
                entry.name(), entry.whenModLoaded() != null ? "mod " + entry.whenModLoaded() + " loaded" : "opt-in enabled");
        }
        return active;
    }

    private static boolean isEnabled(
            Entry entry,
            Predicate<String> modLoaded,
            Set<String> configEnable,
            Set<String> configDisable,
            Set<String> propEnable,
            Set<String> propDisable) {
        String name = entry.name();
        if (propDisable.contains(name)) return false;
        if (propEnable.contains(name)) return true;
        if (configDisable.contains(name)) return false;
        if (configEnable.contains(name)) return true;
        return entry.whenModLoaded() != null && modLoaded.test(entry.whenModLoaded());
    }

    private static List<Entry> parseIndex(String json) {
        JsonObject root = CatalogJson.parseObject(json);
        int schema = CatalogJson.integer(root, "schema_version", "bundled catalog index: ", 1, 1);
        if (schema != 1) {
            throw new IllegalArgumentException("Unsupported bundled catalog index schema_version: " + schema);
        }
        JsonArray catalogs = CatalogJson.array(root, "catalogs", "bundled catalog index: ", 256);
        List<Entry> entries = new ArrayList<>(catalogs.size());
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < catalogs.size(); i++) {
            JsonElement element = catalogs.get(i);
            String where = "bundled catalog index catalogs[" + i + "]: ";
            if (!element.isJsonObject()) {
                throw new IllegalArgumentException(where + "must be an object");
            }
            JsonObject obj = element.getAsJsonObject();
            String name = CatalogJson.string(obj, "name", where, 64);
            if (!seen.add(name)) {
                throw new IllegalArgumentException(where + "duplicate bundled catalog '" + name + "'");
            }
            String resource = CatalogJson.string(obj, "resource", where, 256);
            String whenModLoaded = null;
            JsonElement whenEl = obj.get("when_mod_loaded");
            if (whenEl != null && !whenEl.isJsonNull()) {
                whenModLoaded = CatalogJson.stringValue(whenEl, where + "'when_mod_loaded'", 64);
            }
            Set<String> verifiedVersions = new LinkedHashSet<>();
            readStringList(CatalogJson.optionalArray(obj, "verified_mod_versions", where, 32), verifiedVersions, where + "verified_mod_versions");
            JsonElement ironVersion = obj.get("inventory_irons_version");
            entries.add(new Entry(name, resource, whenModLoaded, Set.copyOf(verifiedVersions),
                ironVersion == null || ironVersion.isJsonNull() ? null : ironVersion.getAsString()));
        }
        return entries;
    }

    private static void readConfig(@Nullable Path configFile, Set<String> enable, Set<String> disable) {
        if (configFile == null || !Files.isRegularFile(configFile)) {
            return;
        }
        try {
            if (Files.size(configFile) > ImportedGlyphCatalog.MAX_MANIFEST_BYTES) {
                LOGGER.warn("[ImportedGlyphs] bundled catalog config {} exceeds {} bytes and was ignored",
                    configFile, ImportedGlyphCatalog.MAX_MANIFEST_BYTES);
                return;
            }
            String text = Files.readString(configFile, StandardCharsets.UTF_8);
            JsonObject root = CatalogJson.parseObject(text);
            CatalogJson.onlyFields(root, Set.of("enable", "disable", "_comment"), "bundled catalog config: ");
            readStringList(CatalogJson.optionalArray(root, "enable", "bundled catalog config: ", 256), enable, "enable");
            readStringList(CatalogJson.optionalArray(root, "disable", "bundled catalog config: ", 256), disable, "disable");
        } catch (IOException | RuntimeException malformed) {
            enable.clear();
            disable.clear();
            LOGGER.warn("[ImportedGlyphs] ignoring unreadable bundled catalog config {}: {}", configFile, malformed.getMessage());
        }
    }

    private static void readStringList(@Nullable JsonArray array, Set<String> target, String field) {
        if (array == null) {
            return;
        }
        for (int i = 0; i < array.size(); i++) {
            target.add(CatalogJson.stringValue(array.get(i), "bundled catalog config '" + field + "'[" + i + "]", 64));
        }
    }

    private static void warnUnknown(Set<String> known, Set<String> requested, String sourceLabel) {
        for (String name : requested) {
            if (!known.contains(name)) {
                LOGGER.warn("[ImportedGlyphs] unknown bundled catalog '{}' in {} (available: {})", name, sourceLabel, known);
            }
        }
    }

    private static Set<String> parseCsv(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    @Nullable
    private static String readOptionalResource(Function<String, InputStream> resources, String path) {
        try (InputStream in = resources.apply(path)) {
            if (in == null) {
                return null;
            }
            byte[] bytes = in.readAllBytes();
            if (bytes.length > ImportedGlyphCatalog.MAX_MANIFEST_BYTES) {
                throw new IllegalStateException("Bundled catalog resource " + path + " exceeds " + ImportedGlyphCatalog.MAX_MANIFEST_BYTES + " bytes");
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new IllegalStateException("Could not read bundled catalog resource " + path, unreadable);
        }
    }

    private static String readRequiredResource(Function<String, InputStream> resources, String path) {
        String text = readOptionalResource(resources, path);
        if (text == null) {
            throw new IllegalStateException("Missing bundled imported-glyph catalog resource: " + path);
        }
        return text;
    }

    @Nullable
    private static String installedVersion(String id) {
        var file = ModList.get().getModFileById(id);
        if (file == null) return null;
        return file.getMods().stream().filter(mod -> mod.getModId().equals(id))
            .findFirst().map(mod -> mod.getVersion().toString()).orElse(null);
    }

    private static boolean isModLoaded(String modId) {
        try {
            ModList mods = ModList.get();
            return mods != null && mods.isLoaded(modId);
        } catch (RuntimeException | LinkageError notLoading) {
            return false;
        }
    }

    @Nullable
    private static Path configPath() {
        try {
            Path configDir = FMLPaths.CONFIGDIR.get();
            return configDir == null ? null : configDir.resolve(CONFIG_FILE);
        } catch (RuntimeException | LinkageError notLoading) {
            return null;
        }
    }
}
