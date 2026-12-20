package com.otectus.arsnspells.spell;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Set;

/**
 * Pure NBT manipulation for the cross-cast inscription payload. Extracted
 * from {@link CrossCastingHandler} so the inscribe / uninscribe round-trip
 * can be exercised in unit tests against {@link CompoundTag} alone, without
 * the full Minecraft {@code Bootstrap} dance.
 *
 * The on-stack representation is a single root-level list under
 * {@link #TAG_CROSS_MOD_SPELLS}; each entry is a {@link CompoundTag} carrying
 * the spell id, level, originating mod, and (for Ars spells) the serialized
 * spell sub-compound. The cycle index lives in a separate root-level int
 * under {@link #TAG_SPELL_INDEX}, written only when the player sneak-cycles.
 */
public final class CrossCastNbt {
    public static final String TAG_CROSS_MOD_SPELLS = "arsnspells:cross_spells";
    public static final String TAG_SPELL_INDEX = "arsnspells:cross_spell_index";
    public static final String TAG_SPELL_ID = "spell_id";
    public static final String TAG_SPELL_LEVEL = "spell_level";
    public static final String TAG_SPELL_TYPE = "spell_type";
    public static final String TAG_ARS_SPELL = "ars_spell";
    public static final String TAG_CAST_SOURCE = "cast_source";

    // 3.0.0 native-proxy fields. Additive on each Ars entry: they let an Ars
    // spell surface as its own entry in Iron's native spell wheel without
    // touching Iron's own container schema. Entries written before 3.0.0 simply
    // lack these keys and fall back to the sidecar right-click cast path.
    /** Pool id k (1..N): which registered ars_cross_k proxy drives this entry, and its wheel identity. */
    public static final String TAG_PROXY_POOL_ID = "proxy_pool_id";
    /** Player-authored display name shown in Iron's wheel for this entry. */
    public static final String TAG_CUSTOM_NAME = "custom_name";
    /**
     * Cosmetic background only. It never changes the spell's mechanical school, and it is never
     * read as one: an entry with a nature and no {@link #TAG_SCHOOL} is Automatic.
     */
    public static final String TAG_NATURE = "nature";
    /**
     * Explicit mechanical school of an Ars entry: a namespaced Iron's school id such as
     * {@code irons_spellbooks:ice}. Absent means Automatic, where the glyphs decide. Written only
     * through validated routes and checked again at every cast by {@link SpellSchoolChoice}.
     */
    public static final String TAG_SCHOOL = "school";
    /** Rudimentary icon: a shipped symbol key; must be one of {@link #ICON_SYMBOLS}. */
    public static final String TAG_ICON_SYMBOL = "icon_symbol";
    // TAG_ICON_COLOR removed pre-release: getSpellIconResource returns a plain
    // ResourceLocation, so Iron's wheel rendering offers no tint hook — the
    // color was written end-to-end but could never be displayed.

    /**
     * Canonical symbol keys the Spell Loom can stamp into {@link #TAG_ICON_SYMBOL}.
     * Each maps to a shipped {@code textures/gui/icons/spell/icon_<key>.png}; the
     * wheel-icon mixin only honors keys in this set so unknown NBT can never
     * resolve to a missing texture.
     */
    public static final java.util.List<String> ICON_SYMBOLS = java.util.List.of(
        "spark", "flame", "leaf", "bolt", "star", "eye", "drop", "moon");

    /**
     * Canonical nature keys ({@code textures/gui/icons/spell/nature_<key>.png} +
     * {@code ars_n_spells.nature.<key>} lang entries). The loom screen cycles
     * these; the export packet rejects anything else so hand-crafted packets
     * cannot stamp NBT that resolves to a missing texture.
     */
    public static final java.util.List<String> NATURE_KEYS =
        com.otectus.arsnspells.icons.IconCatalog.BACKGROUNDS;

    /** Sentinel meaning "no proxy pool slot allocated for this entry". */
    public static final int NO_PROXY_POOL_ID = -1;

