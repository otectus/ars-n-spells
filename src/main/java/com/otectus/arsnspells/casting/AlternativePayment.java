package com.otectus.arsnspells.casting;

import com.otectus.arsnspells.contract.CompatibilityStatus;
import com.otectus.arsnspells.contract.PaymentOpenFailurePolicy;
import com.otectus.arsnspells.contract.ResourceAccess;
import com.otectus.arsnspells.contract.ResourceUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The Living-Point and aura legs of a cast, reserved and committed as part of one transaction
 * (audit V23, V24).
 *
 * <p>Closes the finding that a Covenant ring charge was decided by one query queue and paid
 * from another. The pre-cast gate asked "does this player have enough?" against a pending cost
 * that a FIFO deque had staged; a resolve handler later polled that same deque, computed its
 * own idea of what to take, and drained. Nothing correlated the two, so a cast could be
 * validated against one entry and charged against another, and a drain that came up short was
 * reported to the cast as an unqualified success.
 *
 * <p>Here a leg is reserved once, keyed on the cast's own identity, and committed or released
 * exactly once against that same key. The payment policy is captured at
 * {@link #reserve} - the moment the attempt is initiated - and not re-read at commit, because
 * a config reload between the two must not change the terms of a payment that is already open.
 *
 * <p><b>The three outcomes.</b> A full drain reserves. A short or unresolved drain is not a
 * discount and is never a silent success:
 *
 * <ul>
 *   <li>{@link PaymentOpenFailurePolicy#REFUSE} - release what was taken and deny the cast.</li>
 *   <li>{@link PaymentOpenFailurePolicy#NATIVE_FALLBACK} - release and deny the alternative
 *       leg, leaving the caller to bill the native pool.</li>
 *   <li>{@link PaymentOpenFailurePolicy#LEGACY_OPEN} - keep the short reservation, log it, and
 *       allow the cast. This is the historical behaviour and only an existing world gets it.</li>
 * </ul>
 *
 * <p>Server thread only, like {@link CastLedger} and the contract types it sits on.
 */
public final class AlternativePayment {

    private static final Logger LOGGER = LoggerFactory.getLogger(AlternativePayment.class);

    /** Below this, a shortfall is integer rounding rather than a genuine partial drain. */
    private static final double SHORTFALL_TOLERANCE = 1.0e-6d;

    /** What one open alternative leg holds. Keyed by the attempt it belongs to. */
    public static final class Leg {
        private final UUID attemptId;
        private final UUID playerId;
        private final ResourceUnit unit;
        private final double requested;
        private double reserved;
        private final PaymentOpenFailurePolicy policy;
        private boolean settled;
        private boolean releaseRequested, releasing, unknown, reserving;
        private double remaining;
        private ResourceAccess access;
        private com.otectus.arsnspells.contract.ResourceMovement movement;
        public double remaining() { return remaining; }
        public boolean unknown() { return unknown; }
        public boolean releaseRequested() { return releaseRequested; }
        ResourceAccess access() { return access; }
        public com.otectus.arsnspells.contract.ResourceMovement movement() { return movement; }


        private Leg(UUID attemptId, UUID playerId, ResourceUnit unit,
                    double requested, double reserved, PaymentOpenFailurePolicy policy) {
            this.attemptId = attemptId;
            this.playerId = playerId;
            this.unit = unit;
            this.requested = requested;
            this.reserved = reserved;
            this.remaining = reserved;
            this.policy = policy;
        }

        public UUID attemptId() {
            return attemptId;
        }

        public UUID playerId() {
            return playerId;
        }

        public ResourceUnit unit() {
            return unit;
        }

        /** What the cast was quoted. */
        public double requested() {
            return requested;
        }

        /** What actually moved, which is what a release gives back. */
        public double reserved() {
            return reserved;
        }

        /** The policy in force when this leg opened, not the one in force now. */
        public PaymentOpenFailurePolicy policy() {
            return policy;
        }

        /** Whether the drain came up short of the quote. */
        public boolean isShort() {
            return reserved + SHORTFALL_TOLERANCE < requested;
        }

        /** Whether this leg has already been committed or released. */
        public boolean isSettled() {
            return settled;
        }
    }

    /** The outcome of asking for a leg. */
    public enum Outcome {
        /** The leg was taken in full and is held pending the cast. */
        RESERVED,
        /** The leg came up short, the policy is LEGACY_OPEN, and the short amount is held. */
        RESERVED_SHORT,
        /** Nothing is held and the cast must not proceed on this resource. */
        DENIED
    }

    /** Explicit denial reason so callers never conflate provider failures with proven resource shortfalls. */
    public enum FailureReason {
        NONE,
        INVALID_REQUEST,
        ADAPTER_UNAVAILABLE,
        CAPACITY_EXHAUSTED,
        INSUFFICIENT_RESOURCE,
        PARTIAL_DEBIT,
        PROVIDER_FAILURE
    }

    /** What {@link #reserve} decided, and the leg it opened if it opened one. */
    public record Result(Outcome outcome, Leg leg, FailureReason reason) {
        public Result(Outcome outcome, Leg leg) {
            this(outcome, leg, outcome == Outcome.DENIED ? FailureReason.PROVIDER_FAILURE : FailureReason.NONE);
        }

        /** Whether the cast may proceed on the strength of this result. */
        public boolean allowsCast() {
            return outcome != Outcome.DENIED;
        }

        /** Whether denial resulted from a proven balance shortfall rather than a fault or cap. */
        public boolean insufficientResource() {
            return outcome == Outcome.DENIED && reason == FailureReason.INSUFFICIENT_RESOURCE;
        }

        /** Whether callers configured for {@code NATIVE_FALLBACK} may bill the native mana pool instead. */
        public boolean allowsNativeFallback() {
            return outcome == Outcome.DENIED && leg == null
                && reason != FailureReason.CAPACITY_EXHAUSTED
                && reason != FailureReason.INVALID_REQUEST;
        }
    }

    private static final Map<UUID, Leg> OPEN = new HashMap<>();

    private AlternativePayment() {
    }

    /**
     * Take one alternative leg for {@code attemptId}.
     *
     * <p>Refuses before touching the pool when the adapter is not
     * {@link CompatibilityStatus#isUsable() usable} and the policy is anything but
     * {@code LEGACY_OPEN}: an adapter that has not proved it can charge anybody must not be
     * asked to, because the failure is indistinguishable from a free cast. Under
     * {@code LEGACY_OPEN} the historical behaviour is reproduced and logged.
     *
     * @param policy the policy captured at initiation, from {@code AnsConfig}
     */
    public static Result reserve(UUID attemptId, UUID playerId, ResourceUnit unit, double amount,
                                 ResourceAccess access, CompatibilityStatus status,
                                 PaymentOpenFailurePolicy policy) {
        Objects.requireNonNull(attemptId, "attemptId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(policy, "policy");
        if (!Double.isFinite(amount) || amount < 0) {
            return new Result(Outcome.DENIED, null, FailureReason.INVALID_REQUEST);
        }
        if (amount <= 0.0d) {
            return new Result(Outcome.RESERVED, null, FailureReason.NONE);
        }
        Leg existing = OPEN.get(attemptId);
        if (existing != null) {
            // Reserving twice for one cast is the double-charge this class exists to prevent.
            if (existing.reserving || existing.releaseRequested) {
                return new Result(Outcome.DENIED, existing, FailureReason.PROVIDER_FAILURE);
            }
            return new Result(existing.isShort() ? Outcome.RESERVED_SHORT : Outcome.RESERVED, existing, FailureReason.NONE);
        }
        if (access == null || status == null || !status.isUsable()) {
            String reason = status == null ? "no adapter" : status.reason();
            if (policy == PaymentOpenFailurePolicy.LEGACY_OPEN) {
                LOGGER.warn("[ANS] {} payment adapter is not usable ({}); payment_open_failure_policy "
                        + "is legacy_open so the cast proceeds unpaid. Set it to 'refuse' to deny instead.",
                    unit, reason);
                return new Result(Outcome.RESERVED_SHORT, null, FailureReason.NONE);
            }
            LOGGER.warn("[ANS] {} payment adapter is not usable ({}); denying the cast under "
                + "payment_open_failure_policy={}.", unit, reason, policy);
            return new Result(Outcome.DENIED, null, FailureReason.ADAPTER_UNAVAILABLE);
        }

        // Check before taking. An insufficient balance denies before initiation, with no debit
        // at all - that is what makes "insufficient LP costs the player nothing" true.
        double available;
        try {
            available = access.current(playerId, unit);
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("[ANS] {} balance read failed for {}; denying the cast", unit, playerId, failure);
            return new Result(Outcome.DENIED, null, FailureReason.PROVIDER_FAILURE);
        }
        if (!Double.isFinite(available) || available < 0.0d) {
            LOGGER.warn("[ANS] {} balance read returned invalid {} for {}; denying the cast", unit, available, playerId);
            return new Result(Outcome.DENIED, null, FailureReason.PROVIDER_FAILURE);
        }
        if (available + SHORTFALL_TOLERANCE < amount && policy != PaymentOpenFailurePolicy.LEGACY_OPEN) {
            LOGGER.debug("[ANS] {} leg denied before initiation: need {}, have {}", unit, amount, available);
            return new Result(Outcome.DENIED, null, FailureReason.INSUFFICIENT_RESOURCE);
        }

        if (OPEN.size() >= 4096) {
            return new Result(Outcome.DENIED, null, FailureReason.CAPACITY_EXHAUSTED);
        }
        Leg leg = new Leg(attemptId, playerId, unit, amount, 0, policy);
        leg.access = access;
        leg.reserving = true;
        OPEN.put(attemptId, leg);
        com.otectus.arsnspells.contract.ResourceMovement movement;
        try {
            movement = access.observeDebit(playerId, unit, amount);
        } catch (RuntimeException | LinkageError failure) {
            RuntimeException wrapped = failure instanceof RuntimeException runtime ? runtime : new IllegalStateException(failure);
            movement = new com.otectus.arsnspells.contract.ResourceMovement(
                available, amount, Double.NaN, 0.0d, true, wrapped);
        }
        double moved = movement.debited();
        leg.reserved = moved;
        leg.remaining = moved;
        leg.movement = movement;
        leg.unknown = movement.attempted() && !movement.known();
        leg.reserving = false;
        PaymentTimeline.record(playerId, -1, PaymentTimeline.Kind.DEBIT, "alt:" + attemptId, "moved=" + unit + ":" + moved);
        if (leg.releaseRequested) {
            release(attemptId, access);
            return new Result(Outcome.DENIED, leg.settled ? null : leg, FailureReason.PROVIDER_FAILURE);
        }
        boolean zeroVetoWithFunds = moved <= SHORTFALL_TOLERANCE && movement.known()
            && Double.isFinite(movement.before()) && movement.before() + SHORTFALL_TOLERANCE >= amount;
        if (movement.error() != null || !movement.known() || !Double.isFinite(movement.reported())
                || movement.reported() < 0 || (moved > 0 && movement.reported() == 0)
                || moved > amount + SHORTFALL_TOLERANCE || zeroVetoWithFunds) {
            release(attemptId, access);
            LOGGER.warn("[ANS] {} exceptional/modified debit for {}: {}; remaining={} unknown={}",
                unit, playerId, movement, leg.remaining, leg.unknown);
            return new Result(Outcome.DENIED, leg.settled ? null : leg, FailureReason.PROVIDER_FAILURE);
        }
        if (!leg.isShort()) {
            OPEN.put(attemptId, leg);
            return new Result(Outcome.RESERVED, leg, FailureReason.NONE);
        }

        // Short drain. No fictitious success under any policy but the legacy one.
        switch (policy) {
            case LEGACY_OPEN -> {
                OPEN.put(attemptId, leg);
                LOGGER.warn("[ANS] {} drain came up short for {}: asked {}, moved {}. "
                        + "payment_open_failure_policy is legacy_open so the cast proceeds; set it to "
                        + "'refuse' to deny a cast that could not be paid for.",
                    unit, playerId, amount, leg.reserved());
                return new Result(Outcome.RESERVED_SHORT, leg, FailureReason.NONE);
            }
            default -> {
                release(attemptId, access);
                LOGGER.warn("[ANS] {} drain came up short for {}: asked {}, moved {}. Denying the "
                    + "cast under payment_open_failure_policy={}.", unit, playerId, amount,
                    leg.reserved(), policy);
                FailureReason reason = moved > SHORTFALL_TOLERANCE
                    ? FailureReason.PARTIAL_DEBIT
                    : FailureReason.INSUFFICIENT_RESOURCE;
                return new Result(Outcome.DENIED, leg.settled ? null : leg, reason);
            }
        }
    }

    /**
     * Turn the held leg into payment. Idempotent: the second call for one attempt is a no-op,
     * which is what stops a spell whose resolve fires twice from being charged twice.
     *
     * @return the amount kept, or 0 when there was nothing open
     */
    public static double commit(UUID attemptId) {
        Leg leg = OPEN.get(attemptId);
        if (leg == null || leg.settled || leg.reserving || leg.releaseRequested) {
            return 0.0d;
        }
        leg.settled = true;
        OPEN.remove(attemptId);
        PaymentTimeline.record(leg.playerId, -1, PaymentTimeline.Kind.COMMIT, "alt:" + attemptId, "unit=" + leg.unit + " amount=" + leg.reserved());
        return leg.reserved();
    }

    /**
     * Give the held leg back. Called when the cast is interrupted, when the carrier changes
     * under an open attempt, or when the ring comes off between quote and resolve. Idempotent.
     *
     * @return the amount actually returned to the pool
     */
    public static double release(UUID attemptId, ResourceAccess fallbackAccess) {
        Leg leg = OPEN.get(attemptId);
        if (leg == null || leg.settled || leg.releasing) return 0;
        leg.releaseRequested = true;
        if (leg.unknown || leg.reserving) return 0;
        if (leg.remaining <= 0.0d) {
            leg.settled = true;
            OPEN.remove(attemptId);
            return 0.0d;
        }
        ResourceAccess effective = leg.access != null ? leg.access : fallbackAccess;
        if (effective == null) return 0;
        leg.releasing = true;
        try {
            boolean creditable;
            try {
                creditable = effective.canCredit(leg.playerId, leg.unit);
            } catch (RuntimeException | LinkageError unavailable) {
                creditable = false;
            }
            if (!creditable) return 0.0d;
            try {
                if (effective.refundCapped(leg.playerId, leg.unit)) {
                    leg.remaining = 0.0d;
                    leg.settled = true;
                    OPEN.remove(attemptId);
                    return 0.0d;
                }
            } catch (RuntimeException | LinkageError unavailable) {
                return 0.0d;
            }
            com.otectus.arsnspells.contract.ResourceMovement movement;
            try {
                movement = effective.observeCredit(leg.playerId, leg.unit, leg.remaining);
            } catch (RuntimeException | LinkageError failure) {
                leg.unknown = true;
                return 0.0d;
            }
            if (movement.credited() > 0)
                PaymentTimeline.record(leg.playerId, -1, PaymentTimeline.Kind.REFUND, "alt:" + attemptId, "moved=" + leg.unit + ":" + movement.credited());
            if (movement.attempted() && !movement.known()) leg.unknown = true;
            if (movement.known()) {
                boolean settled = false;
                try {
                    settled = effective.settlesCredit(leg.unit, movement);
                } catch (RuntimeException | LinkageError ignored) {
                }
                if (settled) {
                    leg.remaining = 0.0d;
                } else {
                    leg.remaining = Math.max(0.0d, leg.remaining - movement.credited());
                    if (leg.remaining > 0.0d && !leg.unknown) {
                        try {
                            if (effective.refundCapped(leg.playerId, leg.unit)) {
                                leg.remaining = 0.0d;
                            }
                        } catch (RuntimeException | LinkageError ignored) {
                        }
                    }
                }
            }
            if (leg.remaining <= 0.0d && !leg.unknown) {
                leg.settled = true;
                OPEN.remove(attemptId);
            }
            return movement.credited();
        } finally { leg.releasing = false; }
    }
    /**
     * Give the held leg back through the very access that took it. A resource access keeps the
     * receipt of what its own debit moved (Blood Magic or health for LP, the aura receipt), so a new
     * access instance would refund nothing and leave the leg pending until the periodic retry.
     */
    public static double release(UUID attemptId) {
        Leg leg = OPEN.get(attemptId);
        return leg == null ? 0 : release(attemptId, leg.access);
    }
    public static java.util.List<Leg> allOpen() { return java.util.List.copyOf(OPEN.values()); }
    public static void retryReleases() {
        for (Leg leg : allOpen()) if (leg.releaseRequested) release(leg.attemptId, leg.access);
    }
    public static void releaseAll() { for (Leg leg : allOpen()) release(leg.attemptId, leg.access); }
    public static boolean pending(UUID player) {
        return OPEN.values().stream().anyMatch(leg -> leg.playerId.equals(player) && leg.releaseRequested && !leg.settled);
    }
    public static void clearAfterSave() { OPEN.clear(); }

    /** Remove a pending released leg during operator recovery acknowledgement; caller handles durability & rollback. */
    static Leg removePendingForRecovery(UUID attemptId) {
        Leg leg = OPEN.get(attemptId);
        if (leg == null || !leg.releaseRequested || leg.settled) return null;
        return OPEN.remove(attemptId);
    }

    /** Restore an operator-removed pending leg if writing the recovery journal failed. */
    static void restoreForRecovery(Leg leg) {
        if (leg != null && !leg.settled) OPEN.put(leg.attemptId, leg);
    }

    /** The leg held for this attempt, or {@code null}. Diagnostic and test seam. */
    public static Leg peek(UUID attemptId) {
        return OPEN.get(attemptId);
    }

    /** How many legs are currently held. Test seam and leak check. */
    public static int openCount() {
        return OPEN.size();
    }

    /** Retain logout obligations until the original resource is available for compensation. */
    public static void forgetPlayer(UUID playerId) {
        for (Leg leg : allOpen()) if (leg.playerId.equals(playerId)) leg.releaseRequested = true;
    }

    /** Test seam: start from an empty table. */
    static void clearForTest() {
        OPEN.clear();
    }
}
