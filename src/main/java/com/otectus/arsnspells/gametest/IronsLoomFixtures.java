package com.otectus.arsnspells.gametest;

import com.otectus.arsnspells.compat.IronsCompat;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.world.item.ItemStack;

/**
 * Builds the one fixture audit V18 turns on: a scroll that is filled in <em>Iron's own</em>
 * container, not in ANS sidecar NBT.
 *
 * <p>The defect was that "blank" meant "carries no ANS data", so a scroll another mod had
 * already written was read as blank and overwritten. A fixture built out of ANS NBT cannot
 * catch that regression -- only a natively filled scroll can, which means calling
 * {@code ISpellContainer.createScrollContainer} exactly as Iron's inscription table does.
 *
 * <p><b>Iron's-isolated and test-only</b>, in the shape {@link IronsProxyCastDriver}
 * established: every Iron's import lives here, no method signature names an Iron's type, and
 * callers gate on {@code IronsCompat.isLoaded()} before touching the class at all -- so the
 * JVM never resolves it on the Iron's-absent profile.
 */
final class IronsLoomFixtures {

    private IronsLoomFixtures() {
    }

    /** A real, blank Iron's scroll: the legal target. */
    static ItemStack blankScroll() {
        if (!IronsCompat.isLoaded()) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(ItemRegistry.SCROLL.get());
    }

    /**
     * A real Iron's scroll carrying a real Iron's spell in its native container, with no ANS
     * data anywhere on it. This is the stack the old classifier called blank.
     */
    static ItemStack nativelyFilledScroll() {
        if (!IronsCompat.isLoaded()) {
            return ItemStack.EMPTY;
        }
        AbstractSpell spell = firstRealSpell();
        if (spell == null) {
            return ItemStack.EMPTY;
        }
        ItemStack scroll = new ItemStack(ItemRegistry.SCROLL.get());
        ISpellContainer.set(scroll, ISpellContainer.createScrollContainer(spell, 1, scroll));
        return scroll;
    }

    /** What Iron's itself says about the stack's container -- the assertion side of the test. */
    static boolean nativeContainerIsEmpty(ItemStack stack) {
        if (!IronsCompat.isLoaded() || !ISpellContainer.isSpellContainer(stack)) {
            return true;
        }
        ISpellContainer container = ISpellContainer.get(stack);
        return container == null || container.isEmpty();
    }

    private static AbstractSpell firstRealSpell() {
        for (AbstractSpell spell : SpellRegistry.getEnabledSpells()) {
            if (spell != SpellRegistry.none() && spell.getSpellId() != null) {
                return spell;
            }
        }
        return null;
    }
    static void assertNativeBookRoundTrip(net.minecraft.gametest.framework.GameTestHelper helper) {
        var item = CrossCastGameTests.findIronsSpellBook();
        if (item == null) { helper.fail("real Iron book missing"); return; }
        ItemStack book = new ItemStack(item);
        var nativeSpells = ISpellContainer.getOrCreate(book).mutableCopy();
        if (nativeSpells.getMaxSpellCount() < 1) nativeSpells.setMaxSpellCount(1);
        if (!nativeSpells.addSpellAtIndex(firstRealSpell(), 1, 0, false)) {
            helper.fail("fixture must contain a real native spell"); return;
        }
        ISpellContainer.set(book, nativeSpells.toImmutable());
        book.setHoverName(net.minecraft.network.chat.Component.literal("Preserve this name"));
        ItemStack original = book.copy();
        var payload = new com.hollingsworth.arsnouveau.api.spell.Spell(
            com.hollingsworth.arsnouveau.common.spell.method.MethodSelf.INSTANCE,
            com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal.INSTANCE).serialize();
        var added = com.otectus.arsnspells.spell.IronsBookBindingUtil.appendArsSpellToBook(book, payload);
        if (!added) { helper.fail("native book binding failed"); return; }
        ItemStack bound = book.copy();
        if (com.otectus.arsnspells.spell.IronsBookBindingUtil.appendArsSpellToBook(book, payload)) {
            helper.fail("duplicate spell was added"); return;
        }
        if (!ItemStack.isSameItemSameTags(book, bound)) { helper.fail("duplicate refusal mutated native book"); return; }
        com.otectus.arsnspells.spell.IronsBookBindingUtil.removeAllArsEntries(book);
        if (!ItemStack.isSameItemSameTags(book, original)) {
            helper.fail("unbind changed native spell, name, capacity, or non-ANS metadata"); return;
        }
        helper.succeed();
    }

