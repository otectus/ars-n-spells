package com.otectus.arsnspells.spell.irons;

import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.IPresetSpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

/**
 * Writes/removes Ars cross-cast proxy slots in an Iron's spellbook's <em>native</em>
 * spell container (the {@code irons_spellbooks} spell-container data component).
 * Each proxy slot makes one Ars entry appear in Iron's native spell wheel; the Ars
 * payload itself lives in the book's {@code ars_n_spells:cross_spells} sidecar
 * component.
 *
 * <p>To avoid evicting the player's real Iron's spells, a proxy slot is added into
 * <em>grown</em> capacity (max spell count + 1) rather than into a tier slot the
 * player may want for an Iron's spell.
 *
 * <p><b>Iron's-isolated.</b> All Iron's API imports are confined here; callers gate
 * with {@code IronsCompat.isLoaded()} before touching this class, keeping
 * {@link com.otectus.arsnspells.spell.IronsBookBindingUtil} free of Iron's classes.
 */
public final class IronsProxySlotWriter {
    private IronsProxySlotWriter() {}

    /**
     * Ensure {@code book}'s native container holds the proxy spell for {@code poolId}
     * (added into newly-grown capacity if absent). Idempotent: a no-op when the proxy
     * is already present. Returns true when the book now contains the proxy slot.
     */
    public static boolean addProxySlot(ItemStack book, int poolId, int level) {
        AbstractSpell proxy = ArsCrossProxyRegistry.get(poolId);
        if (proxy == null || book == null || book.isEmpty()
            || !com.otectus.arsnspells.spell.IronsBookBindingUtil.isIronsSpellBook(book)) {
            return false;
        }
        if (hasUnreadableContainer(book)) {
            return false;
        }
        // Preset containers (e.g. UniqueSpellBook or uninitialized tiered SpellBook) must be
        // initialized before ISpellContainer.getOrCreate, which otherwise creates a generic 1-slot
        // container and drops innate locked spells or true capacity.
        if (!ISpellContainer.isSpellContainer(book) && book.getItem() instanceof IPresetSpellContainer preset) {
            preset.initializeSpellContainer(book);
        }
        ISpellContainer container;
        try {
            container = ISpellContainer.getOrCreate(book);
        } catch (RuntimeException unreadable) {
            return false;
        }
        if (container == null) {
            return false;
        }
        if (container.getIndexForSpell(proxy) >= 0) {
            return true; // already present
        }
        ISpellContainerMutable mutable = container.mutableCopy();
        int newIndex = mutable.getMaxSpellCount();
        mutable.setMaxSpellCount(newIndex + 1);
        boolean added = mutable.addSpellAtIndex(proxy, Math.max(1, level), newIndex, false);
        if (added) {
            ISpellContainer.set(book, mutable.toImmutable());
            if (hasUnreadableContainer(book) || countProxySlots(book, poolId) != 1) {
                return false;
            }
            if (!book.has(com.otectus.arsnspells.spell.ModDataComponents.NATIVE_BASE_CAPACITY.get())) {
                book.set(com.otectus.arsnspells.spell.ModDataComponents.NATIVE_BASE_CAPACITY.get(), newIndex);
            }
            Integer prevAdded = book.get(com.otectus.arsnspells.spell.ModDataComponents.ANS_ADDED_CAPACITY.get());
            int nextAdded = (prevAdded == null ? 0 : Math.max(0, prevAdded)) + 1;
            book.set(com.otectus.arsnspells.spell.ModDataComponents.ANS_ADDED_CAPACITY.get(), nextAdded);
        }
        return added;
    }

    /**
     * Remove every proxy spell slot for {@code poolId} from {@code book}'s native container,
     * refusing without mutation if any matching proxy slot is locked ({@code !canRemove()}).
     * Returns true when at least one slot was removed.
     */
    public static boolean removeProxySlot(ItemStack book, int poolId) {
        return removeProxySlots(book, Set.of(poolId)) > 0;
    }

    /** True when {@code book} carries an Iron's spell container component that cannot be decoded. */
    public static boolean hasUnreadableContainer(ItemStack book) {
        return IronsScrollFactory.hasUnreadableContainer(book);
    }

    /** Immutable identity of one unrelated native Iron's spell slot for post-bind verification. */
    public record NativeSlotSnapshot(int index, String spellId, int level, boolean locked) {}

