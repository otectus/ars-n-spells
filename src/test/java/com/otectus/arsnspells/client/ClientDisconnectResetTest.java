package com.otectus.arsnspells.client;

import com.otectus.arsnspells.augmentation.ResonanceManager;
import com.otectus.arsnspells.bridge.BridgeManager;
import com.otectus.arsnspells.config.AnsSettings;
import com.otectus.arsnspells.config.ManaUnificationMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-27 regression tests: disconnecting from a remote server resets client-only resonance to 1.0,
 * clears remote-only mode overrides back to local defaults, ignores stale queued callbacks from
 * the prior connection epoch, and accepts the next server's snapshot cleanly.
 */
class ClientDisconnectResetTest {

    @AfterEach
    void tearDown() {
        ClientSettings.reset();
    }

    @Test
    void remoteDisconnectResetsStateAndIgnoresStaleQueuedCallbacks() {
        ClientSettings.beginSession();
        long serverAEpoch = ClientConnectionEpoch.current();
        AnsSettings.Snapshot snapA = new AnsSettings.Snapshot(
            Map.of(AnsSettings.MODE, "hybrid"), "hybrid", true, false, "", "",
            AnsSettings.ClientPolicy.DEFAULTS);

        assertTrue(ClientSettings.acceptRemoteForTesting(snapA, serverAEpoch, false));
        ResonanceManager.setClientResonance(2.25f);
        assertEquals(2.25, ResonanceManager.clientResonanceSnapshot(), 1e-6);
        assertTrue(BridgeManager.isRemoteOverrideActive());
        assertEquals(snapA, ClientSettings.current());

        // Disconnect from remote A.
        ClientSettings.reset();
        assertNull(ClientSettings.current());
        assertEquals(1.0, ResonanceManager.clientResonanceSnapshot(), 1e-6,
            "Disconnect must reset client resonance to neutral 1.0");
        assertFalse(BridgeManager.isRemoteOverrideActive(),
            "Disconnect must clear remote-only mode override");
        assertEquals(ManaUnificationMode.DISABLED, BridgeManager.getCurrentMode());

        // Stale queued callback from server A arrives after disconnect -> MUST be ignored.
        assertFalse(ClientSettings.acceptRemoteForTesting(snapA, serverAEpoch, false),
            "Stale settings callback from old connection must be ignored");
        assertFalse(ClientConnectionEpoch.isCurrent(serverAEpoch),
            "Stale resonance callback from old connection must be ignored");
        assertNull(ClientSettings.current());
        assertEquals(1.0, ResonanceManager.clientResonanceSnapshot(), 1e-6);

        // Join remote B -> fresh epoch accepted cleanly.
        ClientSettings.beginSession();
        long serverBEpoch = ClientConnectionEpoch.current();
        AnsSettings.Snapshot snapB = new AnsSettings.Snapshot(
            Map.of(AnsSettings.MODE, "iss_primary"), "iss_primary", true, false, "", "",
            AnsSettings.ClientPolicy.DEFAULTS);
        assertTrue(ClientSettings.acceptRemoteForTesting(snapB, serverBEpoch, false));
        assertEquals(snapB, ClientSettings.current());
    }
}
