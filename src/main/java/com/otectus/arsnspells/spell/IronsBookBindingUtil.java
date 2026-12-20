package com.otectus.arsnspells.spell;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.util.ArsSpellIntegrity;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * Binds an exported Ars spell carried by a real Iron's scroll onto a real Iron's
 * spellbook. This is the second leg of the 3.0.0 Ars &rarr; scroll &rarr;
 * spellbook workflow.
 *
 * <p>The bound entry is appended to the spellbook's
 * {@link ModDataComponents#CROSS_SPELLS} sidecar component, which coexists with
 * Iron's own spell-container component on the same item. The spell casts through
 * Iron's native wheel via the {@code ars_cross_k} proxy spells (see
 * {@code spell.irons.ArsCrossProxySpell}); the sidecar remains the storage of
 * record.
 *
 * <p>No top-level Iron's imports: scrolls and spellbooks are recognized by
 * registry id, and the only Iron's API touch ({@code IronsProxySlotWriter})
 * is FQN-referenced behind {@link IronsCompat#isLoaded()}.
 */
public final class IronsBookBindingUtil {
    private static final ResourceLocation IRONS_SCROLL_ID =
        ResourceLocation.fromNamespaceAndPath(IronsCompat.MODID, "scroll");

    private IronsBookBindingUtil() {}

    /** True when {@code stack} is the real Iron's scroll item. */
    public static boolean isIronsScroll(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return IRONS_SCROLL_ID.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    /**
     * True when {@code stack} is an Iron's spellbook. Matches any item in the
     * {@code irons_spellbooks} namespace whose path denotes a spell book, so
     * tiered book variants are recognized without loading Iron's classes.
     */
    public static boolean isIronsSpellBook(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        // Gated + FQN so the Iron's-importing helper only classloads when Iron's is present.
        if (IronsCompat.isLoaded()
            && com.otectus.arsnspells.spell.irons.IronsScrollFactory.isSpellBookItem(stack)) {
            return true;
        }
        try {
            return stack.is(com.otectus.arsnspells.registry.ModTags.IRONS_SPELL_BOOKS);
        } catch (Exception e) {
            // Tag lookups throw if consulted before tags bind (early registry, some tests).
            // Falling through to false is correct: with Iron's loaded the interface check
            // above has already answered, and without it there is no book to bind onto anyway.
            return false;
        }
    }

    /**
     * Extracts the serialized Ars spell from a carrier scroll, requiring exactly
     * one cross-cast entry and that it is an Ars entry with a non-empty
     * {@code arsSpellTag} payload. Returns empty otherwise (ambiguous or non-Ars
     * carriers are rejected rather than guessed at).
     */
    public static Optional<CompoundTag> extractSingleArsEntry(ItemStack carrierScroll) {
        return extractSingleEntry(carrierScroll)
            .flatMap(CrossModSpell::arsSpellTag)
            .map(CompoundTag::copy);
    }

    /**
     * Like {@link #extractSingleArsEntry(ItemStack)} but returns the <em>whole</em>
     * cross-spell entry (including any Spell Loom display metadata — custom name,
     * nature, icon), not just the {@code arsSpellTag} payload. Used by the binding
     * step so a scroll's chosen name/nature/icon ride onto the book.
     */
    public static Optional<CrossModSpell> extractSingleEntry(ItemStack carrierScroll) {
        if (carrierScroll == null || carrierScroll.isEmpty()) {
            return Optional.empty();
        }
        return extractSingleEntry(CrossModSpellComponents.get(carrierScroll));
    }

    /**
     * List-level companion to {@link #extractSingleEntry(ItemStack)} so the
     * carrier-validation contract is unit-testable without bootstrapping the
     * item registry: exactly one entry, resolved type ARS_NOUVEAU, non-empty
     * {@code arsSpellTag}.
     */
    public static Optional<CrossModSpell> extractSingleEntry(CrossModSpellList list) {
        if (list == null || list.size() != 1) {
            return Optional.empty();
        }
        CrossModSpell entry = list.spells().get(0);
        if (CrossCastValidator.resolveType(entry) != CrossSpellType.ARS_NOUVEAU) {
            return Optional.empty();
        }
        if (entry.arsSpellTag().isEmpty() || entry.arsSpellTag().get().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(entry);
    }

    /**
     * True when {@code book} already carries an Ars entry whose payload equals
     * {@code arsTag}. Dedup keys off the serialized payload, not the shared
     * placeholder id.
     */
    public static boolean containsEquivalentArsSpell(ItemStack book, CompoundTag arsTag) {
        return containsEquivalentArsSpell(book, arsTag, null);
    }

    /**
     * True when {@code book} already carries an entry with the same mechanical identity: the
     * same payload, ignoring its cosmetic keys, and the same school selection. See
     * {@link CrossModSpellComponents#containsEquivalentArsSpell(CrossModSpellList, CompoundTag, String)}.
     */
    public static boolean containsEquivalentArsSpell(ItemStack book, CompoundTag arsTag, String school) {
        if (book == null || book.isEmpty() || arsTag == null) {
            return false;
        }
        return CrossModSpellComponents.containsEquivalentArsSpell(
            CrossModSpellComponents.get(book), arsTag, school);
    }

    /** Outcome of a bind attempt, so callers can surface a precise message. */
    public enum AppendResult {
        ADDED, DUPLICATE, BOOK_FULL, STACKED_BOOK, FAILED;

        public boolean wasAdded() {
            return this == ADDED;
        }
    }

    /** True when {@code stack} is a single (unstacked) spell book eligible to receive a bind. */
    public static boolean isSingleBindableSpellBook(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getCount() == 1 && isIronsSpellBook(stack);
    }

    /**
     * Backward-compatible append: binds with default (no) metadata and no cap.
     * Returns true only when a new entry was added.
     */
    public static boolean appendArsSpellToBook(ItemStack book, CompoundTag arsTag) {
        return appendArsSpellToBook(book, arsTag, null, null, null, -1).wasAdded();
    }

    /**
     * Appends {@code arsTag} as a new Ars entry on {@code book}, allocates a
     * native-wheel proxy pool id, writes the optional display metadata
     * (name/nature/icon), and — when Iron's is loaded — mirrors the entry into the
     * book's native spell container so it appears in Iron's spell wheel.
     *
     * <p>{@code maxCap < 0} means "no cap" (still bounded by the proxy pool size).
     * Returns {@link AppendResult#DUPLICATE} for an already-present payload and
     * {@link AppendResult#BOOK_FULL} when every proxy slot is taken; neither
     * mutates the book.
     */
    public static AppendResult appendArsSpellToBook(ItemStack book, CompoundTag arsTag,
                                                    String customName, String nature,
                                                    String iconSymbol, int maxCap) {
        return appendArsSpellToBook(book, arsTag, customName, nature, iconSymbol, null, maxCap);
    }

    /**
     * {@link #appendArsSpellToBook(ItemStack, CompoundTag, String, String, String, int)} that
     * also carries the scroll's stored school onto the new entry, unchanged. Null or empty is
     * Automatic. The value is copied, not judged: whether it applies is decided at each cast.
     */
    public static AppendResult appendArsSpellToBook(ItemStack book, CompoundTag arsTag,
                                                    String customName, String nature,
                                                    String iconSymbol, String school, int maxCap) {
        if (book == null || book.isEmpty()) return AppendResult.FAILED;
        if (book.getCount() != 1) return AppendResult.STACKED_BOOK;
        ItemStack working = book.copy();
        AppendResult result = appendToWorkingCopy(working, null, arsTag, customName, nature, iconSymbol, school, maxCap);
        if (result.wasAdded()) copyComponentsFrom(book, working);
        return result;
    }

    /**
     * Entry-preserving bind overload (ANS-07): appends a validated {@link CrossModSpell} entry onto
     * {@code book}, deep-copying portable {@code unknownFields} and valid {@code castSource} while
     * assigning a fresh book-local proxy pool id and requiring {@code book.getCount() == 1} (ANS-05).
     */
    public static AppendResult appendArsEntryToBook(ItemStack book, CrossModSpell validatedEntry, int maxCap) {
        if (book == null || book.isEmpty()) return AppendResult.FAILED;
        if (book.getCount() != 1) return AppendResult.STACKED_BOOK;
        if (validatedEntry == null || CrossCastValidator.resolveType(validatedEntry) != CrossSpellType.ARS_NOUVEAU) {
            return AppendResult.FAILED;
        }
        CompoundTag arsTag = validatedEntry.arsSpellTag().orElse(null);
        if (arsTag == null || arsTag.isEmpty() || !validatedEntry.payloadWithinBudget()) {
            return AppendResult.FAILED;
        }
        String school = SpellSchoolChoice.normalize(validatedEntry.school().orElse(""));
        if (!school.isEmpty() && !SpellSchoolChoice.isWellFormed(school)) {
            return AppendResult.FAILED;
        }
        ItemStack working = book.copy();
        AppendResult result = appendToWorkingCopy(working, validatedEntry, arsTag,
            validatedEntry.customName().orElse(null),
            validatedEntry.nature().orElse(null),
            validatedEntry.iconSymbol().orElse(null),
            school, maxCap);
        if (result.wasAdded()) copyComponentsFrom(book, working);
        return result;
    }

    private static AppendResult appendToWorkingCopy(ItemStack book, CrossModSpell validatedEntry,
                                                    CompoundTag arsTag,
                                                    String customName, String nature,
                                                    String iconSymbol, String school, int maxCap) {
        if (book == null || book.isEmpty() || book.getCount() != 1
            || arsTag == null || arsTag.isEmpty()
            || CrossModSpellComponents.hasUnsupportedFormat(book)) {
            return book != null && !book.isEmpty() && book.getCount() != 1
                ? AppendResult.STACKED_BOOK
                : AppendResult.FAILED;
        }
        boolean ironsBook = IronsCompat.isLoaded() && isIronsSpellBook(book);
        java.util.List<?> beforeNativeSlots = java.util.List.of();
        java.util.Set<Integer> reservedPoolIds = java.util.Set.of();
        if (ironsBook) {
            if (com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.hasUnreadableContainer(book)) {
                return AppendResult.FAILED;
            }
            beforeNativeSlots = com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.snapshotNonProxySlots(book);
            com.otectus.arsnspells.spell.irons.CarrierReconciler.reconcile(book);
            if (com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.hasUnreadableContainer(book)) {
                return AppendResult.FAILED;
            }
            reservedPoolIds = com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.nativeProxyPoolIds(book);
        }
        CrossModSpellList list = CrossModSpellComponents.get(book);
        int beforeEntries = list.size();
        String storedSchool = SpellSchoolChoice.normalize(school);
        PlannedAppend plan = planAppend(list, arsTag, storedSchool, maxCap, reservedPoolIds);
        if (plan.result() != AppendResult.ADDED) {
            return plan.result();
        }
        int addedIndex = validatedEntry != null
            ? CrossModSpellComponents.addValidatedArsEntry(book, validatedEntry, plan.poolId())
            : CrossModSpellComponents.addArsEntryWithMeta(book,
                CrossModSpellComponents.ARS_PLACEHOLDER_ID, 1, arsTag.copy(),
                plan.poolId(), customName, nature, iconSymbol, storedSchool);
        if (addedIndex < 0) {
            return AppendResult.FAILED;
        }
        // Mirror into Iron's native container so the entry shows in the wheel.
        if (ironsBook) {
            if (!com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.addProxySlot(book, plan.poolId(), 1)) {
                CrossModSpellComponents.removeEntryByProxyPoolId(book, plan.poolId());
                return AppendResult.FAILED;
            }
        }
        // Re-read the staged result before allowing commit: require exactly one new sidecar entry
        // paired to one native proxy, with all unrelated native slots preserved intact.
        CrossModSpellList afterList = CrossModSpellComponents.get(book);
        long matchingEntries = afterList.spells().stream()
            .filter(entry -> entry.proxyPoolId() == plan.poolId()).count();
        if (CrossModSpellComponents.hasUnsupportedFormat(book)
            || afterList.size() != beforeEntries + 1
            || matchingEntries != 1L) {
            return AppendResult.FAILED;
        }
        if (ironsBook) {
            if (com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.hasUnreadableContainer(book)
                || com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.countProxySlots(book, plan.poolId()) != 1) {
                return AppendResult.FAILED;
            }
            if (!beforeNativeSlots.isEmpty()) {
                var afterNativeSlots = com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.snapshotNonProxySlots(book);
                if (!afterNativeSlots.equals(beforeNativeSlots)) {
                    return AppendResult.FAILED;
                }
            }
        }
        return AppendResult.ADDED;
    }

    private static void copyComponentsFrom(ItemStack target, ItemStack source) {
        if (target.getComponents() instanceof PatchedDataComponentMap targetMap) {
            targetMap.restorePatch(source.getComponentsPatch());
            target.getItem().verifyComponentsAfterLoad(target);
        } else {
            target.applyComponents(source.getComponentsPatch());
        }
    }

    /** Decision + allocated pool id for a bind attempt (pure; unit-testable). */
    public record PlannedAppend(AppendResult result, int poolId) {}

    /**
     * The pure decision core of {@link #appendArsSpellToBook}: dedup check and
     * proxy pool allocation against the book's current list, without touching an
     * {@code ItemStack} or any registry.
     */
    public static PlannedAppend planAppend(CrossModSpellList list, CompoundTag arsTag, int maxCap) {
        return planAppend(list, arsTag, null, maxCap);
    }

    /**
     * {@link #planAppend(CrossModSpellList, CompoundTag, int)} for a spell with a school
     * selection: the same glyphs with another selection are a different spell, while a copy
     * differing only in cosmetics is a duplicate.
     */
    public static PlannedAppend planAppend(CrossModSpellList list, CompoundTag arsTag, String school, int maxCap) {
        return planAppend(list, arsTag, school, maxCap, java.util.Set.of());
    }

    /** {@link #planAppend(CrossModSpellList, CompoundTag, String, int)} also avoiding {@code reservedPoolIds}. */
    public static PlannedAppend planAppend(CrossModSpellList list, CompoundTag arsTag, String school,
                                           int maxCap, java.util.Set<Integer> reservedPoolIds) {
        if (arsTag == null || arsTag.isEmpty()) {
            return new PlannedAppend(AppendResult.FAILED, CrossModSpellComponents.NO_PROXY_POOL_ID);
        }
        if (CrossModSpellComponents.containsEquivalentArsSpell(list, arsTag, school)) {
            return new PlannedAppend(AppendResult.DUPLICATE, CrossModSpellComponents.NO_PROXY_POOL_ID);
        }
        int ceiling = effectiveProxyCeiling(maxCap);
        int poolId = CrossModSpellComponents.allocateProxyPoolId(list, ceiling, reservedPoolIds);
        if (poolId == CrossModSpellComponents.NO_PROXY_POOL_ID) {
            return new PlannedAppend(AppendResult.BOOK_FULL, CrossModSpellComponents.NO_PROXY_POOL_ID);
        }
        return new PlannedAppend(AppendResult.ADDED, poolId);
    }

    /**
     * The effective per-book Ars ceiling: a negative {@code maxCap} means
     * "no cap" (still bounded by {@link CrossModSpellComponents#PROXY_POOL_SIZE},
     * the number of distinct native-wheel slots that can exist).
     */
    /**
     * True when {@code arsTag} decodes to a spell that can actually be cast: a non-empty
     * recipe with a cast method, whose glyphs all still resolve.
     *
     * <p>Checked before anything is consumed - by the binding ritual, the bind command and
     * the cast gate - because the failure it guards against is silent. Ars 5.x substitutes
     * {@code EffectBreak} for a glyph whose mod has been removed, so the payload still
     * decodes, still passes {@code isValid()}, and casts something the player never built.
     * See {@link ArsSpellIntegrity}.
     */
    public static boolean isCastableArsPayload(CompoundTag arsTag) {
        if (arsTag == null || arsTag.isEmpty()) {
            return false;
        }
        try {
            if (!ArsSpellIntegrity.isIntact(arsTag)) {
                return false;
            }
            Spell spell = CrossCastingHandler.decodeArsSpell(arsTag);
            return spell != null && !spell.isEmpty() && spell.getCastMethod() != null;
        } catch (Throwable t) {
            // Throwable: a linkage error from an Ars/addon skew must read as "not castable",
            // not propagate into a ritual that is about to consume the player's items.
            return false;
        }
    }

    /**
     * Remove every ANS-owned artifact from {@code stack}: native wheel proxy slots first, then
     * the sidecar entries, then ANS's own export marker.
     *
     * <p><b>Order matters.</b> The pool ids live in the sidecar, so clearing the sidecar first
     * loses the only record of which native slots belong to ANS - leaving selectable wheel
     * entries that cast nothing. That is exactly the bug this exists to prevent, and it is what
     * a bare {@code CrossModSpellComponents.clear(stack)} does.
     *
     * @return how many native proxy slots were removed
     */
    /** Outcome of tearing down ANS inscriptions from an item or book. */
    public enum TeardownStatus {
        REMOVED,
        NOTHING_TO_REMOVE,
        FUTURE_FORMAT,
        LOCKED_PROXY,
        UNREADABLE_CONTAINER
    }

    /** Atomic teardown outcome: never mutates {@code stack} unless status is {@link TeardownStatus#REMOVED}. */
    public record TeardownResult(TeardownStatus status, int proxiesRemoved, boolean sidecarCleared) {}

    /**
     * Atomically remove every ANS-owned artifact from {@code stack} on a copy, verify no ANS
     * proxy slots or sidecar entries remain, and only reclaim capacity demonstrably added by ANS.
     */
    public static TeardownResult teardownArsEntries(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return new TeardownResult(TeardownStatus.NOTHING_TO_REMOVE, 0, false);
        }
        if (CrossModSpellComponents.hasUnsupportedFormat(stack)) {
            return new TeardownResult(TeardownStatus.FUTURE_FORMAT, 0, false);
        }
        if (IronsCompat.isLoaded()) {
            if (com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.hasUnreadableContainer(stack)) {
                return new TeardownResult(TeardownStatus.UNREADABLE_CONTAINER, 0, false);
            }
            if (com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.hasLockedProxySlot(stack)) {
                return new TeardownResult(TeardownStatus.LOCKED_PROXY, 0, false);
            }
        }
        ItemStack working = stack.copy();
        int removed = 0;
        if (IronsCompat.isLoaded()) {
            java.util.Set<Integer> poolIds = new java.util.TreeSet<>(
                CrossModSpellComponents.usedProxyPoolIds(CrossModSpellComponents.get(working)));
            poolIds.addAll(com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.nativeProxyPoolIds(working));
            int byPool = poolIds.isEmpty() ? 0
                : com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.removeProxySlots(working, poolIds);
            if (byPool < 0) {
                return new TeardownResult(
                    com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.hasUnreadableContainer(working)
                        ? TeardownStatus.UNREADABLE_CONTAINER : TeardownStatus.LOCKED_PROXY,
                    0, false);
            }
            int sweep = com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.removeAllArsProxySlots(working);
            if (sweep < 0) {
                return new TeardownResult(
                    com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.hasUnreadableContainer(working)
                        ? TeardownStatus.UNREADABLE_CONTAINER : TeardownStatus.LOCKED_PROXY,
                    0, false);
            }
            removed = byPool + sweep;
            if (!com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.nativeProxyPoolIds(working).isEmpty()) {
                return new TeardownResult(TeardownStatus.UNREADABLE_CONTAINER, 0, false);
            }
            Integer trackedAdded = working.get(ModDataComponents.ANS_ADDED_CAPACITY.get());
            int reclaimLimit = trackedAdded != null ? Math.max(0, trackedAdded) : removed;
            if (reclaimLimit > 0) {
                com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.restoreBaseCapacity(working, reclaimLimit);
            }
        }
        boolean hadAnsArtifacts = working.has(ModDataComponents.CROSS_SPELLS.get())
            || working.has(ModDataComponents.EXPORT_MODE.get())
            || working.has(ModDataComponents.SCHEMA_VERSION.get())
            || working.has(ModDataComponents.NATIVE_BASE_CAPACITY.get())
            || working.has(ModDataComponents.ANS_ADDED_CAPACITY.get());
        CrossModSpellComponents.clearPayloadOnly(working);
        working.remove(ModDataComponents.EXPORT_MODE.get());
        working.remove(ModDataComponents.SCHEMA_VERSION.get());
        working.remove(ModDataComponents.NATIVE_BASE_CAPACITY.get());
        working.remove(ModDataComponents.ANS_ADDED_CAPACITY.get());
        if (!hadAnsArtifacts && removed == 0) {
            return new TeardownResult(TeardownStatus.NOTHING_TO_REMOVE, 0, false);
        }
        if (!CrossModSpellComponents.get(working).isEmpty()) {
            return new TeardownResult(TeardownStatus.UNREADABLE_CONTAINER, 0, false);
        }
        copyComponentsFrom(stack, working);
        return new TeardownResult(TeardownStatus.REMOVED, removed, hadAnsArtifacts);
    }

    public static int removeAllArsEntries(ItemStack stack) {
        return teardownArsEntries(stack).proxiesRemoved();
    }

    public static int effectiveProxyCeiling(int maxCap) {
        if (maxCap < 0) {
            return CrossModSpellComponents.PROXY_POOL_SIZE;
        }
        return Math.min(maxCap, CrossModSpellComponents.PROXY_POOL_SIZE);
    }
}
