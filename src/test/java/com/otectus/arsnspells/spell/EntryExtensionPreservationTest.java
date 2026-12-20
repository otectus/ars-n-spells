package com.otectus.arsnspells.spell;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-05 / ANS-07 / ANS-08 regression tests on NeoForge 1.21.1:
 * - Bind -> extract -> rebind preserves nested unknownFields and valid castSource while
 *   assigning a new book-local proxyPoolId and stripping non-portable keys.
 * - Destination list metadata (selectedIndex and list unknownFields) is preserved.
 * - Duplicate proxyPoolId within one book resolves as empty (ambiguous).
 * - BindResult.STACKED_BOOK / AppendResult.STACKED_BOOK expose expected localized key.
 */
class EntryExtensionPreservationTest {

    private static CompoundTag sampleArsSpell() {
        CompoundTag spell = new CompoundTag();
        ListTag recipe = new ListTag();
        recipe.add(StringTag.valueOf("ars_nouveau:glyph_touch"));
        recipe.add(StringTag.valueOf("ars_nouveau:glyph_harm"));
        spell.put("recipe", recipe);
        return spell;
    }

    @Test
    void bindExtractRebindPreservesNestedExtensionsAndCastSourceWithNewPoolId() {
        CompoundTag nestedExt = new CompoundTag();
        nestedExt.putString("tier", "mythic");
        ListTag labels = new ListTag();
        labels.add(StringTag.valueOf("alpha"));
        labels.add(StringTag.valueOf("beta"));
        nestedExt.put("labels", labels);

        CompoundTag extras = new CompoundTag();
        extras.put("thirdparty:meta", nestedExt);
        extras.putInt("thirdparty:revision", 42);
        // Non-portable keys that must be stripped on bind.
        extras.putString("ISB_Spells", "stale_container");
        extras.putString("owner_uuid", "deadbeef");
        extras.putInt("slot_index", 7);

        CrossModSpell sourceEntry = new CrossModSpell(
            CrossModSpellComponents.ARS_PLACEHOLDER_ID,
            2,
            CrossSpellType.ARS_NOUVEAU.name(),
            Optional.of(sampleArsSpell()),
            Optional.of("SPELLBOOK"),
            1,
            Optional.of("Solar Flare"),
            Optional.of("fire"),
            Optional.of("flame"),
            Optional.of("irons_spellbooks:fire"),
            extras
        );

        CompoundTag listMeta = new CompoundTag();
        listMeta.putString("list_ext", "preserve_me");
        CrossModSpell existing = new CrossModSpell(
            CrossModSpellComponents.ARS_PLACEHOLDER_ID,
            1,
            CrossSpellType.ARS_NOUVEAU.name(),
            Optional.of(new CompoundTag()),
            Optional.empty(),
            1,
            Optional.of("Existing"),
            Optional.of("holy"),
            Optional.of("cross"),
            Optional.empty(),
            new CompoundTag()
        );
        CrossModSpellList destList = new CrossModSpellList(List.of(existing), 0, listMeta);

        CrossModSpellList boundList = CrossModSpellComponents.withValidatedArsEntry(destList, sourceEntry, 3)
            .orElseThrow();
        assertEquals(2, boundList.size());
        assertEquals(0, boundList.selectedIndex());
        assertEquals("preserve_me", boundList.unknownFields().getString("list_ext"));

        // Mutate original tag after bind to verify deep copy.
        nestedExt.putString("tier", "mutated");

        CrossModSpell bound = CrossModSpellComponents.findEntryByProxyPoolId(boundList, 3).orElseThrow();
        assertEquals(3, bound.proxyPoolId());
        assertEquals(2, bound.level());
        assertEquals(Optional.of("SPELLBOOK"), bound.castSource());
        assertEquals(Optional.of("Solar Flare"), bound.customName());
        assertEquals(Optional.of("irons_spellbooks:fire"), bound.school());
        CompoundTag boundExtras = bound.unknownFields();
        assertEquals(42, boundExtras.getInt("thirdparty:revision"));
        assertTrue(boundExtras.contains("thirdparty:meta", Tag.TAG_COMPOUND));
        assertEquals("mythic", boundExtras.getCompound("thirdparty:meta").getString("tier"));
        assertEquals(2, boundExtras.getCompound("thirdparty:meta").getList("labels", Tag.TAG_STRING).size());
        assertFalse(boundExtras.contains("ISB_Spells"));
        assertFalse(boundExtras.contains("owner_uuid"));
        assertFalse(boundExtras.contains("slot_index"));

        // Extract (clear proxyPoolId) and rebind into another book at poolId = 5.
        CrossModSpell extracted = new CrossModSpell(
            bound.spellId(), bound.level(), bound.typeName(), bound.arsSpellTag(),
            bound.castSource(), CrossModSpellComponents.NO_PROXY_POOL_ID,
            bound.customName(), bound.nature(), bound.iconSymbol(), bound.school(), bound.unknownFields());
        CrossModSpellList secondList = CrossModSpellComponents.withValidatedArsEntry(CrossModSpellList.EMPTY, extracted, 5)
            .orElseThrow();
        CrossModSpell rebound = CrossModSpellComponents.findEntryByProxyPoolId(secondList, 5).orElseThrow();
        assertEquals(5, rebound.proxyPoolId());
        assertEquals(Optional.of("SPELLBOOK"), rebound.castSource());
        assertEquals("mythic", rebound.unknownFields().getCompound("thirdparty:meta").getString("tier"));
        assertEquals(42, rebound.unknownFields().getInt("thirdparty:revision"));
    }

    @Test
    void duplicateProxyPoolIdWithinOneBookResolvesAsEmptyAmbiguity() {
        CrossModSpellList list = CrossModSpellComponents.withArsEntry(
            CrossModSpellList.EMPTY, CrossModSpellComponents.ARS_PLACEHOLDER_ID, 1,
            sampleArsSpell(), 2, "First", "fire", "flame", null);
        list = CrossModSpellComponents.withArsEntry(
            list, CrossModSpellComponents.ARS_PLACEHOLDER_ID, 1,
            sampleArsSpell(), 2, "Duplicate", "ice", "snowflake", null);

        assertEquals(2, CrossModSpellComponents.countEntriesByProxyPoolId(list, 2));
        assertTrue(CrossModSpellComponents.findEntryByProxyPoolId(list, 2).isEmpty(),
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
