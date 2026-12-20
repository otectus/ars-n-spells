package com.otectus.arsnspells.client;

import com.otectus.arsnspells.bridge.BridgeManager;
import com.otectus.arsnspells.config.AnsSettings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * The world settings this client was last told (3.4.1 review CONFIG-01), and what follows from them.
 *
 * <p>The settings screen edits a draft of these and never the client's own copy of the config. On a
 * remote server the client's mana routing follows the server's effective mode, so a mode change made
 * by the owner or an operator reaches every connected client without a reconnect. On a single-player
 * or LAN host the client shares the server's own state and only the screen uses this.
 */
public final class ClientSettings {
    @Nullable private static volatile AnsSettings.Snapshot current;

    private ClientSettings() {}

    @Nullable
    public static AnsSettings.Snapshot current() {
        return current;
    }

    public static void accept(AnsSettings.Snapshot snapshot) {
        accept(snapshot, ClientConnectionEpoch.current());
    }

    /**
     * Accept a server settings snapshot only if it belongs to the active client connection epoch
     * (ANS-27). Queued callbacks captured before a disconnect or reconnect are discarded.
     */
    public static void accept(AnsSettings.Snapshot snapshot, long capturedEpoch) {
        if (!ClientConnectionEpoch.isCurrent(capturedEpoch)) {
            return;
        }
        current = snapshot;
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.hasSingleplayerServer()) BridgeManager.applyServerMode(snapshot.effectiveMode());
        if (!snapshot.resultKey().isEmpty() && minecraft.player != null) {
            boolean failed = snapshot.resultKey().endsWith("not_allowed") || snapshot.resultKey().endsWith("invalid_value")
                || snapshot.resultKey().endsWith("unknown_key") || snapshot.resultKey().endsWith("not_saved");
            minecraft.player.displayClientMessage(Component.translatable(snapshot.resultKey(),
                    snapshot.values().getOrDefault(AnsSettings.MODE, ""), snapshot.effectiveMode(), snapshot.resultDetail())
                .withStyle(failed ? ChatFormatting.RED : ChatFormatting.GREEN), false);
        }
        if (minecraft.screen instanceof com.otectus.arsnspells.client.screen.ConfigScreenFactory.ArsNSpellsConfigScreen screen)
            screen.onSettings(snapshot);
    }

    /** Bootstrap-free test seam for epoch-gated remote settings/resonance acceptance (ANS-27). */
    static boolean acceptRemoteForTesting(AnsSettings.Snapshot snapshot, long capturedEpoch, boolean hasSingleplayerServer) {
        if (!ClientConnectionEpoch.isCurrent(capturedEpoch)) {
            return false;
        }
        current = snapshot;
        if (!hasSingleplayerServer && snapshot != null) {
            BridgeManager.applyServerMode(snapshot.effectiveMode());
        }
        return true;
    }

    /** Begin a fresh client connection epoch on world join (ANS-27). */
    public static void beginSession() {
        ClientConnectionEpoch.advance();
        current = null;
        com.otectus.arsnspells.augmentation.ResonanceManager.resetClientResonance();
        BridgeManager.clearClientRemoteMode();
        com.otectus.arsnspells.client.icons.CarrierRenderContext.clearAll();
        ManaBarController.resetDiagnostics();
    }

    /**
     * The server's presentation policy for this client's HUD (audit ANS-007): the last snapshot it
     * sent, which every login, settings change and config reload refreshes. Before the first snapshot
     * arrives, the SERVER config Forge synchronized at login; the declared defaults if even that is
     * not loaded. Read only; nothing here writes the client's copy of the config.
     */
    public static AnsSettings.ClientPolicy policy() {
        AnsSettings.Snapshot snapshot = current;
        if (snapshot != null) return snapshot.policy();
        try {
            return AnsSettings.ClientPolicy.current();
        } catch (IllegalStateException notLoaded) {
            return AnsSettings.ClientPolicy.DEFAULTS;
        }
    }

    public static void reset() {
        // ANS-27: invalidate queued callbacks from the prior connection, reset client-only
        // resonance to neutral 1.0, clear remote-only mode overrides, and reset HUD diagnostics.
        ClientConnectionEpoch.advance();
        current = null;
        com.otectus.arsnspells.augmentation.ResonanceManager.resetClientResonance();
        BridgeManager.clearClientRemoteMode();
        com.otectus.arsnspells.client.icons.CarrierRenderContext.clearAll();
        ManaBarController.resetDiagnostics();
    }
}
