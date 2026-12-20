package com.otectus.arsnspells.config;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-04 regression tests (NeoForge 1.21.1): overlong or invalid mana_unification_mode values must
 * canonicalize cleanly within the 64-char wire bound, keep configured vs effective mode separate,
 * reject malformed client edits, and align hybrid_mana_bar fallbacks to 'irons'.
 */
class SettingsSyncBoundsTest {

    @Test
    void overlongAndUnicodeManaModes_encodeWithinWireBounds() {
        String[] badModes = {
            "a".repeat(64),
            "a".repeat(65),
            "b".repeat(500),
            "🔥".repeat(40),
            "İSS_PRİMARY_INVALID_ÜÖÇŞĞ".repeat(5)
        };
        for (String badMode : badModes) {
            AnsSettings.Snapshot snap = new AnsSettings.Snapshot(
                Map.of(AnsSettings.MODE, badMode, "debug_mode", "false"),
                badMode,
                false,
                true,
                "k".repeat(200),
                "d".repeat(400),
                new AnsSettings.ClientPolicy("invalid_bar", true, true, true)
            );
            assertEquals("iss_primary", snap.values().get(AnsSettings.MODE));
            assertEquals("iss_primary", snap.effectiveMode());
            assertTrue(snap.policy().hybridShowsIrons(), "invalid hybrid_mana_bar must fall back to 'irons'");

            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                snap.write(buf);
                AnsSettings.Snapshot read = AnsSettings.Snapshot.read(buf);
                assertEquals(snap, read);
                assertEquals(0, buf.readableBytes());
            } finally {
                buf.release();
            }
        }
    }

    @Test
    void configuredAndEffectiveModesRemainDistinctWhenIronsAbsent() {
        AnsSettings.Snapshot snap = new AnsSettings.Snapshot(
            Map.of(AnsSettings.MODE, "iss_primary"),
            "disabled",
            false,
            false,
            "",
            "",
            AnsSettings.ClientPolicy.DEFAULTS
        );
        assertEquals("iss_primary", snap.values().get(AnsSettings.MODE));
        assertEquals("disabled", snap.effectiveMode());
        assertFalse(snap.ironsPresent());
    }

    @Test
    void recognizedAliasesAndInvalidClientEdits() {
        assertSame(ManaUnificationMode.ISS_PRIMARY, ManaUnificationMode.parseOrNull("iss-primary"));
        assertSame(ManaUnificationMode.ARS_PRIMARY, ManaUnificationMode.parseOrNull(" ARS_PRIMARY "));
        assertSame(ManaUnificationMode.SEPARATE, ManaUnificationMode.parseOrNull("dual_cost"));
        assertSame(ManaUnificationMode.DISABLED, ManaUnificationMode.parseOrNull("off"));
        assertNull(ManaUnificationMode.parseOrNull("a".repeat(65)));
        assertFalse(ManaUnificationMode.isValidConfigValue("a".repeat(65)));
        assertTrue(ManaUnificationMode.isValidConfigValue("iss_primary"));

        AnsSettings.Setting modeSetting = AnsSettings.setting(AnsSettings.MODE);
        assertEquals("iss_primary", AnsSettings.parse(modeSetting, "iss_primary"));
        assertEquals("ars_primary", AnsSettings.parse(modeSetting, "ars-primary"));
        assertNull(AnsSettings.parse(modeSetting, "a".repeat(65)));
        assertNull(AnsSettings.parse(modeSetting, "nonsense"));
    }
}
