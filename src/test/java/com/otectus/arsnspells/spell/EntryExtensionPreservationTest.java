package com.otectus.arsnspells.spell;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-05 / ANS-07 / ANS-08 regression tests on Forge 1.20.1:
 * - Bind -> extract -> rebind preserves nested unknown extension fields and valid cast_source
 *   while assigning a new book-local proxy_pool_id and stripping non-portable keys.
 * - Destination list metadata (selected_index) is preserved.
 * - Duplicate proxy_pool_id within a single book is rejected by findEntryByProxyPoolId.
 * - BindResult.STACKED_BOOK / AppendResult.STACKED_BOOK expose expected localized key.
 */
class EntryExtensionPreservationTest {

    private static CompoundTag sampleArsSpell() {
        CompoundTag spell = new CompoundTag();
        spell.putString("recipe", "ars_nouveau:glyph_touch,ars_nouveau:glyph_harm");
        return spell;
    }

    @Test
    void bindExtractRebindPreservesNestedExtensionsAndCastSourceWithNewPoolId() {
        // 1. Build a rich entry with nested unknown extensions, valid cast_source, and non-portable junk.
        CompoundTag sourceEntry = new CompoundTag();
        sourceEntry.putString(CrossCastNbt.TAG_SPELL_ID, IronsBookBindingUtil.ARS_PLACEHOLDER_ID.toString());
        sourceEntry.putInt(CrossCastNbt.TAG_SPELL_LEVEL, 2);
        sourceEntry.putString(CrossCastNbt.TAG_SPELL_TYPE, CrossSpellType.ARS_NOUVEAU.name());
        sourceEntry.put(CrossCastNbt.TAG_ARS_SPELL, sampleArsSpell());
        sourceEntry.putInt(CrossCastNbt.TAG_PROXY_POOL_ID, 1);
        sourceEntry.putString(CrossCastNbt.TAG_CUSTOM_NAME, "Solar Flare");
        sourceEntry.putString(CrossCastNbt.TAG_NATURE, "fire");
        sourceEntry.putString(CrossCastNbt.TAG_ICON_SYMBOL, "flame");
        sourceEntry.putString(CrossCastNbt.TAG_SCHOOL, "irons_spellbooks:fire");
        sourceEntry.putString(CrossCastNbt.TAG_CAST_SOURCE, "SPELLBOOK");

        CompoundTag nestedExt = new CompoundTag();
        nestedExt.putString("tier", "mythic");
        ListTag tags = new ListTag();
        tags.add(StringTag.valueOf("alpha"));
        tags.add(StringTag.valueOf("beta"));
        nestedExt.put("labels", tags);
        sourceEntry.put("thirdparty:meta", nestedExt);
        sourceEntry.putInt("thirdparty:revision", 42);

        // Non-portable keys that must be stripped on bind.
        sourceEntry.putString("ISB_Spells", "stale_container");
        sourceEntry.putString("owner_uuid", "deadbeef");
        sourceEntry.putInt("slot_index", 7);

        // 2. Destination book tag already has an existing entry at pool 1 and selected_index = 1.
        CompoundTag destBookTag = new CompoundTag();
        destBookTag.putInt(CrossCastNbt.TAG_SPELL_INDEX, 1);
        CompoundTag existingSpell = new CompoundTag();
        existingSpell.putString("recipe", "ars_nouveau:glyph_self,ars_nouveau:glyph_heal");
        CrossCastNbt.addArsEntryWithMetaToTag(destBookTag, IronsBookBindingUtil.ARS_PLACEHOLDER_ID,
            1, existingSpell, 1, "Existing", "holy", "cross", null);

        // 3. Bind into destination under poolId = 3 (simulating extract -> rebind onto a different pool).
        int addedIdx = CrossCastNbt.addArsEntryFromValidatedEntryToTag(destBookTag, sourceEntry, 3);
        assertEquals(1, addedIdx);
        assertEquals(1, destBookTag.getInt(CrossCastNbt.TAG_SPELL_INDEX),
            "Destination selected_index must be preserved");

        // Mutate original sourceEntry after bind to verify deep copy.
        nestedExt.putString("tier", "mutated");

        CompoundTag bound = CrossCastNbt.findEntryByProxyPoolId(destBookTag, 3);
        assertNotNull(bound);
        assertEquals(3, bound.getInt(CrossCastNbt.TAG_PROXY_POOL_ID));
        assertEquals(2, bound.getInt(CrossCastNbt.TAG_SPELL_LEVEL));
        assertEquals("Solar Flare", bound.getString(CrossCastNbt.TAG_CUSTOM_NAME));
        assertEquals("irons_spellbooks:fire", bound.getString(CrossCastNbt.TAG_SCHOOL));
        assertEquals("SPELLBOOK", bound.getString(CrossCastNbt.TAG_CAST_SOURCE));
        assertEquals(42, bound.getInt("thirdparty:revision"));
        assertTrue(bound.contains("thirdparty:meta", Tag.TAG_COMPOUND));
        assertEquals("mythic", bound.getCompound("thirdparty:meta").getString("tier"),
            "Nested unknown extensions must be deep-copied");
        assertEquals(2, bound.getCompound("thirdparty:meta").getList("labels", Tag.TAG_STRING).size());

        // Non-portable keys must never be carried onto destination.
        assertFalse(bound.contains("ISB_Spells"));
        assertFalse(bound.contains("owner_uuid"));
        assertFalse(bound.contains("slot_index"));

        // 4. Simulate extraction (copy entry without proxy_pool_id) and rebind into another book at poolId = 5.
        CompoundTag extracted = bound.copy();
        extracted.remove(CrossCastNbt.TAG_PROXY_POOL_ID);
        CompoundTag secondBookTag = new CompoundTag();
        assertEquals(0, CrossCastNbt.addArsEntryFromValidatedEntryToTag(secondBookTag, extracted, 5));
        CompoundTag rebound = CrossCastNbt.findEntryByProxyPoolId(secondBookTag, 5);
        assertNotNull(rebound);
        assertEquals(5, rebound.getInt(CrossCastNbt.TAG_PROXY_POOL_ID));
        assertEquals("SPELLBOOK", rebound.getString(CrossCastNbt.TAG_CAST_SOURCE));
        assertEquals("mythic", rebound.getCompound("thirdparty:meta").getString("tier"));
        assertEquals(42, rebound.getInt("thirdparty:revision"));
    }

