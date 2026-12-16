package com.otectus.arsnspells.compat.curios;

import com.otectus.arsnspells.TestPaths;
import com.otectus.arsnspells.client.glyph.CurioEditorSupport;
import com.otectus.arsnspells.compat.CompatIds;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Bootstrap-free coverage for Ars Curio Spellbook support across editor detection, Curios slot
 * discovery defaults, and diagnostics/command fallbacks.
 */
class CurioSpellbookSupportTest {
    private static String read(String path) throws IOException {
        return Files.readString(TestPaths.of(path));
    }

    @Test
    void compatIdAndSlotOrderCoverBothLoaders() {
        assertEquals("ars_curio_spellbook", CompatIds.ARS_CURIO_SPELLBOOK);
        assertEquals(List.of("spell_book", "ars_spellbook"), CuriosAccess.ARS_SPELLBOOK_SLOTS);
        assertFalse(CuriosAccess.hasEquippedArsSpellBook(null));
        assertTrue(CuriosAccess.findEquippedArsSpellBook(null).isEmpty());
        assertTrue(CuriosAccess.findMatchingCurio(null, stack -> true, "ars_spellbook").isEmpty());
    }

    @Test
    void editorSupportAllowsCurioSpellBookScreenButStillRejectsArbitrarySubclasses() {
        assertTrue(CurioEditorSupport.isCurioSpellBookEditorClass(
            CurioEditorSupport.CURIO_SPELLBOOK_SCREEN_CLASS));
        assertTrue(CurioEditorSupport.isSupportedEditorClass(
            CurioEditorSupport.ARS_SPELLBOOK_SCREEN_CLASS));
        assertTrue(CurioEditorSupport.isSupportedEditorClass(
            CurioEditorSupport.CURIO_SPELLBOOK_SCREEN_CLASS));
        assertFalse(CurioEditorSupport.isCurioSpellBookEditorClass(
            CurioEditorSupport.ARS_SPELLBOOK_SCREEN_CLASS));
        assertFalse(CurioEditorSupport.isSupportedEditorClass(
            "com.example.ThirdPartyGuiSpellBookReplacement"));
    }

    @Test
    void uiCommandsAndBrowserHostWireCurioSpellbookSupport() throws IOException {
        assertTrue(read("src/main/java/com/otectus/arsnspells/client/screen/CompatibilityScreen.java")
            .contains("CompatIds.ARS_CURIO_SPELLBOOK"));
        for (String path : List.of(
            "src/main/java/com/otectus/arsnspells/commands/AuditDiagnosticsCommands.java",
            "src/main/java/com/otectus/arsnspells/commands/GlyphDiagnosticsCommands.java",
            "src/main/java/com/otectus/arsnspells/commands/ArsNSpellsCommands.java"
        )) {
            assertTrue(read(path).contains("mainHandOrEquippedArsSpellBook"),
                path + " must fall back to equipped Curios Ars SpellBook when main hand is empty");
        }
        String browserMixin = read("src/main/java/com/otectus/arsnspells/mixin/ars/MixinGuiSpellBookGlyphBrowser.java");
        assertTrue(browserMixin.contains("CurioEditorSupport.isSupportedEditorClass"));
        assertTrue(browserMixin.contains("arsnspells$curioNeedsRebind"));
        assertTrue(browserMixin.contains("arsnspells$curioSlotId"));
    }
}
