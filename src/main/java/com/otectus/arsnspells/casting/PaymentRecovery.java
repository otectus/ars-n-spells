package com.otectus.arsnspells.casting;

import com.google.gson.*;
import com.mojang.brigadier.arguments.IntegerArgumentType;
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

/**
 * Persists unresolved compensation across server restarts and provides operator reconciliation.
 *
 * <p>Durability boundary: alternative-payment legs ({@code LP}, {@code AURA}) capture session-local
 * provider receipts, so if unresolved across a restart they are quarantined for operator review rather
 * than auto-replayed against an arbitrary provider. Native {@code ARS_MANA} and {@code IRONS_MANA}
 * obligations stay retryable unless their movement became unknown or their provider was removed.
 * In-flight non-terminal reservations are cancelled/completed on clean stop or periodic expiry.
 */
@Mod.EventBusSubscriber(modid = "ars_n_spells")
public final class PaymentRecovery {
    static final int PAGE_SIZE = 32;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(PaymentRecovery.class);
    private static final Gson JSON = new Gson();
    private static final Map<Path, PaymentRecoveryJournal.Snapshot> UNSAVED = new HashMap<>();
    private static final Map<UUID, JsonObject> QUARANTINED = new TreeMap<>();
    private static final Map<UUID, ResourceUnit> MOVING = new HashMap<>();
    private static PaymentRecoveryJournal.Snapshot durable;
    private static Path file;
    private static MinecraftServer activeServer;
    private static boolean readable;
    private static boolean writeFailed;
    private static String unavailableReason;
    private static int ticks;

    record ObligationView(UUID attemptId, UUID playerId, String source, String reason,
                          List<ResourceAmount> remaining, Set<ResourceUnit> unknown, boolean acknowledgeable) {}

    record StatusPage(boolean available, String unavailableReason, int totalCount, int page, int totalPages,
                      int startIndex, int endIndex, List<ObligationView> items) {}

    record AcknowledgeOutcome(boolean success, String translationKey, Object[] args) {}

    private PaymentRecovery() {}

    public static boolean available() { return file == null || readable && !writeFailed; }

    static boolean blocksPlayer(UUID player) {
        return QUARANTINED.values().stream().anyMatch(row -> player.toString().equals(row.get("player").getAsString()));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void started(ServerStartedEvent event) {
        activeServer = event == null ? null : event.getServer();
        Path recoveryPath = activeServer == null ? null : activeServer.getWorldPath(LevelResource.ROOT)
            .resolve("data/ars_n_spells-payment-recovery.json").toAbsolutePath().normalize();
        initJournal(recoveryPath, activeServer);
    }

    static void initJournal(Path recoveryPath, MinecraftServer server) {
        activeServer = server;
        CastLedger.ledger().clear();
        AlternativePayment.clearAfterSave();
        QUARANTINED.clear();
        MOVING.clear();
        writeFailed = false;
        unavailableReason = null;
        ticks = 0;
        file = recoveryPath == null ? null : recoveryPath.toAbsolutePath().normalize();
        if (file == null) {
            durable = new PaymentRecoveryJournal.Snapshot(0, new JsonArray());
            readable = true;
            return;
        }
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
                checkpoint(true, loaded.damagedSlot());
            }
            if (seen.size() > 0) LOG.info("[CastPayment] Restored {} unresolved obligations", seen.size());
        } catch (IOException | RuntimeException error) {
            CastLedger.ledger().clear();
            AlternativePayment.clearAfterSave();
            QUARANTINED.clear();
            MOVING.clear();
            readable = false;
            unavailableReason = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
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
        boolean explicitQuarantine = row.has("quarantined")
            && row.get("quarantined").isJsonPrimitive()
            && row.get("quarantined").getAsJsonPrimitive().isBoolean()
            && row.get("quarantined").getAsJsonPrimitive().getAsBoolean();
        if (explicitQuarantine) QUARANTINED.put(id, row.deepCopy());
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
        MinecraftServer server = event == null ? activeServer : event.getServer();
        ResourceAccess access = server == null ? null : CastLedger.forServer(server);
        for (CastAttempt attempt : ledger.allOpen()) {
            if (attempt.state() == AttemptState.COMMITTED) {
                ledger.complete(attempt);
            } else if (access != null) {
                ledger.cancel(attempt, access);
                if (!attempt.isReleased()) CastLedger.releaseIfCapped(ledger, attempt, access);
            }
        }
        if (!checkpoint(false) && file != null && durable != null) {
            // Preserve the measured state for an integrated-server restart in the same process.
            // The durable slots (including any pre-credit markers) remain intact on disk.
            UNSAVED.put(file, new PaymentRecoveryJournal.Snapshot(durable.revision() + 1, obligations()));
        }
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        resetForTest();
    }

