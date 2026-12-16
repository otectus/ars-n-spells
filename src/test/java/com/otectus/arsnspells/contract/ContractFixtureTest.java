package com.otectus.arsnspells.contract;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Replays the shared {@code ans-contract-fixtures} against this repository's copy of
 * {@code com.otectus.arsnspells.contract}.
 *
 * <p>This is the parity mechanism, not a convenience. The contract package exists in two
 * repositories and the JSON under {@code src/test/resources/ans-contract-fixtures} is
 * byte-identical in both, so a behavioural difference between the Forge and NeoForge copies
 * fails here rather than reaching a player. {@code contract-manifest.txt} plus
 * {@code contract_parity.py} guard the files themselves; this test guards what they do.
 *
 * <p>Bootstrap-free: the contract has no platform imports, so nothing here needs a mod loading
 * context, a config spec, or a {@code Player}.
 */
class ContractFixtureTest {

    private static final double TOLERANCE = 1.0e-9d;

    private static JsonArray cases(String fixture) {
        String path = "/ans-contract-fixtures/" + fixture;
        try (InputStream in = ContractFixtureTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing fixture " + path);
            JsonObject root = JsonParser.parseReader(
                new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            return root.getAsJsonArray("cases");
        } catch (Exception e) {
            throw new IllegalStateException("could not read fixture " + path, e);
        }
    }

    private static Stream<DynamicTest> replay(String fixture, java.util.function.Consumer<JsonObject> body) {
        JsonArray array = cases(fixture);
        List<DynamicTest> tests = new ArrayList<>(array.size());
        for (JsonElement element : array) {
            JsonObject c = element.getAsJsonObject();
            tests.add(DynamicTest.dynamicTest(c.get("name").getAsString(), () -> body.accept(c)));
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> quoteFixtures() {
        return replay("quotes.json", c -> {
            JsonObject r = c.getAsJsonObject("rules");
            CostRules rules = CostRules.of(
                r.get("modeName").getAsString(),
                r.get("arsToIronsRate").getAsDouble(),
                r.get("ironsToArsRate").getAsDouble(),
                r.get("rawArsShare").getAsDouble(),
                r.get("rawIronsShare").getAsDouble(),
                ConversionKind.valueOf(r.get("conversionKind").getAsString()),
                r.get("crossCastMultiplier").getAsDouble(),
                RoundingRule.valueOf(r.get("rounding").getAsString()),
                r.get("generation").getAsInt());

            assertEquals(c.get("expectedSharesNormalized").getAsBoolean(), rules.sharesNormalized(),
                "sharesNormalized");
            assertEquals(c.get("expectedArsShare").getAsDouble(), rules.arsShare(), TOLERANCE, "arsShare");
            assertEquals(c.get("expectedIronsShare").getAsDouble(), rules.ironsShare(), TOLERANCE, "ironsShare");

            JsonObject o = c.getAsJsonObject("origin");
            ResourceAmount origin = new ResourceAmount(
                ResourceUnit.valueOf(o.get("unit").getAsString()), o.get("amount").getAsDouble());
            CarrierPolicy carrier = CarrierPolicy.valueOf(c.get("carrier").getAsString());

            CostQuote quote = StandardQuotePolicy.INSTANCE.quote(origin, rules, carrier,
                c.get("nativeArsMax").getAsDouble(), c.get("nativeIronsMax").getAsDouble());

            assertEquals(c.get("expectedGeneration").getAsInt(), quote.rulesGeneration(), "rulesGeneration");
            JsonArray expectedLegs = c.getAsJsonArray("expectedLegs");
            assertEquals(expectedLegs.size(), quote.legs().size(), "leg count");
            for (int i = 0; i < expectedLegs.size(); i++) {
                JsonObject expected = expectedLegs.get(i).getAsJsonObject();
                ResourceAmount actual = quote.legs().get(i);
                assertEquals(ResourceUnit.valueOf(expected.get("unit").getAsString()), actual.unit(),
                    "leg " + i + " unit");
                assertEquals(expected.get("amount").getAsDouble(), actual.amount(), TOLERANCE,
                    "leg " + i + " amount");
            }
            // The breakdown must explain the legs, not decorate them.
            assertFalse(quote.breakdown().isEmpty(), "breakdown must not be empty");
        });
    }

    @TestFactory
    Stream<DynamicTest> routingFixtures() {
        return replay("routing.json", c -> {
            boolean ironsPresent = c.get("ironsPresent").getAsBoolean();
            ModeRoutingSnapshot snapshot = new ModeRoutingSnapshot(
                c.get("requestedMode").getAsString(),
                c.get("requestedMode").getAsString(),
                ironsPresent,
                ResourceUnit.valueOf(c.get("authoritativeUnit").getAsString()),
                c.get("nativeArsAdapterId").getAsString(),
                Optional.of(c.get("nativeIronsAdapterId").getAsString()),
                c.get("generation").getAsInt());

            assertEquals(c.get("expectedEffectiveMode").getAsString(), snapshot.effectiveMode(),
                "effectiveMode");
            assertEquals(ResourceUnit.valueOf(c.get("expectedAuthoritativeUnit").getAsString()),
                snapshot.authoritativeUnit(), "authoritativeUnit");
            assertEquals(c.get("expectedNativeIronsAdapterPresent").getAsBoolean(),
                snapshot.nativeIronsAdapterId().isPresent(),
                "a snapshot taken without Iron's must expose no Iron's adapter");

            assertRoute(c.getAsJsonObject("expectedNativeArsSpend"), snapshot.routeNativeArsSpend(),
                "routeNativeArsSpend");
            assertRoute(c.getAsJsonObject("expectedCrossCast"), snapshot.routeCrossCast(),
                "routeCrossCast");

            JsonElement ironsExpectation = c.get("expectedNativeIronsSpend");
            if (ironsExpectation.isJsonNull()) {
                assertThrows(IllegalStateException.class, snapshot::routeNativeIronsSpend,
                    "no Iron's route may exist when Iron's is absent");
            } else {
                assertRoute(ironsExpectation.getAsJsonObject(), snapshot.routeNativeIronsSpend(),
                    "routeNativeIronsSpend");
            }
        });
    }

    private static void assertRoute(JsonObject expected, BillingRoute actual, String label) {
        assertEquals(ResourceUnit.valueOf(expected.get("payingUnit").getAsString()), actual.payingUnit(),
            label + " payingUnit");
        assertEquals(expected.get("nativeAlsoDebits").getAsBoolean(), actual.nativeAlsoDebits(),
            label + " nativeAlsoDebits");
        assertEquals(BillingRoute.Direction.valueOf(expected.get("direction").getAsString()),
            actual.direction(), label + " direction");
    }

    @TestFactory
    Stream<DynamicTest> inscriptionFixtures() {
        return replay("inscription.json", c -> {
            final InscriptionSourceKind source =
                InscriptionSourceKind.valueOf(c.get("sourceKind").getAsString());
            final InscriptionSourceKind target =
                InscriptionSourceKind.valueOf(c.get("targetKind").getAsString());
            final boolean empty = c.get("targetIsNativelyEmpty").getAsBoolean();
            final int count = c.get("sourceStackCount").getAsInt();

            InscriptionView view = new InscriptionView() {
                @Override
                public InscriptionSourceKind sourceKind() {
                    return source;
                }

                @Override
                public InscriptionSourceKind targetKind() {
                    return target;
                }

                @Override
                public boolean targetIsNativelyEmpty() {
                    return empty;
                }

                @Override
                public int sourceStackCount() {
                    return count;
                }
            };

            InscriptionPlan plan = InscriptionPlanner.plan(view);
            assertEquals(c.get("expectedConsumedUnits").getAsInt(), plan.consumedUnits(), "consumedUnits");
            assertEquals(c.get("expectedOutputCount").getAsInt(), plan.outputCount(), "outputCount");
            assertEquals(c.get("expectedReasonCode").getAsString(), plan.reasonCode(), "reasonCode");

            if (source.isReusable()) {
                assertEquals(0, plan.consumedUnits(), "a reusable source is never consumed");
            }
            if (target == InscriptionSourceKind.FILLED_SCROLL) {
                assertEquals(InscriptionPlan.REASON_NOT_BLANK, plan.reasonCode(),
                    "a filled scroll is never treated as blank");
            }
        });
    }

    /** A pool that clamps like a real one, so a partial drain is a partial drain. */
    private static final class FakeAccess implements ResourceAccess {
        private final Map<ResourceUnit, Double> balances = new EnumMap<>(ResourceUnit.class);

        @Override
        public double current(UUID player, ResourceUnit unit) {
            return balances.getOrDefault(unit, 0.0d);
        }

        @Override
        public double max(UUID player, ResourceUnit unit) {
            return Double.MAX_VALUE;
        }

        @Override
        public double debit(UUID player, ResourceUnit unit, double amount) {
            double have = current(player, unit);
            double moved = Math.min(have, amount);
            balances.put(unit, have - moved);
            return moved;
        }

        @Override
        public double credit(UUID player, ResourceUnit unit, double amount) {
            balances.put(unit, current(player, unit) + amount);
            return amount;
        }
    }

    @TestFactory
    Stream<DynamicTest> attemptLifecycleFixtures() {
        return replay("attempts.json", c -> {
            FakeAccess access = new FakeAccess();
            JsonObject start = c.getAsJsonObject("startBalances");
            for (String unit : start.keySet()) {
                access.balances.put(ResourceUnit.valueOf(unit), start.get(unit).getAsDouble());
            }

            List<ResourceAmount> legs = new ArrayList<>();
            for (JsonElement e : c.getAsJsonArray("legs")) {
                JsonObject l = e.getAsJsonObject();
                legs.add(new ResourceAmount(
                    ResourceUnit.valueOf(l.get("unit").getAsString()), l.get("amount").getAsDouble()));
            }

            CostQuote quote = new CostQuote(legs.get(0), List.of(), legs, 7);
            AttemptLedger ledger = new AttemptLedger();
            UUID player = UUID.nameUUIDFromBytes("ans-fixture-player".getBytes(StandardCharsets.UTF_8));
            CastAttempt attempt = ledger.open(player, "carrier:fixture", 1, quote, 0L);

            JsonArray ops = c.getAsJsonArray("ops");
            int throwAt = c.get("expectThrowAtOpIndex").getAsInt();
            for (int i = 0; i < ops.size(); i++) {
                final String op = ops.get(i).getAsString();
                if (i == throwAt) {
                    assertThrows(IllegalStateException.class, () -> run(op, ledger, attempt, access),
                        "op " + i + " (" + op + ") must be rejected");
                    break;
                }
                run(op, ledger, attempt, access);
            }
            if (throwAt < 0) {
                assertTrue(ops.size() > 0, "a trace must do something");
            }

            assertEquals(AttemptState.valueOf(c.get("expectedFinalState").getAsString()), attempt.state(),
                "final state");
            assertEquals(c.get("expectedOpenCount").getAsInt(), ledger.openCount(), "open attempts left");

            JsonArray expectedReserved = c.getAsJsonArray("expectedReservedLegs");
            assertEquals(expectedReserved.size(), attempt.reservedLegs().size(), "reserved leg count");
            for (int i = 0; i < expectedReserved.size(); i++) {
                JsonObject expected = expectedReserved.get(i).getAsJsonObject();
                ResourceAmount actual = attempt.reservedLegs().get(i);
                assertEquals(ResourceUnit.valueOf(expected.get("unit").getAsString()), actual.unit(),
                    "reserved leg " + i + " unit");
                assertEquals(expected.get("amount").getAsDouble(), actual.amount(), TOLERANCE,
                    "reserved leg " + i + " amount");
            }

            JsonObject expectedBalances = c.getAsJsonObject("expectedBalances");
            for (String unit : expectedBalances.keySet()) {
                ResourceUnit u = ResourceUnit.valueOf(unit);
                assertEquals(expectedBalances.get(unit).getAsDouble(), access.current(player, u), TOLERANCE,
                    "balance in " + unit + " (a double release must not refund twice)");
            }
        });
    }

    private static void run(String op, AttemptLedger ledger, CastAttempt attempt, ResourceAccess access) {
        if ("validate".equals(op)) {
            attempt.validate();
        } else if ("markQuoted".equals(op)) {
            attempt.markQuoted();
        } else if ("reserve".equals(op)) {
            ledger.reserve(attempt, access);
        } else if ("commit".equals(op)) {
            ledger.commit(attempt);
        } else if ("complete".equals(op)) {
            ledger.complete(attempt);
        } else if ("fail".equals(op)) {
            ledger.fail(attempt, access);
        } else if ("cancel".equals(op)) {
            ledger.cancel(attempt, access);
        } else if ("expire".equals(op)) {
            ledger.expireOlderThan(1000L, 10L, access);
        } else {
            throw new IllegalArgumentException("unknown fixture op: " + op);
        }
    }

    // ---- 3.5.0 pure contract regression coverage (A3, A6, C1, C2) ----

    @Test
    void a3_floatBackedRefundSettlesAtRepresentableTargetAndSelfHealsLegacyResidue() {
        final float max = 500.0f;
        final float[] pool = {2.77f};
        final int[] credits = {0};
        final boolean[] throwBeforeMutation = {false};
        final double[] creditScale = {1.0d};
        ResourceAccess floatIrons = new ResourceAccess() {
            @Override public double current(UUID player, ResourceUnit unit) { return pool[0]; }
            @Override public double max(UUID player, ResourceUnit unit) { return max; }
            @Override public double expectedAfterDebit(ResourceUnit unit, double before, double amount) {
                return (double) ((float) before - (float) amount);
            }
            @Override public double expectedAfterCredit(ResourceUnit unit, double before, double amount) {
                return (double) ((float) before + (float) amount);
            }
            @Override public double debit(UUID player, ResourceUnit unit, double amount) {
                float before = pool[0];
                float after = Math.max(0.0f, before - (float) amount);
                pool[0] = after;
                return (double) before - (double) after;
            }
            @Override public double credit(UUID player, ResourceUnit unit, double amount) {
                credits[0]++;
                if (throwBeforeMutation[0]) throw new IllegalStateException("provider error before mutation");
                float before = pool[0];
                float after = Math.min(max, before + (float) (amount * creditScale[0]));
                pool[0] = after;
                return (double) after - (double) before;
            }
        };

        UUID player = UUID.randomUUID();
        CostQuote quote = new CostQuote(new ResourceAmount(ResourceUnit.IRONS_MANA, 1.0d), List.of(),
            List.of(new ResourceAmount(ResourceUnit.IRONS_MANA, 1.0d)), 1);
        AttemptLedger ledger = new AttemptLedger();
        CastAttempt attempt = ledger.open(player, "book", 0, quote, 0L);
        attempt.validate();
        attempt.markQuoted();
        ledger.reserve(attempt, floatIrons);
        assertEquals(1.77f, pool[0]);

        // Regen between reserve and cancel crosses the float32 ULP step at 8.0f.
        pool[0] += 5.3f;
        assertEquals(7.07f, pool[0]);

        ledger.cancel(attempt, floatIrons);
        assertEquals(8.07f, pool[0]);
        assertTrue(attempt.remainingRefunds().isEmpty(), "representable float refund must settle on first credit");
        assertTrue(attempt.isReleased());
        assertEquals(0, ledger.openCount());
        assertEquals(1, credits[0]);

        for (int i = 0; i < 30; i++) {
            ledger.cancel(attempt, floatIrons);
        }
        assertEquals(8.07f, pool[0]);
        assertEquals(1, credits[0], "must never double-credit");

        // Pre-fix sub-ULP residue must not clear if credit throws before mutation, but self-heals when clean.
        AttemptLedger restored = new AttemptLedger();
        restored.restore(UUID.randomUUID(), player,
            List.of(new ResourceAmount(ResourceUnit.IRONS_MANA, 4.76837158203125E-7d)), java.util.Set.of());
        CastAttempt residue = restored.openFor(player).get(0);
        throwBeforeMutation[0] = true;
        restored.cancel(residue, floatIrons);
        assertFalse(residue.isReleased(), "throwing credit must never clear an obligation");
        throwBeforeMutation[0] = false;
        restored.cancel(residue, floatIrons);
        assertTrue(residue.isReleased());
        assertEquals(0, restored.openCount());

        // A genuinely partial/vetoed credit where the pool has room must remain owed.
        creditScale[0] = 0.0d;
        AttemptLedger vetoed = new AttemptLedger();
        CastAttempt shortAttempt = vetoed.open(player, "book", 0, quote, 0L);
        shortAttempt.validate();
        shortAttempt.markQuoted();
        vetoed.reserve(shortAttempt, floatIrons);
        vetoed.cancel(shortAttempt, floatIrons);
        assertFalse(shortAttempt.isReleased());
        assertFalse(shortAttempt.remainingRefunds().isEmpty());
    }

    @Test
    void c1_lazyConversionAndIntentionalRoundingPreserveFreeCastsAndAvoidSplitInflation() {
        CostRules issEqual = CostRules.of("iss_primary", 1.0d, 1.0d, 0.5d, 0.5d,
            ConversionKind.EQUAL_PERCENT, 1.0d, RoundingRule.HALF_UP, 1);
        CostQuote issNative = StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.IRONS_MANA, 20.0d), issEqual, CarrierPolicy.NATIVE_ONLY, 0.0d, 200.0d);
        assertEquals(List.of(new ResourceAmount(ResourceUnit.IRONS_MANA, 20.0d)), issNative.legs());

        CostRules arsEqual = CostRules.of("ars_primary", 1.0d, 1.0d, 0.5d, 0.5d,
            ConversionKind.EQUAL_PERCENT, 1.0d, RoundingRule.HALF_UP, 1);
        CostQuote arsNative = StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 20.0d), arsEqual, CarrierPolicy.NATIVE_ONLY, 200.0d, 0.0d);
        assertEquals(List.of(new ResourceAmount(ResourceUnit.ARS_MANA, 20.0d)), arsNative.legs());

