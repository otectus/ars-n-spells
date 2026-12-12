package com.otectus.arsnspells.glyph.behavior;

import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.glyph.IronGlyphBridge;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.ImportedGlyphKey;
import com.otectus.arsnspells.glyph.catalog.ImportedGlyphCatalog;
import com.otectus.arsnspells.network.ImportedGlyphSyncPayload;
import com.otectus.arsnspells.network.PacketHandler;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Publishes the current {@link GlyphBehaviorSnapshot} on each logical side.
 *
 * <p>The server builds a snapshot at start, after every data pack sync (login and {@code /reload},
 * after Iron's has rebuilt its own spell config on the same event) and when the ANS config
 * reloads, then sends a bounded copy to clients. Callers on the server thread read the server's
 * snapshot; everything else (the client's spellbook GUI, tooltips) reads the copy the client
 * received, which is "not synced" until the first one arrives.
 */
@EventBusSubscriber(modid = ArsNSpells.MODID)
public final class GlyphBehavior {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlyphBehavior.class);

    private static volatile GlyphBehaviorSnapshot server;
    private static volatile GlyphBehaviorSnapshot client;
    private static volatile GlyphMappings.Result mappings = GlyphMappings.Result.EMPTY;
    private static GlyphMappings.Result pendingMappings;
    private static ImportedGlyphSyncPayload payload;
    private static String rejectedPublication;
    private static volatile List<String> rejectedReload = List.of();
    private static volatile boolean ironsConfigReady;
    private static int generation;
    private static int workstationRevision;

    private GlyphBehavior() {
    }

    /** The snapshot for the calling side. */
    public static GlyphBehaviorSnapshot current() {
        MinecraftServer running = ServerLifecycleHooks.getCurrentServer();
        GlyphBehaviorSnapshot serverSnapshot = server;
        if (serverSnapshot != null && running != null
                && (running.isSameThread() || FMLEnvironment.dist == Dist.DEDICATED_SERVER)) {
            return serverSnapshot;
        }
        GlyphBehaviorSnapshot clientSnapshot = client;
        if (clientSnapshot != null) return clientSnapshot;
        if (serverSnapshot != null && FMLEnvironment.dist == Dist.DEDICATED_SERVER) return serverSnapshot;
        return GlyphBehaviorSnapshot.unsynced(ImportedGlyphCatalog.get());
    }

    /** The server's snapshot; only meaningful while a server runs. */
    @Nullable
    public static GlyphBehaviorSnapshot serverSnapshot() {
        return server;
    }

    public static int workstationRevision() {
        return workstationRevision;
    }

    public static VariantBehavior variant(ImportedGlyphKey key) {
        return current().variant(key);
    }

    /** Rebuild the server snapshot from the current settings, mappings and Iron's state. */
    public static synchronized GlyphBehaviorSnapshot rebuild() {
        var candidate = pendingMappings == null ? mappings : pendingMappings;
        pendingMappings = null;
        GlyphBehaviorSnapshot built = build(candidate);
        if (server != null && server.digest().equals(built.digest())
                && server.ironsConfigPending() == built.ironsConfigPending()) {
            mappings = candidate;
            return server;
        }
        ImportedGlyphSyncPayload encoded = ImportedGlyphSyncPayload.prepare(built);
        if (encoded == null) {
            if (!built.digest().equals(rejectedPublication)) {
                rejectedPublication = built.digest();
                rejectedReload = List.of("Behaviour snapshot exceeds the client publication budget");
                LOGGER.error("[ImportedGlyphs] Rejected an unrepresentable behaviour generation; current clients retain the accepted generation");
            }
            if (server != null) return server;
            candidate = failClosed();
            built = build(candidate);
            encoded = ImportedGlyphSyncPayload.prepare(built);
            if (encoded == null) throw new IllegalStateException("The imported-glyph catalog exceeds the client publication budget");
        }
        generation = built.generation();
        workstationRevision++;
        mappings = candidate;
        payload = encoded;
        server = built;
        LOGGER.debug("[ImportedGlyphs] behaviour generation {} digest {} dormancy {}", built.generation(),
            built.digest().substring(0, 12), built.dormancyCounts());
        return built;
    }

    private static GlyphBehaviorSnapshot build(GlyphMappings.Result toBuild) {
        IronGlyphBridge bridge = IronGlyphBridges.get();
        GlyphBehaviorSnapshot.LiveIrons live = new GlyphBehaviorSnapshot.LiveIrons() {
            @Override
            public boolean present() {
                return bridge.available();
            }

            @Override
            public GlyphBehaviorSnapshot.LiveSpell spell(ResourceLocation spellId, int registeredMax) {
                return bridge.liveSpell(spellId, registeredMax);
            }

            @Override
            public boolean configReady() {
                return ironsConfigReady;
            }
        };
        return GlyphBehaviorSnapshot.build(generation + 1, ImportedGlyphCatalog.get(), toBuild, settings(), live);
    }

    /** For the GameTest harness only; in play this is set by the first data pack sync. */
    public static void ironsConfigReadyForTesting(boolean ready) {
        ironsConfigReady = ready;
    }

    static GlyphBehaviorSnapshot.Settings settings() {
        try {
            return new GlyphBehaviorSnapshot.Settings(
                AnsConfig.flag(AnsConfig.ENABLE_IRON_GLYPHS, true)
                    && com.otectus.arsnspells.casting.ImportedPaymentHooks.available(),
                AnsConfig.flag(AnsConfig.ENABLE_GLYPH_PRESS, true),
                AnsConfig.IRON_GLYPH_MANA_BONUS_POLICY.get(),
                Math.min(AnsConfig.MAX_IMPORTED_EFFECTS_CEILING, AnsConfig.MAX_IMPORTED_EFFECTS_PER_SPELL.get()),
                Math.min(AnsConfig.MAX_FOREIGN_EMISSIONS_CEILING, AnsConfig.MAX_FOREIGN_EMISSIONS_PER_CAST.get()),
                Math.min(AnsConfig.MAX_GLYPH_SESSIONS_CEILING, AnsConfig.MAX_ACTIVE_GLYPH_SESSIONS_PER_PLAYER.get()),
                AnsConfig.GLYPH_PRESS_SOURCE_CAPACITY.get());
        } catch (IllegalStateException configNotLoaded) {
            return GlyphBehaviorSnapshot.Settings.DEFAULTS;
        }
    }

    /** Stage only a validated mapping. An invalid first load disables imported conversions. */
    public static synchronized void acceptMappings(GlyphMappings.Result candidate) {
        if (candidate.valid()) {
            pendingMappings = candidate;
            rejectedReload = List.of();
            return;
        }
        pendingMappings = server == null ? failClosed() : null;
        rejectedReload = candidate.errors();
        LOGGER.error("[ImportedGlyphs] Rejected {} mapping error(s){}",
            candidate.errors().size(), server == null ? "; imported glyphs are disabled until repaired" : "; keeping the accepted generation");
        candidate.errors().stream().limit(100).forEach(error -> LOGGER.error("[ImportedGlyphs] mapping: {}", error));
    }

    private static GlyphMappings.Result failClosed() {
        var catalog = ImportedGlyphCatalog.get();
        var spells = catalog.entries().stream().map(entry -> entry.spellId()).collect(java.util.stream.Collectors.toSet());
        return new GlyphMappings.Result(java.util.Map.of(), GlyphMappings.Policy.OPEN, List.of(), spells, java.util.Map.of());
    }

    public static GlyphMappings.Result mappings() {
        return mappings;
    }

    /** Errors of the last reload that was rejected whole; empty when the last reload applied. */
    public static List<String> rejectedReload() {
        return rejectedReload;
    }

    public static void receiveClient(GlyphBehaviorSnapshot snapshot) {
        client = snapshot;
    }

    public static void clearClient() {
        client = null;
    }

    /** Apply settings on the active server thread after the routing refresh. */
    public static void onConfigChanged() {
        MinecraftServer running = ServerLifecycleHooks.getCurrentServer();
        if (running == null || !running.isSameThread() || server == null) return;
        rebuild();
        GlyphBehaviorSnapshot now = server;
        if (now != null && !now.settings().glyphsEnabled())
            com.otectus.arsnspells.glyph.runtime.GlyphSessions.closeEverything("imported glyphs disabled");
        for (ServerPlayer player : running.getPlayerList().getPlayers()) send(player);
    }

    private static void send(ServerPlayer player) {
        if (payload != null) PacketHandler.sendToClient(payload, player);
        else player.connection.disconnect(net.minecraft.network.chat.Component.translatable("ars_n_spells.glyph.sync_unavailable"));
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new GlyphMappingReloadListener());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        rebuild();
        try {
            com.otectus.arsnspells.glyph.GlyphIdentityRecord.check(event.getServer(), ImportedGlyphCatalog.get());
        } catch (RuntimeException failure) {
            LOGGER.error("[ImportedGlyphs] could not check this world's imported-glyph identity record", failure);
        }
    }

    /**
     * After Iron's rebuilt its spell config on the same event (it listens at normal priority).
     * Iron's builds that config on the first sync only, so on a dedicated server it is unknown
     * until the first player joins or {@code /reload} runs; until then the snapshot is pending.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        // A login after the configuration is built changes nothing Iron's or ANS read (Iron's only
        // rebuilds when a reload made it dirty, which syncs every player at once): reuse the snapshot
        // and send it, instead of rebuilding the whole catalog per joining player.
        boolean loginOnly = event.getPlayer() != null && ironsConfigReady && server != null && !server.ironsConfigPending() && pendingMappings == null;
        ironsConfigReady = true;
        if (!loginOnly) rebuild();
        if (event.getPlayer() == null) workstationRevision++; // item tags may change independently
        if (event.getPlayer() != null) {
            send(event.getPlayer());
        } else {
            for (ServerPlayer player : event.getPlayerList().getPlayers()) send(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        server = null;
        mappings = GlyphMappings.Result.EMPTY;
        pendingMappings = null;
        payload = null;
        rejectedPublication = null;
        rejectedReload = List.of();
        ironsConfigReady = false;
    }
}
