package com.otectus.arsnspells.block;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-03 regression tests: workstation inventory loading must never allocate from untrusted Size,
 * must keep exact fixed slot counts (3 for Loom, 4 for Press), must persist duplicate, negative,
 * out-of-range and undecodable records across reloads, and must drain recoverable stacks once.
 */
class WorkstationInventoryCodecTest {

    private static final String EMPTY = "";

    private static final Function<CompoundTag, Optional<String>> FAKE_DECODER = tag -> {
        if (tag == null || !tag.contains("id") || !tag.contains("Count")) return Optional.empty();
        String id = tag.getString("id");
        int count = tag.getInt("Count");
        if (id.isEmpty() || "broken:item".equals(id) || count <= 0) return Optional.empty();
        return Optional.of(id + "x" + count);
    };

    private static CompoundTag entry(int slot, String id, int count) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Slot", slot);
        tag.putString("id", id);
        tag.putInt("Count", count);
        return tag;
    }

    @Test
    void truncatedExcessiveAndMissingSize_keepFixedSlotBoundsWithoutAllocatingSize() {
        for (int expected : new int[]{SpellLoomBlockEntity.SLOT_COUNT, GlyphPressBlockEntity.SLOT_COUNT}) {
            for (int badSize : new int[]{-5, 0, 1, 10, 50_000_000}) {
                CompoundTag root = new CompoundTag();
                CompoundTag items = new CompoundTag();
                items.putInt("Size", badSize);
                ListTag list = new ListTag();
                list.add(entry(0, "minecraft:paper", 2));
                items.put("Items", list);
                root.put("items", items);

                var result = WorkstationInventoryCodec.decode(root, expected, EMPTY, FAKE_DECODER);
                assertEquals(expected, result.slots().size(), "slot count must stay fixed for Size=" + badSize);
                assertEquals("minecraft:paperx2", result.slots().get(0));
                assertTrue(result.sizeNormalized());
                assertTrue(result.hadAnomaly());
                assertFalse(result.warnings().isEmpty());
            }

            // Missing Size normalizes cleanly without anomaly when items are valid.
            CompoundTag missingSizeRoot = new CompoundTag();
            CompoundTag items = new CompoundTag();
            ListTag list = new ListTag();
            list.add(entry(0, "minecraft:paper", 1));
            items.put("Items", list);
            missingSizeRoot.put("items", items);
            var missingRes = WorkstationInventoryCodec.decode(missingSizeRoot, expected, EMPTY, FAKE_DECODER);
            assertEquals(expected, missingRes.slots().size());
            assertTrue(missingRes.sizeNormalized());
            assertFalse(missingRes.hadAnomaly());
        }
    }

    @Test
    void duplicateNegativeOutOfRangeAndUndecodableRecords_arePreservedAndDrainedOnce() {
        CompoundTag root = new CompoundTag();
        CompoundTag items = new CompoundTag();
        items.putInt("Size", 9);
        ListTag list = new ListTag();
        list.add(entry(0, "irons_spellbooks:scroll", 1));      // valid slot 0
        list.add(entry(0, "minecraft:diamond", 3));            // duplicate slot 0
        list.add(entry(1, "ars_n_spells:blank_glyph_plate", 4)); // valid slot 1
        list.add(entry(2, "broken:item", 1));                  // undecodable slot 2
        list.add(entry(-1, "minecraft:emerald", 2));           // negative slot
        list.add(entry(5, "minecraft:gold_ingot", 7));         // out-of-range slot
        CompoundTag badSlot = new CompoundTag();
        badSlot.putString("Slot", "zero");
        badSlot.putString("id", "minecraft:iron_ingot");
        badSlot.putInt("Count", 5);
        list.add(badSlot);                                     // non-integer Slot
        items.put("Items", list);
        root.put("items", items);

        var firstLoad = WorkstationInventoryCodec.decode(root, GlyphPressBlockEntity.SLOT_COUNT, EMPTY, FAKE_DECODER);
        assertEquals(4, firstLoad.slots().size());
        assertEquals("irons_spellbooks:scrollx1", firstLoad.slots().get(0));
        assertEquals("ars_n_spells:blank_glyph_platex4", firstLoad.slots().get(1));
        assertEquals(EMPTY, firstLoad.slots().get(2));
        assertEquals(EMPTY, firstLoad.slots().get(3));
        assertTrue(firstLoad.hadAnomaly());
        assertEquals(5, firstLoad.recoveryRecords().size(),
            "duplicate, undecodable, negative, out-of-range and invalid-slot records must all be retained");

        // Save normalized inventory + recovery records and reload twice: records must survive untouched.
        CompoundTag savedAgain = new CompoundTag();
        CompoundTag normalizedItems = new CompoundTag();
        normalizedItems.putInt("Size", 4);
        ListTag normList = new ListTag();
        normList.add(entry(0, "irons_spellbooks:scroll", 1));
        normList.add(entry(1, "ars_n_spells:blank_glyph_plate", 4));
        normalizedItems.put("Items", normList);
        savedAgain.put("items", normalizedItems);
        WorkstationInventoryCodec.saveRecoveryRecords(savedAgain, firstLoad.recoveryRecords());

        var secondLoad = WorkstationInventoryCodec.decode(savedAgain, GlyphPressBlockEntity.SLOT_COUNT, EMPTY, FAKE_DECODER);
        assertEquals(4, secondLoad.slots().size());
        assertEquals(5, secondLoad.recoveryRecords().size(), "recovery records must survive reload");

        // Block removal drains every recoverable item once and reports the undecodable count.
        List<CompoundTag> mutableRecords = new ArrayList<>(secondLoad.recoveryRecords());
        var drained = WorkstationInventoryCodec.drainRecoverableStacks(mutableRecords, FAKE_DECODER);
        assertEquals(List.of(
            "minecraft:diamondx3",
            "minecraft:emeraldx2",
            "minecraft:gold_ingotx7",
            "minecraft:iron_ingotx5"
        ), drained.recovered());
        assertEquals(1, drained.undecodableCount());
        assertTrue(mutableRecords.isEmpty(), "drain must clear records so nothing drops twice");

        var secondDrain = WorkstationInventoryCodec.drainRecoverableStacks(mutableRecords, FAKE_DECODER);
        assertTrue(secondDrain.recovered().isEmpty());
        assertEquals(0, secondDrain.undecodableCount());
    }

    @Test
    void malformedContainerAndItemsList_doNotThrowAndRetainRawData() {
        CompoundTag badContainer = new CompoundTag();
        badContainer.putString("items", "corrupt");
        var res1 = WorkstationInventoryCodec.decode(badContainer, 3, EMPTY, FAKE_DECODER);
        assertEquals(3, res1.slots().size());
        assertTrue(res1.hadAnomaly());
        assertEquals(1, res1.recoveryRecords().size());

        CompoundTag badList = new CompoundTag();
        CompoundTag items = new CompoundTag();
        items.putInt("Size", 3);
        ListTag strings = new ListTag();
        strings.add(StringTag.valueOf("oops"));
        items.put("Items", strings);
        badList.put("items", items);
        var res2 = WorkstationInventoryCodec.decode(badList, 3, EMPTY, FAKE_DECODER);
        assertEquals(3, res2.slots().size());
        assertTrue(res2.hadAnomaly());
        assertEquals(1, res2.recoveryRecords().size());
    }
}
