package com.otectus.arsnspells.compat.irons.glyph;

import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.catalog.SpellInventoryEntry;
import com.otectus.arsnspells.spell.CrossModSpellComponents;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Bootstrap-free, Iron's-free per-spell inventory sanitizer.
 *
 * <p>Isolates every per-spell getter so a misbehaving addon spell (unguarded
 * {@code getRecastCount(max, null)}, null {@code SchoolType} dereferenced by
 * {@code requiresLearning()}/{@code allowLooting()}, out-of-range rarity weights,
 * {@code max_level <= 0}, null icon/castType, or unrecoverable id) falls back safely or is skipped
 * with a warning rather than crashing {@code /ans glyph inventory export} or {@code /ans glyph report}.
 */
final class SpellInventoryReader {
    private static final Logger LOGGER = LoggerFactory.getLogger(SpellInventoryReader.class);

    static final int MAX_LEVEL = ImportedGlyphKey.MAX_LEVEL;
    static final String FALLBACK_SCHOOL = "irons_spellbooks:evocation";
    static final String FALLBACK_CAST_TYPE = "INSTANT";
    static final String FALLBACK_RARITY = "COMMON";
    static final Set<String> VALID_RARITIES = Set.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY");
    static final Set<String> VALID_CAST_TYPES = Set.of("INSTANT", "LONG", "CONTINUOUS");

    private static final Pattern NAMESPACE_PATTERN = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern PATH_PATTERN = Pattern.compile("[a-z0-9_./-]+");
    private static final int MAX_ID_LENGTH = 256;

    private SpellInventoryReader() {}

    interface SpellProbe {
        String spellClassName();

        @Nullable String registryKey();

        boolean isNone();

        @Nullable String spellId();

        @Nullable String schoolId();

        @Nullable String castTypeName();

        int minLevel();

        int maxLevel();

        @Nullable String rarityName(int level);

        int manaCost(int level);

        int castTime(int level);

        int spellCooldown();

        int recastCountAtMax(int maxLevel);

        boolean requiresLearning();

        boolean isEnabled();

        boolean allowCrafting();

        boolean allowLooting();

        @Nullable String componentId();

        @Nullable String translate(String componentId);

        @Nullable String spellName();

        @Nullable String iconResource();
    }