    static void assertNativeSchoolBinding(net.minecraft.gametest.framework.GameTestHelper helper) {
        var fire = com.otectus.arsnspells.compat.IronsSchoolAttributes.power("irons_spellbooks:fire");
        var resistance = com.otectus.arsnspells.compat.IronsSchoolAttributes.resistance("irons_spellbooks:fire");
        if (fire == null || resistance == null) { helper.fail("native SchoolType attribute binding missing"); return; }
        if (com.otectus.arsnspells.compat.IronsSchoolAttributes.power("audit_absent:fire") != null) {
            helper.fail("unregistered custom school aliased built-in fire"); return;
        }
        helper.succeed();
    }

    static ItemStack mixedContainerScroll() {
        ItemStack scroll = nativelyFilledScroll();
        if (scroll.isEmpty()) return ItemStack.EMPTY;
        var payload = new com.hollingsworth.arsnouveau.api.spell.Spell(
            com.hollingsworth.arsnouveau.common.spell.method.MethodSelf.INSTANCE,
            com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal.INSTANCE).serialize();
        com.otectus.arsnspells.spell.CrossCastNbt.addArsEntryWithMetaToTag(scroll.getOrCreateTag(),
            com.otectus.arsnspells.spell.IronsBookBindingUtil.ARS_PLACEHOLDER_ID, 1, payload,
            -1, "Mixed", "fire", "flame");
        scroll.getOrCreateTag().putString(com.otectus.arsnspells.spell.ArsSpellExportUtil.TAG_EXPORT_MODE,
            com.otectus.arsnspells.spell.ArsSpellExportUtil.EXPORT_MODE_SCROLL_CARRIER);
        return scroll;
    }

    static ItemStack unreadableContainerScroll() {
        ItemStack scroll = blankScroll();
        if (scroll.isEmpty()) return ItemStack.EMPTY;
        scroll.getOrCreateTag().putString("ISB_Spells", "corrupt_native_container");
        return scroll;
    }

    static ItemStack mixedBookWithUpgradeDuplicateAndOrphan(net.minecraft.gametest.framework.GameTestHelper helper) {
        var item = CrossCastGameTests.findIronsSpellBook();
        if (item == null) { helper.fail("real Iron book missing"); return ItemStack.EMPTY; }
        ItemStack book = new ItemStack(item);
        AbstractSpell nativeSpell = firstRealSpell();
        if (nativeSpell == null) { helper.fail("native spell missing"); return ItemStack.EMPTY; }
        var nativeSpells = ISpellContainer.getOrCreate(book).mutableCopy();
        if (nativeSpells.getMaxSpellCount() < 4) nativeSpells.setMaxSpellCount(4);
        if (!nativeSpells.addSpellAtIndex(nativeSpell, 1, 0, false)) {
            helper.fail("failed to seed native spell"); return ItemStack.EMPTY;
        }
        ISpellContainer.set(book, nativeSpells.toImmutable());
        var payload = new com.hollingsworth.arsnouveau.api.spell.Spell(
            com.hollingsworth.arsnouveau.common.spell.method.MethodSelf.INSTANCE,
            com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal.INSTANCE).serialize();
        if (!com.otectus.arsnspells.spell.IronsBookBindingUtil.appendArsSpellToBook(book, payload)) {
            helper.fail("failed to bind primary Ars entry"); return ItemStack.EMPTY;
        }
        var current = ISpellContainer.get(book);
        AbstractSpell dupProxy = com.otectus.arsnspells.spell.irons.ArsCrossProxyRegistry.get(1);
        AbstractSpell orphanProxy = com.otectus.arsnspells.spell.irons.ArsCrossProxyRegistry.get(4);
        if (current == null || dupProxy == null || orphanProxy == null) {
            helper.fail("failed to inject duplicate and orphan proxy slots"); return ItemStack.EMPTY;
        }
        int newMax = current.getMaxSpellCount() + 1;
        io.redspace.ironsspellbooks.api.spells.SpellSlot[] slots = new io.redspace.ironsspellbooks.api.spells.SpellSlot[newMax];
        for (io.redspace.ironsspellbooks.api.spells.SpellSlot existing : current.getAllSpells()) {
            if (existing != null && existing.index() >= 0 && existing.index() < newMax) {
                slots[existing.index()] = existing;
            }
        }
        int dupIndex = -1, orphanIndex = -1;
        for (int i = 0; i < newMax; i++) {
            if (slots[i] == null) {
                if (dupIndex < 0) dupIndex = i;
                else if (orphanIndex < 0) { orphanIndex = i; break; }
            }
        }
        if (dupIndex < 0 || orphanIndex < 0) {
            helper.fail("failed to inject duplicate and orphan proxy slots"); return ItemStack.EMPTY;
        }
        slots[dupIndex] = io.redspace.ironsspellbooks.api.spells.SpellSlot.of(
            new io.redspace.ironsspellbooks.api.spells.SpellData(dupProxy, 1, false), dupIndex);
        slots[orphanIndex] = io.redspace.ironsspellbooks.api.spells.SpellSlot.of(
            new io.redspace.ironsspellbooks.api.spells.SpellData(orphanProxy, 1, false), orphanIndex);
        ISpellContainer.set(book, new io.redspace.ironsspellbooks.capabilities.magic.SpellContainer(
            newMax, current.isSpellWheel(), current.mustEquip(), current.isImproved(), slots));
        return book;
    }

