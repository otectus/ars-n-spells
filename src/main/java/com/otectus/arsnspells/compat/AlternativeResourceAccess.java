package com.otectus.arsnspells.compat;

import com.otectus.arsnspells.contract.CompatibilityStatus;
import com.otectus.arsnspells.contract.ResourceAccess;
import com.otectus.arsnspells.contract.ResourceMovement;
import com.otectus.arsnspells.contract.ResourceUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;

import java.lang.ref.WeakReference;
import java.util.UUID;
import java.util.function.Function;

/**
 * The Living-Point and aura payment ports, and the only place they are constructed
 * (audit V23, V24).
 *
 * <p>Closes two findings. V23: a Covenant ring charge was decided by one query queue and paid
 * from another, with nothing tying the answer to the payment - the pre-cast check asked
 * "does this player have enough?" and a later handler asked "take this much", and neither
 * knew the other's amount. V24: both of those later handlers reported a boolean, so a partial
 * drain or a silently failed syphon was indistinguishable from a completed payment, and the
 * cast went ahead as if it had been paid for.
 *
 * <p>Both accesses report the amount <em>actually</em> moved, which is what
 * {@link ResourceAccess} requires and what lets a reservation be released for exactly what it
 * took. Each also carries a {@link CompatibilityStatus} rather than an {@code isAvailable}
 * boolean: "the mod is loaded" is not "its API resolved and its methods are callable", and the
 * difference between those two is what turned a drifted adapter into free spells.
 *
 * <p><b>Class-loading safety.</b> Covenant of the Seven and Nature's Aura are optional. No type
 * from either appears in this file, or in {@code contract} - every call goes through
 * {@link SanctifiedLegacyCompat}, which is reflective. The factory methods below are
 * nonetheless the only construction site and are the place the {@code ModList} gate lives, so
 * the pattern matches {@code IronsProxyCastDriver}: the guard is outside the method whose body
 * would resolve the optional types, never inside it.
 */
public final class AlternativeResourceAccess {

    /** Adapter id reported by the LP access, matching the naming on {@code ModeRoutingSnapshot}. */
    public static final String LP_ADAPTER_ID = "ans:sanctified_lp";

    /** Adapter id reported by the aura access. */
    public static final String AURA_ADAPTER_ID = "ans:covenant_aura";

    private AlternativeResourceAccess() {
    }

    /**
     * The LP access, or {@code null} when no mod that grants LP costs is installed.
     *
     * <p>Callers must null-check rather than assume: a null access means there is nothing to
     * charge, which is different from an access that is present and degraded.
     */
    public static LpAccess lp(Function<UUID, Player> resolver) {
        if (!SanctifiedLegacyCompat.isAvailable()) {
            return null;
        }
        return new LpAccess(resolver);
    }

    /** The aura access, or {@code null} when Covenant of the Seven is not installed. */
    public static AuraAccess aura(Function<UUID, Player> resolver) {
        if (!ModList.get().isLoaded("covenant_of_the_seven")) {
            return null;
        }
        return new AuraAccess(resolver);
    }

    /** What the LP adapter knows about itself, without constructing one. */
    public static CompatibilityStatus lpStatus() {
        if (!SanctifiedLegacyCompat.isAvailable()) {
            return new CompatibilityStatus(LP_ADAPTER_ID, CompatibilityStatus.State.ABSENT,
                "neither covenant_of_the_seven nor enigmaticlegacy is installed");
        }
        if (SanctifiedLegacyCompat.getLPSourceMode() == SanctifiedLegacyCompat.LPSourceMode.BLOOD_MAGIC_ONLY
            && !SanctifiedLegacyCompat.isBloodMagicAvailable()) {
            String detail = SanctifiedLegacyCompat.isBloodMagicModLoaded()
                ? "lp_source_mode is blood_magic_only and Blood Magic's Soul Network adapter failed verification"
                : "lp_source_mode is blood_magic_only but bloodmagic is not installed";
            return new CompatibilityStatus(LP_ADAPTER_ID, CompatibilityStatus.State.DEGRADED, detail);
        }
        return CompatibilityStatus.verified(LP_ADAPTER_ID);
    }