    static boolean isValidNamespacedId(@Nullable String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > MAX_ID_LENGTH) return false;
        int colon = raw.indexOf(':');
        if (colon <= 0 || colon >= raw.length() - 1) return false;
        String namespace = raw.substring(0, colon);
        String path = raw.substring(colon + 1);
        return NAMESPACE_PATTERN.matcher(namespace).matches() && PATH_PATTERN.matcher(path).matches();
    }

    static SpellInventoryEntry.Snapshot readAll(Iterable<? extends SpellProbe> probes) {
        List<SpellInventoryEntry> out = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        for (SpellProbe probe : probes) {
            if (probe == null) continue;
            String className = safeClassName(probe);
            String regKey = safeRegistryKey(probe);
            try {
                boolean isNone = safeNone(probe, className, regKey, warnings);
                String id = resolveSpellId(probe, className, regKey, seenIds, warnings, skipped);
                if (id == null) continue;

                int min;
                int max;
                Integer nativeMin = null;
                Integer nativeMax = null;
                boolean skipLevelQueries = false;
                if (isNone) {
                    min = Math.min(MAX_LEVEL, Math.max(1, safeIntSilent(probe::minLevel, 1)));
                    max = Math.min(MAX_LEVEL, Math.max(min, safeIntSilent(probe::maxLevel, 1)));
                } else {
                    try {
                        nativeMin = probe.minLevel();
                    } catch (RuntimeException | LinkageError failure) {
                        warn(warnings, "Spell " + id + " could not read the native minimum: " + failure);
                    }
                    int rawMin = nativeMin == null ? 1 : nativeMin;
                    if (rawMin > MAX_LEVEL) {
                        warn(warnings, "Spell " + id + " (" + className + ") reported min_level " + rawMin + "; clamping to " + MAX_LEVEL);
                        min = MAX_LEVEL;
                    } else {
                        min = Math.max(1, rawMin);
                    }

                    int rawMax = min;
                    boolean maxReadOk = true;
                    try {
                        rawMax = probe.maxLevel();
                        nativeMax = rawMax;
                    } catch (RuntimeException | LinkageError ex) {
                        maxReadOk = false;
                        skipLevelQueries = true;
                        warn(warnings, "Spell " + id + " (" + className + ") threw in getMaxLevel(); defaulting max_level to " + min + ": " + ex, ex);
                    }
                    if (maxReadOk && rawMax <= 0) {
                        skipLevelQueries = true;
                        warn(warnings, "Spell " + id + " (" + className + ") reported max_level=" + rawMax + " <= 0; clamping max_level to " + min);
                        max = min;
                    } else if (rawMax < min) {
                        warn(warnings, "Spell " + id + " (" + className + ") reported max_level=" + rawMax + " < min_level=" + min + "; clamping max_level to " + min);
                        max = min;
                    } else {
                        // Bounded: an extreme configured maximum must not become an extreme loop or list.
                        max = Math.min(MAX_LEVEL, rawMax);
                    }
                }

                List<String> rarities = new ArrayList<>();
                List<Integer> costs = new ArrayList<>();
                List<Integer> castTimes = new ArrayList<>();
                String firstRarityFailure = null;
                Throwable firstRarityCause = null;
                String firstCostFailure = null;
                Throwable firstCostCause = null;
                String firstCastTimeFailure = null;
                Throwable firstCastTimeCause = null;

                for (int level = min; level <= max; level++) {
                    if (isNone) {
                        rarities.add(FALLBACK_RARITY);
                        int l = level;
                        costs.add(safeIntSilent(() -> probe.manaCost(l), 0));
                        castTimes.add(safeIntSilent(() -> probe.castTime(l), 0));
                        continue;
                    }
                    if (skipLevelQueries) {
                        rarities.add(FALLBACK_RARITY);
                        costs.add(0);
                        castTimes.add(0);
                        continue;
                    }

                    String fallbackRarity = rarities.isEmpty() ? FALLBACK_RARITY : rarities.get(rarities.size() - 1);
                    try {
                        String r = probe.rarityName(level);
                        if (r != null && VALID_RARITIES.contains(r)) {
                            rarities.add(r);
                        } else {
                            rarities.add(fallbackRarity);
                            if (firstRarityFailure == null) {
                                firstRarityFailure = "invalid rarity " + r + " at level " + level + "; defaulted to " + fallbackRarity;
                            }
                        }
                    } catch (RuntimeException | LinkageError ex) {
                        rarities.add(fallbackRarity);
                        if (firstRarityFailure == null) {
                            firstRarityFailure = "getRarity(" + level + ") threw " + ex + "; defaulted to " + fallbackRarity;
                            firstRarityCause = ex;
                        }
                    }

                    try {
                        costs.add(probe.manaCost(level));
                    } catch (RuntimeException | LinkageError ex) {
                        costs.add(0);
                        if (firstCostFailure == null) {
                            firstCostFailure = "getManaCost(" + level + ") threw " + ex + "; defaulted to 0";
                            firstCostCause = ex;
                        }
                    }

                    try {
                        castTimes.add(probe.castTime(level));
                    } catch (RuntimeException | LinkageError ex) {
                        castTimes.add(0);
                        if (firstCastTimeFailure == null) {
                            firstCastTimeFailure = "getCastTime(" + level + ") threw " + ex + "; defaulted to 0";
                            firstCastTimeCause = ex;
                        }
                    }
                }
                if (firstRarityFailure != null) {
                    warn(warnings, "Spell " + id + " (" + className + "): " + firstRarityFailure, firstRarityCause);
                }
                if (firstCostFailure != null) {
                    warn(warnings, "Spell " + id + " (" + className + "): " + firstCostFailure, firstCostCause);
                }
                if (firstCastTimeFailure != null) {
                    warn(warnings, "Spell " + id + " (" + className + "): " + firstCastTimeFailure, firstCastTimeCause);
                }

                String school;
                if (isNone) {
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
                        warn(warnings, "Spell " + id + " (" + className + ") had " + reason + "; defaulted school to " + FALLBACK_SCHOOL, schoolFailure);
                    }
                }

                String castType = resolveCastType(probe, id, className, isNone, warnings);
                int cooldown = isNone
                    ? safeIntSilent(probe::spellCooldown, 0)
                    : safeInt(probe::spellCooldown, 0, id, className, "getSpellCooldown()", warnings);

                int recast = 0;
                if (!isNone) {
                    try {
                        recast = probe.recastCountAtMax(max);
                    } catch (RuntimeException | LinkageError ex) {
                        String msg = "Spell " + id + " (" + className + ") threw in getRecastCount(" + max
                            + ", null) with entity == null; defaulted recast_count_at_max to 0: " + ex;
                        warn(warnings, msg, ex);
                    }
                }

                boolean requiresLearning = isNone
                    ? safeBoolSilent(probe::requiresLearning, false)
                    : safeBool(probe::requiresLearning, false, id, className, "requiresLearning()", warnings);
                boolean enabled = isNone
                    ? safeBoolSilent(probe::isEnabled, false)
                    : safeBool(probe::isEnabled, false, id, className, "isEnabled()", warnings);
                boolean allowCrafting = isNone
                    ? safeBoolSilent(probe::allowCrafting, false)
                    : safeBool(probe::allowCrafting, false, id, className, "allowCrafting()", warnings);
                boolean allowLooting = isNone
                    ? safeBoolSilent(probe::allowLooting, false)
                    : safeBool(probe::allowLooting, false, id, className, "allowLooting()", warnings);

                String displayName = resolveDisplayName(probe, id, className, warnings);

                String icon = "";
                if (!isNone) {
                    String rawIcon = null;
                    Throwable iconFailure = null;
                    try {
                        rawIcon = probe.iconResource();
                    } catch (RuntimeException | LinkageError ex) {
                        iconFailure = ex;
                    }
                    if (isValidNamespacedId(rawIcon)) {
                        icon = rawIcon;
                    } else {
                        String reason = iconFailure != null ? iconFailure.toString() : "null or invalid icon (" + rawIcon + ")";
                        warn(warnings, "Spell " + id + " (" + className + ") had " + reason + "; omitting icon", iconFailure);
                    }
                }

                out.add(new SpellInventoryEntry(id, school, castType, min, max,
                    List.copyOf(rarities), List.copyOf(costs), List.copyOf(castTimes),
                    cooldown, recast, requiresLearning, enabled, allowCrafting, allowLooting,
                    isNone, CrossModSpellComponents.isArsCrossProxyId(id), displayName, icon, nativeMin, nativeMax));
            } catch (RuntimeException | LinkageError unexpected) {
                String label = regKey != null ? regKey : className;
                String msg = "Skipped unreadable spell " + label + " (" + className + "): " + unexpected;
                skipped.add(msg);
                LOGGER.warn("[GlyphInventory] {}", msg, unexpected);
            }
        }

        out.sort(Comparator.comparing(SpellInventoryEntry::spellId));
        return new SpellInventoryEntry.Snapshot(List.copyOf(out), List.copyOf(warnings), List.copyOf(skipped));
    }

    @Nullable
    private static String resolveSpellId(SpellProbe probe, String className, @Nullable String regKey,
                                         Set<String> seenIds, List<String> warnings, List<String> skipped) {
        String rawId = null;
        Throwable idFailure = null;
        try {
            rawId = probe.spellId();
        } catch (RuntimeException | LinkageError ex) {
            idFailure = ex;
        }
        String resolved;
        if (isValidNamespacedId(rawId)) {
            resolved = rawId;
        } else if (isValidNamespacedId(regKey)) {
            resolved = regKey;
            String reason = idFailure != null ? idFailure.toString() : "null or invalid spell id (" + rawId + ")";
            warn(warnings, "Spell " + regKey + " (" + className + ") had " + reason + "; fell back to registry key", idFailure);
        } else {
            String reason = idFailure != null ? idFailure.toString() : "null or invalid spell id (" + rawId + ")";
            String msg = "Skipped spell (" + className + ", registry=" + regKey + ") with unrecoverable spell id: " + reason;
            skipped.add(msg);
            LOGGER.warn("[GlyphInventory] {}", msg, idFailure);
            return null;
        }

        if (!seenIds.add(resolved)) {
            if (isValidNamespacedId(regKey) && !regKey.equals(resolved) && seenIds.add(regKey)) {
                warn(warnings, "Spell " + resolved + " (" + className + ") duplicated an existing id; fell back to registry key " + regKey);
                return regKey;
            }
            String msg = "Skipped duplicate spell id " + resolved + " (" + className + ")";
            skipped.add(msg);
            LOGGER.warn("[GlyphInventory] {}", msg);
            return null;
        }
        return resolved;
    }

    private static String resolveCastType(SpellProbe probe, String id, String className, boolean isNone, List<String> warnings) {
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
        if (!isNone || failure != null) {
            String reason = failure != null ? failure.toString() : "null or unknown cast type (" + raw + ")";
            warn(warnings, "Spell " + id + " (" + className + ") had " + reason + "; defaulted cast_type to " + FALLBACK_CAST_TYPE, failure);
        }
        return FALLBACK_CAST_TYPE;
    }

    private static String resolveDisplayName(SpellProbe probe, String id, String className, List<String> warnings) {
        int colon = id.indexOf(':');
        String idPath = colon >= 0 ? id.substring(colon + 1) : id;
        String fallback = titleCase(idPath);
        if (fallback.isEmpty()) fallback = idPath.isEmpty() ? id : idPath;

        String cid = null;
        try {
            cid = probe.componentId();
        } catch (RuntimeException | LinkageError ex) {
            warn(warnings, "Spell " + id + " (" + className + ") threw in getComponentId(); falling back to title-cased name: " + ex, ex);
        }

        String resolved = null;
        if (cid != null && !cid.isEmpty()) {
            try {
                String translated = probe.translate(cid);
                if (translated != null && !translated.isEmpty() && !translated.equals(cid)) {
                    resolved = translated;
                }
            } catch (RuntimeException | LinkageError ex) {
                warn(warnings, "Spell " + id + " (" + className + ") threw translating component id '" + cid + "': " + ex, ex);
            }
        }
        if (resolved == null) {
            try {
                String spellName = probe.spellName();
                if (spellName != null && !spellName.isEmpty()) {
                    String titled = titleCase(spellName);
                    if (!titled.isEmpty()) {
                        resolved = titled;
                    }
                }
            } catch (RuntimeException | LinkageError ex) {
                warn(warnings, "Spell " + id + " (" + className + ") threw in getSpellName(); falling back to id: " + ex, ex);
            }
        }
        if (resolved == null || resolved.isEmpty()) {
            resolved = fallback;
        }
        return resolved.length() > MAX_ID_LENGTH ? resolved.substring(0, MAX_ID_LENGTH) : resolved;
    }

    static String titleCase(String path) {
        if (path == null || path.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String word : path.split("_")) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return sb.toString();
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
            warn(warnings, "Spell " + (regKey != null ? regKey : className) + " (" + className + ") threw checking SpellRegistry.none(): " + ex, ex);
            return false;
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

    private static int safeIntSilent(IntReader reader, int fallback) {
        try {
            return reader.get();
        } catch (RuntimeException | LinkageError ignored) {
            return fallback;
        }
    }

    private static int safeInt(IntReader reader, int fallback, String id, String className, String member, List<String> warnings) {
        try {
            return reader.get();
        } catch (RuntimeException | LinkageError ex) {
            warn(warnings, "Spell " + id + " (" + className + ") threw in " + member + "; defaulted to " + fallback + ": " + ex, ex);
            return fallback;
        }
    }

    private static boolean safeBoolSilent(BoolReader reader, boolean fallback) {
        try {
            return reader.get();
        } catch (RuntimeException | LinkageError ignored) {
            return fallback;
        }
    }

    private static boolean safeBool(BoolReader reader, boolean fallback, String id, String className, String member, List<String> warnings) {
        try {
            return reader.get();
        } catch (RuntimeException | LinkageError ex) {
            warn(warnings, "Spell " + id + " (" + className + ") threw in " + member + "; defaulted to " + fallback + ": " + ex, ex);
            return fallback;
        }
    }

    private static void warn(List<String> warnings, String message) {
        warnings.add(message);
        LOGGER.warn("[GlyphInventory] {}", message);
    }

    private static void warn(List<String> warnings, String message, @Nullable Throwable cause) {
        warnings.add(message);
        if (cause != null) {
            LOGGER.warn("[GlyphInventory] {}", message, cause);
        } else {
            LOGGER.warn("[GlyphInventory] {}", message);
        }
    }
}