    static int nativeMaxSpellCount(ItemStack book) {
        ISpellContainer container = ISpellContainer.get(book);
        return container == null ? 0 : container.getMaxSpellCount();
    }

    static boolean hasNativeSpellAtSlot0(ItemStack book) {
        AbstractSpell expected = firstRealSpell();
        ISpellContainer container = ISpellContainer.get(book);
        if (expected == null || container == null) return false;
        var slot = container.getSpellAtIndex(0);
        return slot != null && expected.equals(slot.getSpell());
    }

    static void assertMixedBookTeardownAndUpgradePreserved(net.minecraft.gametest.framework.GameTestHelper helper) {
        ItemStack book = mixedBookWithUpgradeDuplicateAndOrphan(helper);
        if (book.isEmpty()) return;
        int baseBefore = book.getTag().getInt(com.otectus.arsnspells.spell.CrossCastNbt.TAG_NATIVE_BASE_CAPACITY);
        var result = com.otectus.arsnspells.spell.IronsBookBindingUtil.teardownArsEntries(book);
        helper.assertTrue(result.status() == com.otectus.arsnspells.spell.IronsBookBindingUtil.TeardownStatus.REMOVED,
            "expected REMOVED status, got " + result.status());
        helper.assertTrue(result.proxiesRemoved() >= 3,
            "expected primary + duplicate + orphan proxies removed, got " + result.proxiesRemoved());
        helper.assertTrue(com.otectus.arsnspells.spell.irons.IronsProxySlotWriter.nativeProxyPoolIds(book).isEmpty(),
            "zero ANS proxy ghosts may remain after teardown");
        helper.assertTrue(!com.otectus.arsnspells.spell.CrossCastNbt.hasCrossModSpells(book.getTag()),
            "sidecar must be cleared");
        helper.assertTrue(hasNativeSpellAtSlot0(book), "native spell at slot 0 must survive");
        helper.assertTrue(nativeMaxSpellCount(book) == baseBefore + 1,
            "post-bind Arcane Anvil slot must survive while ANS-added capacity is reclaimed ("
                + nativeMaxSpellCount(book) + " vs " + (baseBefore + 1) + ")");

        ItemStack unreadableBook = new ItemStack(book.getItem());
        unreadableBook.getOrCreateTag().putString("ISB_Spells", "corrupt_book_container");
        com.otectus.arsnspells.spell.CrossCastNbt.addArsEntryWithMetaToTag(unreadableBook.getOrCreateTag(),
            com.otectus.arsnspells.spell.IronsBookBindingUtil.ARS_PLACEHOLDER_ID, 1,
            new com.hollingsworth.arsnouveau.api.spell.Spell(
                com.hollingsworth.arsnouveau.common.spell.method.MethodSelf.INSTANCE,
                com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal.INSTANCE).serialize(),
            1, "Locked", "fire", "flame");
        ItemStack untouched = unreadableBook.copy();
        var bad = com.otectus.arsnspells.spell.IronsBookBindingUtil.teardownArsEntries(unreadableBook);
        helper.assertTrue(bad.status() == com.otectus.arsnspells.spell.IronsBookBindingUtil.TeardownStatus.UNREADABLE_CONTAINER,
            "unreadable container must be refused, got " + bad.status());
        helper.assertTrue(ItemStack.isSameItemSameTags(untouched, unreadableBook),
            "refused unreadable teardown must leave book byte-identical");
        helper.succeed();
    }

}