    /** What the aura adapter knows about itself, without constructing one. */
    public static CompatibilityStatus auraStatus() {
        if (!ModList.get().isLoaded("covenant_of_the_seven")) {
            return new CompatibilityStatus(AURA_ADAPTER_ID, CompatibilityStatus.State.ABSENT,
                "covenant_of_the_seven is not installed");
        }
        if (!ModList.get().isLoaded("naturesaura")) {
            return new CompatibilityStatus(AURA_ADAPTER_ID, CompatibilityStatus.State.DEGRADED,
                "naturesaura is not installed; Covenant aura cannot be queried or drained");
        }
        if (!SanctifiedLegacyCompat.isAuraBridgeComplete()) {
            return new CompatibilityStatus(AURA_ADAPTER_ID, CompatibilityStatus.State.DEGRADED,
                "the Nature's Aura adapter failed verification; a drain cannot be released");
        }
        return CompatibilityStatus.verified(AURA_ADAPTER_ID);
    }

    /** Common plumbing: resolve a player, and refuse to answer for units that are not ours. */
    private abstract static class PlayerBoundAccess implements ResourceAccess {

        private final Function<UUID, Player> resolver;
        private final ResourceUnit unit;

        PlayerBoundAccess(Function<UUID, Player> resolver, ResourceUnit unit) {
            this.resolver = resolver;
            this.unit = unit;
        }

        /** The unit this access is the authority for. */
        public final ResourceUnit unit() {
            return unit;
        }

        final Player player(UUID id) {
            return id == null ? null : resolver.apply(id);
        }

        final boolean handles(ResourceUnit asked) {
            return asked == unit;
        }
    }

    /**
     * Living Points, as spent by the Ring of the Seven Curses.
     *
     * <p>The debit takes Blood Magic first and health second, exactly as the historical
     * {@code consumeLP} did; the difference is that it reports the number of points that
     * actually moved instead of a boolean that was true for a short move.
     */
    public static final class LpAccess extends PlayerBoundAccess {
        private final SanctifiedLegacyCompat.LPSourceMode sourceMode;
        private boolean receiptLatched;
        private boolean bloodReceipt;
        private double remainingReceipt;
        private int baselineDeaths = -1;

        LpAccess(Function<UUID, Player> resolver) {
            super(resolver, ResourceUnit.LP);
            sourceMode = SanctifiedLegacyCompat.getLPSourceMode();
        }
        public CompatibilityStatus status() { return lpStatus(); }
        private double healthBalance(Player player) { return Math.max(0.0d, player.getHealth() - 1.0f) * 10.0d; }
        private boolean bloodEnabled() { return sourceMode != SanctifiedLegacyCompat.LPSourceMode.HEALTH_ONLY
            && SanctifiedLegacyCompat.isBloodMagicAvailable(); }
        private boolean healthEnabled() { return sourceMode != SanctifiedLegacyCompat.LPSourceMode.BLOOD_MAGIC_ONLY; }
        private double observedBalance(UUID id) {
            if (!receiptLatched) throw new IllegalStateException("LP source has not been selected");
            if (bloodReceipt) return SanctifiedLegacyCompat.transactionBloodMagicLP(id);
            Player p = player(id);
            if (p == null || p.isRemoved() || !p.isAlive()) throw new IllegalStateException("Alternative health payer unavailable");
            return Math.round(healthBalance(p));
        }

        @Override public ResourceMovement observeDebit(UUID id, ResourceUnit unit, double amount) {
            Player p = player(id);
            if (p == null || !handles(unit)) {
                return ResourceMovement.observe(amount, () -> { throw new IllegalStateException("Alternative payer unavailable"); }, () -> 0);
            }
            if (sourceMode == SanctifiedLegacyCompat.LPSourceMode.BLOOD_MAGIC_ONLY && !bloodEnabled()) {
                return ResourceMovement.observe(amount, () -> { throw new IllegalStateException("Blood Magic required for BLOOD_MAGIC_ONLY"); }, () -> 0);
            }
            int blood;
            try {
                blood = bloodEnabled() ? SanctifiedLegacyCompat.transactionBloodMagicLP(id) : 0;
            } catch (RuntimeException providerFailure) {
                return ResourceMovement.observe(amount, () -> { throw providerFailure; }, () -> 0);
            }
            LpSourcePolicy.Source chosen = LpSourcePolicy.select(sourceMode.name(), bloodEnabled(), blood, (int) Math.ceil(amount));
            if (chosen == LpSourcePolicy.Source.UNAVAILABLE) {
                return ResourceMovement.observe(amount, () -> { throw new IllegalStateException("No legal LP source selected"); }, () -> 0);
            }
            bloodReceipt = chosen == LpSourcePolicy.Source.BLOOD_MAGIC;
            receiptLatched = true;
            baselineDeaths = (!bloodReceipt && p instanceof ServerPlayer sp)
                ? sp.getStats().getValue(Stats.CUSTOM.get(Stats.DEATHS)) : -1;
            ResourceMovement move = ResourceMovement.observe(amount, () -> observedBalance(id), () -> debit(id, unit, amount));
            if (move.known()) remainingReceipt = move.debited();
            return move;
        }

