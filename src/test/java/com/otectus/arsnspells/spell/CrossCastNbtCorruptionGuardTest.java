package com.otectus.arsnspells.spell;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-01 regression tests: low-level sidecar append must refuse undecodable or future-schema
 * cross_spells tags without overwriting or stamping them.
 */
class CrossCastNbtCorruptionGuardTest {

    private static CompoundTag sampleSpell() {
        CompoundTag spell = new CompoundTag();
        spell.putString("recipe", "ars_nouveau:glyph_self,ars_nouveau:glyph_heal");
        return spell;
    }

    @Test
    void stringCrossSpellsTag_isRefusedAndPreserved() {
        CompoundTag book = new CompoundTag();
        book.putString(CrossCastNbt.TAG_CROSS_MOD_SPELLS, "not_a_list");
        book.putString("other_mod_key", "keep_me");
        CompoundTag before = book.copy();

        int idx = CrossCastNbt.addArsEntryWithMetaToTag(book,
            IronsBookBindingUtil.ARS_PLACEHOLDER_ID, 1, sampleSpell(), 1, "Heal", "arcane", "spark", null);

        assertEquals(-1, idx, "string cross_spells must be rejected");
        assertEquals(before, book, "corrupt book NBT must remain byte-identical on refusal");
        assertTrue(CrossCastNbt.hasUnsupportedFormat(book));
    }

    @Test
    void nonEmptyStringListCrossSpells_isRefusedAndPreserved() {
        CompoundTag book = new CompoundTag();
        ListTag strings = new ListTag();
        strings.add(StringTag.valueOf("corrupt_entry"));
        book.put(CrossCastNbt.TAG_CROSS_MOD_SPELLS, strings);
        CompoundTag before = book.copy();

        int idx = CrossCastNbt.addArsEntryWithMetaToTag(book,
            IronsBookBindingUtil.ARS_PLACEHOLDER_ID, 1, sampleSpell(), 1, "Heal", "arcane", "spark", null);

        assertEquals(-1, idx, "non-empty list of strings must be rejected instead of replaced with empty list");
        assertEquals(before, book, "book NBT must remain byte-identical on refusal");
    }

    @Test
    void futureSchemaTag_isRefusedAndPreserved() {
        CompoundTag book = new CompoundTag();
        book.putInt(CrossCastNbt.TAG_SCHEMA_VERSION, CrossCastNbt.SCHEMA_VERSION + 5);
        book.putString("future_field", "preserve");
        CompoundTag before = book.copy();

        int idx = CrossCastNbt.addArsEntryWithMetaToTag(book,
            IronsBookBindingUtil.ARS_PLACEHOLDER_ID, 1, sampleSpell(), 1, null, null, null, null);

        assertEquals(-1, idx);
        assertEquals(before, book);
    }

    @Test
    void emptyPayload_isRefusedWithoutTouchingTag() {
        CompoundTag book = new CompoundTag();
        book.putString("innate", "keep");
        CompoundTag before = book.copy();

        assertEquals(-1, CrossCastNbt.addArsEntryWithMetaToTag(book,
            IronsBookBindingUtil.ARS_PLACEHOLDER_ID, 1, new CompoundTag(), 1, null, null, null, null));
        assertEquals(-1, CrossCastNbt.addArsEntryWithMetaToTag(book,
            IronsBookBindingUtil.ARS_PLACEHOLDER_ID, 1, null, 1, null, null, null, null));
        assertEquals(before, book);
    }

    @Test
    void validAppend_addsExactlyOneEntryAndCountsByPoolId() {
        CompoundTag book = new CompoundTag();
        int idx = CrossCastNbt.addArsEntryWithMetaToTag(book,
            IronsBookBindingUtil.ARS_PLACEHOLDER_ID, 1, sampleSpell(), 3, "Heal", "arcane", "spark", null);

        assertEquals(0, idx);
        assertEquals(1, CrossCastNbt.countEntries(book));
        assertEquals(1, CrossCastNbt.countEntriesByProxyPoolId(book, 3));
        assertEquals(0, CrossCastNbt.countEntriesByProxyPoolId(book, 2));
    }
}