    /**
     * Schema version stamped on ANS-owned item NBT, so a future format change can migrate
     * existing items instead of guessing at their shape.
     *
     * <p>Absent means version 0: everything ANS shipped up to and including 3.0.3. Version 1 is
     * the first stamped format, and additionally guarantees that a carrier scroll owns a valid
     * native Iron's spell container — the invariant whose absence crashed the Inscription Table.
     * Because 0 and 1 differ only in guarantees ANS now enforces on write, no data rewrite is
     * needed to move between them; the stamp exists so the <em>next</em> change has something to
     * branch on.
     */
    public static final String TAG_SCHEMA_VERSION = "arsnspells:schema_version";

    /** Current schema version written by this build. */
    public static final int SCHEMA_VERSION = 1;
    public static final String TAG_NATIVE_BASE_CAPACITY = "arsnspells:native_base_capacity";
    public static final String TAG_ANS_ADDED_CAPACITY = "arsnspells:ans_added_capacity";

    /** True when {@code stackTag} carries a future ANS schema or malformed cross-spell data. */
    public static boolean hasUnsupportedFormat(CompoundTag stackTag) {
        return schemaVersion(stackTag) > SCHEMA_VERSION || hasUndecodableCrossSpells(stackTag);
    }

    /** Schema version of {@code stackTag}; 0 for items written before stamping existed. */
    public static int schemaVersion(CompoundTag stackTag) {
        if (stackTag == null || !stackTag.contains(TAG_SCHEMA_VERSION, Tag.TAG_INT)) {
            return 0;
        }
        return stackTag.getInt(TAG_SCHEMA_VERSION);
    }

    /** Stamp the current schema version onto {@code stackTag}. */
    public static void stampSchemaVersion(CompoundTag stackTag) {
        if (stackTag != null && schemaVersion(stackTag) <= SCHEMA_VERSION) {
            stackTag.putInt(TAG_SCHEMA_VERSION, SCHEMA_VERSION);
        }
    }

    /**
     * Number of distinct native-wheel proxy slots per Iron's spellbook. Declared
     * here (Iron's-free) so binding/allocation logic and unit tests can reference
     * it without classloading the Iron's-gated {@code ArsCrossProxyRegistry}. The
     * registry's {@code POOL_SIZE} mirrors this value.
     */
    public static final int PROXY_POOL_SIZE = 8;

    /** Registry-path prefix shared by every {@code ars_cross_k} proxy spell. */
    public static final String PROXY_ID_PATH_PREFIX = "ars_cross_";

    /**
     * Fully-qualified id prefix of the proxy spells. Declared here (Iron's-free) so
     * the Iron's event handlers can recognize a proxy cast from the event's spell-id
     * string without classloading {@code ArsCrossProxyRegistry}.
     */
    public static final String PROXY_SPELL_ID_PREFIX = "ars_n_spells:" + PROXY_ID_PATH_PREFIX;

    private CrossCastNbt() {}

    /**
     * True when {@code spellId} names one of ANS's own native-wheel proxy spells.
     *
     * <p>Iron's-side accounting (affinity, cooldown, LP, progression, mana) must skip
     * these: the proxy is a zero-cost ENDER-school placeholder whose real cost, school
     * and cooldown are owned by the delegated Ars cast. Charging Iron's rules against
     * the placeholder double-bills the player and attributes the cast to the wrong school.
     */
    public static boolean isArsCrossProxyId(String spellId) {
        return spellId != null && spellId.startsWith(PROXY_SPELL_ID_PREFIX);
    }

