package com.otectus.arsnspells.spell.irons;

import com.otectus.arsnspells.client.icons.CarrierRenderContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-08 regression tests for indexed Curios slot parsing and scoped CarrierRenderContext lifecycles.
 */
class ProxyCarrierResolverTest {

    @AfterEach
    void cleanup() {
        CarrierRenderContext.clearAll();
    }

    @Test
    void indexedCurioSlotParsingHandlesUnderscoredSlotIdsAndRejectsMalformedNames() {
        var ring0 = ProxyCarrierResolver.parseIndexedCurioSlot("ring_0");
        assertNotNull(ring0);
        assertEquals("ring", ring0.slotId());
        assertEquals(0, ring0.index());

        var spellBook = ProxyCarrierResolver.parseIndexedCurioSlot("spell_book_2");
        assertNotNull(spellBook);
        assertEquals("spell_book", spellBook.slotId());
        assertEquals(2, spellBook.index());

        var arsBook = ProxyCarrierResolver.parseIndexedCurioSlot("ars_spellbook_1");
        assertNotNull(arsBook);
        assertEquals("ars_spellbook", arsBook.slotId());
        assertEquals(1, arsBook.index());

        assertNull(ProxyCarrierResolver.parseIndexedCurioSlot(null));
        assertNull(ProxyCarrierResolver.parseIndexedCurioSlot(""));
        assertNull(ProxyCarrierResolver.parseIndexedCurioSlot("spellbook"));
        assertNull(ProxyCarrierResolver.parseIndexedCurioSlot("_0"));
        assertNull(ProxyCarrierResolver.parseIndexedCurioSlot("ring_"));
        assertNull(ProxyCarrierResolver.parseIndexedCurioSlot("ring_-1"));
        assertNull(ProxyCarrierResolver.parseIndexedCurioSlot("ring_abc"));
    }

    @Test
    void renderContextScopesNestAndClearCleanly() {
        assertNull(CarrierRenderContext.currentScope());

        CarrierRenderContext.pushSlot("spellbook", null);
        assertNotNull(CarrierRenderContext.currentScope());
        assertEquals("spellbook", CarrierRenderContext.currentScope().slot());

        CarrierRenderContext.pushSlot("ring_1", null);
        assertEquals("ring_1", CarrierRenderContext.currentScope().slot());

        CarrierRenderContext.pop();
        assertEquals("spellbook", CarrierRenderContext.currentScope().slot());

        CarrierRenderContext.pop();
        assertNull(CarrierRenderContext.currentScope());

        // Extra pop is safe and never throws.
        CarrierRenderContext.pop();
        assertNull(CarrierRenderContext.currentScope());
    }
}