    /** Snapshot all non-proxy native Iron's slots in {@code book} (empty when no readable container). */
    public static java.util.List<NativeSlotSnapshot> snapshotNonProxySlots(ItemStack book) {
        if (book == null || book.isEmpty()
            || IronsScrollFactory.inspectContainer(book) != IronsScrollFactory.ContainerState.READABLE) {
            return java.util.List.of();
        }
        java.util.List<NativeSlotSnapshot> out = new java.util.ArrayList<>();
        try {
            ISpellContainer container = ISpellContainer.get(book);
            if (container == null) return java.util.List.of();
            for (int i = 0; i < container.getMaxSpellCount(); i++) {
                SpellData data = container.getSpellAtIndex(i);
                if (data != null && data != SpellData.EMPTY
                    && !(data.getSpell() instanceof ArsCrossProxySpell)) {
                    String id = data.getSpell() == null ? "" : String.valueOf(data.getSpell().getSpellResource());
                    out.add(new NativeSlotSnapshot(i, id, data.getLevel(), !data.canRemove()));
                }
            }
        } catch (Throwable unreadable) {
            return java.util.List.of();
        }
        return java.util.List.copyOf(out);
    }

    /**
     * Remove every proxy spell slot in {@code book}'s native container regardless of pool id.
     * Returns {@code -1} without mutating if the container is unreadable or any ANS proxy is locked.
     */
    public static int removeAllArsProxySlots(ItemStack book) {
        if (book == null || book.isEmpty() || !ISpellContainer.isSpellContainer(book)) {
            return 0;
        }
        ISpellContainer container;
        try {
            container = ISpellContainer.get(book);
        } catch (RuntimeException unreadable) {
            return -1;
        }
        if (container == null) {
            return -1;
        }
        java.util.List<Integer> indices = new java.util.ArrayList<>();
        for (int i = 0; i < container.getMaxSpellCount(); i++) {
            SpellData data = container.getSpellAtIndex(i);
            if (data != null && data != SpellData.EMPTY && data.getSpell() instanceof ArsCrossProxySpell) {
                if (!data.canRemove()) {
                    return -1;
                }
                indices.add(i);
            }
        }
        if (indices.isEmpty()) {
            return 0;
        }
        ISpellContainerMutable mutable = container.mutableCopy();
        int removed = 0;
        for (int index : indices) {
            if (mutable.removeSpellAtIndex(index)) {
                removed++;
            }
        }
        if (removed > 0) {
            ISpellContainer.set(book, mutable.toImmutable());
        }
        return removed;
    }

    /**
     * Remove all proxy spell slots whose pool id is in {@code poolIds} atomically across every
     * slot index. Returns {@code -1} without mutating {@code book} if the container is unreadable
     * or any matching ANS proxy slot is locked ({@code !canRemove()}).
     */
    public static int removeProxySlots(ItemStack book, Set<Integer> poolIds) {
        if (poolIds == null || poolIds.isEmpty() || book == null || book.isEmpty() || !ISpellContainer.isSpellContainer(book)) {
            return 0;
        }
        // ISpellContainer.get returns null when the component is absent; the
        // isSpellContainer guard above keeps this null-safe.
        ISpellContainer container;
        try {
            container = ISpellContainer.get(book);
        } catch (RuntimeException unreadable) {
            return -1;
        }
        if (container == null) {
            return -1;
        }
        java.util.List<Integer> indices = new java.util.ArrayList<>();
        for (int i = 0; i < container.getMaxSpellCount(); i++) {
            SpellData data = container.getSpellAtIndex(i);
            if (data != null && data != SpellData.EMPTY
                && data.getSpell() instanceof ArsCrossProxySpell proxy
                && poolIds.contains(proxy.getPoolId())) {
                if (!data.canRemove()) {
                    return -1;
                }
                indices.add(i);
            }
        }
        if (indices.isEmpty()) {
            return 0;
        }
        ISpellContainerMutable mutable = container.mutableCopy();
        int removed = 0;
        for (int index : indices) {
            if (mutable.removeSpellAtIndex(index)) {
                removed++;
            }
        }
        if (removed > 0) {
            ISpellContainer.set(book, mutable.toImmutable());
        }
        return removed;
    }

    /**
     * True when {@code book}'s native container holds any ANS proxy slot that Iron's marks
     * non-removable ({@code !canRemove()}). Native locked spells do not trigger this check.
     */
    public static boolean hasLockedProxySlot(ItemStack book) {
        if (book == null || book.isEmpty() || !ISpellContainer.isSpellContainer(book)) {
            return false;
        }
        try {
            ISpellContainer container = ISpellContainer.get(book);
            if (container == null) {
                return false;
            }
            for (int i = 0; i < container.getMaxSpellCount(); i++) {
                SpellData data = container.getSpellAtIndex(i);
                if (data != null && data != SpellData.EMPTY
                    && data.getSpell() instanceof ArsCrossProxySpell
                    && !data.canRemove()) {
                    return true;
                }
            }
        } catch (RuntimeException unreadable) {
            return false;
        }
        return false;
    }

