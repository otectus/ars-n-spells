package com.otectus.arsnspells.spell;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Pure-helper faÃ§ade over the {@link ModDataComponents#CROSS_SPELLS}
 * data component. Replaces the 1.20.1-era {@code CrossCastNbt} class that
 * worked directly on {@link CompoundTag}. Same operational shape (mutate
 * the cross-cast payload in place), now via component reads/writes.
 */
public final class CrossModSpellComponents {
    private CrossModSpellComponents() {}

    /** Sentinel meaning "no proxy pool slot allocated for this entry". */
    public static final int NO_PROXY_POOL_ID = -1;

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

    /**
     * True when {@code spellId} names one of ANS's own native-wheel proxy spells.
     *
     * <p>Iron's-side accounting (affinity, cooldown, LP, progression, mana) must skip
     * these: the proxy is a zero-cost ENDER-school placeholder whose real cost, school
     * and cooldown are owned by the delegated Ars cast. Charging Iron's rules against
     * the placeholder double-bills the player and attributes the cast to the wrong school.
     */
    /**
     * Current schema for ANS-written item data. Bump when the shape of what this class writes
     * changes in a way a migration has to notice.
     */
    public static final int SCHEMA_VERSION = 1;

    /** The schema an item was last stamped with, or 0 if it has never been stamped. */
    public static int schemaVersion(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        Integer stamped = stack.get(ModDataComponents.SCHEMA_VERSION.get());
        return stamped == null ? 0 : stamped;
    }

    /** True when the stack carries an ANS schema newer than this build understands. */
    public static boolean hasUnsupportedFormat(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (schemaVersion(stack) > SCHEMA_VERSION) {
            return true;
        }
        return stack.has(ModDataComponents.CROSS_SPELLS.get())
            && stack.get(ModDataComponents.CROSS_SPELLS.get()) == null;
    }

    /** Record that this item has been looked over by the current build. */
    public static void stampSchemaVersion(ItemStack stack) {
        if (stack == null || stack.isEmpty() || schemaVersion(stack) > SCHEMA_VERSION) {
            return;
        }
        stack.set(ModDataComponents.SCHEMA_VERSION.get(), SCHEMA_VERSION);
    }

    public static boolean isArsCrossProxyId(String spellId) {
        return spellId != null && spellId.startsWith(PROXY_SPELL_ID_PREFIX);
    }

    /**
     * Canonical symbol keys the Spell Loom can stamp into an entry's icon field.
     * Each maps to a shipped {@code textures/gui/icons/spell/icon_<key>.png}; the
     * wheel-icon mixin only honors keys in this set so unknown component data can
     * never resolve to a missing texture.
     */
    public static final List<String> ICON_SYMBOLS = List.of(
        "spark", "flame", "leaf", "bolt", "star", "eye", "drop", "moon");

    /**
     * Canonical nature keys ({@code textures/gui/icons/spell/nature_<key>.png} +
     * {@code ars_n_spells.nature.<key>} lang entries). The loom screen cycles
     * these; the export payload rejects anything else so hand-crafted packets
     * cannot stamp data that resolves to a missing texture.
     */
    public static final List<String> NATURE_KEYS = com.otectus.arsnspells.icons.IconCatalog.BACKGROUNDS;

    /**
     * Placeholder spell id shared by every Ars-typed entry (the real payload
     * lives in {@code arsSpellTag}). Dedup must never key on it.
     */
    public static final ResourceLocation ARS_PLACEHOLDER_ID =
        ResourceLocation.fromNamespaceAndPath("ars_nouveau", "spell");

    /** True when the stack carries at least one inscribed spell. */
    public static boolean has(ItemStack stack) {
        CrossModSpellList list = stack.get(ModDataComponents.CROSS_SPELLS.get());
        return list != null && !list.isEmpty();
    }

    /** Read the inscribed-spell payload, never null. */
    public static CrossModSpellList get(ItemStack stack) {
        CrossModSpellList list = stack.get(ModDataComponents.CROSS_SPELLS.get());
        return list != null ? list : CrossModSpellList.EMPTY;
    }

    /** Drop every inscription artifact from the stack. */
    public static void clear(ItemStack stack) {
        removeInscription(stack);
    }

    /** Low-level sidecar operation for reconciliation that already removed native slots. */
    public static void clearPayloadOnly(ItemStack stack) {
        stack.remove(ModDataComponents.CROSS_SPELLS.get());
    }

    /** Public player operation: native proxies, schema, selection and export metadata together. */
    public static void removeInscription(ItemStack stack) {
        IronsBookBindingUtil.removeAllArsEntries(stack);
    }

    /**
     * Append an entry. Mirrors the legacy
     * {@code CrossModSpellComponents.addCrossModSpell} contract: spellId may be
     * null for Ars-spell entries that carry data only in {@code arsSpellTag}.
     */
    public static boolean addCrossModSpell(ItemStack stack,
                                           @Nullable ResourceLocation spellId,
                                           int spellLevel,
                                           @Nullable CrossSpellType type,
                                           @Nullable CompoundTag arsSpellTag) {
        if (stack == null || stack.isEmpty() || hasUnsupportedFormat(stack)) {
            return false;
        }
        CrossModSpellList existing = get(stack);
        ResourceLocation safeId = spellId != null ? spellId : ARS_PLACEHOLDER_ID;
        CrossSpellType effectiveType = type != null ? type : CrossSpellType.ARS_NOUVEAU;
        if (effectiveType == CrossSpellType.ARS_NOUVEAU && (arsSpellTag == null || arsSpellTag.isEmpty())) {
            return false;
        }
        if (effectiveType == CrossSpellType.IRONS_SPELLBOOKS && spellId == null) {
            return false;
        }
        CrossModSpell entry = new CrossModSpell(
            safeId,
            spellLevel,
            effectiveType.name(),
            Optional.ofNullable(arsSpellTag).map(CompoundTag::copy),
            Optional.empty()
        );
        List<CrossModSpell> next = new ArrayList<>(existing.spells());
        next.add(entry);
        stack.set(ModDataComponents.CROSS_SPELLS.get(),
            new CrossModSpellList(List.copyOf(next), existing.selectedIndex(), existing.unknownFields()));
        stampSchemaVersion(stack);
        return has(stack);
    }

    /** Replace just the selected index, preserving the spell list. */
    public static void setSelectedIndex(ItemStack stack, int index) {
        if (schemaVersion(stack) > SCHEMA_VERSION) return;
        CrossModSpellList existing = get(stack);
        if (existing.isEmpty()) return;
        int clamped = Math.max(0, Math.min(index, existing.size() - 1));
        stack.set(ModDataComponents.CROSS_SPELLS.get(),
            new CrossModSpellList(existing.spells(), clamped, existing.unknownFields()));
    }

    // ------------------------------------------------------------------
    // 3.0.0 native-proxy pool helpers. The list-level overloads are pure
    // (no ItemStack/registry bootstrap) so they carry the unit tests; the
    // ItemStack overloads are thin wrappers.
    // ------------------------------------------------------------------

    /**
     * Append an Ars entry carrying the 3.0.0 native-proxy metadata. Fields are
     * only written when meaningful ({@code NO_PROXY_POOL_ID} / null / empty are
     * normalized to absent) so legacy behaviour is preserved for plain entries.
     * Returns the new list.
     */
    public static CrossModSpellList withArsEntry(CrossModSpellList list,
                                                 @Nullable ResourceLocation spellId,
                                                 int spellLevel,
                                                 @Nullable CompoundTag arsSpellTag,
                                                 int proxyPoolId,
                                                 @Nullable String customName,
                                                 @Nullable String nature,
                                                 @Nullable String iconSymbol) {
        return withArsEntry(list, spellId, spellLevel, arsSpellTag, proxyPoolId, customName, nature, iconSymbol, null);
    }

    /**
     * {@link #withArsEntry(CrossModSpellList, ResourceLocation, int, CompoundTag, int, String,
     * String, String)} plus an explicit mechanical school. Null or empty is Automatic and leaves
     * the field absent, so the entry equals one written before schools existed. The value is
     * stored as given: callers validate it.
     */
    public static CrossModSpellList withArsEntry(CrossModSpellList list,
                                                 @Nullable ResourceLocation spellId,
                                                 int spellLevel,
                                                 @Nullable CompoundTag arsSpellTag,
                                                 int proxyPoolId,
                                                 @Nullable String customName,
                                                 @Nullable String nature,
                                                 @Nullable String iconSymbol,
                                                 @Nullable String school) {
        CrossModSpell entry = new CrossModSpell(
            spellId != null ? spellId : ARS_PLACEHOLDER_ID,
            spellLevel,
            CrossSpellType.ARS_NOUVEAU.name(),
            Optional.ofNullable(arsSpellTag),
            Optional.empty(),
            proxyPoolId,
            optionalOfNonEmpty(customName),
            optionalOfNonEmpty(nature),
            optionalOfNonEmpty(iconSymbol),
            optionalOfNonEmpty(school),
            new CompoundTag()
        );
        List<CrossModSpell> next = new ArrayList<>(list.spells());
        next.add(entry);
        return new CrossModSpellList(List.copyOf(next), list.selectedIndex(), list.unknownFields());
    }

    /**
     * Append an Ars entry with proxy metadata to the stack's component.
     * Returns the index of the appended entry.
     */
    public static int addArsEntryWithMeta(ItemStack stack,
                                          @Nullable ResourceLocation spellId,
                                          int spellLevel,
                                          @Nullable CompoundTag arsSpellTag,
                                          int proxyPoolId,
                                          @Nullable String customName,
                                          @Nullable String nature,
                                          @Nullable String iconSymbol) {
        return addArsEntryWithMeta(stack, spellId, spellLevel, arsSpellTag, proxyPoolId,
            customName, nature, iconSymbol, null);
    }

    /** {@link #addArsEntryWithMeta(ItemStack, ResourceLocation, int, CompoundTag, int, String, String, String)} with a school. */
    public static int addArsEntryWithMeta(ItemStack stack,
                                          @Nullable ResourceLocation spellId,
                                          int spellLevel,
                                          @Nullable CompoundTag arsSpellTag,
                                          int proxyPoolId,
                                          @Nullable String customName,
                                          @Nullable String nature,
                                          @Nullable String iconSymbol,
                                          @Nullable String school) {
        if (stack == null || stack.isEmpty() || hasUnsupportedFormat(stack)) return -1;
        CrossModSpellList next = withArsEntry(get(stack), spellId, spellLevel, arsSpellTag,
            proxyPoolId, customName, nature, iconSymbol, school);
        stack.set(ModDataComponents.CROSS_SPELLS.get(), next);
        stampSchemaVersion(stack);
        return next.size() - 1;
    }

    private static final java.util.Set<String> NON_PORTABLE_EXTENSION_KEYS = java.util.Set.of(
        "ISB_Spells",
        "irons_spellbooks:spell_container",
        "owner",
        "owner_uuid",
        "slot",
        "slot_index",
        "curio_slot"
    );

    /**
     * Append a validated Ars {@link CrossModSpell} entry onto {@code list}, deep-copying portable
     * {@code unknownFields} and valid {@code castSource} while assigning the new book-local
     * {@code proxyPoolId} and normalizing only fields governed by the binding contract (ANS-07).
     * Preserves destination {@code selectedIndex} and {@code list.unknownFields()}.
     */
    public static Optional<CrossModSpellList> withValidatedArsEntry(CrossModSpellList list,
                                                                    CrossModSpell sourceEntry,
                                                                    int proxyPoolId) {
        if (list == null || sourceEntry == null) {
            return Optional.empty();
        }
        if (CrossCastValidator.resolveType(sourceEntry) != CrossSpellType.ARS_NOUVEAU) {
            return Optional.empty();
        }
        Optional<CompoundTag> arsOpt = sourceEntry.arsSpellTag();
        if (arsOpt.isEmpty() || arsOpt.get().isEmpty() || !sourceEntry.payloadWithinBudget()) {
            return Optional.empty();
        }
        String normalizedSchool = SpellSchoolChoice.normalize(sourceEntry.school().orElse(""));
        if (!normalizedSchool.isEmpty() && !SpellSchoolChoice.isWellFormed(normalizedSchool)) {
            return Optional.empty();
        }
        CompoundTag safeExtras = sourceEntry.unknownFields();
        for (String stripped : NON_PORTABLE_EXTENSION_KEYS) {
            safeExtras.remove(stripped);
        }
        Optional<String> safeCastSource = sourceEntry.castSource()
            .map(String::trim)
            .filter(s -> !s.isEmpty());
        int normalizedLevel = sourceEntry.level() >= 1 ? sourceEntry.level() : 1;
        CrossModSpell normalized = new CrossModSpell(
            ARS_PLACEHOLDER_ID,
            normalizedLevel,
            CrossSpellType.ARS_NOUVEAU.name(),
            Optional.of(arsOpt.get().copy()),
            safeCastSource,
            proxyPoolId,
            optionalOfNonEmpty(sourceEntry.customName().orElse(null)),
            optionalOfNonEmpty(sourceEntry.nature().orElse(null)),
            optionalOfNonEmpty(sourceEntry.iconSymbol().orElse(null)),
            optionalOfNonEmpty(normalizedSchool),
            safeExtras
        );
        List<CrossModSpell> next = new ArrayList<>(list.spells());
        next.add(normalized);
        return Optional.of(new CrossModSpellList(List.copyOf(next), list.selectedIndex(), list.unknownFields()));
    }

    /** Stack wrapper for {@link #withValidatedArsEntry(CrossModSpellList, CrossModSpell, int)}. */
    public static int addValidatedArsEntry(ItemStack stack, CrossModSpell sourceEntry, int proxyPoolId) {
        if (stack == null || stack.isEmpty() || hasUnsupportedFormat(stack)) {
            return -1;
        }
        Optional<CrossModSpellList> nextOpt = withValidatedArsEntry(get(stack), sourceEntry, proxyPoolId);
        if (nextOpt.isEmpty()) {
            return -1;
        }
        CrossModSpellList next = nextOpt.get();
        stack.set(ModDataComponents.CROSS_SPELLS.get(), next);
        stampSchemaVersion(stack);
        return next.size() - 1;
    }

    /** The set of proxy pool ids currently in use across the list's entries. */
    public static Set<Integer> usedProxyPoolIds(CrossModSpellList list) {
        Set<Integer> used = new HashSet<>();
        for (CrossModSpell entry : list.spells()) {
            if (entry.hasProxyPool()) {
                used.add(entry.proxyPoolId());
            }
        }
        return used;
    }

    /**
     * Smallest free proxy pool id in {@code [1, maxPool]}, or
     * {@link #NO_PROXY_POOL_ID} when all {@code maxPool} ids are taken. The
     * wheel de-duplicates by spell id, so every entry on one book must own a
     * distinct id.
     */
    public static int allocateProxyPoolId(CrossModSpellList list, int maxPool) {
        return allocateProxyPoolId(list, maxPool, Set.of());
    }

    /**
     * Smallest free proxy pool id in {@code [1, maxPool]}, avoiding both sidecar pool ids and
     * {@code additionalUsed} (such as orphan or locked native wheel proxies).
     */
    public static int allocateProxyPoolId(CrossModSpellList list, int maxPool, Set<Integer> additionalUsed) {
        Set<Integer> used = usedProxyPoolIds(list);
        if (additionalUsed != null && !additionalUsed.isEmpty()) {
            used.addAll(additionalUsed);
        }
        for (int k = 1; k <= maxPool; k++) {
            if (!used.contains(k)) {
                return k;
            }
        }
        return NO_PROXY_POOL_ID;
    }

    /** Count how many sidecar entries on {@code list} claim {@code poolId}. */
    public static int countEntriesByProxyPoolId(CrossModSpellList list, int poolId) {
        if (list == null || poolId == NO_PROXY_POOL_ID) return 0;
        int count = 0;
        for (CrossModSpell entry : list.spells()) {
            if (entry.proxyPoolId() == poolId) {
                count++;
            }
        }
        return count;
    }

    /** Stack overload of {@link #countEntriesByProxyPoolId(CrossModSpellList, int)}. */
    public static int countEntriesByProxyPoolId(ItemStack stack, int poolId) {
        return stack == null || stack.isEmpty() ? 0 : countEntriesByProxyPoolId(get(stack), poolId);
    }

    /**
     * The unique entry whose proxy pool id equals {@code poolId}, or empty when zero or
     * multiple entries claim {@code poolId} (ANS-08: duplicate pool IDs within one book are ambiguous).
     */
    public static Optional<CrossModSpell> findEntryByProxyPoolId(CrossModSpellList list, int poolId) {
        if (list == null || poolId == NO_PROXY_POOL_ID) return Optional.empty();
        CrossModSpell match = null;
        for (CrossModSpell entry : list.spells()) {
            if (entry.proxyPoolId() == poolId) {
                if (match != null) {
                    return Optional.empty();
                }
                match = entry;
            }
        }
        return Optional.ofNullable(match);
    }

    /** Stack overload of {@link #findEntryByProxyPoolId(CrossModSpellList, int)}. */
    public static Optional<CrossModSpell> findEntryByProxyPoolId(ItemStack stack, int poolId) {
        return findEntryByProxyPoolId(get(stack), poolId);
    }

    /**
     * Drop the entry owning {@code poolId} from the list, returning the new list.
     * Returns the input unchanged when no entry owns that id.
     *
     * <p>Used for two things (3.0.3 / 3.1.0): rolling the sidecar back when the
     * native container write fails midway through binding, and tearing an entry
     * down on unbind. Teardown must remove the native slot <em>before</em> calling
     * this â€” clearing the sidecar first leaves an orphan slot in Iron's wheel with
     * nothing to resolve.
     */
    public static CrossModSpellList withoutProxyPoolId(CrossModSpellList list, int poolId) {
        if (poolId == NO_PROXY_POOL_ID || list.isEmpty()) {
            return list;
        }
        List<CrossModSpell> next = new ArrayList<>(list.spells().size());
        boolean removed = false;
        for (CrossModSpell entry : list.spells()) {
            if (!removed && entry.proxyPoolId() == poolId) {
                removed = true;
                continue;
            }
            next.add(entry);
        }
        if (!removed) {
            return list;
        }
        if (next.isEmpty()) {
            return CrossModSpellList.EMPTY;
        }
        // Keep the cycle index in range after the shrink.
        int index = Math.max(0, Math.min(list.selectedIndex(), next.size() - 1));
        return new CrossModSpellList(List.copyOf(next), index, list.unknownFields());
    }

    /**
     * Stack overload of {@link #withoutProxyPoolId(CrossModSpellList, int)}. Removes
     * the component outright once the last entry goes, so an emptied carrier is
     * byte-identical to a never-inscribed one.
     *
     * @return true when an entry was actually removed
     */
    public static boolean removeEntryByProxyPoolId(ItemStack stack, int poolId) {
        CrossModSpellList current = get(stack);
        CrossModSpellList next = withoutProxyPoolId(current, poolId);
        if (next == current) {
            return false;
        }
        if (next.isEmpty()) {
            clear(stack);
        } else {
            stack.set(ModDataComponents.CROSS_SPELLS.get(), next);
        }
        return true;
    }

    /** Count of Ars-type entries (those carrying an {@code arsSpellTag} payload). */
    public static int countArsEntries(CrossModSpellList list) {
        int count = 0;
        for (CrossModSpell entry : list.spells()) {
            if (entry.arsSpellTag().isPresent()) {
                count++;
            }
        }
        return count;
    }

    /**
     * The entry at {@code index} with {@code school} as its explicit school (null or empty for
     * Automatic), every other entry and field kept as it was. Returns the input unchanged for an
     * index that is out of range.
     */
    public static CrossModSpellList withEntrySchool(CrossModSpellList list, int index, @Nullable String school) {
        if (index < 0 || index >= list.size()) {
            return list;
        }
        List<CrossModSpell> next = new ArrayList<>(list.spells());
        next.set(index, next.get(index).withSchool(school));
        return new CrossModSpellList(List.copyOf(next), list.selectedIndex(), list.unknownFields());
    }

    /**
     * Keys of the serialized Ars spell that only change how it looks or sounds: its name,
     * particle colour (Ars 5.x writes {@code color}, 4.x {@code spellColor}), cast sound and
     * particle timeline. Duplicate detection ignores them.
     */
    private static final Set<String> COSMETIC_PAYLOAD_KEYS =
        Set.of("name", "spellColor", "color", "sound", "particleTimeline");

    /** The part of a serialized Ars spell that decides what it does: the payload minus cosmetics. */
    public static CompoundTag mechanicalPayload(@Nullable CompoundTag arsSpellTag) {
        CompoundTag copy = arsSpellTag == null ? new CompoundTag() : arsSpellTag.copy();
        COSMETIC_PAYLOAD_KEYS.forEach(copy::remove);
        return copy;
    }

    /**
     * True when the list already carries an Automatic Ars entry that casts the same spell.
     * Dedup keys on the payload — never on the shared {@link #ARS_PLACEHOLDER_ID} — so two
     * different Ars spells on one book are never treated as duplicates.
     */
    public static boolean containsEquivalentArsSpell(CrossModSpellList list, @Nullable CompoundTag arsSpellTag) {
        return containsEquivalentArsSpell(list, arsSpellTag, null);
    }

    /**
     * True when the list already carries an entry with the same mechanical identity: the same
     * payload, ignoring its cosmetic keys, and the same school selection.
     *
     * <p>Deliberate rules: names, backgrounds, icons, colours and sounds are cosmetic, so a copy
     * differing only in those is a duplicate. The school selection is mechanical, so the same
     * glyphs with another selection (Automatic or another school) are a different spell.
     *
     * @param school the stored selection being bound; null or empty is Automatic
     */
    public static boolean containsEquivalentArsSpell(CrossModSpellList list, @Nullable CompoundTag arsSpellTag,
                                                     @Nullable String school) {
        if (arsSpellTag == null) return false;
        CompoundTag wanted = mechanicalPayload(arsSpellTag);
        String selection = SpellSchoolChoice.normalize(school);
        for (CrossModSpell entry : list.spells()) {
            if (entry.arsSpellTag().isPresent()
                && wanted.equals(mechanicalPayload(entry.arsSpellTag().get()))
                && selection.equals(SpellSchoolChoice.normalize(entry.school().orElse("")))) {
                return true;
            }
        }
        return false;
    }

    private static Optional<String> optionalOfNonEmpty(@Nullable String value) {
        return (value == null || value.isEmpty()) ? Optional.empty() : Optional.of(value);
    }
}
