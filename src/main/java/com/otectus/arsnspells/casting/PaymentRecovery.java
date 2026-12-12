package com.otectus.arsnspells.casting;

import com.google.gson.*;
import com.otectus.arsnspells.contract.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.server.*;
import java.nio.file.Path;
import java.io.IOException;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Persists unresolved compensation. A persisted credit is marked uncertain before touching its provider. */
@Mod.EventBusSubscriber(modid = "ars_n_spells")
public final class PaymentRecovery {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(PaymentRecovery.class);
    private static final Gson JSON = new Gson();
    private static final Map<Path, PaymentRecoveryJournal.Snapshot> UNSAVED = new HashMap<>();
    private static final Map<UUID, JsonObject> QUARANTINED = new TreeMap<>();
    private static final Map<UUID, ResourceUnit> MOVING = new HashMap<>();
    private static PaymentRecoveryJournal.Snapshot durable;
    private static Path file;
    private static boolean readable;
    private static boolean writeFailed;
    private static int ticks;

    private PaymentRecovery() {}

    public static boolean available() { return file == null || readable && !writeFailed; }

    static boolean blocksPlayer(UUID player) {
        return QUARANTINED.values().stream().anyMatch(row -> player.toString().equals(row.get("player").getAsString()));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void started(ServerStartedEvent event) {
        CastLedger.ledger().clear();
        QUARANTINED.clear();
        writeFailed = false;
        ticks = 0;
        file = event.getServer().getWorldPath(LevelResource.ROOT)
            .resolve("data/ars_n_spells-payment-recovery.json").toAbsolutePath().normalize();
        readable = true;
        try {
            var retained = UNSAVED.get(file);
            var loaded = retained == null ? PaymentRecoveryJournal.load(file) : new PaymentRecoveryJournal.Read(retained, false);
            durable = loaded.snapshot();
            Set<UUID> seen = new HashSet<>();
            for (JsonElement element : durable.obligations()) {
                JsonObject row = element.getAsJsonObject();
                UUID id = UUID.fromString(row.get("attempt").getAsString());
                UUID player = UUID.fromString(row.get("player").getAsString());
                if (!seen.add(id)) throw new IOException("Duplicate recovery attempt " + id);
                restore(row, id, player, loaded.damagedSlot());
            }
            if (retained != null || loaded.damagedSlot()) {
                if (loaded.damagedSlot()) LOG.warn("[CastPayment] Recovery slot damaged; remaining movements require operator review");
                checkpoint(true);
            }
            if (seen.size() > 0) LOG.info("[CastPayment] Restored {} unresolved obligations", seen.size());
        } catch (IOException | RuntimeException error) {
            CastLedger.ledger().clear();
            QUARANTINED.clear();
            readable = false;
            LOG.error("[CastPayment] Cannot read the recovery journal; payments are suspended and the journal was preserved", error);
        }
    }

    private static void restore(JsonObject row, UUID id, UUID player, boolean damagedSlot) {
        if (damagedSlot) {
            JsonObject quarantined = row.deepCopy();
            quarantined.addProperty("quarantined", true);
            QUARANTINED.put(id, quarantined);
            return;
        }
        List<ResourceAmount> remaining = new ArrayList<>();
        Set<ResourceUnit> unknown = EnumSet.noneOf(ResourceUnit.class);
        try {
            for (JsonElement value : row.getAsJsonArray("remaining")) {
                JsonObject leg = value.getAsJsonObject();
                remaining.add(new ResourceAmount(restartUnit(leg.get("unit").getAsString()), leg.get("amount").getAsDouble()));
            }
            for (JsonElement value : row.getAsJsonArray("unknown")) unknown.add(restartUnit(value.getAsString()));
        } catch (IllegalArgumentException unsupported) {
            // LP/Aura receipts have provider-local context. Unknown units also stay intact for review.
            JsonObject quarantined = row.deepCopy();
            quarantined.addProperty("quarantined", true);
            QUARANTINED.put(id, quarantined);
            return;
        }
        if (row.has("quarantined")) QUARANTINED.put(id, row.deepCopy());
        else if (!remaining.isEmpty() || !unknown.isEmpty()) CastLedger.ledger().restore(id, player, remaining, unknown);
    }

    private static ResourceUnit restartUnit(String id) {
        ResourceUnit unit = ResourceUnit.valueOf(id);
        if (unit != ResourceUnit.ARS_MANA && unit != ResourceUnit.IRONS_MANA)
            throw new IllegalArgumentException("Provider receipt required for " + id);
        return unit;
    }

    // Only previously published credits can replay across a process failure. A durable uncertainty
    // marker is written before retrying one, and replaced with the measured result at checkpoint.
    static boolean beforeCredit(CastAttempt attempt, ResourceUnit unit) {
        if (file == null) return true;
        if (!readable) return false;
        String id = attempt.attemptId().toString();
        for (JsonElement element : durable.obligations()) {
            JsonObject row = element.getAsJsonObject();
            if (id.equals(row.get("attempt").getAsString())) {
                MOVING.put(attempt.attemptId(), unit);
                if (checkpoint(true)) return true;
                MOVING.remove(attempt.attemptId());
                return false;
            }
        }
        return true;
    }

    static void afterCredit(CastAttempt attempt, ResourceUnit unit) {
        MOVING.remove(attempt.attemptId(), unit);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (readable && ++ticks % 20 == 0) checkpoint(false);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void stopping(ServerStoppingEvent event) {
        if (!readable) return;
        AlternativePayment.releaseAll();
        var ledger = CastLedger.ledger();
        var access = CastLedger.forServer(event.getServer());
        for (CastAttempt attempt : ledger.allOpen()) {
            if (attempt.state() == AttemptState.COMMITTED) ledger.complete(attempt);
            else ledger.cancel(attempt, access);
        }
        if (!checkpoint(false)) {
            // Preserve the measured state for an integrated-server restart in the same process.
            // The durable slots (including any pre-credit markers) remain intact on disk.
            UNSAVED.put(file, new PaymentRecoveryJournal.Snapshot(durable.revision() + 1, obligations()));
        }
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        CastLedger.ledger().clear();
        AlternativePayment.clearAfterSave();
        QUARANTINED.clear();
        MOVING.clear();
        file = null;
        durable = null;
    }

    private static JsonArray obligations() {
        Map<UUID, JsonObject> rows = new TreeMap<>(QUARANTINED);
        for (CastAttempt attempt : CastLedger.ledger().allOpen()) {
            if (!attempt.state().isTerminal() || attempt.isReleased()) continue;
            var remaining = attempt.remainingRefunds();
            Set<ResourceUnit> unknown = EnumSet.noneOf(ResourceUnit.class);
            unknown.addAll(attempt.unknownUnits());
            ResourceUnit moving = MOVING.get(attempt.attemptId());
            if (moving != null) unknown.add(moving);
            if (!remaining.isEmpty() || !unknown.isEmpty())
                rows.put(attempt.attemptId(), row(attempt.attemptId(), attempt.playerId(), remaining, unknown));
        }
        for (var leg : AlternativePayment.allOpen()) {
            if (leg.releaseRequested() && (leg.remaining() > 0 || leg.unknown()))
                rows.put(leg.attemptId(), row(leg.attemptId(), leg.playerId(),
                    List.of(new ResourceAmount(leg.unit(), leg.remaining())), Set.of(leg.unit())));
        }
        JsonArray array = new JsonArray();
        rows.values().forEach(array::add);
        return array;
    }

    private static JsonObject row(UUID attempt, UUID player, List<ResourceAmount> remaining, Set<ResourceUnit> unknown) {
        JsonObject row = new JsonObject();
        row.addProperty("attempt", attempt.toString());
        row.addProperty("player", player.toString());
        row.add("remaining", JSON.toJsonTree(remaining));
        row.add("unknown", JSON.toJsonTree(unknown.stream().sorted().toList()));
        return row;
    }

    private static boolean checkpoint(boolean force) {
        JsonArray rows = obligations();
        if (!force && rows.equals(durable.obligations()) && !writeFailed) return true;
        var next = new PaymentRecoveryJournal.Snapshot(durable.revision() + 1, rows);
        try {
            PaymentRecoveryJournal.save(file, next);
            durable = next;
            writeFailed = false;
            UNSAVED.remove(file);
            return true;
        } catch (IOException failure) {
            if (!writeFailed) LOG.error("[CastPayment] Recovery checkpoint failed; new payments are suspended. Pending records: {}", rows, failure);
            writeFailed = true;
            return false;
        }
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ans").then(Commands.literal("payment_recovery")
            .requires(source -> source.hasPermission(4))
            .then(Commands.literal("status").executes(context -> status(context.getSource())))
            .then(Commands.literal("acknowledge").then(Commands.argument("attempt", UuidArgument.uuid())
                .executes(context -> acknowledge(context.getSource(), UuidArgument.getUuid(context, "attempt")))))));
    }