    /**
     * Append an inscription entry to {@code stackTag}'s cross-spell list,
     * creating the list if necessary. Mutates {@code stackTag} in place.
     *
     * @return {@code true} only when the entry was validated and written
     */
    public static boolean addCrossModSpellToTag(CompoundTag stackTag,
                                                ResourceLocation spellId,
                                                int spellLevel,
                                                CrossSpellType type,
                                                CompoundTag arsSpellTag) {
        if (stackTag == null || type == null || hasUnsupportedFormat(stackTag)) {
            return false;
        }
        if (type == CrossSpellType.ARS_NOUVEAU && (arsSpellTag == null || arsSpellTag.isEmpty())) {
            return false;
        }
        if (type == CrossSpellType.IRONS_SPELLBOOKS && (spellId == null || spellLevel <= 0)) {
            return false;
        }
        ListTag spellList;
        if (stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)) {
            spellList = stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND);
        } else {
            spellList = new ListTag();
        }

        CompoundTag spellData = new CompoundTag();
        if (spellId != null) {
            spellData.putString(TAG_SPELL_ID, spellId.toString());
        }
        spellData.putInt(TAG_SPELL_LEVEL, spellLevel);
        spellData.putString(TAG_SPELL_TYPE, type.name());
        if (arsSpellTag != null) {
            spellData.put(TAG_ARS_SPELL, arsSpellTag.copy());
        }

        spellList.add(spellData);
        stackTag.put(TAG_CROSS_MOD_SPELLS, spellList);
        stampSchemaVersion(stackTag);
        return true;
    }

    /**
     * Append an Ars inscription entry carrying the 3.0.0 native-proxy metadata
     * (pool id, custom name, nature, icon). The base {@code spellId}/{@code level}
     * /{@code type}/{@code arsSpellTag} are written exactly as the legacy overload;
     * the extra fields are written only when meaningful so unchanged behaviour is
     * preserved for callers that pass {@code NO_PROXY_POOL_ID} / nulls. Mutates
     * {@code stackTag} in place. Returns the index of the appended entry.
     */
    public static int addArsEntryWithMetaToTag(CompoundTag stackTag,
                                               ResourceLocation spellId,
                                               int spellLevel,
                                               CompoundTag arsSpellTag,
                                               int proxyPoolId,
                                               String customName,
                                               String nature,
                                               String iconSymbol) {
        return addArsEntryWithMetaToTag(stackTag, spellId, spellLevel, arsSpellTag, proxyPoolId,
            customName, nature, iconSymbol, null);
    }

    /**
     * {@link #addArsEntryWithMetaToTag(CompoundTag, ResourceLocation, int, CompoundTag, int,
     * String, String, String)} plus an explicit mechanical school. A null or empty
     * {@code school} writes no {@link #TAG_SCHOOL}, so the entry is Automatic and byte-identical
     * to one written before the field existed. The value is stored as given: callers validate it.
     */
    public static int addArsEntryWithMetaToTag(CompoundTag stackTag,
                                               ResourceLocation spellId,
                                               int spellLevel,
                                               CompoundTag arsSpellTag,
                                               int proxyPoolId,
                                               String customName,
                                               String nature,
                                               String iconSymbol,
                                               String school) {
        if (stackTag == null || hasUnsupportedFormat(stackTag) || arsSpellTag == null || arsSpellTag.isEmpty()) {
            return -1;
        }
        ListTag spellList;
        if (stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)) {
            spellList = stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND);
        } else {
            spellList = new ListTag();
        }

        CompoundTag spellData = new CompoundTag();
        if (spellId != null) {
            spellData.putString(TAG_SPELL_ID, spellId.toString());
        }
        spellData.putInt(TAG_SPELL_LEVEL, spellLevel);
        spellData.putString(TAG_SPELL_TYPE, CrossSpellType.ARS_NOUVEAU.name());
        if (arsSpellTag != null) {
            spellData.put(TAG_ARS_SPELL, arsSpellTag.copy());
        }
        if (proxyPoolId != NO_PROXY_POOL_ID) {
            spellData.putInt(TAG_PROXY_POOL_ID, proxyPoolId);
        }
        if (customName != null && !customName.isEmpty()) {
            spellData.putString(TAG_CUSTOM_NAME, customName);
        }
        if (nature != null && !nature.isEmpty()) {
            spellData.putString(TAG_NATURE, nature);
        }
        if (iconSymbol != null && !iconSymbol.isEmpty()) {
            spellData.putString(TAG_ICON_SYMBOL, iconSymbol);
        }
        if (school != null && !school.isEmpty()) {
            spellData.putString(TAG_SCHOOL, school);
        }

        spellList.add(spellData);
        stackTag.put(TAG_CROSS_MOD_SPELLS, spellList);
        // Stamp on every write, so any item ANS has touched carries a version a future
        // migration can branch on.
        stampSchemaVersion(stackTag);
        return spellList.size() - 1;
    }

    private static final java.util.Set<String> NON_PORTABLE_ENTRY_KEYS = java.util.Set.of(
        "ISB_Spells",
        "irons_spellbooks:spell_container",
        TAG_SCHEMA_VERSION,
        TAG_CROSS_MOD_SPELLS,
        TAG_SPELL_INDEX,
        "owner",
        "owner_uuid",
        "slot",
        "slot_index",
        "curio_slot"
    );

    /**
     * Append a validated Ars entry onto {@code stackTag}, deep-copying portable unknown extension
     * keys and valid {@code cast_source} data while assigning a new book-local {@code proxyPoolId}
     * and normalizing only fields governed by the binding contract (ANS-07).
     *
     * <p>Never copies stack-wide privileges, raw container data, or stale owner/slot keys, and
     * preserves destination list metadata and {@code selected_index}. Returns {@code -1} on
     * unsupported destination format or invalid entry.
     */
    public static int addArsEntryFromValidatedEntryToTag(CompoundTag stackTag,
                                                         CompoundTag sourceEntry,
                                                         int proxyPoolId) {
        if (stackTag == null || hasUnsupportedFormat(stackTag) || sourceEntry == null) {
            return -1;
        }
        if (CrossCastValidator.resolveType(sourceEntry) != CrossSpellType.ARS_NOUVEAU) {
            return -1;
        }
        if (!sourceEntry.contains(TAG_ARS_SPELL, Tag.TAG_COMPOUND)) {
            return -1;
        }
        CompoundTag arsSpellTag = sourceEntry.getCompound(TAG_ARS_SPELL);
        if (arsSpellTag.isEmpty()) {
            return -1;
        }
        String normalizedSchool = SpellSchoolChoice.normalize(storedSchool(sourceEntry));
        if (!normalizedSchool.isEmpty() && !SpellSchoolChoice.isWellFormed(normalizedSchool)) {
            return -1;
        }

        ListTag spellList = stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)
            ? stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND)
            : new ListTag();

        CompoundTag copied = sourceEntry.copy();
        for (String stripped : NON_PORTABLE_ENTRY_KEYS) {
            copied.remove(stripped);
        }
        // Governed binding contract fields: normalize cleanly while keeping portable extensions.
        copied.putString(TAG_SPELL_ID, IronsBookBindingUtil.ARS_PLACEHOLDER_ID.toString());
        int level = sourceEntry.contains(TAG_SPELL_LEVEL, Tag.TAG_INT) ? sourceEntry.getInt(TAG_SPELL_LEVEL) : 1;
        copied.putInt(TAG_SPELL_LEVEL, level >= 1 ? level : 1);
        copied.putString(TAG_SPELL_TYPE, CrossSpellType.ARS_NOUVEAU.name());
        copied.put(TAG_ARS_SPELL, arsSpellTag.copy());

        if (proxyPoolId != NO_PROXY_POOL_ID) {
            copied.putInt(TAG_PROXY_POOL_ID, proxyPoolId);
        } else {
            copied.remove(TAG_PROXY_POOL_ID);
        }

        if (sourceEntry.contains(TAG_CAST_SOURCE, Tag.TAG_STRING)) {
            String castSource = sourceEntry.getString(TAG_CAST_SOURCE).trim();
            if (castSource.isEmpty()) {
                copied.remove(TAG_CAST_SOURCE);
            } else {
                copied.putString(TAG_CAST_SOURCE, castSource);
            }
        } else {
            copied.remove(TAG_CAST_SOURCE);
        }

        normalizeOptionalString(copied, sourceEntry, TAG_CUSTOM_NAME);
        normalizeOptionalString(copied, sourceEntry, TAG_NATURE);
        normalizeOptionalString(copied, sourceEntry, TAG_ICON_SYMBOL);
        setStoredSchool(copied, normalizedSchool);

        spellList.add(copied);
        stackTag.put(TAG_CROSS_MOD_SPELLS, spellList);
        stampSchemaVersion(stackTag);
        return spellList.size() - 1;
    }

    private static void normalizeOptionalString(CompoundTag dest, CompoundTag src, String key) {
        if (src.contains(key, Tag.TAG_STRING)) {
            String value = src.getString(key);
            if (value == null || value.isEmpty()) {
                dest.remove(key);
            } else {
                dest.putString(key, value);
            }
        } else {
            dest.remove(key);
        }
    }

    /**
     * The school stored on {@code entry}, exactly as written, or {@code ""} when the entry is
     * Automatic. Raw: whether the value may be used is {@link SpellSchoolChoice}'s decision.
     */
    public static String storedSchool(CompoundTag entry) {
        return entry == null || !entry.contains(TAG_SCHOOL, Tag.TAG_STRING) ? "" : entry.getString(TAG_SCHOOL);
    }

    /**
     * Set the explicit school on one entry, or clear it (null or empty) to make the entry
     * Automatic. Touches no other key, so the spell, its name, background, icon and wheel slot
     * are untouched.
     */
    public static void setStoredSchool(CompoundTag entry, String school) {
        if (entry == null) {
            return;
        }
        if (school == null || school.isEmpty()) {
            entry.remove(TAG_SCHOOL);
        } else {
            entry.putString(TAG_SCHOOL, school);
        }
    }

    /**
     * The set of proxy pool ids currently in use across {@code stackTag}'s Ars
     * entries. Entries without a {@link #TAG_PROXY_POOL_ID} contribute nothing.
     */
    public static Set<Integer> usedProxyPoolIds(CompoundTag stackTag) {
        Set<Integer> used = new HashSet<>();
        if (stackTag == null || !stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)) {
            return used;
        }
        ListTag list = stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.contains(TAG_PROXY_POOL_ID, Tag.TAG_INT)) {
                used.add(entry.getInt(TAG_PROXY_POOL_ID));
            }
        }
        return used;
    }

    /**
     * Smallest free proxy pool id in {@code [1, maxPool]} for {@code stackTag},
     * or {@link #NO_PROXY_POOL_ID} when all {@code maxPool} ids are taken. The
     * wheel de-duplicates by spell id, so every entry on one book must own a
     * distinct id.
     */
    public static int allocateProxyPoolId(CompoundTag stackTag, int maxPool) {
        return allocateProxyPoolId(stackTag, maxPool, java.util.Set.of());
    }

    public static int allocateProxyPoolId(CompoundTag stackTag, int maxPool, Set<Integer> additionalUsed) {
        Set<Integer> used = usedProxyPoolIds(stackTag);
        if (additionalUsed != null) {
            used.addAll(additionalUsed);
        }
        for (int k = 1; k <= maxPool; k++) {
            if (!used.contains(k)) {
                return k;
            }
        }
        return NO_PROXY_POOL_ID;
    }

    /**
     * The Ars entry whose {@link #TAG_PROXY_POOL_ID} equals {@code poolId}, or
     * {@code null} if no such entry exists. Used by the proxy spell's cast
     * delegation to map a wheel slot back to its serialized Ars payload.
     */
    public static CompoundTag findEntryByProxyPoolId(CompoundTag stackTag, int poolId) {
        if (poolId == NO_PROXY_POOL_ID || stackTag == null
            || !stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)) {
            return null;
        }
        ListTag list = stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND);
        CompoundTag match = null;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.contains(TAG_PROXY_POOL_ID, Tag.TAG_INT)
                && entry.getInt(TAG_PROXY_POOL_ID) == poolId) {
                // ANS-08: require exactly one matching entry per book; duplicate pool IDs are ambiguous.
                if (match != null) {
                    return null;
                }
                match = entry;
            }
        }
        return match;
    }

    /**
     * Remove the Ars entry whose {@link #TAG_PROXY_POOL_ID} equals {@code poolId}.
     * Returns true when an entry was removed. Collapses the whole cross-spell list
     * (and cycle index) when the removal empties it, so a rolled-back bind leaves
     * the stack exactly as it was found.
     *
     * <p>This is the rollback half of the binding transaction: {@code appendArsSpellToBook}
     * writes the sidecar entry first, and calls this if the native proxy-slot write
     * then fails, so the book can never keep a sidecar entry with no wheel slot.
     */
    public static boolean removeEntryByProxyPoolId(CompoundTag stackTag, int poolId) {
        if (stackTag == null || !stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)) {
            return false;
        }
        ListTag list = stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.contains(TAG_PROXY_POOL_ID, Tag.TAG_INT)
                && entry.getInt(TAG_PROXY_POOL_ID) == poolId) {
                list.remove(i);
                if (list.isEmpty()) {
                    clearCrossModSpellsFromTag(stackTag);
                }
                return true;
            }
        }
        return false;
    }

    /** Total count of entries in the cross-spell list (0 when absent or undecodable). */
    public static int countEntries(CompoundTag stackTag) {
        if (stackTag == null || hasUndecodableCrossSpells(stackTag)
            || !stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)) {
            return 0;
        }
        return stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND).size();
    }

    /** Count of entries whose {@link #TAG_PROXY_POOL_ID} equals {@code poolId}. */
    public static int countEntriesByProxyPoolId(CompoundTag stackTag, int poolId) {
        if (stackTag == null || poolId == NO_PROXY_POOL_ID || hasUndecodableCrossSpells(stackTag)
            || !stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)) {
            return 0;
        }
        ListTag list = stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND);
        int count = 0;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.contains(TAG_PROXY_POOL_ID, Tag.TAG_INT)
                && entry.getInt(TAG_PROXY_POOL_ID) == poolId) {
                count++;
            }
        }
        return count;
    }

    /** Count of Ars-type entries (those carrying an {@link #TAG_ARS_SPELL} payload). */
    public static int countArsEntries(CompoundTag stackTag) {
        if (stackTag == null || !stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)) {
            return 0;
        }
        ListTag list = stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND);
        int count = 0;
        for (int i = 0; i < list.size(); i++) {
            if (list.getCompound(i).contains(TAG_ARS_SPELL, Tag.TAG_COMPOUND)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Remove every inscription artifact from {@code stackTag}. Drops both the
     * spell list and the cycle index, leaving any unrelated NBT untouched.
     * Mutates {@code stackTag} in place.
     */
    public static void clearCrossModSpellsFromTag(CompoundTag stackTag) {
        stackTag.remove(TAG_CROSS_MOD_SPELLS);
        stackTag.remove(TAG_SPELL_INDEX);
        // The stamp is ANS-owned, so it goes too: an uninscribed item must be indistinguishable
        // from one ANS never touched.
        stackTag.remove(TAG_SCHEMA_VERSION);
    }

    /**
     * Strip every inscription artifact from {@code stack}. The result is
     * bit-identical to a stack that was never inscribed: the cross-spell
     * list and cycle index are removed, and an empty residual root tag is
     * collapsed to {@code null} so equality checks against a fresh blank
     * target succeed.
     */
    public static void clearCrossModSpells(ItemStack stack) {
        if (!stack.hasTag()) {
            return;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return;
        }
        clearCrossModSpellsFromTag(tag);
        if (tag.isEmpty()) {
            stack.setTag(null);
        }
    }

    /**
     * True when {@code stackTag} carries at least one inscription entry.
     */
    public static boolean hasCrossModSpells(CompoundTag stackTag) {
        if (stackTag == null) return false;
        if (!stackTag.contains(TAG_CROSS_MOD_SPELLS, Tag.TAG_LIST)) return false;
        return !stackTag.getList(TAG_CROSS_MOD_SPELLS, Tag.TAG_COMPOUND).isEmpty();
    }

    /**
     * True when {@code stackTag} carries {@link #TAG_CROSS_MOD_SPELLS} in an unsupported NBT shape
     * (anything other than a list of compounds). Used so uninscription refuses unreadable sidecars
     * rather than discarding data it cannot parse.
     */
    public static boolean hasUndecodableCrossSpells(CompoundTag stackTag) {
        if (stackTag == null || !stackTag.contains(TAG_CROSS_MOD_SPELLS)) return false;
        Tag raw = stackTag.get(TAG_CROSS_MOD_SPELLS);
        if (!(raw instanceof ListTag list)) return true;
        return !list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND;
    }
}