        @Override public ResourceMovement observeCredit(UUID id, ResourceUnit unit, double amount) {
            return ResourceMovement.observe(amount, () -> observedBalance(id), () -> credit(id, unit, amount));
        }

        @Override public boolean canCredit(UUID playerId, ResourceUnit unit) {
            if (!receiptLatched || !handles(unit)) return false;
            if (bloodReceipt) return SanctifiedLegacyCompat.isBloodMagicAvailable();
            Player p = player(playerId);
            return p != null && !p.isRemoved() && p.isAlive();
        }

        @Override public boolean refundCapped(UUID playerId, ResourceUnit unit) {
            if (!receiptLatched || !handles(unit)) return false;
            if (bloodReceipt) {
                return SanctifiedLegacyCompat.transactionBloodMagicLP(playerId) >= Integer.MAX_VALUE;
            }
            Player p = player(playerId);
            if (p == null || p.isRemoved() || !p.isAlive()) return false;
            if (baselineDeaths >= 0 && p instanceof ServerPlayer sp
                    && sp.getStats().getValue(Stats.CUSTOM.get(Stats.DEATHS)) != baselineDeaths) {
                return true;
            }
            double cap = max(playerId, unit);
            return Double.isFinite(cap) && cap > 0.0d && Math.round(healthBalance(p)) >= cap - 1.0e-6d;
        }

        @Override public double current(UUID playerId, ResourceUnit unit) {
            if (!handles(unit)) return 0;
            double blood = bloodEnabled() ? SanctifiedLegacyCompat.transactionBloodMagicLP(playerId) : 0;
            Player player = player(playerId);
            if (player == null) {
                return bloodEnabled() ? blood : 0;
            }
            // Priority is a choice of one complete source, never a sum of partial sources.
            return LpSourcePolicy.available(sourceMode.name(), bloodEnabled(), blood, healthBalance(player));
        }

        @Override public double max(UUID playerId, ResourceUnit unit) {
            if (!handles(unit)) return 0;
            if (receiptLatched && bloodReceipt) return Integer.MAX_VALUE;
            Player player = player(playerId);
            double healthCap = (healthEnabled() && player != null) ? Math.max(0.0d, player.getMaxHealth() - 1.0f) * 10.0d : 0.0d;
            if (receiptLatched) return healthCap;
            return Math.max(bloodEnabled() ? (double) Integer.MAX_VALUE : 0.0d, healthCap);
        }

        @Override public double debit(UUID playerId, ResourceUnit unit, double amount) {
            if (!handles(unit) || !Double.isFinite(amount) || amount <= 0) return 0;
            if (!receiptLatched) {
                if (sourceMode == SanctifiedLegacyCompat.LPSourceMode.BLOOD_MAGIC_ONLY && !bloodEnabled()) {
                    return 0;
                }
                int blood = bloodEnabled() ? SanctifiedLegacyCompat.transactionBloodMagicLP(playerId) : 0;
                LpSourcePolicy.Source chosen = LpSourcePolicy.select(sourceMode.name(), bloodEnabled(), blood, (int) Math.ceil(amount));
                if (chosen == LpSourcePolicy.Source.UNAVAILABLE) {
                    return 0;
                }
                bloodReceipt = chosen == LpSourcePolicy.Source.BLOOD_MAGIC;
                receiptLatched = true;
            }
            int wanted = (int) Math.min(Integer.MAX_VALUE, Math.ceil(amount));
            if (bloodReceipt) {
                remainingReceipt = SanctifiedLegacyCompat.transactionDebitBloodMagicLP(playerId, wanted);
            } else {
                Player player = player(playerId);
                if (player == null || !healthEnabled()) return 0;
                float before = player.getHealth();
                player.setHealth(Math.max(1.0f, before - wanted / 10.0f));
                remainingReceipt = Math.round(Math.max(0.0f, before - player.getHealth()) * 10.0f);
            }
            return remainingReceipt;
        }