    /** Count of native proxy slots on {@code book} carrying {@code poolId}. */
    public static int countProxySlots(ItemStack book, int poolId) {
        if (book == null || book.isEmpty() || !ISpellContainer.isSpellContainer(book)) {
            return 0;
        }
        try {
            ISpellContainer container = ISpellContainer.get(book);
            if (container == null) {
                return 0;
            }
            int count = 0;
            for (int i = 0; i < container.getMaxSpellCount(); i++) {
                SpellData data = container.getSpellAtIndex(i);
                if (data != null && data != SpellData.EMPTY
                    && data.getSpell() instanceof ArsCrossProxySpell proxy
                    && proxy.getPoolId() == poolId) {
                    count++;
                }
            }
            return count;
        } catch (RuntimeException unreadable) {
            return 0;
        }
    }

    /**
     * 3.4.1 review UNBIND-01: the pool ids of every ANS proxy in {@code book}'s native container, read
     * from the container itself, so an orphan proxy (its sidecar entry lost) is found and repaired.
     * Only ANS's own registered proxy spells count. Empty when the container cannot be read.
     */
    public static java.util.Set<Integer> nativeProxyPoolIds(ItemStack book) {
        java.util.Set<Integer> ids = new java.util.TreeSet<>();
        try {
            if (book == null || book.isEmpty() || !ISpellContainer.isSpellContainer(book)) return ids;
            ISpellContainer container = ISpellContainer.get(book);
            if (container == null) return ids;
            for (int i = 0; i < container.getMaxSpellCount(); i++) {
                var data = container.getSpellAtIndex(i);
                if (data != null && data.getSpell() instanceof ArsCrossProxySpell proxy) ids.add(proxy.getPoolId());
            }
        } catch (RuntimeException unreadable) {
            ids.clear();
        }
        return ids;
    }

    /** Shrink only empty ANS-added tail slots; preserve later native spells and post-bind upgrades. */
    public static void restoreBaseCapacity(ItemStack book) {
        Integer trackedAdded = book == null || book.isEmpty()
            ? null : book.get(com.otectus.arsnspells.spell.ModDataComponents.ANS_ADDED_CAPACITY.get());
        restoreBaseCapacity(book, trackedAdded != null ? Math.max(0, trackedAdded) : Integer.MAX_VALUE);
    }

    /** Shrink at most {@code maxReclaim} empty tail slots above baseline, bounded by tracked ANS additions. */
    public static void restoreBaseCapacity(ItemStack book, int maxReclaim) {
        if (book == null || book.isEmpty() || maxReclaim <= 0 || !ISpellContainer.isSpellContainer(book)) {
            return;
        }
        Integer baseline = book.get(com.otectus.arsnspells.spell.ModDataComponents.NATIVE_BASE_CAPACITY.get());
        if (baseline == null || baseline < 0) {
            return;
        }
        ISpellContainer container;
        try {
            container = ISpellContainer.get(book);
        } catch (RuntimeException unreadable) {
            return;
        }
        if (container == null) {
            return;
        }
        Integer trackedAdded = book.get(com.otectus.arsnspells.spell.ModDataComponents.ANS_ADDED_CAPACITY.get());
        int allowed = trackedAdded != null ? Math.min(maxReclaim, Math.max(0, trackedAdded)) : maxReclaim;
        if (allowed <= 0) {
            return;
        }
        int count = container.getMaxSpellCount();
        int reclaimed = 0;
        while (count > baseline && reclaimed < allowed && SpellData.EMPTY.equals(container.getSpellAtIndex(count - 1))) {
            count--;
            reclaimed++;
        }
        if (reclaimed > 0) {
            ISpellContainerMutable mutable = container.mutableCopy();
            mutable.setMaxSpellCount(count);
            ISpellContainer.set(book, mutable.toImmutable());
        }
        if (trackedAdded != null) {
            int remaining = Math.max(0, trackedAdded - reclaimed);
            if (remaining == 0) {
                book.remove(com.otectus.arsnspells.spell.ModDataComponents.ANS_ADDED_CAPACITY.get());
            } else {
                book.set(com.otectus.arsnspells.spell.ModDataComponents.ANS_ADDED_CAPACITY.get(), remaining);
            }
        }
    }
}
