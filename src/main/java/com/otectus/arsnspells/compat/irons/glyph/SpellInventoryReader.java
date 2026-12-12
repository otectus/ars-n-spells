package com.otectus.arsnspells.compat.irons.glyph;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Bootstrap-free, Iron's-free per-spell inventory sanitizer and JSON serializer.
 *
 * <p>Isolates every per-spell field read so a misbehaving addon spell (null school, unguarded
 * {@code getRecastCount}, out-of-range rarity weights, {@code max_level <= 0}, broken icon or
 * missing id) falls back safely or is skipped with a warning rather than aborting the entire
 * {@code /ans glyph inventory export} or {@code /ans glyph report}.
 */
final class SpellInventoryReader {
    private static final Logger LOGGER = LoggerFactory.getLogger(SpellInventoryReader.class);

    static final int MAX_LEVEL = ImportedGlyphKey.MAX_LEVEL;
    static final String FALLBACK_SCHOOL = "irons_spellbooks:evocation";
    static final String FALLBACK_NATIVE_SCHOOL = "irons_spellbooks:none";
    static final String FALLBACK_CAST_TYPE = "INSTANT";
    static final String[] RARITY_BY_INDEX = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY"};
    static final Set<String> VALID_RARITIES = Set.of(RARITY_BY_INDEX);
    static final Set<String> VALID_CAST_TYPES = Set.of("INSTANT", "LONG", "CONTINUOUS");

    private static final Pattern NAMESPACE_PATTERN = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern PATH_PATTERN = Pattern.compile("[a-z0-9_./-]+");
    private static final int MAX_ID_LENGTH = 256;

    private SpellInventoryReader() {}

    interface SpellProbe {
        String spellClassName();

        @Nullable String registryKey();

        boolean isNone();

        boolean isAnsProxy();

        @Nullable String spellResource();

        @Nullable String schoolId();

        @Nullable String castTypeName();

        int minLevel();

        int maxLevel();

        int minRarity();

        @Nullable String rarityName(int level);

        boolean requiresLearning();

        boolean isEnabled();

        @Nullable String iconResource();
    }

    record EntryData(String spell, String school, String castType, int minLevel, int maxLevel, int minRarity,
                     List<String> rarityByLevel, boolean requiresLearning, boolean enabled, String spellClass,
                     String icon, boolean ansProxy, boolean none, Integer nativeMin, Integer nativeMax) {}

