package com.otectus.arsnspells.client;

import com.otectus.arsnspells.config.ManaUnificationMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-31 regression tests: Forge ManaBarController emits a single transition diagnostic when
 * mode, policy or visible-bar decision changes, emits zero repeating logs across steady frames,
 * and resets cleanly on disconnect.
 */
class ManaBarControllerDiagnosticsTest {

    @AfterEach
    void tearDown() {
        ManaBarController.resetDiagnostics();
    }

    @Test
    void logsOnlyOnTransitionAcrossAllFiveModesAndResetsOnDisconnect() {
        ManaBarController.resetDiagnostics();

        for (ManaUnificationMode mode : ManaUnificationMode.values()) {
            boolean unified = mode != ManaUnificationMode.DISABLED;
            ManaBarController.HudDecision decision =
                ManaBarController.computeDecision(false, unified, mode, true);
            assertTrue(ManaBarController.recordTransitionIfChanged(decision),
                "First frame in mode " + mode + " must record transition");
            // 120 steady frames must emit zero additional diagnostics.
            for (int frame = 0; frame < 120; frame++) {
                assertFalse(ManaBarController.recordTransitionIfChanged(decision),
                    "Steady HUD frame must not repeat diagnostic in mode " + mode);
            }
        }

        // Hybrid bar policy flip triggers exactly one new transition.
        ManaBarController.HudDecision hybridIrons =
            ManaBarController.computeDecision(false, true, ManaUnificationMode.HYBRID, true);
        ManaBarController.HudDecision hybridArs =
            ManaBarController.computeDecision(false, true, ManaUnificationMode.HYBRID, false);
        assertTrue(ManaBarController.recordTransitionIfChanged(hybridIrons));
        assertTrue(hybridIrons.hideArs() && !hybridIrons.hideIrons());
        assertTrue(ManaBarController.recordTransitionIfChanged(hybridArs));
        assertTrue(hybridArs.hideIrons() && !hybridArs.hideArs());
        assertFalse(ManaBarController.recordTransitionIfChanged(hybridArs));

        // Ring hide takes priority over unification.
        ManaBarController.HudDecision ringHidden =
            ManaBarController.computeDecision(true, false, ManaUnificationMode.DISABLED, false);
        assertTrue(ringHidden.hideArs() && ringHidden.hideIrons());
        assertTrue(ManaBarController.recordTransitionIfChanged(ringHidden));
        assertFalse(ManaBarController.recordTransitionIfChanged(ringHidden));

        // Disconnect resets diagnostic state so next world logs its initial state once.
        ManaBarController.resetDiagnostics();
        assertTrue(ManaBarController.recordTransitionIfChanged(ringHidden));
    }
}
