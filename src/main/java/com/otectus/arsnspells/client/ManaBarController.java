package com.otectus.arsnspells.client;

import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.bridge.BridgeManager;
import com.otectus.arsnspells.compat.SanctifiedLegacyCompat;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.config.AnsSettings;
import com.otectus.arsnspells.config.RingHudPolicy;
import com.otectus.arsnspells.config.ManaUnificationMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Controls mana bar visibility using Forge's overlay event system.
 * This is a more reliable approach than mixins for hiding overlays.
 *
 * <p>Scope: this handler only ever cancels the Ars Nouveau and Iron's Spellbooks mana
 * bars (namespace equals one of those two, path contains {@code mana}). Every other
 * overlay - vanilla, or any third-party HUD - returns before a single config read, so
 * this class cannot hide, delay, or throw on anything it does not own.
 */
@Mod.EventBusSubscriber(modid = ArsNSpells.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class ManaBarController {
    private static final Logger LOGGER = LoggerFactory.getLogger(ManaBarController.class);

    /** Snapshot of the active HUD visibility decision; logged only on state transitions (ANS-31). */
    record HudDecision(boolean ringHidden, boolean unificationEnabled, ManaUnificationMode mode,
                       boolean hybridShowsIrons, boolean hideIrons, boolean hideArs) {}

    private static volatile HudDecision lastLoggedDecision = null;

    /** Reset transition-only HUD diagnostic state on client disconnect (ANS-31). */
    public static void resetDiagnostics() {
        lastLoggedDecision = null;
    }

    static HudDecision computeDecision(boolean ringHidden, boolean unificationEnabled,
                                       ManaUnificationMode mode, boolean hybridShowsIrons) {
        if (ringHidden) {
            return new HudDecision(true, unificationEnabled, mode, hybridShowsIrons, true, true);
        }
        if (!unificationEnabled || mode == null) {
            return new HudDecision(false, false, mode, false, false, false);
        }
        boolean showIronsInHybrid = mode == ManaUnificationMode.HYBRID && hybridShowsIrons;
        boolean hideIrons = mode == ManaUnificationMode.ARS_PRIMARY
            || (mode == ManaUnificationMode.HYBRID && !showIronsInHybrid);
        boolean hideArs = mode == ManaUnificationMode.ISS_PRIMARY
            || (mode == ManaUnificationMode.HYBRID && showIronsInHybrid);
        return new HudDecision(false, true, mode, showIronsInHybrid, hideIrons, hideArs);
    }

    static boolean recordTransitionIfChanged(HudDecision next) {
        HudDecision prev = lastLoggedDecision;
        if (next.equals(prev)) {
            return false;
        }
        lastLoggedDecision = next;
        return true;
    }

    /**
     * Handle overlay rendering - cancel specific overlays based on mana mode
     * Using HIGHEST priority to run before the overlays render
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderOverlay(RenderGuiOverlayEvent.Pre event) {
        try {
            // Get the overlay being rendered. Use the ResourceLocation directly instead
            // of .toString() — avoids a per-overlay-per-frame String allocation and lets
            // the matchers do a namespace equals() rather than a substring scan (OPT-009).
            ResourceLocation overlayId = event.getOverlay().id();
            String overlayNamespace = overlayId.getNamespace();
            String overlayPath = overlayId.getPath();

            // Anything that is not one of the two mana bars is none of this handler's
            // business: return before touching any config. Every read below is on the
            // SERVER spec, which throws IllegalStateException while it is not loaded, and
            // this runs once per overlay per frame - a vanilla overlay must never reach one.
            if (!isManaOverlay(overlayNamespace, overlayPath)) {
                return;
            }

            // Hide mana bars while a ring's LP or aura route actually replaces mana: showing a mana
            // bar then is misleading. Audit ANS-008: by the server's routing rules (a toggle that is
            // off leaves the cast on mana, and the bar with it). Audit ANS-007: from the policy the
            // server synchronizes on every change, not the client's login-time copy of the config.
            // This runs independently of mana unification so it still applies when unification is off.
            AnsSettings.ClientPolicy policy = ClientSettings.policy();
            boolean ringHidden = false;
            if (policy.hideManaBarWithRing() && SanctifiedLegacyCompat.isAvailable()) {
                LocalPlayer localPlayer = Minecraft.getInstance().player;
                if (localPlayer != null && RingHudPolicy.hidesManaBars(policy, true,
                        SanctifiedLegacyCompat.isWearingCursedRing(localPlayer),
                        SanctifiedLegacyCompat.isWearingVirtueRing(localPlayer))) {
                    ringHidden = true;
                }
            }

            boolean unificationEnabled = BridgeManager.isUnificationEnabled();
            ManaUnificationMode mode = unificationEnabled ? BridgeManager.getCurrentMode() : ManaUnificationMode.DISABLED;
            HudDecision decision = computeDecision(ringHidden, unificationEnabled, mode, policy.hybridShowsIrons());

            // ANS-31: emit a single diagnostic only when mode, policy, or visible-bar decision changes.
            if (recordTransitionIfChanged(decision) && AnsConfig.debugEnabled()) {
                LOGGER.info("[ManaBarController] HUD decision changed: ringHidden={}, unified={}, mode={}, hideIrons={}, hideArs={}",
                    decision.ringHidden(), decision.unificationEnabled(), decision.mode(),
                    decision.hideIrons(), decision.hideArs());
            }

            if (decision.ringHidden()) {
                event.setCanceled(true);
                return;
            }
            if (!decision.unificationEnabled()) {
                return;
            }

            // Handle Iron's Spellbooks mana bar
            if (isIronsManaOverlay(overlayNamespace, overlayPath) && decision.hideIrons()) {
                event.setCanceled(true);
            }

            // Handle Ars Nouveau mana bar
            if (isArsManaOverlay(overlayNamespace, overlayPath) && decision.hideArs()) {
                event.setCanceled(true);
            }
        } catch (Exception e) {
            // Never let a HUD listener take the render loop down: when Pre throws, ForgeGui
            // skips that overlay entirely (render and Post), which hides it and every mod
            // drawing from its Post. Logged only under debug so a config-not-loaded window
            // cannot spam the log - and that config read is the most likely thing to have
            // thrown in the first place, so it is guarded too.
            try {
                if (AnsConfig.debugEnabled()) {
                    LOGGER.error("[ManaBarController] Error in overlay handler", e);
                }
            } catch (Exception ignored) {
                // Config not loaded; nothing useful to report.
            }
        }
    }

    // Package-private + pure (namespace/path strings) so they're allocation-free on the
    // render path and unit-testable without a Minecraft bootstrap (OPT-009).
    static boolean isManaOverlay(String namespace, String path) {
        return path.contains("mana")
            && (namespace.equals("irons_spellbooks") || namespace.equals("ars_nouveau"));
    }

    static boolean isIronsManaOverlay(String namespace, String path) {
        return namespace.equals("irons_spellbooks") && path.contains("mana");
    }

    static boolean isArsManaOverlay(String namespace, String path) {
        return namespace.equals("ars_nouveau") && path.contains("mana");
    }
}
