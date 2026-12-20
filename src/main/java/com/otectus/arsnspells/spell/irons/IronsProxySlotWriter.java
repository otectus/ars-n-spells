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
 * spell container ({@code irons_spellbooks:spell_container}). Each proxy slot makes
 * one Ars entry appear in Iron's native spell wheel; the Ars payload itself lives in
 * the book's {@code arsnspells:cross_spells} sidecar.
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
        ISpellContainer container;
        try {
            if (!ISpellContainer.isSpellContainer(book) && book.getItem() instanceof IPresetSpellContainer preset) {
                preset.initializeSpellContainer(book);
            }
            if (hasUnreadableContainer(book)) {
                return false;
            }
            container = ISpellContainer.getOrCreate(book);
        } catch (Throwable unreadable) {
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
            net.minecraft.nbt.CompoundTag tag = book.getOrCreateTag();
            String baseKey = com.otectus.arsnspells.spell.CrossCastNbt.TAG_NATIVE_BASE_CAPACITY;
            if (!tag.contains(baseKey)) tag.putInt(baseKey, newIndex);
            String addedKey = com.otectus.arsnspells.spell.CrossCastNbt.TAG_ANS_ADDED_CAPACITY;
            tag.putInt(addedKey, Math.max(0, tag.getInt(addedKey)) + 1);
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

    /** True when {@code book} carries an Iron's container key whose data cannot be decoded. */
    public static boolean hasUnreadableContainer(ItemStack book) {
        return IronsScrollFactory.hasUnreadableContainer(book);
    }

    /** Immutable identity of one unrelated native Iron's spell slot for post-bind verification. */
    public record NativeSlotSnapshot(int index, String spellId, int level, boolean locked) {}

    /** Snapshot all non-proxy native Iron's slots in {@code book} (empty when no readable container). */
    public static java.util.List<NativeSlotSnapshot> snapshotNonProxySlots(ItemStack book) {
        if (book == null || book.isEmpty() || IronsScrollFactory.inspectContainer(book) != IronsScrollFactory.ContainerState.READABLE) {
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
     * Remove every ANS proxy spell slot from {@code book}'s native container regardless of whether
     * its pool id still appears in the sidecar (handling duplicates and orphans atomically).
     * Returns {@code -1} without mutating {@code book} when the container is unreadable, any
     * ANS proxy slot is locked, or post-verification still finds a proxy slot.
     */
    public static int removeAllArsProxySlots(ItemStack book) {
        if (book == null || book.isEmpty() || !ISpellContainer.isSpellContainer(book)) {
            return 0;
        }
        if (hasUnreadableContainer(book)) {
            return -1;
        }
        ISpellContainer container = ISpellContainer.get(book);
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
        if (removed != indices.size()) {
            return -1;
        }
        ISpellContainer.set(book, mutable.toImmutable());
        return nativeProxyPoolIds(book).isEmpty() ? removed : -1;
    }

    /**
     * Remove all proxy spell slots whose pool id is in {@code poolIds} atomically across every
     * slot index. Returns {@code -1} without mutating {@code book} if the container is unreadable
     * or any matching ANS proxy slot is locked ({@code !canRemove()}); otherwise returns the
     * number of removed proxy slots.
     */
    public static int removeProxySlots(ItemStack book, Set<Integer> poolIds) {
        if (poolIds == null || poolIds.isEmpty() || book == null || book.isEmpty() || !ISpellContainer.isSpellContainer(book)) {
            return 0;
        }
        if (hasUnreadableContainer(book)) {
            return -1;
        }
        ISpellContainer container = ISpellContainer.get(book);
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
     * from the container itself. Unlike the sidecar's ids this also finds an orphan proxy, one whose
     * sidecar entry was lost, so it can be repaired. Only ANS's own registered proxy spells count; a
     * real native spell never does. Empty when the container cannot be read.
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

    public static void restoreBaseCapacity(ItemStack book) {
        restoreBaseCapacity(book, Integer.MAX_VALUE);
    }

    /**
     * Reclaim up to {@code maxReclaim} trailing empty slots added by ANS, never dropping below
     * recorded baseline capacity and never removing capacity added later (such as Arcane Anvil
     * upgrades) once ANS's own {@code ans_added_capacity} counter is tracked.
     */
    public static void restoreBaseCapacity(ItemStack book, int maxReclaim) {
        if (book == null || book.isEmpty() || maxReclaim <= 0 || !ISpellContainer.isSpellContainer(book)
                || hasUnreadableContainer(book) || !book.hasTag()) {
            return;
        }
        net.minecraft.nbt.CompoundTag tag = book.getTag();
        if (tag == null) return;
        String baseKey = com.otectus.arsnspells.spell.CrossCastNbt.TAG_NATIVE_BASE_CAPACITY;
        String addedKey = com.otectus.arsnspells.spell.CrossCastNbt.TAG_ANS_ADDED_CAPACITY;
        int baseline = tag.contains(baseKey, net.minecraft.nbt.Tag.TAG_INT) ? tag.getInt(baseKey) : -1;
        boolean hasAdded = tag.contains(addedKey, net.minecraft.nbt.Tag.TAG_INT);
        if (!hasAdded && baseline < 0) return;

        int added = hasAdded ? Math.max(0, tag.getInt(addedKey)) : Integer.MAX_VALUE;
        int budget = Math.min(added, maxReclaim);
        if (budget <= 0) return;

        ISpellContainer container = ISpellContainer.get(book);
        if (container == null) return;
        int count = container.getMaxSpellCount();
        int shrunk = 0;
        int floor = Math.max(0, baseline);
        while (shrunk < budget && count > floor
                && SpellData.EMPTY.equals(container.getSpellAtIndex(count - 1))) {
            count--;
            shrunk++;
        }
        if (shrunk > 0) {
            ISpellContainerMutable mutable = container.mutableCopy();
            mutable.setMaxSpellCount(count);
            ISpellContainer.set(book, mutable.toImmutable());
            if (hasAdded) {
                int remainingAdded = added - shrunk;
                if (remainingAdded > 0) tag.putInt(addedKey, remainingAdded);
                else tag.remove(addedKey);
            }
        }
    }
}
