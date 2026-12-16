package com.otectus.arsnspells.compat.curios;

import com.otectus.arsnspells.client.glyph.forge.ForgeEditorSupport;
import com.otectus.arsnspells.compat.CompatIds;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Bootstrap-free coverage for Ars Curio Spellbook support across editor detection, Curios slot
 * discovery defaults, server cast scoping, diagnostics/commands, and optional mixin wiring.
 */
class CurioSpellbookSupportTest {
    private static String read(String path) throws IOException {
        return Files.readString(Paths.get(path));
    }

    @Test
    void compatIdAndSlotOrderCoverBothLoaders() {
        assertEquals("ars_curio_spellbook", CompatIds.ARS_CURIO_SPELLBOOK);
        assertEquals(List.of("spell_book", "ars_spellbook"), CuriosAccess.ARS_SPELLBOOK_SLOTS);
        assertFalse(CuriosAccess.hasEquippedArsSpellBook(null));
        assertTrue(CuriosAccess.findEquippedArsSpellBook(null).isEmpty());
        assertTrue(CuriosAccess.findMatchingCurio(null, stack -> true, "spell_book").isEmpty());
    }

    @Test
    void editorSupportAllowsCurioSpellBookScreenButStillRejectsArbitrarySubclasses() {
        assertTrue(ForgeEditorSupport.isCurioSpellBookEditorClass(
            ForgeEditorSupport.CURIO_SPELLBOOK_SCREEN_CLASS));
        assertTrue(ForgeEditorSupport.isSupportedStandardEditorClass(
            ForgeEditorSupport.ARS_SPELLBOOK_SCREEN_CLASS));
        assertTrue(ForgeEditorSupport.isSupportedStandardEditorClass(
            ForgeEditorSupport.CURIO_SPELLBOOK_SCREEN_CLASS));
        assertFalse(ForgeEditorSupport.isCurioSpellBookEditorClass(
            ForgeEditorSupport.ARS_SPELLBOOK_SCREEN_CLASS));
        assertFalse(ForgeEditorSupport.isSupportedStandardEditorClass(
            "com.example.ThirdPartyGuiSpellBookReplacement"));
    }

    @Test
    void castScopeIgnoresNullInputsAndSurvivesEmptyPops() {
        UUID uuid = UUID.randomUUID();
        assertFalse(CurioSpellbookCastScope.push(null, null));
        assertFalse(CurioSpellbookCastScope.push(uuid, null));
        CurioSpellbookCastScope.pop(null);
        CurioSpellbookCastScope.pop(uuid);
    }

    @Test
    void uiCommandsAndOptionalCastMixinsWireCurioSpellbookSupport() throws IOException {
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
        assertTrue(read("src/main/resources/ars_n_spells.compat.mixins.json")
            .contains("\"ars.MixinCurioSpellbookActionPacket\""));
        assertTrue(read("src/main/java/com/otectus/arsnspells/mixin/ArsNSpellsMixinPlugin.java")
            .contains("CurioSpellbookActionPacket"));
        assertTrue(read("src/main/java/com/otectus/arsnspells/mixin/ars/MixinSpellResolverPreCast.java")
            .contains("CurioSpellbookCastScope.activeBook"));
    }
}