    record Snapshot(List<EntryData> entries, List<String> warnings, List<String> skipped) {
        String toJson(String ironsVersion) {
            JsonObject root = new JsonObject();
            root.addProperty("irons_spellbooks", ironsVersion == null || ironsVersion.isEmpty() ? "absent" : ironsVersion);
            JsonArray spells = new JsonArray();
            for (EntryData e : entries) {
                JsonObject o = new JsonObject();
                o.addProperty("spell", e.spell());
                o.addProperty("school", e.school());
                o.addProperty("cast_type", e.castType());
                o.addProperty("min_level", e.minLevel());
                o.addProperty("max_level", e.maxLevel());
                if (e.nativeMin() != null) o.addProperty("native_min_level", e.nativeMin());
                if (e.nativeMax() != null) o.addProperty("native_max_level", e.nativeMax());
                o.addProperty("min_rarity", e.minRarity());
                JsonArray rarity = new JsonArray();
                e.rarityByLevel().forEach(rarity::add);
                o.add("rarity_by_level", rarity);
                o.addProperty("requires_learning", e.requiresLearning());
                o.addProperty("enabled", e.enabled());
                o.addProperty("class", e.spellClass());
                if (e.icon() != null && !e.icon().isEmpty()) {
                    o.addProperty("icon", e.icon());
                }
                o.addProperty("ans_proxy", e.ansProxy());
                o.addProperty("none", e.none());
                spells.add(o);
            }
            root.add("spells", spells);
            if (!warnings.isEmpty()) {
                JsonArray warnArray = new JsonArray();
                warnings.forEach(warnArray::add);
                root.add("warnings", warnArray);
            }
            if (!skipped.isEmpty()) {
                JsonArray skipArray = new JsonArray();
                skipped.forEach(skipArray::add);
                root.add("skipped", skipArray);
            }
            return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root);
        }
    }

    record NativeSpellData(String id, int maxLevel, String school, String castType,
                           boolean enabled, boolean proxy, boolean none) {}

    static boolean isValidNamespacedId(@Nullable String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > MAX_ID_LENGTH) return false;
        int colon = raw.indexOf(':');
        if (colon <= 0 || colon >= raw.length() - 1) return false;
        String namespace = raw.substring(0, colon);
        String path = raw.substring(colon + 1);
        return NAMESPACE_PATTERN.matcher(namespace).matches() && PATH_PATTERN.matcher(path).matches();
    }

    static Snapshot readAll(Iterable<? extends SpellProbe> probes) {
        List<EntryData> entries = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        for (SpellProbe probe : probes) {
            if (probe == null) continue;
            String className = safeClassName(probe);
            String regKey = safeRegistryKey(probe);
            try {
                boolean none = safeNone(probe, className, regKey, warnings);
                String spellId = resolveSpellId(probe, className, regKey, seenIds, warnings, skipped);
                if (spellId == null) continue;

                boolean proxy = safeProxy(probe, spellId, className, warnings);

                int min;
                int max;
                Integer nativeMin = null;
                Integer nativeMax = null;
                boolean rawMaxNonPositive = false;
                if (none) {
                    min = 0;
                    max = 0;
                } else {
                    try {
                        nativeMin = probe.minLevel();
                    } catch (RuntimeException | LinkageError failure) {
                        warn(warnings, "Spell " + spellId + " could not read the native minimum: " + failure);
                    }
                    int rawMin = nativeMin == null ? 1 : nativeMin;
                    if (rawMin > MAX_LEVEL) {
                        warn(warnings, "Spell " + spellId + " (" + className + ") reported min_level " + rawMin + "; clamping to " + MAX_LEVEL);
                        min = MAX_LEVEL;
                    } else {
                        min = Math.max(1, rawMin);
                    }

                    int[] maxBox = {min};
                    boolean maxReadOk = true;
                    try {
                        maxBox[0] = probe.maxLevel();
                        nativeMax = maxBox[0];
                    } catch (RuntimeException | LinkageError ex) {
                        maxReadOk = false;
                        warn(warnings, "Spell " + spellId + " (" + className + ") threw in getMaxLevel(); defaulting max_level to " + min + ": " + ex);
                    }
                    int rawMax = maxBox[0];
                    if (maxReadOk && rawMax <= 0) {
                        rawMaxNonPositive = true;
                        warn(warnings, "Spell " + spellId + " (" + className + ") reported max_level=" + rawMax + " <= 0; clamping max_level to " + min);
                        max = min;
                    } else if (rawMax < min) {
                        warn(warnings, "Spell " + spellId + " (" + className + ") reported max_level=" + rawMax + " < min_level=" + min + "; clamping max_level to " + min);
                        max = min;
                    } else {
                        max = rawMax;
                    }
                }

                int minRarity = 0;
                if (!none) {
                    int rawMinRarity = safeInt(probe::minRarity, 0, spellId, className, "getMinRarity()", warnings);
                    if (rawMinRarity < 0 || rawMinRarity >= RARITY_BY_INDEX.length) {
                        minRarity = Math.max(0, Math.min(RARITY_BY_INDEX.length - 1, rawMinRarity));
                        warn(warnings, "Spell " + spellId + " (" + className + ") reported out-of-range min_rarity=" + rawMinRarity + "; clamping to " + minRarity);
                    } else {
                        minRarity = rawMinRarity;
                    }
                }

                List<String> rarities = new ArrayList<>();
                if (!none) {
                    int high = Math.min(max, MAX_LEVEL);
                    String baseRarity = RARITY_BY_INDEX[minRarity];
                    if (rawMaxNonPositive) {
                        for (int level = min; level <= high; level++) {
                            rarities.add(baseRarity);
                        }
                    } else {
                        String firstFailure = null;
                        Throwable failureCause = null;
                        for (int level = min; level <= high; level++) {
                            String fallback = rarities.isEmpty() ? baseRarity : rarities.get(rarities.size() - 1);
                            try {
                                String rarity = probe.rarityName(level);
                                if (rarity != null && VALID_RARITIES.contains(rarity)) {
                                    rarities.add(rarity);
                                } else {
                                    rarities.add(fallback);
                                    if (firstFailure == null) {
                                        firstFailure = "invalid rarity " + rarity + " at level " + level + "; defaulted to " + fallback;
                                    }
                                }
                            } catch (RuntimeException | LinkageError ex) {
                                rarities.add(fallback);
                                if (firstFailure == null) {
                                    firstFailure = "getRarity(" + level + ") threw " + ex + "; defaulted to " + fallback;
                                    failureCause = ex;
                                }
                            }
                        }
                        if (firstFailure != null) {
                            String msg = "Spell " + spellId + " (" + className + "): " + firstFailure;
                            warnings.add(msg);
                            if (failureCause != null) {
                                LOGGER.warn("[GlyphInventory] {}", msg, failureCause);
                            } else {
                                LOGGER.warn("[GlyphInventory] {}", msg);
                            }
                        }
                    }
                }

                String school;
                if (none) {
                    school = "";
                } else {
                    String rawSchool = null;
                    Throwable schoolFailure = null;
                    try {
                        rawSchool = probe.schoolId();
                    } catch (RuntimeException | LinkageError ex) {
                        schoolFailure = ex;
                    }
                    if (isValidNamespacedId(rawSchool)) {
                        school = rawSchool;
                    } else {
                        school = FALLBACK_SCHOOL;
                        String reason = schoolFailure != null ? schoolFailure.toString() : "null or invalid school (" + rawSchool + ")";
                        String msg = "Spell " + spellId + " (" + className + ") had " + reason + "; defaulted school to " + FALLBACK_SCHOOL;
                        warnings.add(msg);
                        LOGGER.warn("[GlyphInventory] {}", msg, schoolFailure);
                    }
                }

                String castType = resolveCastType(probe, spellId, className, none, warnings);
                boolean requiresLearning = !none && safeBool(probe::requiresLearning, false, spellId, className, "requiresLearning()", warnings);
                boolean enabled = !none && safeBool(probe::isEnabled, false, spellId, className, "isEnabled()", warnings);

                String icon = "";
                Throwable iconFailure = null;
                String rawIcon = null;
                try {
                    rawIcon = probe.iconResource();
                } catch (RuntimeException | LinkageError ex) {
                    iconFailure = ex;
                }
                if (isValidNamespacedId(rawIcon)) {
                    icon = rawIcon;
                } else if (!none || iconFailure != null) {
                    String reason = iconFailure != null ? iconFailure.toString() : "null or invalid icon (" + rawIcon + ")";
                    String msg = "Spell " + spellId + " (" + className + ") had " + reason + "; omitting icon";
                    warnings.add(msg);
                    LOGGER.warn("[GlyphInventory] {}", msg, iconFailure);
                }

                entries.add(new EntryData(spellId, school, castType, min, max, minRarity, List.copyOf(rarities),
                    requiresLearning, enabled, className, icon, proxy, none, nativeMin, nativeMax));
            } catch (RuntimeException | LinkageError unexpected) {
                String label = regKey != null ? regKey : className;
                String msg = "Skipped unreadable spell " + label + " (" + className + "): " + unexpected;
                skipped.add(msg);
                LOGGER.warn("[GlyphInventory] {}", msg, unexpected);
            }
        }

        entries.sort(Comparator.comparing(EntryData::spell));
        return new Snapshot(List.copyOf(entries), List.copyOf(warnings), List.copyOf(skipped));
    }

    static List<NativeSpellData> readNativeSpells(Iterable<? extends SpellProbe> probes) {
        List<NativeSpellData> out = new ArrayList<>();
        List<String> ignoredWarnings = new ArrayList<>();
        List<String> ignoredSkipped = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        for (SpellProbe probe : probes) {
            if (probe == null) continue;
            String className = safeClassName(probe);
            String regKey = safeRegistryKey(probe);
            try {
                boolean none = safeNone(probe, className, regKey, ignoredWarnings);
                String spellId = resolveSpellId(probe, className, regKey, seenIds, ignoredWarnings, ignoredSkipped);
                if (spellId == null) continue;

                boolean proxy = safeProxy(probe, spellId, className, ignoredWarnings);
                int maxLevel = none ? 0 : Math.max(0, safeInt(probe::maxLevel, 0, spellId, className, "getMaxLevel()", ignoredWarnings));
                String school;
                if (none) {
                    school = FALLBACK_NATIVE_SCHOOL;
                } else {
                    String rawSchool = null;
                    Throwable schoolFailure = null;
                    try {
                        rawSchool = probe.schoolId();
                    } catch (RuntimeException | LinkageError ex) {
                        schoolFailure = ex;
                    }
                    if (isValidNamespacedId(rawSchool)) {
                        school = rawSchool;
                    } else {
                        school = FALLBACK_NATIVE_SCHOOL;
                        LOGGER.warn("[GlyphReport] Spell {} ({}) had null/invalid school ({}); defaulting to {}",
                            spellId, className, rawSchool, FALLBACK_NATIVE_SCHOOL, schoolFailure);
                    }
                }
                String castType = resolveCastType(probe, spellId, className, none, ignoredWarnings);
                boolean enabled = !none && safeBool(probe::isEnabled, false, spellId, className, "isEnabled()", ignoredWarnings);
                out.add(new NativeSpellData(spellId, maxLevel, school, castType, enabled, proxy, none));
            } catch (RuntimeException | LinkageError unexpected) {
                String label = regKey != null ? regKey : className;
                LOGGER.warn("[GlyphReport] Skipping unreadable spell {} ({}): {}", label, className, unexpected.toString(), unexpected);
            }
        }

        out.sort(Comparator.comparing(NativeSpellData::id));
        return out;
    }

    @Nullable
    private static String resolveSpellId(SpellProbe probe, String className, @Nullable String regKey,
                                         Set<String> seenIds, List<String> warnings, List<String> skipped) {
        String rawId = null;
        Throwable idFailure = null;
        try {
            rawId = probe.spellResource();
        } catch (RuntimeException | LinkageError ex) {
            idFailure = ex;
        }
        String resolved = null;
        if (isValidNamespacedId(rawId)) {
            resolved = rawId;
        } else if (isValidNamespacedId(regKey)) {
            resolved = regKey;
            String reason = idFailure != null ? idFailure.toString() : "null or invalid spell resource (" + rawId + ")";
            String msg = "Spell " + regKey + " (" + className + ") had " + reason + "; fell back to registry key";
            warnings.add(msg);
            LOGGER.warn("[GlyphInventory] {}", msg, idFailure);
        } else {
            String reason = idFailure != null ? idFailure.toString() : "null or invalid spell resource (" + rawId + ")";
            String msg = "Skipped spell (" + className + ", registry=" + regKey + ") with unrecoverable spell id: " + reason;
            skipped.add(msg);
            LOGGER.warn("[GlyphInventory] {}", msg, idFailure);
            return null;
        }

        if (!seenIds.add(resolved)) {
            if (isValidNamespacedId(regKey) && !regKey.equals(resolved) && seenIds.add(regKey)) {
                String msg = "Spell " + resolved + " (" + className + ") duplicated an existing id; fell back to registry key " + regKey;
                warnings.add(msg);
                LOGGER.warn("[GlyphInventory] {}", msg);
                return regKey;
            }
            String msg = "Skipped duplicate spell id " + resolved + " (" + className + ")";
            skipped.add(msg);
            LOGGER.warn("[GlyphInventory] {}", msg);
            return null;
        }
        return resolved;
    }

    private static String resolveCastType(SpellProbe probe, String spellId, String className, boolean none, List<String> warnings) {
        String raw = null;
        Throwable failure = null;
        try {
            raw = probe.castTypeName();
        } catch (RuntimeException | LinkageError ex) {
            failure = ex;
        }
        if (raw != null && VALID_CAST_TYPES.contains(raw)) {
            return raw;
        }
        if (!none || failure != null) {
            String reason = failure != null ? failure.toString() : "null or unknown cast type (" + raw + ")";
            String msg = "Spell " + spellId + " (" + className + ") had " + reason + "; defaulted cast_type to " + FALLBACK_CAST_TYPE;
            warnings.add(msg);
            LOGGER.warn("[GlyphInventory] {}", msg, failure);
        }
        return FALLBACK_CAST_TYPE;
    }

    private static String safeClassName(SpellProbe probe) {
        try {
            String name = probe.spellClassName();
            return name == null || name.isEmpty() ? "<unknown>" : name;
        } catch (RuntimeException | LinkageError ignored) {
            return "<unknown>";
        }
    }

    @Nullable
    private static String safeRegistryKey(SpellProbe probe) {
        try {
            return probe.registryKey();
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private static boolean safeNone(SpellProbe probe, String className, @Nullable String regKey, List<String> warnings) {
        try {
            return probe.isNone();
        } catch (RuntimeException | LinkageError ex) {
            warn(warnings, "Spell " + (regKey != null ? regKey : className) + " (" + className + ") threw checking SpellRegistry.none(): " + ex);
            return false;
        }
    }

    private static boolean safeProxy(SpellProbe probe, String spellId, String className, List<String> warnings) {
        try {
            return probe.isAnsProxy();
        } catch (RuntimeException | LinkageError ex) {
            warn(warnings, "Spell " + spellId + " (" + className + ") threw checking proxy type: " + ex);
            return spellId.startsWith("ars_n_spells:ars_cross_");
        }
    }

    @FunctionalInterface
    interface IntReader {
        int get();
    }

    @FunctionalInterface
    interface BoolReader {
        boolean get();
    }

    private static int safeInt(IntReader reader, int fallback, String spellId, String className, String member, List<String> warnings) {
        try {
            return reader.get();
        } catch (RuntimeException | LinkageError ex) {
            String msg = "Spell " + spellId + " (" + className + ") threw in " + member + "; defaulted to " + fallback + ": " + ex;
            warnings.add(msg);
            LOGGER.warn("[GlyphInventory] {}", msg, ex);
            return fallback;
        }
    }

    private static boolean safeBool(BoolReader reader, boolean fallback, String spellId, String className, String member, List<String> warnings) {
        try {
            return reader.get();
        } catch (RuntimeException | LinkageError ex) {
            String msg = "Spell " + spellId + " (" + className + ") threw in " + member + "; defaulted to " + fallback + ": " + ex;
            warnings.add(msg);
            LOGGER.warn("[GlyphInventory] {}", msg, ex);
            return fallback;
        }
    }

    private static void warn(List<String> warnings, String message) {
        warnings.add(message);
        LOGGER.warn("[GlyphInventory] {}", message);
    }
}