        CostRules separateZeroForeign = CostRules.of("separate", 1.0d, 1.0d, 1.0d, 0.0d,
            ConversionKind.EQUAL_PERCENT, 1.0d, RoundingRule.HALF_UP, 1);
        CostQuote zeroForeign = StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 20.0d), separateZeroForeign,
            CarrierPolicy.REUSABLE_BOOK_SEMANTICS, 200.0d, 0.0d);
        assertEquals(List.of(new ResourceAmount(ResourceUnit.ARS_MANA, 20.0d),
            new ResourceAmount(ResourceUnit.IRONS_MANA, 0.0d)), zeroForeign.legs());

        CostRules disabled = CostRules.of("disabled", 1.0d, 1.0d, 0.5d, 0.5d,
            ConversionKind.EQUAL_PERCENT, 1.25d, RoundingRule.HALF_UP, 1);
        assertEquals(25.0d, StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 20.0d), disabled,
            CarrierPolicy.REUSABLE_BOOK_SEMANTICS, 0.0d, 0.0d).total(ResourceUnit.ARS_MANA), TOLERANCE);

        assertThrows(IllegalArgumentException.class, () -> StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 20.0d), issEqual,
            CarrierPolicy.REUSABLE_BOOK_SEMANTICS, 0.0d, 200.0d));
        assertThrows(IllegalArgumentException.class, () -> StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.IRONS_MANA, 20.0d), arsEqual,
            CarrierPolicy.REUSABLE_BOOK_SEMANTICS, 200.0d, 0.0d));

        CostRules flatLow = CostRules.of("iss_primary", 0.01d, 1.0d, 0.5d, 0.5d,
            ConversionKind.FLAT_LEGACY, 1.0d, RoundingRule.HALF_UP, 1);
        assertEquals(0.0d, StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 0.0d), flatLow, CarrierPolicy.NATIVE_ONLY, 100.0d, 100.0d).total(ResourceUnit.IRONS_MANA), TOLERANCE);
        assertEquals(1.0d, StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 1.0d), flatLow, CarrierPolicy.NATIVE_ONLY, 100.0d, 100.0d).total(ResourceUnit.IRONS_MANA), TOLERANCE);
        assertEquals(1.0d, StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 49.0d), flatLow, CarrierPolicy.NATIVE_ONLY, 100.0d, 100.0d).total(ResourceUnit.IRONS_MANA), TOLERANCE);
        assertEquals(1.0d, StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 50.0d), flatLow, CarrierPolicy.NATIVE_ONLY, 100.0d, 100.0d).total(ResourceUnit.IRONS_MANA), TOLERANCE);

        CostRules sepUnit = CostRules.of("separate", 1.0d, 1.0d, 0.0d, 0.0d,
            ConversionKind.FLAT_LEGACY, 1.0d, RoundingRule.HALF_UP, 1);
        assertTrue(sepUnit.sharesNormalized());
        CostQuote unitSplit = StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 1.0d), sepUnit, CarrierPolicy.REUSABLE_BOOK_SEMANTICS, 100.0d, 100.0d);
        assertEquals(1.0d, unitSplit.total(ResourceUnit.ARS_MANA) + unitSplit.total(ResourceUnit.IRONS_MANA), TOLERANCE);

        CostRules sepLow = CostRules.of("separate", 0.01d, 1.0d, 0.25d, 0.75d,
            ConversionKind.FLAT_LEGACY, 1.0d, RoundingRule.HALF_UP, 1);
        CostQuote lowSplit = StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 1.0d), sepLow, CarrierPolicy.REUSABLE_BOOK_SEMANTICS, 100.0d, 100.0d);
        assertEquals(1.0d, lowSplit.total(ResourceUnit.IRONS_MANA), TOLERANCE);

        CostRules sepFlat = CostRules.of("separate", 2.5d, 1.0d, 0.5d, 0.5d,
            ConversionKind.FLAT_LEGACY, 1.0d, RoundingRule.HALF_UP, 1);
        assertThrows(IllegalArgumentException.class, () -> StandardQuotePolicy.INSTANCE.quote(
            new ResourceAmount(ResourceUnit.ARS_MANA, 2_000_000_000.0d), sepFlat,
            CarrierPolicy.REUSABLE_BOOK_SEMANTICS, 100.0d, 100.0d));
    }

    @Test
    void c2_sweepFinalizesCommittedAttemptsOnceAndContinuesAcrossAdapterFaults() {
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID playerC = UUID.randomUUID();
        FakeAccess access = new FakeAccess();
        access.balances.put(ResourceUnit.ARS_MANA, 200.0d);
        access.balances.put(ResourceUnit.IRONS_MANA, 200.0d);

        AttemptLedger ledger = new AttemptLedger();
        CostQuote qA = new CostQuote(new ResourceAmount(ResourceUnit.ARS_MANA, 25.0d), List.of(),
            List.of(new ResourceAmount(ResourceUnit.ARS_MANA, 25.0d)), 1);
        CostQuote qB = new CostQuote(new ResourceAmount(ResourceUnit.IRONS_MANA, 30.0d), List.of(),
            List.of(new ResourceAmount(ResourceUnit.IRONS_MANA, 30.0d)), 1);
        CostQuote qC = new CostQuote(new ResourceAmount(ResourceUnit.ARS_MANA, 40.0d), List.of(),
            List.of(new ResourceAmount(ResourceUnit.ARS_MANA, 40.0d)), 1);

        CastAttempt committedA = ledger.open(playerA, "bookA", 0, qA, 0L);
        committedA.validate();
        committedA.markQuoted();
        ledger.reserve(committedA, access);
        ledger.commit(committedA);

        CastAttempt reservedB = ledger.open(playerB, "bookB", 0, qB, 0L);
        reservedB.validate();
        reservedB.markQuoted();
        ledger.reserve(reservedB, access);

        CastAttempt faultingC = ledger.open(playerC, "bookC", 0, qC, 0L);
        faultingC.validate();
        faultingC.markQuoted();
        ledger.reserve(faultingC, access);

        ResourceAccess flaky = new ResourceAccess() {
            @Override public boolean canCredit(UUID player, ResourceUnit unit) {
                if (player.equals(playerC)) throw new IllegalStateException("canCredit unavailable");
                return access.canCredit(player, unit);
            }
            @Override public double current(UUID player, ResourceUnit unit) { return access.current(player, unit); }
            @Override public double max(UUID player, ResourceUnit unit) { return access.max(player, unit); }
            @Override public double debit(UUID player, ResourceUnit unit, double amount) { return access.debit(player, unit, amount); }
            @Override public double credit(UUID player, ResourceUnit unit, double amount) { return access.credit(player, unit, amount); }
        };

        List<CastAttempt> swept = ledger.expireOlderThan(101L, 100L, flaky);
        assertEquals(3, swept.size());
        assertEquals(AttemptState.COMPLETED, committedA.state());
        assertEquals(AttemptState.CANCELLED, reservedB.state());
        assertEquals(AttemptState.CANCELLED, faultingC.state());
        assertFalse(faultingC.isReleased());
        assertTrue(reservedB.isReleased());
        assertEquals(135.0d, access.current(playerA, ResourceUnit.ARS_MANA), TOLERANCE,
            "200 start - 25 kept by committedA - 40 held by faultingC = 135 remaining");
        assertEquals(200.0d, access.current(playerB, ResourceUnit.IRONS_MANA), TOLERANCE);
        assertEquals(1, ledger.openCount());

        // Repeated completion after expire must throw cleanly (COMPLETED -> COMPLETED is illegal) without touching balances.
        assertThrows(IllegalStateException.class, () -> ledger.complete(committedA));
        // Operator recovery acknowledgement works on known-only stuck obligations too (A6).
        ledger.forgetRecovery(faultingC);
        assertEquals(0, ledger.openCount());
    }
}
