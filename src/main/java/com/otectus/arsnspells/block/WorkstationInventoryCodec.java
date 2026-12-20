package com.otectus.arsnspells.block;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Bounded workstation inventory decoder and recovery record codec (ANS-03).
 *
 * <p>Never trusts a serialized {@code Size} field to allocate or resize a fixed-slot workstation
 * inventory. Validates slot types, range, uniqueness and stack decoding into a fixed-size temporary
 * buffer, and retains any out-of-range, duplicate, undecodable or malformed records under
 * {@link #TAG_RECOVERY_ITEMS} for safe operator recovery or one-time drop on block removal.
 */
public final class WorkstationInventoryCodec {
    public static final String TAG_ITEMS = "items";
    public static final String TAG_RECOVERY_ITEMS = "ans_recovery_items";
    public static final String TAG_REASON = "reason";
    public static final String TAG_SLOT = "slot";
    public static final String TAG_RAW = "raw";

    private WorkstationInventoryCodec() {}

    public record DecodeResult<T>(
        List<T> slots,
        List<CompoundTag> recoveryRecords,
        boolean sizeNormalized,
        boolean hadAnomaly,
        List<String> warnings
    ) {
        public boolean hasRecoveryRecords() {
            return !recoveryRecords.isEmpty();
        }
    }

    public record DrainResult<T>(List<T> recovered, int undecodableCount) {}

    /** Decode a workstation inventory using Minecraft/Forge's item registry decoder. */
    public static DecodeResult<ItemStack> decode(CompoundTag rootTag, int expectedSlots) {
        return decode(rootTag, expectedSlots, ItemStack.EMPTY, WorkstationInventoryCodec::decodeStack);
    }

    /** Pure decoder parameterized on stack representation so unit tests run without Bootstrap. */
    public static <T> DecodeResult<T> decode(CompoundTag rootTag, int expectedSlots, T emptyValue,
                                             Function<CompoundTag, Optional<T>> stackDecoder) {
        if (expectedSlots <= 0) {
            throw new IllegalArgumentException("expectedSlots must be positive: " + expectedSlots);
        }
        List<T> slots = new ArrayList<>(expectedSlots);
        for (int i = 0; i < expectedSlots; i++) {
            slots.add(emptyValue);
        }
        List<CompoundTag> recovery = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        boolean sizeNormalized = false;
        boolean hadAnomaly = false;

        if (rootTag == null) {
            return new DecodeResult<>(List.copyOf(slots), List.copyOf(recovery), false, false, List.of());
        }

        // Preserve any recovery records saved by an earlier load.
        if (rootTag.contains(TAG_RECOVERY_ITEMS)) {
            Tag rawRecovery = rootTag.get(TAG_RECOVERY_ITEMS);
            if (rawRecovery instanceof ListTag list && (list.isEmpty() || list.getElementType() == Tag.TAG_COMPOUND)) {
                for (int i = 0; i < list.size(); i++) {
                    recovery.add(list.getCompound(i).copy());
                }
            } else if (rawRecovery != null) {
                recovery.add(record("malformed_recovery", null, rawRecovery.copy()));
                hadAnomaly = true;
                warnings.add("existing recovery list had invalid NBT type " + rawRecovery.getId());
            }
        }

        if (!rootTag.contains(TAG_ITEMS)) {
            return new DecodeResult<>(List.copyOf(slots), List.copyOf(recovery), sizeNormalized, hadAnomaly, List.copyOf(warnings));
        }

        Tag rawItems = rootTag.get(TAG_ITEMS);
        if (!(rawItems instanceof CompoundTag itemsTag)) {
            if (rawItems != null) {
                recovery.add(record("malformed_container", null, rawItems.copy()));
            }
            hadAnomaly = true;
            sizeNormalized = true;
            warnings.add("inventory tag '" + TAG_ITEMS + "' was not a compound");
            return new DecodeResult<>(List.copyOf(slots), List.copyOf(recovery), sizeNormalized, hadAnomaly, List.copyOf(warnings));
        }

        if (!itemsTag.contains("Size")) {
            sizeNormalized = true;
            warnings.add("missing inventory Size field; normalized to " + expectedSlots);
        } else if (!isIntegerTag(itemsTag.get("Size"))) {
            sizeNormalized = true;
            hadAnomaly = true;
            warnings.add("non-integer inventory Size field; normalized to " + expectedSlots);
        } else {
            long savedSize = itemsTag.getLong("Size");
            if (savedSize != expectedSlots) {
                sizeNormalized = true;
                hadAnomaly = true;
                warnings.add("saved inventory Size=" + savedSize + " normalized to fixed " + expectedSlots + " slots");
            }
        }

        if (!itemsTag.contains("Items")) {
            return new DecodeResult<>(List.copyOf(slots), List.copyOf(recovery), sizeNormalized, hadAnomaly, List.copyOf(warnings));
        }

        Tag rawList = itemsTag.get("Items");
        if (!(rawList instanceof ListTag list) || (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND)) {
            if (rawList != null) {
                recovery.add(record("malformed_items_list", null, rawList.copy()));
            }
            hadAnomaly = true;
            warnings.add("inventory Items list had invalid NBT type");
            return new DecodeResult<>(List.copyOf(slots), List.copyOf(recovery), sizeNormalized, hadAnomaly, List.copyOf(warnings));
        }

        boolean[] seen = new boolean[expectedSlots];
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            Tag slotTag = entry.get("Slot");
            if (!isIntegerTag(slotTag)) {
                recovery.add(record("invalid_slot", null, entry.copy()));
                hadAnomaly = true;
                warnings.add("entry #" + i + " had missing or non-integer Slot field");
                continue;
            }
            long rawSlot = entry.getLong("Slot");
            if (rawSlot < 0 || rawSlot >= expectedSlots) {
                recovery.add(record("out_of_range", rawSlot, entry.copy()));
                hadAnomaly = true;
                warnings.add("entry #" + i + " referenced out-of-range slot " + rawSlot + " (expected 0.." + (expectedSlots - 1) + ")");
                continue;
            }
            int slot = (int) rawSlot;
            if (seen[slot]) {
                recovery.add(record("duplicate_slot", rawSlot, entry.copy()));
                hadAnomaly = true;
                warnings.add("entry #" + i + " duplicated slot " + slot);
                continue;
            }
            Optional<T> decoded;
            try {
                decoded = stackDecoder.apply(stripSlotField(entry));
            } catch (RuntimeException failure) {
                decoded = Optional.empty();
            }
            if (decoded == null || decoded.isEmpty() || decoded.get() == emptyValue) {
                recovery.add(record("undecodable", rawSlot, entry.copy()));
                hadAnomaly = true;
                warnings.add("entry #" + i + " at slot " + slot + " could not be decoded");
                continue;
            }
            seen[slot] = true;
            slots.set(slot, decoded.get());
        }

        return new DecodeResult<>(List.copyOf(slots), List.copyOf(recovery), sizeNormalized, hadAnomaly, List.copyOf(warnings));
    }

    /** Persist recovery records onto {@code rootTag} when non-empty. */
    public static void saveRecoveryRecords(CompoundTag rootTag, List<CompoundTag> records) {
        if (rootTag == null || records == null || records.isEmpty()) {
            return;
        }
        ListTag list = new ListTag();
        for (CompoundTag rec : records) {
            if (rec != null) {
                list.add(rec.copy());
            }
        }
        if (!list.isEmpty()) {
            rootTag.put(TAG_RECOVERY_ITEMS, list);
        }
    }

    /** Drain recoverable ItemStacks from {@code records} once (used on block removal). */
    public static DrainResult<ItemStack> drainRecoverableStacks(List<CompoundTag> records) {
        return drainRecoverableStacks(records, WorkstationInventoryCodec::decodeStack);
    }

    /** Pure drain helper for unit tests and block removal. Clears {@code records} so nothing drops twice. */
    public static <T> DrainResult<T> drainRecoverableStacks(List<CompoundTag> records,
                                                            Function<CompoundTag, Optional<T>> stackDecoder) {
        if (records == null || records.isEmpty()) {
            return new DrainResult<>(List.of(), 0);
        }
        List<T> recovered = new ArrayList<>();
        int undecodable = 0;
        for (CompoundTag rec : records) {
            if (rec == null || !rec.contains(TAG_RAW, Tag.TAG_COMPOUND)) {
                undecodable++;
                continue;
            }
            CompoundTag raw = rec.getCompound(TAG_RAW);
            Optional<T> decoded;
            try {
                decoded = stackDecoder.apply(stripSlotField(raw));
            } catch (RuntimeException failure) {
                decoded = Optional.empty();
            }
            if (decoded != null && decoded.isPresent()) {
                recovered.add(decoded.get());
            } else {
                undecodable++;
            }
        }
        records.clear();
        return new DrainResult<>(List.copyOf(recovered), undecodable);
    }

    /** Validate and decode one saved ItemStack compound on Forge 1.20.1. */
    public static Optional<ItemStack> decodeStack(CompoundTag itemTag) {
        if (itemTag == null || !itemTag.contains("id", Tag.TAG_STRING)) {
            return Optional.empty();
        }
        String rawId = itemTag.getString("id");
        ResourceLocation id = ResourceLocation.tryParse(rawId);
        if (id == null || "minecraft:air".equals(id.toString())) {
            return Optional.empty();
        }
        if (!itemTag.contains("Count") || !isIntegerTag(itemTag.get("Count")) || itemTag.getInt("Count") <= 0) {
            return Optional.empty();
        }
        if (!ForgeRegistries.ITEMS.containsKey(id)) {
            return Optional.empty();
        }
        ItemStack stack = ItemStack.of(itemTag);
        return stack.isEmpty() ? Optional.empty() : Optional.of(stack);
    }

    private static CompoundTag stripSlotField(CompoundTag entry) {
        CompoundTag copy = entry.copy();
        copy.remove("Slot");
        return copy;
    }

    private static CompoundTag record(String reason, Long slot, Tag raw) {
        CompoundTag rec = new CompoundTag();
        rec.putString(TAG_REASON, reason);
        if (slot != null) {
            rec.putLong(TAG_SLOT, slot);
        }
        if (raw != null) {
            rec.put(TAG_RAW, raw);
        }
        return rec;
    }

    private static boolean isIntegerTag(Tag tag) {
        if (tag == null) return false;
        byte id = tag.getId();
        return id == Tag.TAG_BYTE || id == Tag.TAG_SHORT || id == Tag.TAG_INT || id == Tag.TAG_LONG;
    }
}