        @Override public double credit(UUID playerId, ResourceUnit unit, double amount) {
            if (!receiptLatched || !handles(unit) || amount <= 0 || !Double.isFinite(amount)) return 0;
            int refund = (int) Math.min(remainingReceipt, Math.floor(amount));
            if (refund <= 0) return 0;
            int moved;
            if (bloodReceipt) {
                moved = SanctifiedLegacyCompat.transactionCreditBloodMagicLP(playerId, refund);
            } else {
                Player player = player(playerId);
                if (player == null || player.isRemoved() || !player.isAlive()) return 0;
                moved = SanctifiedLegacyCompat.creditLP(player, refund);
            }
            remainingReceipt = Math.max(0, remainingReceipt - moved);
            return moved;
        }
    }
    public static final class AuraAccess extends PlayerBoundAccess {
        private SanctifiedLegacyCompat.AuraReceipt receipt;
        private WeakReference<MinecraftServer> serverRef = new WeakReference<>(null);

        AuraAccess(Function<UUID, Player> resolver) {
            super(resolver, ResourceUnit.AURA);
        }

        /** What this adapter knows about itself right now. */
        public CompatibilityStatus status() {
            return auraStatus();
        }

        private MinecraftServer serverFor(UUID playerId) {
            MinecraftServer server = serverRef.get();
            if (server != null) return server;
            Player p = player(playerId);
            if (p != null && p.getServer() != null) {
                server = p.getServer();
                serverRef = new WeakReference<>(server);
            }
            return server;
        }

        @Override
        public boolean canCredit(UUID playerId, ResourceUnit askedUnit) {
            return receipt != null && handles(askedUnit)
                && SanctifiedLegacyCompat.isAuraBridgeComplete()
                && SanctifiedLegacyCompat.isAuraSpotLoaded(serverFor(playerId), receipt);
        }

        @Override
        public boolean refundCapped(UUID playerId, ResourceUnit askedUnit) {
            return false;
        }

        @Override
        public ResourceMovement observeDebit(UUID playerId, ResourceUnit askedUnit, double amount) {
            Player player = player(playerId);
            if (player == null || !handles(askedUnit)) {
                return ResourceMovement.observe(amount, () -> { throw new IllegalStateException("Aura caster unavailable"); }, () -> 0);
            }
            if (player.getServer() != null) {
                serverRef = new WeakReference<>(player.getServer());
            }
            BlockPos spot = SanctifiedLegacyCompat.findHighestAuraSpot(player);
            if (spot == null) {
                return ResourceMovement.observe(amount, () -> { throw new IllegalStateException("Aura spot unavailable"); }, () -> 0);
            }
            ResourceKey<Level> dimension = player.level().dimension();
            MinecraftServer server = serverFor(playerId);
            return ResourceMovement.observe(amount,
                () -> SanctifiedLegacyCompat.getAuraAtSpot(server, dimension, spot),
                () -> debit(playerId, askedUnit, amount));
        }

        @Override
        public ResourceMovement observeCredit(UUID playerId, ResourceUnit askedUnit, double amount) {
            SanctifiedLegacyCompat.AuraReceipt currentReceipt = receipt;
            MinecraftServer server = serverFor(playerId);
            return ResourceMovement.observe(amount,
                () -> currentReceipt == null
                    ? 0.0d
                    : SanctifiedLegacyCompat.getAuraAtSpot(server, currentReceipt.dimension(), currentReceipt.spot()),
                () -> credit(playerId, askedUnit, amount));
        }

        @Override
        public double current(UUID playerId, ResourceUnit askedUnit) {
            Player player = player(playerId);
            if (player == null || !handles(askedUnit)) {
                return 0.0d;
            }
            return SanctifiedLegacyCompat.getCovenantAura(player);
        }

        @Override
        public double max(UUID playerId, ResourceUnit askedUnit) {
            return Double.POSITIVE_INFINITY;
        }

        @Override
        public double debit(UUID playerId, ResourceUnit askedUnit, double amount) {
            Player player = player(playerId);
            if (player == null || !handles(askedUnit) || amount <= 0.0d) {
                return 0.0d;
            }
            if (player.getServer() != null) serverRef = new WeakReference<>(player.getServer());
            receipt = SanctifiedLegacyCompat.reserveCovenantAura(player, (int) Math.ceil(amount));
            return receipt == null ? 0 : receipt.amount();
        }

        @Override
        public double credit(UUID playerId, ResourceUnit askedUnit, double amount) {
            if (!handles(askedUnit) || amount <= 0.0d || receipt == null) {
                return 0.0d;
            }
            MinecraftServer server = serverFor(playerId);
            int moved = SanctifiedLegacyCompat.releaseCovenantAura(server, receipt, (int) Math.floor(amount));
            int remaining = Math.max(0, receipt.amount() - moved);
            receipt = remaining == 0 ? null : new SanctifiedLegacyCompat.AuraReceipt(receipt.dimension(), receipt.spot(), remaining);
            return moved;
        }
    }
}