    static void resetForTest() {
        CastLedger.ledger().clear();
        AlternativePayment.clearAfterSave();
        QUARANTINED.clear();
        MOVING.clear();
        file = null;
        durable = null;
        activeServer = null;
        readable = false;
        writeFailed = false;
        unavailableReason = null;
        ticks = 0;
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
            if (leg.releaseRequested() && !leg.isSettled() && (leg.remaining() > 0 || leg.unknown())) {
                List<ResourceAmount> remaining = leg.remaining() > 0
                    ? List.of(new ResourceAmount(leg.unit(), leg.remaining()))
                    : List.of();
                Set<ResourceUnit> unknown = leg.unknown() ? EnumSet.of(leg.unit()) : EnumSet.noneOf(ResourceUnit.class);
                rows.put(leg.attemptId(), row(leg.attemptId(), leg.playerId(), remaining, unknown));
            }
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
        return checkpoint(force, false);
    }

    private static boolean checkpoint(boolean force, boolean repairDamaged) {
        if (file == null || durable == null) return true;
        JsonArray rows = obligations();
        if (!force && !repairDamaged && rows.equals(durable.obligations()) && !writeFailed) return true;
        var next = new PaymentRecoveryJournal.Snapshot(durable.revision() + 1, rows);
        try {
            PaymentRecoveryJournal.save(file, next, repairDamaged);
            durable = next;
            writeFailed = false;
            if (!repairDamaged) UNSAVED.remove(file);
            else UNSAVED.remove(file);
            return true;
        } catch (IOException failure) {
            if (!writeFailed) LOG.error("[CastPayment] Recovery checkpoint failed; new payments are suspended. Pending records: {}", rows, failure);
            writeFailed = true;
            unavailableReason = failure.getMessage() != null ? failure.getMessage() : "journal write failed";
            return false;
        }
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ans").then(Commands.literal("payment_recovery")
            .requires(source -> source.hasPermission(4))
            .then(Commands.literal("status")
                .executes(context -> status(context.getSource(), null, 1))
                .then(Commands.literal("page").then(Commands.argument("page", IntegerArgumentType.integer(1))
                    .executes(context -> status(context.getSource(), null, IntegerArgumentType.getInteger(context, "page")))))
                .then(Commands.literal("player").then(Commands.argument("player", UuidArgument.uuid())
                    .executes(context -> status(context.getSource(), UuidArgument.getUuid(context, "player"), 1))
                    .then(Commands.literal("page").then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(context -> status(context.getSource(), UuidArgument.getUuid(context, "player"),
                            IntegerArgumentType.getInteger(context, "page"))))))))
            .then(Commands.literal("acknowledge").then(Commands.argument("attempt", UuidArgument.uuid())
                .executes(context -> acknowledge(context.getSource(), UuidArgument.getUuid(context, "attempt")))))));
    }

    static List<ObligationView> collectObligations(MinecraftServer server) {
        Map<UUID, ObligationView> ordered = new TreeMap<>();
        for (var entry : QUARANTINED.entrySet()) {
            JsonObject row = entry.getValue();
            UUID attemptId = entry.getKey();
            UUID playerId = UUID.fromString(row.get("player").getAsString());
            List<ResourceAmount> remaining = parseRemaining(row);
            Set<ResourceUnit> unknown = parseUnknown(row);
            ordered.put(attemptId, new ObligationView(attemptId, playerId, "quarantined", "QUARANTINED",
                remaining, unknown, true));
        }
        for (CastAttempt attempt : CastLedger.ledger().allOpen()) {
            if (!attempt.state().isTerminal() || attempt.isReleased()) continue;
            List<ResourceAmount> remaining = attempt.remainingRefunds();
            Set<ResourceUnit> unknown = EnumSet.noneOf(ResourceUnit.class);
            unknown.addAll(attempt.unknownUnits());
            ResourceUnit moving = MOVING.get(attempt.attemptId());
            if (moving != null) unknown.add(moving);
            boolean anyProviderUnavailable = remaining.stream()
                .anyMatch(leg -> !unknown.contains(leg.unit()) && !CastLedger.isProviderInstalled(leg.unit()));
            String reason = !unknown.isEmpty()
                ? "UNKNOWN_MOVEMENT"
                : (anyProviderUnavailable ? "PROVIDER_UNAVAILABLE" : "AWAITING_RETRY");
            boolean acknowledgeable = !unknown.isEmpty() || anyProviderUnavailable;
            if (!remaining.isEmpty() || !unknown.isEmpty()) {
                ordered.put(attempt.attemptId(), new ObligationView(attempt.attemptId(), attempt.playerId(),
                    "native", reason, remaining, Set.copyOf(unknown), acknowledgeable));
            }
        }
        for (var leg : AlternativePayment.allOpen()) {
            if (!leg.releaseRequested() || leg.isSettled() || (leg.remaining() <= 0 && !leg.unknown())) continue;
            List<ResourceAmount> remaining = leg.remaining() > 0
                ? List.of(new ResourceAmount(leg.unit(), leg.remaining()))
                : List.of();
            Set<ResourceUnit> unknown = leg.unknown() ? EnumSet.of(leg.unit()) : EnumSet.noneOf(ResourceUnit.class);
            boolean providerInstalled = CastLedger.isProviderInstalled(leg.unit());
            boolean playerOnline = server != null && server.getPlayerList().getPlayer(leg.playerId()) != null;
            boolean canCreditNow = canCreditAlternativeLeg(leg);
            boolean acknowledgeable = leg.unknown() || !providerInstalled || (!canCreditNow && playerOnline);
            String reason = leg.unknown()
                ? "UNKNOWN_MOVEMENT"
                : (acknowledgeable ? "PROVIDER_UNAVAILABLE" : "AWAITING_RETRY");
            ordered.put(leg.attemptId(), new ObligationView(leg.attemptId(), leg.playerId(),
                "alternative", reason, remaining, Set.copyOf(unknown), acknowledgeable));
        }
        return List.copyOf(ordered.values());
    }

    private static boolean canCreditAlternativeLeg(AlternativePayment.Leg leg) {
        if (leg.access() == null) return false;
        try {
            return leg.access().canCredit(leg.playerId(), leg.unit());
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private static List<ResourceAmount> parseRemaining(JsonObject row) {
        List<ResourceAmount> out = new ArrayList<>();
        if (!row.has("remaining") || !row.get("remaining").isJsonArray()) return out;
        for (JsonElement element : row.getAsJsonArray("remaining")) {
            try {
                JsonObject obj = element.getAsJsonObject();
                out.add(new ResourceAmount(ResourceUnit.valueOf(obj.get("unit").getAsString()), obj.get("amount").getAsDouble()));
            } catch (RuntimeException ignored) {
            }
        }
        return List.copyOf(out);
    }

    private static Set<ResourceUnit> parseUnknown(JsonObject row) {
        Set<ResourceUnit> out = EnumSet.noneOf(ResourceUnit.class);
        if (!row.has("unknown") || !row.get("unknown").isJsonArray()) return out;
        for (JsonElement element : row.getAsJsonArray("unknown")) {
            try {
                out.add(ResourceUnit.valueOf(element.getAsString()));
            } catch (RuntimeException ignored) {
            }
        }
        return Set.copyOf(out);
    }

    static StatusPage statusReport(MinecraftServer server, UUID playerFilter, int requestedPage) {
        List<ObligationView> all = collectObligations(server);
        List<ObligationView> filtered = playerFilter == null
            ? all
            : all.stream().filter(o -> playerFilter.equals(o.playerId())).toList();
        int total = filtered.size();
        int totalPages = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(1, Math.min(requestedPage, totalPages));
        int from = total == 0 ? 0 : (page - 1) * PAGE_SIZE;
        int to = Math.min(total, from + PAGE_SIZE);
        List<ObligationView> items = from < to ? filtered.subList(from, to) : List.of();
        String issue = unavailableReason;
        if (issue == null && writeFailed) issue = "journal write failed";
        if (issue == null && !readable && file != null) issue = "journal unreadable";
        return new StatusPage(available(), issue, total, page, totalPages, total == 0 ? 0 : from + 1, to, items);
    }

    private static int status(CommandSourceStack source, UUID playerFilter, int requestedPage) {
        StatusPage report = statusReport(source.getServer(), playerFilter, requestedPage);
        source.sendSuccess(() -> Component.translatable("ars_n_spells.payment_recovery.status",
            report.available(), report.totalCount()), false);
        if (!report.available() && report.unavailableReason() != null) {
            source.sendSuccess(() -> Component.translatable("ars_n_spells.payment_recovery.unavailable_reason",
                report.unavailableReason()), false);
        }
        if (report.totalCount() > 0) {
            source.sendSuccess(() -> Component.translatable("ars_n_spells.payment_recovery.page",
                report.page(), report.totalPages(), report.startIndex(), report.endIndex(), report.totalCount()), false);
        }
        for (ObligationView item : report.items()) {
            source.sendSuccess(() -> Component.translatable("ars_n_spells.payment_recovery.row",
                item.attemptId().toString(), item.playerId().toString(), item.source(), item.reason(),
                formatAmounts(item.remaining()), item.unknown().toString(), Boolean.toString(item.acknowledgeable())), false);
        }
        if (report.page() < report.totalPages()) {
            int nextPage = report.page() + 1;
            source.sendSuccess(() -> Component.translatable("ars_n_spells.payment_recovery.more_pages", nextPage), false);
        }
        return report.totalCount();
    }

    private static String formatAmounts(List<ResourceAmount> amounts) {
        if (amounts.isEmpty()) return "none";
        StringJoiner joiner = new StringJoiner(", ");
        for (ResourceAmount amount : amounts) {
            joiner.add(amount.unit() + ":" + PaymentMessages.amount(amount.amount()));
        }
        return joiner.toString();
    }

    private static int acknowledge(CommandSourceStack source, UUID id) {
        AcknowledgeOutcome result = acknowledgeInternal(source.getTextName(), source.getServer(), id);
        if (!result.success()) {
            source.sendFailure(Component.translatable(result.translationKey(), result.args()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(result.translationKey(), result.args()), false);
        return 1;
    }

    static AcknowledgeOutcome acknowledgeInternal(String operator, MinecraftServer server, UUID id) {
        if (file != null && !readable) {
            String reason = unavailableReason != null ? unavailableReason : "journal unreadable";
            return new AcknowledgeOutcome(false, "ars_n_spells.payment_recovery.unavailable_reason", new Object[] { reason });
        }

        JsonObject quarantined = QUARANTINED.remove(id);
        if (quarantined != null) {
            if (!checkpoint(true)) {
                QUARANTINED.put(id, quarantined);
                return new AcknowledgeOutcome(false, "ars_n_spells.payment_recovery.save_failed", new Object[0]);
            }
            LOG.warn("[CastPayment] Operator {} reconciled quarantined recovery attempt {} (player={})",
                operator, id, quarantined.get("player"));
            return new AcknowledgeOutcome(true, "ars_n_spells.payment_recovery.acknowledged", new Object[] { id });
        }

        AlternativePayment.Leg pendingAlt = AlternativePayment.allOpen().stream()
            .filter(leg -> leg.attemptId().equals(id) && leg.releaseRequested() && !leg.isSettled())
            .findFirst().orElse(null);
        if (pendingAlt != null) {
            boolean providerInstalled = CastLedger.isProviderInstalled(pendingAlt.unit());
            boolean playerOnline = server != null && server.getPlayerList().getPlayer(pendingAlt.playerId()) != null;
            boolean canCreditNow = canCreditAlternativeLeg(pendingAlt);
            if (!pendingAlt.unknown() && providerInstalled && (canCreditNow || !playerOnline)) {
                return new AcknowledgeOutcome(false, "ars_n_spells.payment_recovery.still_retryable",
                    new Object[] { id, pendingAlt.unit().name() });
            }
            AlternativePayment.Leg removed = AlternativePayment.removePendingForRecovery(id);
            if (removed != null) {
                if (!checkpoint(true)) {
                    AlternativePayment.restoreForRecovery(removed);
                    return new AcknowledgeOutcome(false, "ars_n_spells.payment_recovery.save_failed", new Object[0]);
                }
                LOG.warn("[CastPayment] Operator {} reconciled alternative recovery attempt {} (player={}, unit={}, remaining={}, unknown={})",
                    operator, id, removed.playerId(), removed.unit(), removed.remaining(), removed.unknown());
                return new AcknowledgeOutcome(true, "ars_n_spells.payment_recovery.acknowledged", new Object[] { id });
            }
        }

        CastAttempt attempt = CastLedger.ledger().allOpen().stream()
            .filter(candidate -> candidate.attemptId().equals(id) && candidate.state().isTerminal() && !candidate.isReleased())
            .findFirst().orElse(null);
        if (attempt != null) {
            Set<ResourceUnit> unknownSnapshot = EnumSet.noneOf(ResourceUnit.class);
            unknownSnapshot.addAll(attempt.unknownUnits());
            ResourceUnit moving = MOVING.get(id);
            if (moving != null) unknownSnapshot.add(moving);
            List<ResourceAmount> remainingSnapshot = attempt.remainingRefunds();
            List<ResourceAmount> stillRetryable = remainingSnapshot.stream()
                .filter(leg -> !unknownSnapshot.contains(leg.unit()) && CastLedger.isProviderInstalled(leg.unit()))
                .toList();
            if (unknownSnapshot.isEmpty() && stillRetryable.size() == remainingSnapshot.size()) {
                return new AcknowledgeOutcome(false, "ars_n_spells.payment_recovery.still_retryable",
                    new Object[] { id, formatAmounts(stillRetryable) });
            }
            var ledger = CastLedger.ledger();
            ResourceUnit priorMoving = MOVING.remove(id);
            ledger.forgetRecovery(attempt);
            if (!stillRetryable.isEmpty()) ledger.restore(id, attempt.playerId(), stillRetryable, Set.of());
            if (!checkpoint(true)) {
                CastLedger.ledger().allOpen().stream()
                    .filter(candidate -> candidate.attemptId().equals(id))
                    .findFirst().ifPresent(ledger::forgetRecovery);
                ledger.restore(id, attempt.playerId(), remainingSnapshot, attempt.unknownUnits());
                if (priorMoving != null) MOVING.put(id, priorMoving);
                return new AcknowledgeOutcome(false, "ars_n_spells.payment_recovery.save_failed", new Object[0]);
            }
            LOG.warn("[CastPayment] Operator {} reconciled native recovery attempt {} (player={}, clearedUnknown={}, keptRetryable={})",
                operator, id, attempt.playerId(), unknownSnapshot, formatAmounts(stillRetryable));
            return new AcknowledgeOutcome(true, "ars_n_spells.payment_recovery.acknowledged", new Object[] { id });
        }

        return new AcknowledgeOutcome(false, "ars_n_spells.payment_recovery.no_quarantine", new Object[] { id });
    }
}
