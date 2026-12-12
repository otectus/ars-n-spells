package com.otectus.arsnspells.glyph.recipe;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class GlyphPressPlanTest {

    @Test
    void restrictedUpstreamAppendedAfterConfigPending() {
        assertSame(GlyphPressPlan.Reason.CONFIG_PENDING,
            GlyphPressPlan.Reason.fromOrdinal(GlyphPressPlan.Reason.CONFIG_PENDING.ordinal()));
        assertEquals(GlyphPressPlan.Reason.CONFIG_PENDING.ordinal() + 1,
            GlyphPressPlan.Reason.RESTRICTED_UPSTREAM.ordinal());
        assertEquals("restricted_upstream", GlyphPressPlan.Reason.RESTRICTED_UPSTREAM.code());
        assertEquals("ars_n_spells.glyph_press.reason.restricted_upstream",
            GlyphPressPlan.Reason.RESTRICTED_UPSTREAM.messageKey());
    }
}
