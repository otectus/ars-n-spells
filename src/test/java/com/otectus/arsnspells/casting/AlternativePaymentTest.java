package com.otectus.arsnspells.casting;

import com.otectus.arsnspells.contract.CompatibilityStatus;
import com.otectus.arsnspells.contract.PaymentOpenFailurePolicy;
import com.otectus.arsnspells.contract.ResourceAccess;
import com.otectus.arsnspells.contract.ResourceUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Audit V23 / V24 - an alternative payment leg is reserved, committed or released as part of
 * one transaction, and a drain that came up short is never reported as a completed payment.
 *
 * <p>The regressions these pin:
 *
 * <ul>
 *   <li><b>V23.</b> The pre-cast check and the resolve-time charge read two unrelated FIFO
 *       queues, so a cast could be validated against one staged cost and charged against
 *       another. A leg is now keyed on the cast's own identity, and asking twice for one cast
 *       cannot take twice.</li>
 *   <li><b>V24.</b> The LP and aura consume calls answered a boolean that was true for a
 *       partial drain. A cast could therefore proceed having paid a fraction of its price, and
 *       a refund gave back the price rather than the fraction.</li>
 * </ul>
 */
class AlternativePaymentTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

    /** A pool that reports exactly what it moved, and can be told to move less than asked. */
    private static final class FakePool implements ResourceAccess {
        private final ResourceUnit unit;
        private double balance;
        /** Cap on any single debit, so a partial drain can be produced on demand. */
        private double debitCeiling = Double.MAX_VALUE;
        /** How much of a credit actually lands; a lossy adapter returns less than asked. */
        private double creditFraction = 1.0d;
        private double debitMultiplier = 1.0d;
        private boolean throwCurrent;
        private boolean throwBeforeDebit;
        private boolean canCredit = true;
        private double poolMax = Double.NaN;
        private boolean finiteCapSemantics;
        int debits;
        int credits;

        FakePool(ResourceUnit unit, double balance) {
            this.unit = unit;
            this.balance = balance;
        }

        @Override
        public boolean canCredit(UUID player, ResourceUnit asked) {
            return canCredit;
        }

        @Override
        public boolean refundCapped(UUID player, ResourceUnit asked) {
            return finiteCapSemantics && asked == unit && Double.isFinite(poolMax) && balance >= poolMax - 1.0e-6d;
        }

        @Override
        public double current(UUID player, ResourceUnit asked) {
            if (throwCurrent) throw new IllegalStateException("Balance read failed");
            return asked == unit ? balance : 0.0d;
        }

        @Override
        public double max(UUID player, ResourceUnit asked) {
            return Double.isFinite(poolMax) ? poolMax : current(player, asked);
        }

        @Override
        public double debit(UUID player, ResourceUnit asked, double amount) {
            if (asked != unit) {
                return 0.0d;
            }
            if (throwBeforeDebit) {
                throw new IllegalStateException("Provider threw before debit");
            }
            debits++;
            double moved = Math.min(Math.min(amount * debitMultiplier, balance), debitCeiling);
            balance -= moved;
            return moved;
        }

        @Override
        public double credit(UUID player, ResourceUnit asked, double amount) {
            if (asked != unit) {
                return 0.0d;
            }
            credits++;
            double raw = amount * creditFraction;
            double after = Double.isFinite(poolMax) ? Math.min(poolMax, balance + raw) : balance + raw;
            double moved = Math.max(0.0d, after - balance);
            balance = after;
            return moved;
        }
    }

    private static final CompatibilityStatus VERIFIED_LP =
        CompatibilityStatus.verified("ans:sanctified_lp");
    private static final CompatibilityStatus VERIFIED_AURA =
        CompatibilityStatus.verified("ans:covenant_aura");
    private static final CompatibilityStatus DEGRADED_AURA = new CompatibilityStatus(
        "ans:covenant_aura", CompatibilityStatus.State.DEGRADED, "reflection bridge incomplete");

    @BeforeEach
    void clearOpenLegs() {
        AlternativePayment.clearForTest();
    }

    @Test
    void upstreamDrainSurchargeIsReleasedRatherThanSilentlyOverchargingTheQuote() {
        FakePool lp = new FakePool(ResourceUnit.LP, 500);
        lp.debitMultiplier = 1.5;
        var result = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.LP, 100,
            lp, VERIFIED_LP, PaymentOpenFailurePolicy.REFUSE);
        assertFalse(result.allowsCast());
        assertEquals(500, lp.balance);
        assertEquals(1, lp.credits);
        assertEquals(0, AlternativePayment.openCount());
    }

    @Test
    void invalidRequestedOrReportedResourceAmountsNeverAuthorizeACast() {
        FakePool lp = new FakePool(ResourceUnit.LP, 500);
        var invalidQuote = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.LP, Double.NaN,
            lp, VERIFIED_LP, PaymentOpenFailurePolicy.LEGACY_OPEN);
        assertFalse(invalidQuote.allowsCast());
        assertEquals(0, lp.debits);
        lp.debitMultiplier = Double.NaN;
        var invalidReceipt = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.LP, 100,
            lp, VERIFIED_LP, PaymentOpenFailurePolicy.LEGACY_OPEN);
        assertFalse(invalidReceipt.allowsCast());
        assertEquals(1, AlternativePayment.openCount());
        assertTrue(invalidReceipt.leg().unknown(), "unobservable mutation must retain a quarantined obligation");
    }

    @Test
    void insufficientLpDeniesBeforeInitiationWithNoDebit() {
        FakePool lp = new FakePool(ResourceUnit.LP, 40.0d);
        AlternativePayment.Result result = AlternativePayment.reserve(
            UUID.randomUUID(), PLAYER, ResourceUnit.LP, 100.0d, lp, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE);

        assertEquals(AlternativePayment.Outcome.DENIED, result.outcome());
        assertFalse(result.allowsCast());
        assertEquals(0, lp.debits, "the pool was touched even though the balance check failed");
        assertEquals(40.0d, lp.current(PLAYER, ResourceUnit.LP));
        assertEquals(0, AlternativePayment.openCount());
    }

    @Test
    void aFullDrainReservesAndCommitsExactlyWhatItTook() {
        UUID attempt = UUID.randomUUID();
        FakePool lp = new FakePool(ResourceUnit.LP, 500.0d);
        AlternativePayment.Result result = AlternativePayment.reserve(
            attempt, PLAYER, ResourceUnit.LP, 100.0d, lp, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE);

        assertEquals(AlternativePayment.Outcome.RESERVED, result.outcome());
        assertEquals(100.0d, result.leg().reserved());
        assertEquals(400.0d, lp.current(PLAYER, ResourceUnit.LP));

        assertEquals(100.0d, AlternativePayment.commit(attempt));
        assertEquals(0, lp.credits, "a commit must never refund");
        assertEquals(0, AlternativePayment.openCount());
    }

    @Test
    void partialAuraUnderRefuseDeniesAndReleasesTheReservation() {
        UUID attempt = UUID.randomUUID();
        FakePool aura = new FakePool(ResourceUnit.AURA, 1000.0d);
        aura.debitCeiling = 30.0d; // the surrounding chunks only had 30 to give

        AlternativePayment.Result result = AlternativePayment.reserve(
            attempt, PLAYER, ResourceUnit.AURA, 100.0d, aura, VERIFIED_AURA,
            PaymentOpenFailurePolicy.REFUSE);

        assertEquals(AlternativePayment.Outcome.DENIED, result.outcome());
        assertNull(result.leg(), "a denied cast must not be left holding a leg");
        assertEquals(1, aura.credits, "the 30 that was drained was not given back");
        assertEquals(1000.0d, aura.current(PLAYER, ResourceUnit.AURA),
            "the release did not restore the partial drain");
        assertEquals(0, AlternativePayment.openCount());
    }

    @Test
    void partialAuraUnderLegacyOpenBehavesAsBeforeAndHoldsOnlyWhatMoved() {
        UUID attempt = UUID.randomUUID();
        FakePool aura = new FakePool(ResourceUnit.AURA, 1000.0d);
        aura.debitCeiling = 30.0d;

        AlternativePayment.Result result = AlternativePayment.reserve(
            attempt, PLAYER, ResourceUnit.AURA, 100.0d, aura, VERIFIED_AURA,
            PaymentOpenFailurePolicy.LEGACY_OPEN);

        assertEquals(AlternativePayment.Outcome.RESERVED_SHORT, result.outcome());
        assertTrue(result.allowsCast(), "legacy_open must reproduce the historical free pass");
        assertTrue(result.leg().isShort());
        assertEquals(30.0d, result.leg().reserved(),
            "the leg must hold what moved, not what was asked for");
        assertEquals(30.0d, AlternativePayment.commit(attempt),
            "the commit must keep the short amount, not the quote");
    }

    @Test
    void anUnusableAdapterDeniesUnderRefuseAndPassesUnderLegacyOpen() {
        FakePool aura = new FakePool(ResourceUnit.AURA, 1000.0d);

        AlternativePayment.Result refused = AlternativePayment.reserve(
            UUID.randomUUID(), PLAYER, ResourceUnit.AURA, 100.0d, aura, DEGRADED_AURA,
            PaymentOpenFailurePolicy.REFUSE);
        assertEquals(AlternativePayment.Outcome.DENIED, refused.outcome());
        assertEquals(0, aura.debits, "a degraded adapter must not be asked to charge anybody");

        AlternativePayment.Result legacy = AlternativePayment.reserve(
            UUID.randomUUID(), PLAYER, ResourceUnit.AURA, 100.0d, aura, DEGRADED_AURA,
            PaymentOpenFailurePolicy.LEGACY_OPEN);
        assertEquals(AlternativePayment.Outcome.RESERVED_SHORT, legacy.outcome());
        assertTrue(legacy.allowsCast());
        assertEquals(0, aura.debits);
    }

    @Test
    void anInterruptReleasesExactlyWhatWasTakenAndOnlyOnce() {
        UUID attempt = UUID.randomUUID();
        FakePool lp = new FakePool(ResourceUnit.LP, 500.0d);
        AlternativePayment.reserve(attempt, PLAYER, ResourceUnit.LP, 100.0d, lp, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE);

        assertEquals(100.0d, AlternativePayment.release(attempt, lp));
        assertEquals(500.0d, lp.current(PLAYER, ResourceUnit.LP));
        // The double-refund the ledger contract exists to prevent, at the alternative leg.
        assertEquals(0.0d, AlternativePayment.release(attempt, lp));
        assertEquals(500.0d, lp.current(PLAYER, ResourceUnit.LP));
        assertEquals(1, lp.credits);
    }

    @Test
    void reservingTwiceForOneCastTakesOnce() {
        UUID attempt = UUID.randomUUID();
        FakePool lp = new FakePool(ResourceUnit.LP, 500.0d);
        AlternativePayment.reserve(attempt, PLAYER, ResourceUnit.LP, 100.0d, lp, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE);
        AlternativePayment.Result second = AlternativePayment.reserve(
            attempt, PLAYER, ResourceUnit.LP, 100.0d, lp, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE);

        assertEquals(AlternativePayment.Outcome.RESERVED, second.outcome());
        assertEquals(1, lp.debits, "the second reserve for the same cast charged again");
        assertEquals(400.0d, lp.current(PLAYER, ResourceUnit.LP));
    }

    @Test
    void aCommittedLegIsNeverReleased() {
        UUID attempt = UUID.randomUUID();
        FakePool lp = new FakePool(ResourceUnit.LP, 500.0d);
        AlternativePayment.reserve(attempt, PLAYER, ResourceUnit.LP, 100.0d, lp, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE);
        AlternativePayment.commit(attempt);

        assertEquals(0.0d, AlternativePayment.release(attempt, lp));
        assertEquals(400.0d, lp.current(PLAYER, ResourceUnit.LP),
            "a spell that already paid was refunded by a late interrupt");
    }

    /**
     * A lossy adapter - one whose credit puts back less than it took - must be reported, not
     * silently absorbed. The release still settles the leg so it cannot be released twice.
     */
    @Test
    void aLossyReleaseReportsWhatActuallyLanded() {
        UUID attempt = UUID.randomUUID();
        FakePool aura = new FakePool(ResourceUnit.AURA, 1000.0d);
        AlternativePayment.reserve(attempt, PLAYER, ResourceUnit.AURA, 100.0d, aura, VERIFIED_AURA,
            PaymentOpenFailurePolicy.REFUSE);
        aura.creditFraction = 0.5d;

        assertEquals(50.0d, AlternativePayment.release(attempt, aura));
        assertEquals(1, AlternativePayment.openCount());
        assertEquals(50.0d, AlternativePayment.peek(attempt).remaining());
        aura.creditFraction = 1;
        assertEquals(50.0d, AlternativePayment.release(attempt, aura));
        assertEquals(0, AlternativePayment.openCount());
        assertEquals(1000, aura.balance);
    }

    @Test
    void aZeroCostLegOpensNothing() {
        AlternativePayment.Result result = AlternativePayment.reserve(
            UUID.randomUUID(), PLAYER, ResourceUnit.LP, 0.0d, null, null,
            PaymentOpenFailurePolicy.REFUSE);
        assertEquals(AlternativePayment.Outcome.RESERVED, result.outcome());
        assertNull(result.leg());
        assertEquals(0, AlternativePayment.openCount());
    }

    @Test
    void logoutRetainsHeldLegsForRecovery() {
        UUID attempt = UUID.randomUUID();
        FakePool lp = new FakePool(ResourceUnit.LP, 500.0d);
        AlternativePayment.reserve(attempt, PLAYER, ResourceUnit.LP, 100.0d, lp, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE);

        AlternativePayment.forgetPlayer(PLAYER);
        assertEquals(1, AlternativePayment.openCount());
        assertTrue(AlternativePayment.peek(attempt).releaseRequested());
        assertEquals(0, lp.credits);
    }

    @Test
    void a4_explicitDenialReasonsDistinguishShortfallFromFaultsAndCapacity() {
        FakePool shortLp = new FakePool(ResourceUnit.LP, 5.0d);
        var shortfall = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.LP, 20.0d,
            shortLp, VERIFIED_LP, PaymentOpenFailurePolicy.REFUSE);
        assertEquals(AlternativePayment.Outcome.DENIED, shortfall.outcome());
        assertNull(shortfall.leg());
        assertEquals(AlternativePayment.FailureReason.INSUFFICIENT_RESOURCE, shortfall.reason());
        assertTrue(shortfall.insufficientResource());
        assertTrue(shortfall.allowsNativeFallback());

        FakePool vetoLp = new FakePool(ResourceUnit.LP, 100.0d);
        vetoLp.debitMultiplier = 0.0d;
        var vetoed = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.LP, 20.0d,
            vetoLp, VERIFIED_LP, PaymentOpenFailurePolicy.REFUSE);
        assertEquals(AlternativePayment.Outcome.DENIED, vetoed.outcome());
        assertNull(vetoed.leg());
        assertEquals(AlternativePayment.FailureReason.PROVIDER_FAILURE, vetoed.reason());
        assertFalse(vetoed.insufficientResource());
        assertTrue(vetoed.allowsNativeFallback());

        FakePool throwingDebit = new FakePool(ResourceUnit.LP, 100.0d);
        throwingDebit.throwBeforeDebit = true;
        var threwDebit = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.LP, 20.0d,
            throwingDebit, VERIFIED_LP, PaymentOpenFailurePolicy.REFUSE);
        assertEquals(AlternativePayment.Outcome.DENIED, threwDebit.outcome());
        assertNull(threwDebit.leg());
        assertEquals(AlternativePayment.FailureReason.PROVIDER_FAILURE, threwDebit.reason());
        assertFalse(threwDebit.insufficientResource());

        FakePool throwingRead = new FakePool(ResourceUnit.LP, 100.0d);
        throwingRead.throwCurrent = true;
        var threwRead = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.LP, 20.0d,
            throwingRead, VERIFIED_LP, PaymentOpenFailurePolicy.REFUSE);
        assertEquals(AlternativePayment.FailureReason.PROVIDER_FAILURE, threwRead.reason());
        assertFalse(threwRead.insufficientResource());

        var degraded = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.AURA, 20.0d,
            new FakePool(ResourceUnit.AURA, 100.0d), DEGRADED_AURA, PaymentOpenFailurePolicy.NATIVE_FALLBACK);
        assertEquals(AlternativePayment.FailureReason.ADAPTER_UNAVAILABLE, degraded.reason());
        assertTrue(degraded.allowsNativeFallback());

        FakePool capTestPool = new FakePool(ResourceUnit.LP, 100000.0d);
        try {
            for (int i = 0; i < 4096; i++) {
                var ok = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.LP, 1.0d,
                    capTestPool, VERIFIED_LP, PaymentOpenFailurePolicy.REFUSE);
                assertTrue(ok.allowsCast());
            }
            var full = AlternativePayment.reserve(UUID.randomUUID(), PLAYER, ResourceUnit.LP, 20.0d,
                capTestPool, VERIFIED_LP, PaymentOpenFailurePolicy.NATIVE_FALLBACK);
            assertEquals(AlternativePayment.Outcome.DENIED, full.outcome());
            assertEquals(AlternativePayment.FailureReason.CAPACITY_EXHAUSTED, full.reason());
            assertFalse(full.insufficientResource());
            assertFalse(full.allowsNativeFallback());
        } finally {
            AlternativePayment.clearForTest();
        }
    }

    @Test
    void a5_cappedHealthSettlesOnRefillSoLaterInjuryIsNotUndone() {
        FakePool cappedHealth = new FakePool(ResourceUnit.LP, 100.0d);
        cappedHealth.poolMax = 100.0d;
        cappedHealth.finiteCapSemantics = true;

        UUID first = UUID.randomUUID();
        assertTrue(AlternativePayment.reserve(first, PLAYER, ResourceUnit.LP, 20.0d, cappedHealth, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE).allowsCast());
        assertEquals(80.0d, cappedHealth.balance);
        cappedHealth.balance = 100.0d; // healed back to full before cancel
        AlternativePayment.release(first, cappedHealth);
        AlternativePayment.retryReleases();
        assertEquals(0, AlternativePayment.openCount(), "capped heal must settle pending refund cleanly");
        cappedHealth.balance = 90.0d; // later unrelated injury
        AlternativePayment.retryReleases();
        assertEquals(90.0d, cappedHealth.balance, "old cast refund must never undo a later injury");

        // Partial room (90/100): refunds 10 to hit cap, settles remaining 10 instead of leaving debt pending.
        UUID second = UUID.randomUUID();
        cappedHealth.balance = 100.0d;
        assertTrue(AlternativePayment.reserve(second, PLAYER, ResourceUnit.LP, 20.0d, cappedHealth, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE).allowsCast());
        cappedHealth.balance = 90.0d;
        assertEquals(10.0d, AlternativePayment.release(second, cappedHealth));
        assertEquals(100.0d, cappedHealth.balance);
        assertEquals(0, AlternativePayment.openCount());
        cappedHealth.balance = 85.0d;
        AlternativePayment.retryReleases();
        assertEquals(85.0d, cappedHealth.balance);
    }

    @Test
    void a5_providerFailureStaysRecoverableAndPrefersOriginalReceipt() {
        FakePool original = new FakePool(ResourceUnit.LP, 100.0d);
        FakePool wrongFallback = new FakePool(ResourceUnit.LP, 50.0d);
        UUID attempt = UUID.randomUUID();
        assertTrue(AlternativePayment.reserve(attempt, PLAYER, ResourceUnit.LP, 20.0d, original, VERIFIED_LP,
            PaymentOpenFailurePolicy.REFUSE).allowsCast());
        original.canCredit = false;
        assertEquals(0.0d, AlternativePayment.release(attempt, wrongFallback));
        assertEquals(50.0d, wrongFallback.balance, "fallback must never substitute for the original receipt");
        assertEquals(1, AlternativePayment.openCount());

        original.canCredit = true;
        AlternativePayment.retryReleases();
        assertEquals(100.0d, original.balance);
        assertEquals(0, AlternativePayment.openCount());
    }
}
