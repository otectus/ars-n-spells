package com.otectus.arsnspells.casting;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.otectus.arsnspells.contract.AttemptLedger;
import com.otectus.arsnspells.contract.ResourceAccess;
import com.otectus.arsnspells.contract.ResourceAmount;
import com.otectus.arsnspells.contract.ResourceUnit;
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
