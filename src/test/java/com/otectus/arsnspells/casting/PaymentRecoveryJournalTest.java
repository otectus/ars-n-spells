package com.otectus.arsnspells.casting;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.otectus.arsnspells.contract.AttemptLedger;
import com.otectus.arsnspells.contract.CompatibilityStatus;
import com.otectus.arsnspells.contract.PaymentOpenFailurePolicy;
import com.otectus.arsnspells.contract.ResourceAccess;
import com.otectus.arsnspells.contract.ResourceAmount;
import com.otectus.arsnspells.contract.ResourceUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PaymentRecoveryJournalTest {
    @TempDir Path temp;

    @AfterEach
    void resetRecoveryState() {
        PaymentRecovery.resetForTest();
        CastLedger.providerInstalledOverrideForTest = null;
    }

    @Test
    void replacementRefusalPreservesMeasuredCreditAcrossRestarts() throws IOException {
        Path primary = temp.resolve("recovery.json");
        Path alternate = temp.resolve("recovery.json.alternate");
        Files.createDirectory(primary);
        var pending = new PaymentRecoveryJournal.Snapshot(2, obligation(17.5, false));
        PaymentRecoveryJournal.save(primary, pending);
        assertEquals(pending, PaymentRecoveryJournal.load(primary).snapshot());
        Files.delete(primary); // repair the refused target
        Path interrupted = temp.resolve(".ans-payment-interrupted.tmp");
        Files.writeString(interrupted, "{\"version\":2");
        assertEquals(pending, PaymentRecoveryJournal.load(primary).snapshot());
        var marked = new PaymentRecoveryJournal.Snapshot(3, obligation(17.5, true));
        PaymentRecoveryJournal.save(primary, marked);
        assertEquals(marked, PaymentRecoveryJournal.load(primary).snapshot());
        var completed = new PaymentRecoveryJournal.Snapshot(4, new JsonArray());
        PaymentRecoveryJournal.save(primary, completed);
        assertEquals(completed, PaymentRecoveryJournal.load(primary).snapshot());
        assertEquals(completed, PaymentRecoveryJournal.load(primary).snapshot());
    }

    @Test
    void readsVersionOneAndMarksDamagedFallback() throws IOException {
        Path primary = temp.resolve("recovery.json");
        JsonArray rows = obligation(3, false);
        Files.writeString(primary, "{\"version\":1,\"obligations\":" + rows + "}");
        assertEquals(rows, PaymentRecoveryJournal.load(primary).snapshot().obligations());
        PaymentRecoveryJournal.save(primary, new PaymentRecoveryJournal.Snapshot(1, obligation(3, true)));
        Files.writeString(temp.resolve("recovery.json.alternate"), "{\"version\":2}");
        assertTrue(PaymentRecoveryJournal.load(primary).damagedSlot());
        assertEquals(rows, PaymentRecoveryJournal.load(primary).snapshot().obligations());
    }

    @Test
    void creditWaitsForItsDurableMarkerAndUsesTheActualObservedAmount() {
        UUID id = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        boolean[] online = {false};
        boolean[] writable = {false};
        int[] checkpoints = {0};
        double[] pool = {7};
        ResourceAccess access = new ResourceAccess() {
            @Override public boolean canCredit(UUID id, ResourceUnit unit) { return online[0]; }
            @Override public double current(UUID id, ResourceUnit unit) { return pool[0]; }
            @Override public double max(UUID id, ResourceUnit unit) { return 100; }
            @Override public double debit(UUID id, ResourceUnit unit, double amount) { throw new AssertionError(); }
            @Override public double credit(UUID id, ResourceUnit unit, double amount) {
                double moved = Math.min(2, amount);
                pool[0] += moved;
                return moved;
            }
        };
        var ledger = new AttemptLedger((attempt, unit) -> {
            checkpoints[0]++;
            return writable[0];
        });
        ledger.restore(id, player, List.of(new ResourceAmount(ResourceUnit.ARS_MANA, 3)), Set.of());
        var attempt = ledger.openFor(player).get(0);
        ledger.cancel(attempt, access);
        assertEquals(0, checkpoints[0], "the offline player's obligation can wait without writing a marker");
        assertEquals(List.of(new ResourceAmount(ResourceUnit.ARS_MANA, 3)), attempt.remainingRefunds());
        online[0] = true;
        ledger.cancel(attempt, access);
        assertEquals(1, checkpoints[0]);
        assertEquals(7, pool[0]);
        writable[0] = true;
        ledger.cancel(attempt, access);
        assertEquals(9, pool[0]);
        assertEquals(List.of(new ResourceAmount(ResourceUnit.ARS_MANA, 1)), attempt.remainingRefunds());
        ledger.cancel(attempt, access);
        ledger.cancel(attempt, access);
        assertEquals(10, pool[0]);
        assertTrue(ledger.allOpen().isEmpty());
    }

    @Test
    void unavailableProviderDoesNotLookLikeAFullPool() {
        UUID player = UUID.randomUUID();
        var ledger = new AttemptLedger();
        var debt = new ResourceAmount(ResourceUnit.IRONS_MANA, 17);
        ledger.restore(UUID.randomUUID(), player, List.of(debt), Set.of());
        ResourceAccess access = new ResourceAccess() {
            @Override public boolean canCredit(UUID id, ResourceUnit unit) { return false; }
            @Override public double current(UUID id, ResourceUnit unit) { return 100; }
            @Override public double max(UUID id, ResourceUnit unit) { return 100; }
            @Override public double debit(UUID id, ResourceUnit unit, double amount) { throw new AssertionError(); }
            @Override public double credit(UUID id, ResourceUnit unit, double amount) { throw new AssertionError(); }
        };

        assertTrue(CastLedger.blocksPayment(ledger, player, () -> access));
        assertEquals(List.of(debt), ledger.openFor(player).get(0).remainingRefunds());
    }

    @Test
    void a6_paginationPlayerFilterLiveAlternativeAndRollbackAcrossServerTransitions() throws IOException {
        Path worldDir = temp.resolve("world");
        Path journal = worldDir.resolve("data/ars_n_spells-payment-recovery.json");
        PaymentRecovery.initJournal(journal, null);

        UUID playerA = UUID.fromString("10000000-0000-0000-0000-000000000001");
        UUID playerB = UUID.fromString("20000000-0000-0000-0000-000000000002");
        CastLedger.providerInstalledOverrideForTest = unit -> unit == ResourceUnit.ARS_MANA;

        // Seed 35 quarantined entries (25 for playerA, 10 for playerB) plus native & alternative legs (>32 rows total).
        for (int i = 0; i < 35; i++) {
            UUID id = new UUID(0L, i + 1L);
            UUID who = i < 25 ? playerA : playerB;
            CastLedger.ledger().restore(id, who, List.of(), Set.of(ResourceUnit.ARS_MANA));
        }

        UUID retryableNativeId = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
        CastLedger.ledger().restore(retryableNativeId, playerA, List.of(new ResourceAmount(ResourceUnit.ARS_MANA, 12)), Set.of());

        UUID removedIronsId = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001");
        CastLedger.ledger().restore(removedIronsId, playerA, List.of(new ResourceAmount(ResourceUnit.IRONS_MANA, 15)), Set.of());

        UUID mixedId = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
        CastLedger.ledger().restore(mixedId, playerB, List.of(
            new ResourceAmount(ResourceUnit.ARS_MANA, 8),
            new ResourceAmount(ResourceUnit.IRONS_MANA, 5)), Set.of(ResourceUnit.IRONS_MANA));

        // Live unresolved alternative leg with unavailable provider credit.
        UUID altId = UUID.fromString("dddddddd-0000-0000-0000-000000000001");
        double[] lpBal = {100};
        ResourceAccess unavailableAlt = new ResourceAccess() {
            @Override public boolean canCredit(UUID id, ResourceUnit unit) { return false; }
            @Override public double current(UUID id, ResourceUnit unit) { return lpBal[0]; }
            @Override public double max(UUID id, ResourceUnit unit) { return 100; }
            @Override public double debit(UUID id, ResourceUnit unit, double amount) { lpBal[0] -= amount; return amount; }
            @Override public double credit(UUID id, ResourceUnit unit, double amount) { return 0; }
        };
        assertTrue(AlternativePayment.reserve(altId, playerB, ResourceUnit.LP, 10, unavailableAlt,
            CompatibilityStatus.verified("lp"), PaymentOpenFailurePolicy.REFUSE).allowsCast());
        assertEquals(0.0d, AlternativePayment.release(altId, unavailableAlt));

        PaymentRecovery.StatusPage page1 = PaymentRecovery.statusReport(null, null, 1);
        PaymentRecovery.StatusPage page2 = PaymentRecovery.statusReport(null, null, 2);
        assertEquals(39, page1.totalCount());
        assertEquals(2, page1.totalPages());
        assertEquals(32, page1.items().size());
        assertEquals(7, page2.items().size(), "entries 33-39 must be accessible via pagination");

        PaymentRecovery.StatusPage filteredB = PaymentRecovery.statusReport(null, playerB, 1);
        assertEquals(12, filteredB.totalCount());
        assertTrue(filteredB.items().stream().anyMatch(item -> item.attemptId().equals(altId)
            && "alternative".equals(item.source()) && "PROVIDER_UNAVAILABLE".equals(item.reason())));

        // Healthy retryable known debt (ARS_MANA) must NOT be erased blindly.
        assertFalse(PaymentRecovery.acknowledgeInternal("op", null, retryableNativeId).success());

        // Removed Iron's known debt, live unavailable alternative leg, and mixed leg's unknown part CAN be reconciled.
        assertTrue(PaymentRecovery.acknowledgeInternal("op", null, removedIronsId).success());
        assertTrue(PaymentRecovery.acknowledgeInternal("op", null, altId).success());
        assertNull(AlternativePayment.peek(altId));

        assertTrue(PaymentRecovery.acknowledgeInternal("op", null, mixedId).success());
        var survivingMixed = CastLedger.ledger().openFor(playerB).stream()
            .filter(a -> a.attemptId().equals(mixedId)).findFirst().orElseThrow();
        assertTrue(survivingMixed.unknownUnits().isEmpty());
        assertEquals(List.of(new ResourceAmount(ResourceUnit.ARS_MANA, 8)), survivingMixed.remainingRefunds());

        // Write failure during acknowledge rolls back the removal across all stores.
        UUID rollbackId = new UUID(0L, 1L);
        Path altSlot = journal.resolveSibling("ars_n_spells-payment-recovery.json.alternate");
        Path emergencySlot = worldDir.resolve("ars_n_spells-payment-recovery.json.emergency");
        Files.deleteIfExists(journal);
        Files.deleteIfExists(altSlot);
        Files.createDirectory(journal);
        Files.createDirectory(altSlot);
        Files.createDirectory(emergencySlot);
        assertFalse(PaymentRecovery.acknowledgeInternal("op", null, rollbackId).success());
        assertTrue(CastLedger.ledger().openFor(playerA).stream().anyMatch(a -> a.attemptId().equals(rollbackId)),
            "failed acknowledge checkpoint must roll back the open attempt");
        Files.deleteIfExists(journal);
        Files.deleteIfExists(altSlot);
        Files.deleteIfExists(emergencySlot);

        // Damaged slot heal + server-to-server isolation:
        assertTrue(PaymentRecovery.acknowledgeInternal("op", null, rollbackId).success());
        Files.writeString(altSlot, "{\"version\":2}");
        assertTrue(PaymentRecoveryJournal.load(journal).damagedSlot());
        PaymentRecovery.initJournal(journal, null);
        assertFalse(PaymentRecoveryJournal.load(journal).damagedSlot(), "damaged slot must be repaired on restart checkpoint");
        assertTrue(Files.isRegularFile(journal));
        assertTrue(Files.isRegularFile(altSlot));
        PaymentRecovery.resetForTest();
        assertTrue(PaymentRecovery.collectObligations(null).isEmpty(), "server stop must isolate state from next server");

        // Unsupported version refuses cleanly and disables payments until replaced.
        Path badDir = temp.resolve("bad-world/data/ars_n_spells-payment-recovery.json");
        Files.createDirectories(badDir.getParent());
        Files.writeString(badDir, "{\"version\":99,\"obligations\":[]}");
        PaymentRecovery.initJournal(badDir, null);
        assertFalse(PaymentRecovery.available());
    }

    private static JsonArray obligation(double amount, boolean uncertain) {
        JsonObject leg = new JsonObject();
        leg.addProperty("unit", "ARS_MANA");
        leg.addProperty("amount", amount);
        JsonObject row = new JsonObject();
        row.addProperty("attempt", "5d16a883-9c6b-4a3f-a367-cbc5a6fb26e1");
        row.addProperty("player", "2b904ace-8859-4abd-902d-28083ba798f6");
        JsonArray legs = new JsonArray();
        legs.add(leg);
        row.add("remaining", legs);
        JsonArray unknown = new JsonArray();
        if (uncertain) unknown.add("ARS_MANA");
        row.add("unknown", unknown);
        JsonArray rows = new JsonArray();
        rows.add(row);
        return rows;
    }
}
