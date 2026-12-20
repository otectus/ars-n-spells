package com.otectus.arsnspells.compat;

import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.util.CuriosUtil;
import com.otectus.arsnspells.config.AnsConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Compatibility layer for Sanctified Legacy (Covenant of the Seven) mod.
 * 
 * Sanctified Legacy adds the Cursed Ring which replaces mana costs with Blood Magic LP.
 * This class detects when the player is wearing the Cursed Ring and applies LP costs
 * to Ars Nouveau spells (which Sanctified Legacy doesn't natively support).
 */
public class SanctifiedLegacyCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger(SanctifiedLegacyCompat.class);
    private static final String MOD_ID = "covenant_of_the_seven";
    private static final String ENIGMATIC_LEGACY_MOD_ID = "enigmaticlegacy";
    private static final String BLOOD_MAGIC_MOD_ID = "bloodmagic";
    private static final String NATURES_AURA_MOD_ID = "naturesaura";

    private static volatile boolean isLoaded = false;
    private static volatile boolean isEnigmaticLegacyLoaded = false;
    private static volatile boolean isBloodMagicModLoaded = false;
    private static volatile boolean isNaturesAuraModLoaded = false;
    private static volatile boolean initialized = false;
    private static final java.util.Set<String> WARNED_ADAPTER_FAILURES =
        java.util.concurrent.ConcurrentHashMap.newKeySet();

    // Audit F-1: ring and Blasphemy detection is tag-driven — see
    // com.otectus.arsnspells.registry.ModTags and the shipped defaults under
    // data/ars_n_spells/tags/items/ (cursed_rings, virtue_rings,
    // blasphemy_curios). The former hardcoded ResourceLocation sets are gone;
    // pack makers extend or replace the tags to add custom rings without a
    // code change.

    // ------------------------------------------------------------------
    // Curio-state cache
    //
    // Scanning the entire curio inventory runs once per spell cast per player
    // for ring/blasphemy detection. We scan once, cache the result for a short
    // TTL, and serve subsequent queries from cache.
    //
    // Audit ANS-003: the cache is partitioned by logical side and answers only the
    // exact player object that produced an entry (held weakly). In an integrated
    // server the client and server players share a UUID but not an inventory, so a
    // client HUD scan must never answer a server payment decision, or the reverse.
    // Entries are removed on server logout, clone, respawn, dimension change and
    // stop (StateEvictionHandler), on client connect/disconnect
    // (ClientSchoolSnapshotLifecycle), on equipment change, and by the periodic sweep.
    // Payment boundaries read fresh equipment through freshState instead of the TTL.
    // ------------------------------------------------------------------
    private static final int CURIO_CACHE_TTL_TICKS = 20; // 1 second at 20 TPS
    private static final SidedStateCache<CurioState> CURIO_STATE_CACHE = new SidedStateCache<>(CURIO_CACHE_TTL_TICKS);

    /**
     * Snapshot of the Covenant-of-the-Seven / Enigmatic Legacy curio state for
     * a single player. Populated by {@link #scanCurios(Player, long)}.
     */
    private static final class CurioState {
        final boolean cursedRing;
        final boolean virtueRing;
        final Set<ResourceLocation> blasphemies; // immutable
        final Set<String> schools;
        final long cachedAtTick;

        CurioState(boolean cursedRing, boolean virtueRing, Set<ResourceLocation> blasphemies, Set<String> schools, long cachedAtTick) {
            this.cursedRing = cursedRing;
            this.virtueRing = virtueRing;
            this.blasphemies = blasphemies;
            this.schools = schools;
            this.cachedAtTick = cachedAtTick;
        }
    }

    private static final CurioState EMPTY_STATE = new CurioState(false, false, Collections.emptySet(), Collections.emptySet(), Long.MIN_VALUE);

    /** Immutable Blood Magic adapter published atomically only when all required handles verify. */
    public record BloodMagicAdapter(
        java.lang.reflect.Method getSoulNetwork,
        java.lang.reflect.Method getCurrentEssence,
        java.lang.reflect.Method setCurrentEssence,
        java.lang.reflect.Method syphon
    ) {}

    /** Immutable Nature's Aura adapter published atomically only when all required handles verify. */
    public record NaturesAuraAdapter(
        java.lang.reflect.Method getAuraChunk,
        java.lang.reflect.Method getHighestSpot,
        java.lang.reflect.Method triangulateAuraInArea,
        java.lang.reflect.Method drainAura,
        java.lang.reflect.Method storeAura,
        java.lang.reflect.Method getDrainSpot
    ) {}

    /** Immutable client-only Covenant HUD adapter. */
    public record CovenantHudAdapter(java.lang.reflect.Method getCurrentAura) {}

    private static volatile BloodMagicAdapter bloodMagicAdapter = null;
    private static volatile NaturesAuraAdapter naturesAuraAdapter = null;
    private static volatile CovenantHudAdapter covenantHudAdapter = null;

    // Covenant's own sampling radius, read off `javap -c` of
    // ResourceSyncEvents.getPlayerAuraChunk (bipush 35 before the triangulateAuraInArea
    // invokestatic). Reads and drains must use the same radius or our number and the
    // green HUD bar disagree.
    private static final int COVENANT_AURA_RADIUS = 35;

    /**
     * LP Source modes for config.
     */
    public enum LPSourceMode {
        BLOOD_MAGIC_PRIORITY,  // Use Blood Magic if available, fall back to health
        HEALTH_ONLY,           // Always use health
        BLOOD_MAGIC_ONLY       // Only use Blood Magic, fail if not installed
    }

    /**
     * Initialize the compatibility layer.
     * Gates Covenant of the Seven, Enigmatic Legacy, Blood Magic, and Nature's Aura individually
     * by mod ID and publishes immutable adapters only when every required handle verifies.
     */
    public static void init() {
        if (initialized) {
            return;
        }

        isLoaded = ModList.get().isLoaded(MOD_ID);
        isEnigmaticLegacyLoaded = ModList.get().isLoaded(ENIGMATIC_LEGACY_MOD_ID);
        isBloodMagicModLoaded = ModList.get().isLoaded(BLOOD_MAGIC_MOD_ID);
        isNaturesAuraModLoaded = ModList.get().isLoaded(NATURES_AURA_MOD_ID);

        if (isLoaded || isEnigmaticLegacyLoaded) {
            LOGGER.info("Initializing Sanctified Legacy compatibility...");
            LOGGER.info("  Covenant of the Seven loaded: {} (version {})", isLoaded, modVersion(MOD_ID));
            LOGGER.info("  Enigmatic Legacy loaded: {} (version {})", isEnigmaticLegacyLoaded, modVersion(ENIGMATIC_LEGACY_MOD_ID));
            LOGGER.info("  Blood Magic loaded: {} (version {})", isBloodMagicModLoaded, modVersion(BLOOD_MAGIC_MOD_ID));
            LOGGER.info("  Nature's Aura loaded: {} (version {})", isNaturesAuraModLoaded, modVersion(NATURES_AURA_MOD_ID));

            ClassLoader loader = SanctifiedLegacyCompat.class.getClassLoader();
            if (isBloodMagicModLoaded) {
                bloodMagicAdapter = probeBloodMagicAdapter(loader, modVersion(BLOOD_MAGIC_MOD_ID));
            }
            if (isLoaded) {
                covenantHudAdapter = probeCovenantHudAdapter(loader, modVersion(MOD_ID));
            }
            if (isLoaded && isNaturesAuraModLoaded) {
                naturesAuraAdapter = probeNaturesAuraAdapter(loader, modVersion(NATURES_AURA_MOD_ID));
            } else if (isLoaded) {
                warnProviderFailureOnce(NATURES_AURA_MOD_ID, "absent", "aura_drain",
                    "covenant_of_the_seven is loaded without naturesaura; Ars aura deduction is unavailable");
            }

            LPSourceMode lpMode = getLPSourceMode();
            if (lpMode == LPSourceMode.BLOOD_MAGIC_ONLY && !isBloodMagicAvailable()) {
                LOGGER.warn("  LP_SOURCE_MODE is BLOOD_MAGIC_ONLY but Blood Magic is unavailable!");
                LOGGER.warn("  Cursed Ring LP costs will refuse without charging health.");
            }

            LOGGER.info("Sanctified Legacy compatibility layer initialized successfully");
        } else {
            LOGGER.info("Sanctified Legacy compatibility skipped: covenant_of_the_seven={}, enigmaticlegacy={}",
                isLoaded, isEnigmaticLegacyLoaded);
        }

        initialized = true;
    }

    private static String modVersion(String modId) {
        try {
            return ModList.get().getModContainerById(modId)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("absent");
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private static void warnProviderFailureOnce(String provider, String version, String capability, String detail) {
        String key = provider + "|" + version + "|" + capability;
        if (WARNED_ADAPTER_FAILURES.add(key)) {
            LOGGER.warn("[ANS] Optional provider '{}' (version {}) failed capability '{}': {}",
                provider, version, capability, detail);
        }
    }

    /**
     * Probe Blood Magic's Soul Network API without initializing classes, verify method shapes,
     * and return an immutable adapter ONLY when all required handles match. Catches both
     * reflective failures and {@link LinkageError}.
     */
    public static BloodMagicAdapter probeBloodMagicAdapter(ClassLoader loader, String version) {
        try {
            Class<?> networkHelper = Class.forName("wayoftime.bloodmagic.util.helper.NetworkHelper", false, loader);
            Class<?> soulNetwork = Class.forName("wayoftime.bloodmagic.core.data.SoulNetwork", false, loader);
            java.lang.reflect.Method getNet = tryGetStatic(networkHelper, "getSoulNetwork", java.util.UUID.class);
            java.lang.reflect.Method getEssence = tryGetInstance(soulNetwork, "getCurrentEssence");
            java.lang.reflect.Method setEssence = tryGetInstance(soulNetwork, "setCurrentEssence", int.class);
            java.lang.reflect.Method syphon = tryGetInstance(soulNetwork, "syphon", int.class);

            if (getNet == null || !soulNetwork.isAssignableFrom(getNet.getReturnType())) {
                warnProviderFailureOnce(BLOOD_MAGIC_MOD_ID, version, "soul_network.lookup",
                    "missing or incompatible static NetworkHelper.getSoulNetwork(UUID)");
                return null;
            }
            if (getEssence == null || !isIntegralReturn(getEssence.getReturnType())) {
                warnProviderFailureOnce(BLOOD_MAGIC_MOD_ID, version, "soul_network.read",
                    "missing or incompatible SoulNetwork.getCurrentEssence()");
                return null;
            }
            if (setEssence == null) {
                warnProviderFailureOnce(BLOOD_MAGIC_MOD_ID, version, "soul_network.credit",
                    "missing SoulNetwork.setCurrentEssence(int)");
                return null;
            }
            if (syphon == null || !isIntegralReturn(syphon.getReturnType())) {
                warnProviderFailureOnce(BLOOD_MAGIC_MOD_ID, version, "soul_network.syphon",
                    "missing or incompatible SoulNetwork.syphon(int)");
                return null;
            }
            LOGGER.info("  [OK] Blood Magic Soul Network adapter verified (version {})", version);
            return new BloodMagicAdapter(getNet, getEssence, setEssence, syphon);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            warnProviderFailureOnce(BLOOD_MAGIC_MOD_ID, version, "soul_network.init",
                failure.getClass().getSimpleName() + ": " + failure.getMessage());
            return null;
        }
    }

    /**
     * Probe Nature's Aura's {@code IAuraChunk} API without initializing classes, verify all six
     * required reserve-and-release method shapes, and publish an immutable adapter only on full match.
     */
    public static NaturesAuraAdapter probeNaturesAuraAdapter(ClassLoader loader, String version) {
        try {
            Class<?> chunkCls = Class.forName("de.ellpeck.naturesaura.api.aura.chunk.IAuraChunk", false, loader);
            Class<?> levelCls = net.minecraft.world.level.Level.class;
            Class<?> posCls = net.minecraft.core.BlockPos.class;

            java.lang.reflect.Method getChunk = tryGetStatic(chunkCls, "getAuraChunk", levelCls, posCls);
            java.lang.reflect.Method highestSpot = tryGetStatic(chunkCls, "getHighestSpot", levelCls, posCls, int.class, posCls);
            java.lang.reflect.Method triangulate = tryGetStatic(chunkCls, "triangulateAuraInArea", levelCls, posCls, int.class);
            java.lang.reflect.Method drain = tryGetInstance(chunkCls, "drainAura", posCls, int.class);
            java.lang.reflect.Method store = tryGetInstance(chunkCls, "storeAura", posCls, int.class);
            java.lang.reflect.Method drainSpot = tryGetInstance(chunkCls, "getDrainSpot", posCls);

            if (getChunk == null || !chunkCls.isAssignableFrom(getChunk.getReturnType())
                || highestSpot == null || !posCls.isAssignableFrom(highestSpot.getReturnType())
                || triangulate == null || !isIntegralReturn(triangulate.getReturnType())
                || drain == null || !isIntegralReturn(drain.getReturnType())
                || store == null || !isIntegralReturn(store.getReturnType())
                || drainSpot == null || !isIntegralReturn(drainSpot.getReturnType())) {
                warnProviderFailureOnce(NATURES_AURA_MOD_ID, version, "aura_chunk.api",
                    "incomplete IAuraChunk method signatures (getChunk=" + (getChunk != null)
                        + ", highestSpot=" + (highestSpot != null)
                        + ", triangulate=" + (triangulate != null)
                        + ", drain=" + (drain != null)
                        + ", store=" + (store != null)
                        + ", drainSpot=" + (drainSpot != null) + ")");
                return null;
            }
            LOGGER.info("  [OK] Nature's Aura IAuraChunk adapter verified (version {})", version);
            return new NaturesAuraAdapter(getChunk, highestSpot, triangulate, drain, store, drainSpot);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            warnProviderFailureOnce(NATURES_AURA_MOD_ID, version, "aura_chunk.init",
                failure.getClass().getSimpleName() + ": " + failure.getMessage());
            return null;
        }
    }

    /** Probe Covenant's client-only HUD aura accessor behind an explicit physical-client gate. */
    public static CovenantHudAdapter probeCovenantHudAdapter(ClassLoader loader, String version) {
        return probeCovenantHudAdapter(loader, version, FMLEnvironment.dist == Dist.CLIENT);
    }

    static CovenantHudAdapter probeCovenantHudAdapter(ClassLoader loader, String version, boolean physicalClient) {
        if (!physicalClient) {
            return null;
        }
        try {
            Class<?> crd = Class.forName(
                "net.llenzzz.covenant_of_the_seven.client.ClientResourceData", false, loader);
            java.lang.reflect.Method getAura = tryGetStatic(crd, "getCurrentAura");
            if (getAura == null || !isIntegralReturn(getAura.getReturnType())) {
                warnProviderFailureOnce(MOD_ID, version, "client_hud_aura",
                    "missing or incompatible ClientResourceData.getCurrentAura()");
                return null;
            }
            LOGGER.info("  [OK] Covenant client HUD aura adapter verified (version {})", version);
            return new CovenantHudAdapter(getAura);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            warnProviderFailureOnce(MOD_ID, version, "client_hud_aura",
                failure.getClass().getSimpleName() + ": " + failure.getMessage());
            return null;
        }
    }

    static void setBloodMagicAdapterForTesting(BloodMagicAdapter adapter) {
        bloodMagicAdapter = adapter;
    }

    static int warnedAdapterFailureCountForTesting() {
        return WARNED_ADAPTER_FAILURES.size();
    }

    static void clearWarnedAdapterFailuresForTesting() {
        WARNED_ADAPTER_FAILURES.clear();
    }

    private static boolean isIntegralReturn(Class<?> type) {
        return type == int.class || type == Integer.class || type == long.class || type == Long.class
            || Number.class.isAssignableFrom(type);
    }

    /** True when the Blood Magic mod ID is present (even if its adapter failed verification). */
    public static boolean isBloodMagicModLoaded() {
        return isBloodMagicModLoaded;
    }

    /** True when the Nature's Aura mod ID is present (even if its adapter failed verification). */
    public static boolean isNaturesAuraModLoaded() {
        return isNaturesAuraModLoaded;
    }

    /** Check if Blood Magic's immutable Soul Network adapter verified cleanly. */
    public static boolean isBloodMagicAvailable() {
        return bloodMagicAdapter != null;
    }

    /** Resolve a player's Blood Magic LP for transactions; throws when the provider is unavailable. */
    public static int transactionBloodMagicLP(UUID playerId) {
        BloodMagicAdapter adapter = bloodMagicAdapter;
        if (adapter == null || playerId == null) {
            throw new IllegalStateException("Blood Magic provider unavailable");
        }
        try {
            Object network = adapter.getSoulNetwork().invoke(null, playerId);
            if (network == null) {
                throw new IllegalStateException("Blood Magic Soul Network is null for " + playerId);
            }
            Object essence = adapter.getCurrentEssence().invoke(network);
            if (!(essence instanceof Number number)) {
                throw new IllegalStateException("Unexpected Blood Magic essence response");
            }
            return number.intValue();
        } catch (ReflectiveOperationException | LinkageError error) {
            throw new IllegalStateException("Failed to read Blood Magic LP", error);
        }
    }

    /** Syphon Blood Magic LP by UUID for transactions; throws when the provider fails (unknown debit). */
    public static int transactionDebitBloodMagicLP(UUID playerId, int amount) {
        if (amount <= 0) {
            return 0;
        }
        BloodMagicAdapter adapter = bloodMagicAdapter;
        if (adapter == null || playerId == null) {
            throw new IllegalStateException("Blood Magic provider unavailable");
        }
        int before = transactionBloodMagicLP(playerId);
        int want = Math.min(amount, Math.max(0, before));
        if (want <= 0) {
            return 0;
        }
        try {
            Object network = adapter.getSoulNetwork().invoke(null, playerId);
            if (network == null) {
                throw new IllegalStateException("Blood Magic Soul Network is null for " + playerId);
            }
            adapter.syphon().invoke(network, want);
            int after = transactionBloodMagicLP(playerId);
            return Math.max(0, before - after);
        } catch (ReflectiveOperationException | LinkageError error) {
            throw new IllegalStateException("Failed to syphon Blood Magic LP", error);
        }
    }

    /** Credit Blood Magic LP by UUID for transaction refunds; works even when the player is offline. */
    public static int transactionCreditBloodMagicLP(UUID playerId, int amount) {
        if (amount <= 0) {
            return 0;
        }
        BloodMagicAdapter adapter = bloodMagicAdapter;
        if (adapter == null || playerId == null) {
            throw new IllegalStateException("Blood Magic provider unavailable");
        }
        int before = transactionBloodMagicLP(playerId);
        try {
            Object network = adapter.getSoulNetwork().invoke(null, playerId);
            if (network == null) {
                throw new IllegalStateException("Blood Magic Soul Network is null for " + playerId);
            }
            int target = (int) Math.min(Integer.MAX_VALUE, (long) before + amount);
            adapter.setCurrentEssence().invoke(network, target);
            int after = transactionBloodMagicLP(playerId);
            return Math.max(0, after - before);
        } catch (ReflectiveOperationException | LinkageError error) {
            throw new IllegalStateException("Failed to credit Blood Magic LP", error);
        }
    }

    /** Return a reservation to the same Soul Network; never substitute health for LP. */
    public static int creditBloodMagicLP(Player player, int amount) {
        if (!isBloodMagicAvailable() || player == null || amount <= 0) return 0;
        try {
            return transactionCreditBloodMagicLP(player.getUUID(), amount);
        } catch (RuntimeException error) {
            LOGGER.error("Could not release the Blood Magic LP reservation", error);
            return 0;
        }
    }

    private static java.lang.reflect.Method tryGetStatic(Class<?> owner, String name, Class<?>... params) {
        try {
            java.lang.reflect.Method m = owner.getMethod(name, params);
            return java.lang.reflect.Modifier.isStatic(m.getModifiers()) ? m : null;
        } catch (NoSuchMethodException | LinkageError e) {
            return null;
        }
    }

    private static java.lang.reflect.Method tryGetInstance(Class<?> owner, String name, Class<?>... params) {
        try {
            java.lang.reflect.Method m = owner.getMethod(name, params);
            return !java.lang.reflect.Modifier.isStatic(m.getModifiers()) ? m : null;
        } catch (NoSuchMethodException | LinkageError e) {
            return null;
        }
    }

    /** Audit D2: log the first degraded aura decision per session so fail-open free casts aren't invisible. */
    private static final java.util.concurrent.atomic.AtomicBoolean loggedAuraDegraded =
        new java.util.concurrent.atomic.AtomicBoolean(false);

    /**
     * Audit D2: the answer {@link #hasEnoughCovenantAura} gives when the reflection
     * bridge is unavailable. {@code aura_failure_mode = "open"} (default) allows the
     * cast — availability over economy, casts are effectively free while degraded;
     * {@code "closed"} blocks Virtue Ring casts until the bridge works again. The
     * first degraded decision per session logs at WARN so pack makers can see it.
     */
    private static boolean degradedAuraAnswer(String reason) {
        boolean failOpen = true;
        try {
            failOpen = !"closed".equalsIgnoreCase(com.otectus.arsnspells.config.AnsConfig.AURA_FAILURE_MODE.get());
        } catch (Exception ignored) {
            // Config not loaded yet — keep the historical fail-open default.
        }
        if (loggedAuraDegraded.compareAndSet(false, true)) {
            LOGGER.warn("[ANS] Covenant aura bridge is degraded ({}); aura_failure_mode={} so Virtue Ring "
                    + "casts are {} until the bridge works again (further occurrences logged at debug)",
                reason, failOpen ? "open" : "closed", failOpen ? "FREE (no aura check)" : "BLOCKED");
        } else {
            LOGGER.debug("[ANS] Covenant aura bridge degraded ({}), fail-{}", reason, failOpen ? "open" : "closed");
        }
        return failOpen;
    }

    /**
     * Return true if the player has at least {@code cost} Covenant aura.
     *
     * <p>Degraded behaviour: when reflection didn't resolve, the answer comes from
     * {@code aura_failure_mode} via {@link #degradedAuraAnswer} — {@code "open"}
     * (default) allows the cast so it isn't blocked on an internal failure of ours;
     * {@code "closed"} blocks it. When open, the companion
     * {@link #consumeCovenantAura(Player, int)} returns false (no payment),
     * which is visible because the green HUD doesn't move.
     */
    public static boolean hasEnoughCovenantAura(Player player, int cost) {
        if (player == null || cost <= 0) return true;
        NaturesAuraAdapter adapter = naturesAuraAdapter;
        try {
            if (player instanceof net.minecraft.server.level.ServerPlayer && adapter != null) {
                Object v = adapter.triangulateAuraInArea().invoke(null,
                    player.level(), player.blockPosition(), COVENANT_AURA_RADIUS);
                if (v instanceof Number) {
                    return ((Number) v).intValue() >= cost;
                }
            }
        } catch (Throwable t) {
            LOGGER.debug("hasEnoughCovenantAura: triangulate failed", t);
        }
        return degradedAuraAnswer(adapter != null
            ? "Nature's Aura triangulate produced no value"
            : "Nature's Aura adapter unavailable");
    }

    public static boolean consumeCovenantAura(Player player, int cost) {
        if (player == null || cost <= 0) return false;
        if (!(player instanceof net.minecraft.server.level.ServerPlayer)) return false;
        NaturesAuraAdapter adapter = naturesAuraAdapter;
        if (adapter == null) {
            return false;
        }
        try {
            net.minecraft.world.level.Level level = player.level();
            net.minecraft.core.BlockPos playerPos = player.blockPosition();
            Object highest = adapter.getHighestSpot().invoke(
                null, level, playerPos, COVENANT_AURA_RADIUS, playerPos);
            if (!(highest instanceof net.minecraft.core.BlockPos spot)) return false;
            Object chunkObj = adapter.getAuraChunk().invoke(null, level, spot);
            if (chunkObj == null) return false;
            Object drainedObj = adapter.drainAura().invoke(chunkObj, spot, cost);
            if (drainedObj instanceof Number) {
                int drained = ((Number) drainedObj).intValue();
                if (drained > 0) {
                    LOGGER.debug("Drained {} aura from chunk spot {} for {} (requested {})",
                        drained, spot, player.getName().getString(), cost);
                    return true;
                }
            }
        } catch (Throwable t) {
            LOGGER.error("consumeCovenantAura: IAuraChunk drain failed", t);
        }
        return false;
    }

    public static int getCovenantAura(Player player) {
        try {
            NaturesAuraAdapter aura = naturesAuraAdapter;
            if (player instanceof net.minecraft.server.level.ServerPlayer && aura != null) {
                Object v = aura.triangulateAuraInArea().invoke(null,
                    player.level(), player.blockPosition(), COVENANT_AURA_RADIUS);
                if (v instanceof Number) return ((Number) v).intValue();
            }
            CovenantHudAdapter hud = covenantHudAdapter;
            if (hud != null) {
                Object v = hud.getCurrentAura().invoke(null);
                if (v instanceof Number) return ((Number) v).intValue();
            }
        } catch (Throwable t) {
            LOGGER.debug("getCovenantAura reflection failed", t);
        }
        return 0;
    }

    // ------------------------------------------------------------------
    // V24: amount-returning primitives.
    //
    // consumeLP / consumeCovenantAura answer a boolean, and both of them answer "true" for a
    // move smaller than the one asked for - consumeCovenantAura returns true for any drain
    // above zero, and the health fallback can only ever take what is there. A caller that
    // then refunds, or charges a second leg against, the amount it *requested* is moving
    // resources that were never moved. These report what actually happened, which is what
    // ResourceAccess is specified to return and what lets a reservation be released for
    // exactly what it took.
    // ------------------------------------------------------------------

    /**
     * Take up to {@code lpCost} LP, and report how much was actually taken.
     *
     * @return the LP actually removed, between 0 and {@code lpCost}
     */
    public static int debitLP(Player player, int lpCost) {
        if (player == null || lpCost <= 0) {
            return 0;
        }
        LPSourceMode mode = getLPSourceMode();

        if (mode == LPSourceMode.BLOOD_MAGIC_PRIORITY || mode == LPSourceMode.BLOOD_MAGIC_ONLY) {
            if (isBloodMagicAvailable()) {
                int before;
                try {
                    before = transactionBloodMagicLP(player.getUUID());
                } catch (RuntimeException unknownRead) {
                    // ANS-14: never fall back to health on an uncertain Blood Magic read/debit.
                    LOGGER.warn("Blood Magic LP read failed during debitLP; refusing without health fallback", unknownRead);
                    return 0;
                }
                if (before > 0) {
                    int want = Math.min(lpCost, before);
                    try {
                        return transactionDebitBloodMagicLP(player.getUUID(), want);
                    } catch (RuntimeException unknownDebit) {
                        LOGGER.warn("Blood Magic LP debit status unknown; refusing without retrying against health", unknownDebit);
                        return 0;
                    }
                }
                if (mode == LPSourceMode.BLOOD_MAGIC_ONLY) {
                    return 0;
                }
            } else if (mode == LPSourceMode.BLOOD_MAGIC_ONLY) {
                return 0;
            }
        }

        // Health fallback. The 1 HP buffer is a floor, not a rounding: whatever sits above it
        // is all that can honestly be taken.
        float healthCost = lpCost / 10.0f;
        float currentHealth = player.getHealth();
        float spendable = Math.max(0.0f, currentHealth - 1.0f);
        float taken = Math.min(healthCost, spendable);
        if (taken <= 0.0f) {
            return 0;
        }
        player.setHealth(Math.max(1.0f, currentHealth - taken));
        return Math.round(taken * 10.0f);
    }

    /**
     * Give back up to {@code lpAmount} LP, and report how much actually landed.
     *
     * <p>Blood Magic exposes no "add to soul network" on the reflection surface this class
     * resolves, so a refund goes back the way the health fallback took it. When neither route
     * is open the answer is 0, which the caller must treat as an unresolved release rather
     * than a completed one.
     */
    public static int creditLP(Player player, int lpAmount) {
        if (player == null || lpAmount <= 0) {
            return 0;
        }
        float healthGain = lpAmount / 10.0f;
        float before = player.getHealth();
        float after = Math.min(player.getMaxHealth(), before + healthGain);
        if (after <= before) {
            return 0;
        }
        player.setHealth(after);
        return Math.round((after - before) * 10.0f);
    }

    /**
     * Drain up to {@code cost} aura from the world around the player, and report how much came
     * out. {@code IAuraChunk.drainAura} already returns the amount actually drained; the
     * boolean wrapper threw that number away, which is exactly how a partial drain became an
     * apparent success.
     */
    public static int debitCovenantAura(Player player, int cost) {
        if (player == null || cost <= 0) {
            return 0;
        }
        if (!(player instanceof net.minecraft.server.level.ServerPlayer)) {
            return 0;
        }
        NaturesAuraAdapter adapter = naturesAuraAdapter;
        if (adapter == null) {
            return 0;
        }
        try {
            net.minecraft.world.level.Level level = player.level();
            net.minecraft.core.BlockPos playerPos = player.blockPosition();
            Object highest = adapter.getHighestSpot().invoke(
                null, level, playerPos, COVENANT_AURA_RADIUS, playerPos);
            if (!(highest instanceof net.minecraft.core.BlockPos spot)) {
                return 0;
            }
            Object chunkObj = adapter.getAuraChunk().invoke(null, level, spot);
            if (chunkObj == null) {
                return 0;
            }
            Object drainedObj = adapter.drainAura().invoke(chunkObj, spot, cost);
            if (drainedObj instanceof Number drained) {
                return Math.max(0, Math.min(cost, drained.intValue()));
            }
        } catch (Throwable t) {
            LOGGER.error("debitCovenantAura: IAuraChunk drain failed", t);
        }
        return 0;
    }

    public static int creditCovenantAura(Player player, int amount) {
        if (player == null || amount <= 0) {
            return 0;
        }
        if (!(player instanceof net.minecraft.server.level.ServerPlayer)) {
            return 0;
        }
        NaturesAuraAdapter adapter = naturesAuraAdapter;
        if (adapter == null) {
            return 0;
        }
        try {
            net.minecraft.world.level.Level level = player.level();
            net.minecraft.core.BlockPos playerPos = player.blockPosition();
            Object highest = adapter.getHighestSpot().invoke(
                null, level, playerPos, COVENANT_AURA_RADIUS, playerPos);
            if (!(highest instanceof net.minecraft.core.BlockPos spot)) {
                return 0;
            }
            Object chunkObj = adapter.getAuraChunk().invoke(null, level, spot);
            if (chunkObj == null) {
                return 0;
            }
            Object storedObj = adapter.storeAura().invoke(chunkObj, spot, amount);
            if (storedObj instanceof Number stored) {
                return Math.max(0, Math.min(amount, stored.intValue()));
            }
        } catch (Throwable t) {
            LOGGER.error("creditCovenantAura: IAuraChunk store failed", t);
        }
        return 0;
    }

    /** Value-only receipt fixing the world key and exact spot without retaining chunk references. */
    public record AuraReceipt(ResourceKey<Level> dimension, BlockPos spot, int amount) {}

    public static BlockPos findHighestAuraSpot(Player player) {
        NaturesAuraAdapter adapter = naturesAuraAdapter;
        if (!(player instanceof net.minecraft.server.level.ServerPlayer) || adapter == null) {
            return null;
        }
        try {
            BlockPos pos = player.blockPosition();
            Object highest = adapter.getHighestSpot().invoke(null, player.level(), pos, COVENANT_AURA_RADIUS, pos);
            if (highest instanceof BlockPos spot && player.level().isLoaded(spot)) {
                return spot.immutable();
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.error("Could not resolve highest aura spot", error);
        }
        return null;
    }

    public static boolean isAuraSpotLoaded(MinecraftServer server, AuraReceipt receipt) {
        if (server == null || receipt == null) {
            return false;
        }
        ServerLevel level = server.getLevel(receipt.dimension());
        return level != null && level.isLoaded(receipt.spot());
    }

    public static double getAuraAtSpot(MinecraftServer server, ResourceKey<Level> dimension, BlockPos spot) {
        NaturesAuraAdapter adapter = naturesAuraAdapter;
        if (server == null || dimension == null || spot == null || adapter == null) {
            throw new IllegalStateException("Original aura source unavailable");
        }
        ServerLevel level = server.getLevel(dimension);
        if (level == null || !level.isLoaded(spot)) {
            throw new IllegalStateException("Original aura chunk is not loaded");
        }
        try {
            Object chunk = adapter.getAuraChunk().invoke(null, level, spot);
            if (chunk == null) {
                throw new IllegalStateException("Original aura chunk missing");
            }
            Object raw = adapter.getDrainSpot().invoke(chunk, spot);
            if (!(raw instanceof Number delta)) {
                throw new IllegalStateException("Unexpected aura spot response");
            }
            return (double) Integer.MAX_VALUE + delta.longValue();
        } catch (ReflectiveOperationException | LinkageError error) {
            throw new IllegalStateException("Could not read original aura spot", error);
        }
    }

    public static AuraReceipt reserveCovenantAura(Player player, int amount) {
        NaturesAuraAdapter adapter = naturesAuraAdapter;
        if (!(player instanceof net.minecraft.server.level.ServerPlayer) || amount <= 0 || adapter == null) return null;
        try {
            BlockPos spot = findHighestAuraSpot(player);
            if (spot == null) return null;
            Object chunk = adapter.getAuraChunk().invoke(null, player.level(), spot);
            if (chunk == null) return null;
            Object result = adapter.drainAura().invoke(chunk, spot, amount);
            return result instanceof Number moved
                ? new AuraReceipt(player.level().dimension(), spot, Math.max(0, moved.intValue()))
                : null;
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.error("Could not reserve aura at its native source", error);
            throw new IllegalStateException("Aura debit status unknown", error);
        }
    }

    public static int releaseCovenantAura(MinecraftServer server, AuraReceipt receipt, int amount) {
        NaturesAuraAdapter adapter = naturesAuraAdapter;
        if (server == null || receipt == null || amount <= 0 || adapter == null) return 0;
        ServerLevel level = server.getLevel(receipt.dimension());
        if (level == null || !level.isLoaded(receipt.spot())) return 0;
        try {
            Object chunk = adapter.getAuraChunk().invoke(null, level, receipt.spot());
            if (chunk == null) return 0;
            Object result = adapter.storeAura().invoke(chunk, receipt.spot(), Math.min(amount, receipt.amount()));
            return result instanceof Number moved ? Math.max(0, moved.intValue()) : 0;
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.error("Could not release aura to its original native source", error);
            return 0;
        }
    }

    /** Whether the aura bridge resolved every method a reserve-and-release cycle needs. */
    public static boolean isAuraBridgeComplete() {
        return naturesAuraAdapter != null;
    }

    /** Whether Covenant of the Seven itself is installed, as opposed to Enigmatic Legacy. */
    public static boolean isCovenantLoaded() {
        return isLoaded;
    }

    /**
     * Check if Sanctified Legacy or Enigmatic Legacy is loaded.
     * Note: We only need one of these mods for the Cursed Ring to work.
     */
    public static boolean isAvailable() {
        return (isLoaded || isEnigmaticLegacyLoaded) && initialized;
    }
    
    /**
     * Check if the player is wearing the Cursed Ring (and not the Virtue Ring).
     * When wearing both rings, they cancel out and normal mana is used.
     * The Cursed Ring is from Enigmatic Legacy mod.
     */
    public static boolean isWearingCursedRing(Player player) {
        if (!isEnigmaticLegacyLoaded && !isLoaded) {
            return false;
        }
        CurioState state = getState(player);
        // Cursed Ring only active if wearing it WITHOUT Virtue Ring
        return state.cursedRing && !state.virtueRing;
    }

    /**
     * Check if the player is wearing the Virtue Ring (and not the Cursed Ring).
     * The Virtue Ring is from Covenant of the Seven mod.
     */
    public static boolean isWearingVirtueRing(Player player) {
        if (!isLoaded) {
            return false;
        }
        CurioState state = getState(player);
        // Virtue Ring only active if wearing it WITHOUT Cursed Ring
        return state.virtueRing && !state.cursedRing;
    }

    /**
     * True when the Cursed Ring's LP-for-mana path should actually be applied to
     * {@code player}: Covenant present, {@code enable_lp_system} on, and the ring worn.
     *
     * <p>Use this rather than {@link #isWearingCursedRing(Player)} at any site that
     * <em>suppresses</em> a normal resource cost. The two are not interchangeable — the ring
     * being worn says nothing about whether the server owner enabled the path — and mixing
     * them is how a cost gets waived with nothing charged in its place.
     */
    public static boolean isCursedRingCostPathActive(Player player) {
        return isAvailable()
            && AnsConfig.ENABLE_LP_SYSTEM.get()
            && isWearingCursedRing(player);
    }

    /**
     * True when the Virtue Ring's aura-for-mana path should actually be applied to
     * {@code player}: Covenant present, {@code enable_virtue_aura_system} on, and the ring worn.
     *
     * <p>This exists because the toggle was honoured by {@code VirtueRingHandler} (which
     * <em>consumes</em> aura) but not by the mixin that <em>cancels</em> mana. With the toggle
     * off, nothing took aura and nothing took mana, so Ars spells were free — the opposite of
     * the documented "use normal mana instead of Covenant aura".
     */
    public static boolean isVirtueAuraCostPathActive(Player player) {
        return isAvailable()
            && AnsConfig.ENABLE_VIRTUE_AURA_SYSTEM.get()
            && isWearingVirtueRing(player);
    }

    private static final ResourceLocation COVENANT_VIRTUE_RING = new ResourceLocation(MOD_ID, "virtue_ring");
    private static final ResourceLocation ENIGMATIC_CURSED_RING = new ResourceLocation(ENIGMATIC_LEGACY_MOD_ID, "cursed_ring");

    /**
     * Whether Covenant of the Seven's own Virtue Ring handler will take aura for {@code player}'s
     * next Iron's pre-cast (audit ANS-001), read from the worn curios now rather than the cache.
     *
     * <p>Mirrors the pinned Covenant 2.2.6-hotfix {@code ISSSpellEvents.virtueRingCastingEvent}: a
     * server player wearing Covenant's registered {@code virtue_ring} item and not Enigmatic Legacy's
     * {@code cursed_ring}; plus ANS's own {@code enable_virtue_aura_system}, without which
     * {@code MixinCovenantSpellEvents} suppresses that handler. Membership of
     * {@code #ars_n_spells:virtue_rings} is deliberately not enough: Covenant checks its own item.
     */
    public static boolean isCovenantNativeVirtueEligible(Player player) {
        if (!isLoaded || !(player instanceof net.minecraft.server.level.ServerPlayer) || !AnsConfig.ENABLE_VIRTUE_AURA_SYSTEM.get()) {
            return false;
        }
        net.minecraft.world.item.Item virtue = ForgeRegistries.ITEMS.getValue(COVENANT_VIRTUE_RING);
        if (virtue == null || virtue == net.minecraft.world.item.Items.AIR) return false;
        net.minecraft.world.item.Item cursed = ForgeRegistries.ITEMS.getValue(ENIGMATIC_CURSED_RING);
        boolean[] worn = {false, false};
        try {
            CuriosUtil.getAllWornItems(player).ifPresent(handler -> {
                for (int i = 0; i < handler.getSlots(); i++) {
                    ItemStack stack = handler.getStackInSlot(i);
                    if (stack.isEmpty()) continue;
                    if (stack.is(virtue)) worn[0] = true;
                    if (cursed != null && cursed != net.minecraft.world.item.Items.AIR && stack.is(cursed)) worn[1] = true;
                }
            });
        } catch (RuntimeException unreadable) {
            return false;
        }
        return worn[0] && !worn[1];
    }

    /**
     * True when either ring's cost path is active, i.e. ANS (not Ars) owns this cast's
     * resource accounting.
     */
    public static boolean isAnyRingCostPathActive(Player player) {
        return isCursedRingCostPathActive(player) || isVirtueAuraCostPathActive(player);
    }

    /**
     * Check if the player has both the Cursed Ring and Virtue Ring equipped (conflict state).
     * Covenant of the Seven ships both rings, so either source mod is sufficient — the previous
     * AND-gate silently dropped the conflict notification on C7-only setups.
     */
    public static boolean hasBothRings(Player player) {
        if (!isLoaded && !isEnigmaticLegacyLoaded) return false;
        CurioState state = getState(player);
        return state.cursedRing && state.virtueRing;
    }

    /**
     * Scan curio inventory once and cache ring/blasphemy presence for {@value #CURIO_CACHE_TTL_TICKS}
     * ticks. Called by all ring/blasphemy checks; scans are deduplicated within the TTL window.
     */
    private static CurioState getState(Player player) {
        if (player == null) {
            return EMPTY_STATE;
        }
        // ANS-HIGH-011: server-global gameTime (monotonic per world) instead of the
        // per-player tickCount, for consistency with the ring handlers. The cache's
        // now >= cachedAt guard still cheaply rejects any non-monotonic edge (e.g. /time set).
        long now = player.level().getGameTime();
        return CURIO_STATE_CACHE.get(player.level().isClientSide(), player.getUUID(), player, now, tick -> scanCurios(player, tick));
    }

    /**
     * Re-read {@code player}'s worn rings now, replacing the cached state for its side. For decisions
     * that move a resource (route admission and execution), which must not act on a TTL result.
     */
    public static void freshState(Player player) {
        if (player == null || (!isLoaded && !isEnigmaticLegacyLoaded)) return;
        long now = player.level().getGameTime();
        CURIO_STATE_CACHE.refresh(player.level().isClientSide(), player.getUUID(), player, now, tick -> scanCurios(player, tick));
    }

    /**
     * Single-pass scan of the player's curio inventory. Populates ring presence and
     * collects every equipped Blasphemy curio ID in one traversal.
     */
    private static CurioState scanCurios(Player player, long tick) {
        boolean[] cursed = {false};
        boolean[] virtue = {false};
        Set<String> schools = new HashSet<>();
        @SuppressWarnings("unchecked")
        Set<ResourceLocation>[] blasphemiesRef = new Set[]{null};
        try {
            CuriosUtil.getAllWornItems(player).ifPresent(handler -> {
                for (int i = 0; i < handler.getSlots(); i++) {
                    ItemStack stack = handler.getStackInSlot(i);
                    if (stack.isEmpty()) continue;
                    // Audit F-1: tag-driven membership (datapack-extensible).
                    if (stack.is(com.otectus.arsnspells.registry.ModTags.CURSED_RINGS)) {
                        cursed[0] = true;
                    } else if (stack.is(com.otectus.arsnspells.registry.ModTags.VIRTUE_RINGS)) {
                        virtue[0] = true;
                    } else if (stack.is(com.otectus.arsnspells.registry.ModTags.BLASPHEMY_CURIOS)) {
                        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
                        if (itemId == null) continue;
                        if (blasphemiesRef[0] == null) blasphemiesRef[0] = new HashSet<>(2);
                        blasphemiesRef[0].add(itemId);
                        for (String school : BlasphemySchools.SUPPORTED) {
                            if (stack.is(net.minecraft.tags.ItemTags.create(new ResourceLocation(
                                    "ars_n_spells", "blasphemy/" + school)))) schools.add(school);
                        }
                    }
                }
            });
        } catch (Exception e) {
            LOGGER.error("Failed to scan curios for {}", player.getName().getString(), e);
        }
        Set<ResourceLocation> blasphemies = blasphemiesRef[0];
        return new CurioState(cursed[0], virtue[0],
            blasphemies == null ? Collections.emptySet() : Collections.unmodifiableSet(blasphemies),
            Set.copyOf(schools), tick);
    }

    /** Evict a player's cached curio state on both sides (tests and callers that hold only a UUID). */
    public static void clearCacheFor(UUID playerId) {
        CURIO_STATE_CACHE.removeBoth(playerId);
    }

    /** Evict {@code player}'s cached curio state on its own logical side (an equipment change, a clone). */
    public static void invalidate(Player player) {
        if (player != null) CURIO_STATE_CACHE.remove(player.level().isClientSide(), player.getUUID());
    }

    /** Server logout: drop the server entry only; the integrated client clears its own on disconnect. */
    public static void clearServerEntry(UUID playerId) {
        CURIO_STATE_CACHE.remove(false, playerId);
    }

    /** Server stopping: an integrated-server JVM must not carry entries into the next world. */
    public static void clearServerCache() {
        CURIO_STATE_CACHE.clear(false);
    }

    /** Client connect or disconnect. */
    public static void clearClientCache() {
        CURIO_STATE_CACHE.clear(true);
    }

    /** The periodic sweep: keep server entries only for players still online. */
    public static void retainServerEntries(java.util.Collection<UUID> online) {
        CURIO_STATE_CACHE.retainServer(online);
    }

    /** Entries held for {@code clientSide}; diagnostics and tests. */
    public static int cachedEntries(boolean clientSide) {
        return CURIO_STATE_CACHE.size(clientSide);
    }

    /**
     * Calculate LP cost for an Ars Nouveau spell using configurable formula.
     * 
     * @param manaCost The base mana cost of the spell
     * @param spellPart The spell part (for tier info)
     * @return The LP cost
     */
    public static int calculateLPCost(int manaCost, AbstractSpellPart spellPart) {
        if (!isAvailable()) {
            return 0;
        }
        
        // Get base multiplier from config
        double baseMultiplier = com.otectus.arsnspells.config.AnsConfig.ARS_LP_BASE_MULTIPLIER.get();
        double baseLPCost = manaCost * baseMultiplier;
        
        // Get tier multiplier from config
        int tier = spellPart != null ? spellPart.getConfigTier().value : 1;
        double tierMultiplier;
        
        switch (tier) {
            case 1:
                tierMultiplier = com.otectus.arsnspells.config.AnsConfig.ARS_LP_TIER1_MULTIPLIER.get();
                break;
            case 2:
                tierMultiplier = com.otectus.arsnspells.config.AnsConfig.ARS_LP_TIER2_MULTIPLIER.get();
                break;
            case 3:
                tierMultiplier = com.otectus.arsnspells.config.AnsConfig.ARS_LP_TIER3_MULTIPLIER.get();
                break;
            default:
                tierMultiplier = 1.0;
                break;
        }
        
        int finalCost = (int) Math.round(baseLPCost * tierMultiplier);
        
        // Apply minimum cost from config
        int minimumCost = com.otectus.arsnspells.config.AnsConfig.ARS_LP_MINIMUM_COST.get();
        return Math.max(minimumCost, finalCost);
    }
    
    /**
     * Calculate LP cost for an Iron's Spellbooks spell using configurable formula.
     * 
     * @param manaCost The base mana cost of the spell
     * @param spellLevel The spell level
     * @param rarity The spell rarity (COMMON, UNCOMMON, RARE, EPIC, LEGENDARY)
     * @return The LP cost
     */
    public static int calculateIronsLPCost(int manaCost, int spellLevel, String rarity) {
        if (!isAvailable()) {
            return 0;
        }
        
        // Get base multiplier from config
        double baseMultiplier = com.otectus.arsnspells.config.AnsConfig.IRONS_LP_BASE_MULTIPLIER.get();
        double baseLPCost = manaCost * baseMultiplier;
        
        // Apply level scaling
        double levelMultiplier = com.otectus.arsnspells.config.AnsConfig.IRONS_LP_PER_LEVEL_MULTIPLIER.get();
        double levelScaling = 1.0 + (spellLevel * levelMultiplier);
        baseLPCost *= levelScaling;
        
        // Apply rarity multiplier
        double rarityMultiplier = getRarityMultiplier(rarity);
        int finalCost = (int) Math.round(baseLPCost * rarityMultiplier);
        
        // Apply minimum cost from config
        int minimumCost = com.otectus.arsnspells.config.AnsConfig.IRONS_LP_MINIMUM_COST.get();
        return Math.max(minimumCost, finalCost);
    }
    
    /**
     * Get the rarity multiplier for Iron's Spellbooks spells.
     * 
     * @param rarity The spell rarity
     * @return The multiplier
     */
    private static double getRarityMultiplier(String rarity) {
        if (rarity == null) {
            return 1.0;
        }
        
        switch (rarity.toUpperCase(Locale.ROOT)) {
            case "COMMON":
                return com.otectus.arsnspells.config.AnsConfig.IRONS_LP_COMMON_MULTIPLIER.get();
            case "UNCOMMON":
                return com.otectus.arsnspells.config.AnsConfig.IRONS_LP_UNCOMMON_MULTIPLIER.get();
            case "RARE":
                return com.otectus.arsnspells.config.AnsConfig.IRONS_LP_RARE_MULTIPLIER.get();
            case "EPIC":
                return com.otectus.arsnspells.config.AnsConfig.IRONS_LP_EPIC_MULTIPLIER.get();
            case "LEGENDARY":
                return com.otectus.arsnspells.config.AnsConfig.IRONS_LP_LEGENDARY_MULTIPLIER.get();
            default:
                return 1.0;
        }
    }
    
    /**
     * Get the configured LP source mode.
     */
    public static LPSourceMode getLPSourceMode() {
        String mode = com.otectus.arsnspells.config.AnsConfig.LP_SOURCE_MODE.get();
        if (mode == null) {
            return LPSourceMode.BLOOD_MAGIC_PRIORITY;
        }
        try {
            return LPSourceMode.valueOf(mode.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return LPSourceMode.BLOOD_MAGIC_PRIORITY;
        }
    }

    /**
     * Check if player has enough LP for a spell.
     * Checks Blood Magic Soul Network first (if available and configured), then health.
     *
     * @param player The player
     * @param lpCost The LP cost
     * @return true if player has enough LP
     */
    public static boolean hasEnoughLP(Player player, int lpCost) {
        if (player == null) {
            return false;
        }
        if (lpCost <= 0) {
            // Non-positive costs would bypass health/LP checks — treat as unavailable
            // so callers don't silently "succeed" with a free cast.
            return false;
        }

        LPSourceMode mode = getLPSourceMode();

        // Try Blood Magic first if configured
        if (mode == LPSourceMode.BLOOD_MAGIC_PRIORITY || mode == LPSourceMode.BLOOD_MAGIC_ONLY) {
            if (isBloodMagicAvailable()) {
                int currentLP = getBloodMagicLP(player);
                if (currentLP >= lpCost) {
                    return true;
                }
                // If Blood Magic only mode and not enough LP, fail
                if (mode == LPSourceMode.BLOOD_MAGIC_ONLY) {
                    return false;
                }
                // Fall through to health check
            } else if (mode == LPSourceMode.BLOOD_MAGIC_ONLY) {
                LOGGER.warn("Blood Magic not available but LP_SOURCE_MODE is BLOOD_MAGIC_ONLY");
                return false;
            }
        }

        // Health-based check (fallback or HEALTH_ONLY mode)
        float healthCost = lpCost / 10.0f; // 100 LP = 10 health = 5 hearts
        float currentHealth = player.getHealth();
        return currentHealth > healthCost + 1.0f;
    }

    /**
     * Attempt to consume LP from the player.
     * Uses Blood Magic Soul Network first (if available and configured), then health.
     *
     * @param player The player
     * @param lpCost The LP cost
     * @return true if LP was successfully consumed, false otherwise
     */
    public static boolean consumeLP(Player player, int lpCost) {
        if (player == null) {
            LOGGER.warn("Cannot consume LP: player is null");
            return false;
        }
        if (lpCost <= 0) {
            LOGGER.warn("Refusing to consume non-positive LP cost: {}", lpCost);
            return false;
        }

        LPSourceMode mode = getLPSourceMode();

        // Try Blood Magic first if configured
        if (mode == LPSourceMode.BLOOD_MAGIC_PRIORITY || mode == LPSourceMode.BLOOD_MAGIC_ONLY) {
            if (isBloodMagicAvailable()) {
                int currentLP;
                try {
                    currentLP = transactionBloodMagicLP(player.getUUID());
                } catch (RuntimeException unknownRead) {
                    LOGGER.warn("Blood Magic LP read failed during consumeLP; refusing without health fallback", unknownRead);
                    return false;
                }
                LOGGER.debug("Attempting to consume {} LP from {}'s Soul Network (has {} LP)",
                    lpCost, player.getName().getString(), currentLP);

                if (currentLP >= lpCost) {
                    try {
                        int taken = transactionDebitBloodMagicLP(player.getUUID(), lpCost);
                        if (taken >= lpCost) {
                            LOGGER.debug("Successfully consumed {} LP from Soul Network", taken);
                            return true;
                        }
                        // Debit was attempted against Blood Magic and returned short: do not double-charge health.
                        if (taken > 0) {
                            creditBloodMagicLP(player, taken);
                        }
                        return false;
                    } catch (RuntimeException unknownDebit) {
                        // ANS-14: unknown debit status must NEVER retry against health, LP, aura, or mana.
                        LOGGER.warn("Blood Magic LP debit status unknown; refusing without falling back to health", unknownDebit);
                        return false;
                    }
                }

                // If Blood Magic only mode and insufficient LP, don't fall back to health.
                if (mode == LPSourceMode.BLOOD_MAGIC_ONLY) {
                    LOGGER.debug("Insufficient LP in Soul Network: need {} but only have {}", lpCost, currentLP);
                    return false;
                }

                LOGGER.debug("Insufficient Soul Network LP, falling back to health");
            } else if (mode == LPSourceMode.BLOOD_MAGIC_ONLY) {
                LOGGER.warn("Blood Magic not available but LP_SOURCE_MODE is BLOOD_MAGIC_ONLY");
                return false;
            }
        }

        // Health-based consumption (fallback or HEALTH_ONLY mode)
        float healthCost = lpCost / 10.0f; // 100 LP = 10 health = 5 hearts
        float currentHealth = player.getHealth();
        float maxHealth = player.getMaxHealth();

        LOGGER.debug("Attempting to consume {} LP ({} health) from {}'s health",
            lpCost, healthCost, player.getName().getString());
        LOGGER.debug("Current health: {}/{}", currentHealth, maxHealth);

        if (currentHealth <= healthCost + 1.0f) {
            LOGGER.debug("Insufficient health: need {} but only have {} (keeping 1 HP buffer)",
                healthCost, currentHealth);
            return false;
        }

        // Clamp to preserve the 1 HP buffer even under floating-point drift.
        float newHealth = Math.max(1.0f, currentHealth - healthCost);
        player.setHealth(newHealth);

        LOGGER.debug("Successfully consumed {} LP ({} health) - new health: {}",
            lpCost, healthCost, newHealth);

        return true;
    }

    /**
     * Apply a silent health loss without triggering damage events.
     * Used for LP penalties when spells are cancelled in safe mode.
     *
     * @param player The player
     * @param healthLoss The amount of health to subtract
     */
    public static void applySilentHealthLoss(Player player, float healthLoss) {
        if (player == null) {
            return;
        }
        if (player.level().isClientSide()) {
            return;
        }
        if (healthLoss <= 0.0f) {
            return;
        }
        float newHealth = Math.max(1.0f, player.getHealth() - healthLoss);
        player.setHealth(newHealth);
    }

    /**
     * Get player's current LP from Blood Magic Soul Network.
     */
    public static int getBloodMagicLP(Player player) {
        BloodMagicAdapter adapter = bloodMagicAdapter;
        if (adapter == null || player == null) {
            return 0;
        }
        try {
            Object soulNetwork = adapter.getSoulNetwork().invoke(null, player.getUUID());
            if (soulNetwork == null) {
                LOGGER.debug("Blood Magic Soul Network is null for {}", player.getName().getString());
                return 0;
            }
            Object essence = adapter.getCurrentEssence().invoke(soulNetwork);
            if (essence instanceof Number) {
                return ((Number) essence).intValue();
            }
        } catch (Throwable e) {
            LOGGER.error("Failed to get Blood Magic LP", e);
        }
        return 0;
    }

    public static boolean consumeBloodMagicLP(Player player, int amount) {
        BloodMagicAdapter adapter = bloodMagicAdapter;
        if (adapter == null || player == null || amount <= 0) {
            return false;
        }
        try {
            Object soulNetwork = adapter.getSoulNetwork().invoke(null, player.getUUID());
            if (soulNetwork == null) {
                LOGGER.debug("Blood Magic Soul Network is null for {}", player.getName().getString());
                return false;
            }
            Object result = adapter.syphon().invoke(soulNetwork, amount);
            if (result instanceof Number) {
                int syphoned = ((Number) result).intValue();
                return syphoned >= amount;
            }
        } catch (Throwable e) {
            LOGGER.error("Failed to consume Blood Magic LP", e);
        }
        return false;
    }

    /**
     * Check if the player has a Blasphemy curio that matches the spell school.
     * Blasphemy curios reduce LP costs by 85% for matching schools.
     *
     * @param player The player
     * @param schoolType The spell school (e.g., "fire", "ice", "lightning")
     * @return true if player has matching Blasphemy curio
     */
    public static boolean hasMatchingBlasphemy(Player player, String schoolType) {
        if (!isAvailable() || schoolType == null) {
            return false;
        }
        String school = BlasphemySchools.canonical(schoolType);
        return school != null && getState(player).schools.contains(school);
    }
    
    /**
     * Get the LP cost multiplier based on Blasphemy curios.
     * 
     * @param player The player
     * @param schoolType The spell school
     * @return 0.15 if has matching Blasphemy (85% discount), 1.0 otherwise
     */
    @Deprecated
    public static double getBlasphemyMultiplier(Player player, String schoolType) {
        return hasMatchingBlasphemy(player, schoolType) ? 0.15 : 1.0;
    }

    /**
     * Get the LP-specific Blasphemy multiplier using the configurable discount.
     * @return (1.0 - discount) if matching Blasphemy equipped, 1.0 otherwise
     */
    public static double getBlasphemyLPMultiplier(Player player, String schoolType) {
        return hasMatchingBlasphemy(player, schoolType)
            ? (1.0 - AnsConfig.BLASPHEMY_LP_DISCOUNT.get()) : 1.0;
    }

    // getBlasphemyAuraMultiplier removed alongside the parallel aura subsystem.
    // Covenant of the Seven applies its own Blasphemy-based aura discount natively.


    // ========================================
    // MANA DISCOUNT SUPPORT (Ring of Virtue & Blasphemy)
    // ========================================
    
    /**
     * Check if the player is wearing the Ring of the Seven Virtues.
     * This is the standalone check (doesn't care about Cursed Ring).
     *
     * @param player The player
     * @return true if wearing Ring of Virtue
     */
    public static boolean hasVirtueRing(Player player) {
        if (!isLoaded) {
            return false;
        }
        return getState(player).virtueRing;
    }
    
    /**
     * Check if the player has any Blasphemy curio equipped.
     *
     * @param player The player
     * @return true if wearing any Blasphemy curio
     */
    public static boolean hasAnyBlasphemy(Player player) {
        if (!isAvailable()) {
            return false;
        }
        return !getState(player).blasphemies.isEmpty();
    }

    /**
     * Check if the player has a specific Blasphemy curio type.
     *
     * @param player The player
     * @param blasphemyType The Blasphemy type (e.g., "fire_blasphemy")
     * @return true if wearing that specific Blasphemy
     */
    public static boolean hasBlasphemyType(Player player, String blasphemyType) {
        if (blasphemyType == null || !blasphemyType.endsWith("_blasphemy")) return false;
        return hasMatchingBlasphemy(player, blasphemyType.substring(0, blasphemyType.length() - "_blasphemy".length()));
    }
    
    /**
     * Get the Blasphemy type that matches the given spell school.
     * 
     * @param spellSchool The spell school (e.g., "fire", "ice", "lightning")
     * @return The matching Blasphemy type, or null if no match
     */
    public static String getMatchingBlasphemyType(String spellSchool) {
        String school = BlasphemySchools.canonical(spellSchool);
        return school == null ? null : school + "_blasphemy";
    }
    /**
     * Determine the spell school from an Ars Nouveau spell part.
     * 
     * @param spellPart The spell part
     * @return The spell school identifier, or "generic" if unknown
     */
    public static String determineSpellSchool(AbstractSpellPart spellPart) {
        if (spellPart == null || spellPart.getRegistryName() == null) {
            return "generic";
        }
        
        String path = spellPart.getRegistryName().getPath().toLowerCase(Locale.ROOT);
        
        // Analyze glyph name to determine school
        if (path.contains("fire") || path.contains("ignite") || path.contains("flare") || path.contains("burn")) {
            return "fire";
        }
        if (path.contains("ice") || path.contains("freeze") || path.contains("frost") || path.contains("cold")) {
            return "ice";
        }
        if (path.contains("lightning") || path.contains("shock") || path.contains("storm")) {
            return "lightning";
        }
        if (path.contains("heal") || path.contains("holy") || path.contains("light") && !path.contains("lightning")) {
            return "holy";
        }
        if (path.contains("ender") || path.contains("blink") || path.contains("warp") || path.contains("teleport")) {
            return "ender";
        }
        if (path.contains("blood") || path.contains("drain") || path.contains("life")) {
            return "blood";
        }
        if (path.contains("projectile") || path.contains("fang") || path.contains("evocation")) {
            return "evocation";
        }
        if (path.contains("grow") || path.contains("nature") || path.contains("plant") || path.contains("harvest")) {
            return "nature";
        }
        if (path.contains("wither") || path.contains("dark") || path.contains("hex")) {
            return "eldritch";
        }
        if (path.contains("water") || path.contains("conjure_water")) {
            return "aqua";
        }
        if (path.contains("earth") || path.contains("stone") || path.contains("crush")) {
            return "geo";
        }
        if (path.contains("wind") || path.contains("gust") || path.contains("air")) {
            return "wind";
        }
        
        return "generic";
    }
}