    @Test
    void unsupportedDestinationFormatRejectsBindWithoutMutating() {
        CompoundTag futureBook = new CompoundTag();
        futureBook.putInt(CrossCastNbt.TAG_SCHEMA_VERSION, CrossCastNbt.SCHEMA_VERSION + 5);
        CompoundTag before = futureBook.copy();

        CompoundTag entry = new CompoundTag();
        entry.putString(CrossCastNbt.TAG_SPELL_TYPE, CrossSpellType.ARS_NOUVEAU.name());
        entry.put(CrossCastNbt.TAG_ARS_SPELL, sampleArsSpell());

        assertEquals(-1, CrossCastNbt.addArsEntryFromValidatedEntryToTag(futureBook, entry, 1));
        assertEquals(before, futureBook);
    }

    @Test
    void duplicateProxyPoolIdWithinOneBookResolvesAsNullAmbiguity() {
        CompoundTag bookTag = new CompoundTag();
        CrossCastNbt.addArsEntryWithMetaToTag(bookTag, IronsBookBindingUtil.ARS_PLACEHOLDER_ID,
            1, sampleArsSpell(), 2, "First", "fire", "flame", null);
        CrossCastNbt.addArsEntryWithMetaToTag(bookTag, IronsBookBindingUtil.ARS_PLACEHOLDER_ID,
            1, sampleArsSpell(), 2, "Duplicate", "ice", "snowflake", null);

        assertEquals(2, CrossCastNbt.countEntriesByProxyPoolId(bookTag, 2));
        assertNull(CrossCastNbt.findEntryByProxyPoolId(bookTag, 2),
            "Duplicate pool ID inside one book must never resolve to first match");
    }

    @Test
    void stackedBookResultHasExpectedMessageKey() {
        assertEquals("message.ars_n_spells.bind.stacked_book",
            IronsSpellbookBinder.BindResult.STACKED_BOOK.messageKey());
        assertFalse(IronsSpellbookBinder.BindResult.STACKED_BOOK.wasAdded());
        assertFalse(IronsBookBindingUtil.AppendResult.STACKED_BOOK.wasAdded());
    }
}
