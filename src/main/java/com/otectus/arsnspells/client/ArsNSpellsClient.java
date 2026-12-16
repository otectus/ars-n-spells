package com.otectus.arsnspells.client;

import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.config.AnsClientConfig;
import com.otectus.arsnspells.client.screen.ConfigScreenFactory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-side initialization for Ars 'n' Spells.
 * Handles config screen registration and client-only features.
 */
@Mod.EventBusSubscriber(modid = ArsNSpells.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ArsNSpellsClient {
    private static final Logger LOGGER = LoggerFactory.getLogger(ArsNSpellsClient.class);

    /** 3.4.0: the shared imported-glyph item geometry ({@code ars_n_spells:imported_glyph}). */
    @SubscribeEvent
    public static void registerGeometryLoaders(net.minecraftforge.client.event.ModelEvent.RegisterGeometryLoaders event) {
        event.register(com.otectus.arsnspells.client.model.ImportedGlyphGeometry.LOADER_NAME,
            com.otectus.arsnspells.client.model.ImportedGlyphGeometry.LOADER);
    }

    @SubscribeEvent
    public static void registerIconReload(net.minecraftforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(com.otectus.arsnspells.client.icons.SpellIconRegistry.INSTANCE);
    }
    
    /**
     * Client setup event
     */
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        LOGGER.info("Initializing Ars 'n' Spells client-side features");
        
        // Register config screen
        registerConfigScreen();

        // 3.0.0: bind the Spell Loom menu to its screen.
        event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(
            com.otectus.arsnspells.registry.ModMenus.SPELL_LOOM.get(),
            com.otectus.arsnspells.client.screen.SpellLoomScreen::new));
        // 3.4.0: the Glyph Press.
        event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(
            com.otectus.arsnspells.registry.ModMenus.GLYPH_PRESS.get(),
            com.otectus.arsnspells.client.screen.GlyphPressScreen::new));

        // DEBUG_MODE is SERVER-owned and is not available at client setup.
        // Loading/reloading handlers below run after world configuration arrives.

        // N-4: surface silent aura-bar HUD-mixin breakage on Covenant version drift.
        probeCovenantHudCompat();
        
        LOGGER.info("Client-side initialization complete");
    }

    @SubscribeEvent
    public static void onClientConfigLoaded(net.minecraftforge.fml.event.config.ModConfigEvent.Loading event) {
        syncDiagnostics(event.getConfig());
    }

    @SubscribeEvent
    public static void onClientConfigReloaded(net.minecraftforge.fml.event.config.ModConfigEvent.Reloading event) {
        syncDiagnostics(event.getConfig());
    }

    @SubscribeEvent
    public static void onClientConfigUnloaded(net.minecraftforge.fml.event.config.ModConfigEvent.Unloading event) {
        if (AnsClientConfig.isServerSpec(event.getConfig()))
            net.minecraft.client.Minecraft.getInstance().execute(OverlayDiagnostics::disable);
    }

    private static void syncDiagnostics(net.minecraftforge.fml.config.ModConfig config) {
        if (!AnsClientConfig.isServerSpec(config)) return;
        net.minecraft.client.Minecraft.getInstance().execute(() -> {
            if (AnsConfig.SPEC.isLoaded() && AnsConfig.DEBUG_MODE.get()) OverlayDiagnostics.enable();
            else OverlayDiagnostics.disable();
            com.otectus.arsnspells.glyph.behavior.GlyphBehavior.viewerInputsChanged();
        });
    }
    
    /**
     * Register the in-game config screen
     */
    private static void registerConfigScreen() {
        try {
            ModLoadingContext.get().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory(
                    (minecraft, screen) -> ConfigScreenFactory.createConfigScreen(screen)
                )
            );
            
            LOGGER.info("Config screen registered successfully");
        } catch (Exception e) {
            LOGGER.error("Failed to register config screen", e);
        }
    }

    /** Covenant version the aura-bar HUD mixin was bytecode-verified against (see MixinResourceBarOverlay). */
    private static final String TESTED_COVENANT_VERSION = "2.2.6";

    /**
     * Audit D3: non-null when the probe detected an untested Covenant version.
     * {@link CovenantCompatNotice} reads this to show a once-per-session chat
     * notice on login — log-only warnings were invisible to the players who
     * actually see the wrongly-scaled aura bar.
     */
    private static volatile String untestedCovenantVersion = null;

    /** The untested Covenant version detected at client setup, or null if none. */
    public static String getUntestedCovenantVersion() {
        return untestedCovenantVersion;
    }

    /** The Covenant version the HUD mixin was verified against (for the notice text). */
    public static String getTestedCovenantVersion() {
        return TESTED_COVENANT_VERSION;
    }

    /**
     * N-4: warn if Covenant of the Seven is present at a version the aura-bar HUD mixin
     * was not verified against. {@link com.otectus.arsnspells.mixin.covenant.MixinResourceBarOverlay}
     * uses {@code require = 0} (so a mismatch can't crash the client) and is pinned to
     * Covenant {@value #TESTED_COVENANT_VERSION} bytecode offsets. If upstream moves the
     * {@code 2_000_000} divisor or renames {@code ResourceBarOverlay}, the Virtue-Ring aura
     * bar silently falls back to Covenant's 2M divisor — this log makes that diagnosable.
     */
    private static void probeCovenantHudCompat() {
        net.minecraftforge.fml.ModList.get().getModContainerById("covenant_of_the_seven").ifPresent(c -> {
            String version = c.getModInfo().getVersion().toString();
            if (version.contains(TESTED_COVENANT_VERSION)) {
                LOGGER.info("Covenant of the Seven {} detected - aura-bar HUD peak-tracking active.", version);
            } else {
                untestedCovenantVersion = version;
                LOGGER.warn("Covenant of the Seven {} detected, but the aura-bar HUD mixin "
                    + "(MixinResourceBarOverlay) was bytecode-verified against {}. If the Virtue-Ring "
                    + "aura bar fills against Covenant's 2,000,000 cap instead of your personal peak, "
                    + "the mixin did not bind to this version - please report it.",
                    version, TESTED_COVENANT_VERSION);
            }
        });
    }
}