    private static int status(CommandSourceStack source) {
        var rows = obligations();
        source.sendSuccess(() -> Component.translatable("ars_n_spells.payment_recovery.status", available(), rows.size()), false);
        for (int i = 0; i < Math.min(32, rows.size()); i++) {
            JsonObject row = rows.get(i).getAsJsonObject();
            source.sendSuccess(() -> Component.literal(row.toString()), false);
        }
        return rows.size();
    }

    private static int acknowledge(CommandSourceStack source, UUID id) {
        JsonObject row = QUARANTINED.remove(id);
        CastAttempt attempt = CastLedger.ledger().allOpen().stream()
            .filter(candidate -> candidate.attemptId().equals(id) && !candidate.unknownUnits().isEmpty())
            .findFirst().orElse(null);
        if (!readable || row == null && attempt == null) {
            if (row != null) QUARANTINED.put(id, row);
            source.sendFailure(Component.translatable("ars_n_spells.payment_recovery.no_quarantine", id));
            return 0;
        }
        if (attempt != null) {
            var ledger = CastLedger.ledger();
            ledger.forgetRecovery(attempt);
            List<ResourceAmount> stillOwed = attempt.remainingRefunds().stream()
                .filter(leg -> !attempt.unknownUnits().contains(leg.unit())).toList();
            if (!stillOwed.isEmpty()) ledger.restore(id, attempt.playerId(), stillOwed, Set.of());
        }
        if (!checkpoint(true)) {
            if (row != null) QUARANTINED.put(id, row);
            if (attempt != null) CastLedger.ledger().restore(id, attempt.playerId(), attempt.remainingRefunds(), attempt.unknownUnits());
            source.sendFailure(Component.translatable("ars_n_spells.payment_recovery.save_failed"));
            return 0;
        }
        LOG.info("[CastPayment] {} manually resolved recovery attempt {}", source.getTextName(), id);
        source.sendSuccess(() -> Component.translatable("ars_n_spells.payment_recovery.acknowledged", id), false);
        return 1;
    }
}
