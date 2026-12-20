package com.otectus.arsnspells.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.otectus.arsnspells.contract.PaymentOpenFailurePolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-15 regression tests: fresh vs copied schema-0/1/2/3 configs, explicit cooldown survival,
 * representability validation on rate extremes, backup-before-mutation abort, crash recovery from
 * journal without double conversion, and persistence verification.
 */
class ConfigMigrationEngineTest {

    private static final ConfigMigrationEngine.KeyPaths PATHS = new ConfigMigrationEngine.KeyPaths(
        List.of("Schema Migration", "config_schema_version"),
        List.of("Cross-Cast Inscription", "inscribed_ars_default_cooldown_ticks"),
        List.of("Schema Migration", "conversion_policy"),
        List.of("Schema Migration", "payment_open_failure_policy"),
        List.of("Source Jar Synergy", "source_jar_synergy_multiplier"),
        List.of("Source Jar Synergy", "source_jar_scan_interval_ticks"),
        List.of("Master Toggles", "mana_unification_mode")
    );

    private static void writeToml(Path file, int schema, Integer cooldown, String payment,
                                  double mult, int interval) throws Exception {
        CommentedConfig cfg = CommentedConfig.inMemory();
        cfg.set(PATHS.schemaVersion(), schema);
        if (cooldown != null) {
            cfg.set(PATHS.cooldownTicks(), cooldown);
        }
        cfg.set(PATHS.conversionPolicy(), "flat_legacy");
        cfg.set(PATHS.paymentPolicy(), payment);
        cfg.set(PATHS.sourceMultiplier(), mult);
        cfg.set(PATHS.sourceInterval(), interval);
        cfg.set(PATHS.manaMode(), "iss_primary");
        String toml = TomlFormat.instance().createWriter().writeToString(cfg);
        Files.writeString(file, toml, StandardCharsets.UTF_8);
    }

    private static ConfigMigrationEngine.Writer tomlWriter(Path file) {
        return plan -> {
            try {
                String raw = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
                CommentedConfig cfg = raw.isEmpty() ? CommentedConfig.inMemory()
                    : TomlFormat.instance().createParser().parse(raw);
                cfg.set(PATHS.cooldownTicks(), plan.targetCooldownTicks());
                if (plan.sourceMultiplierChanged()) {
                    cfg.set(PATHS.sourceMultiplier(), plan.targetSourceMultiplier());
                }
                if (plan.paymentPolicyChanged() && plan.targetPaymentPolicy() != null) {
                    cfg.set(PATHS.paymentPolicy(), plan.targetPaymentPolicy());
                }
                cfg.set(PATHS.schemaVersion(), plan.toSchema());
                Files.writeString(file, TomlFormat.instance().createWriter().writeToString(cfg), StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
    }

    @Test
    void freshConfig_skipsLegacyArithmeticAndResolvesRefuse(@TempDir Path dir) throws Exception {
        Path cfgFile = dir.resolve("ars_n_spells-server.toml");
        writeToml(cfgFile, 0, 40, "auto", 5.0, 10);

        CommentedConfig emptyBeforeLoad = CommentedConfig.inMemory();
        var src = ConfigMigrationEngine.capturePreCorrection(emptyBeforeLoad, true, cfgFile, PATHS, true);
        var res = ConfigMigrationEngine.execute(cfgFile, src, PATHS, 3, true, tomlWriter(cfgFile));

        assertTrue(res.succeeded());
        assertTrue(res.migrated());
        assertSame(PaymentOpenFailurePolicy.REFUSE, res.plan().effectivePaymentPolicy());
        assertEquals(40, res.plan().targetCooldownTicks());
        assertFalse(res.plan().sourceMultiplierChanged(), "fresh files must skip legacy Source arithmetic");
        assertFalse(Files.exists(ConfigMigrationEngine.backupPath(cfgFile)), "fresh files do not need pre-3.3.0 backup");
        assertFalse(Files.exists(ConfigMigrationEngine.journalPath(cfgFile)), "journal must be cleaned after verify");

        // Second load must be an identical no-op.
        CommentedConfig reloaded = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        var src2 = ConfigMigrationEngine.capturePreCorrection(reloaded, false, cfgFile, PATHS, true);
        var res2 = ConfigMigrationEngine.execute(cfgFile, src2, PATHS, 3, true, tomlWriter(cfgFile));
        assertTrue(res2.succeeded());
        assertFalse(res2.migrated());
    }

    @Test
    void copiedLegacySchemaZero_preservesBehaviorAndExplicitCooldown(@TempDir Path dir) throws Exception {
        // Newly copied file created right now during this JVM lifetime -> non-empty raw config => NOT fresh.
        Path cfgFile = dir.resolve("ars_n_spells-server.toml");
        writeToml(cfgFile, 0, null, "auto", 5.0, 10); // cooldown absent, interval 10 -> 5 * 20 / 10 = 10.0

        CommentedConfig raw = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        var src = ConfigMigrationEngine.capturePreCorrection(raw, false, cfgFile, PATHS, true);
        var res = ConfigMigrationEngine.execute(cfgFile, src, PATHS, 3, true, tomlWriter(cfgFile));

        assertTrue(res.succeeded());
        assertTrue(res.migrated());
        assertSame(PaymentOpenFailurePolicy.LEGACY_OPEN, res.plan().effectivePaymentPolicy());
        assertEquals(0, res.plan().targetCooldownTicks(), "absent cooldown in pre-3.3.5 migrates to 0");
        assertEquals(10.0, res.plan().targetSourceMultiplier(), 1e-9);
        assertTrue(Files.exists(ConfigMigrationEngine.backupPath(cfgFile)));

        // Explicit cooldown=40 in a schema-2 file must be preserved (NOT reset to 0!).
        Path explicitFile = dir.resolve("explicit-server.toml");
        writeToml(explicitFile, 2, 40, "refuse", 5.0, 20);
        CommentedConfig rawExplicit = TomlFormat.instance().createParser().parse(Files.readString(explicitFile));
        var srcExp = ConfigMigrationEngine.capturePreCorrection(rawExplicit, false, explicitFile, PATHS, true);
        var resExp = ConfigMigrationEngine.execute(explicitFile, srcExp, PATHS, 3, true, tomlWriter(explicitFile));
        assertTrue(resExp.succeeded());
        assertEquals(40, resExp.plan().targetCooldownTicks(), "explicit cooldown=40 in schema 2 must survive");
    }

    @Test
    void outOfRangeSourceMigration_preservesOriginalAndWarns(@TempDir Path dir) throws Exception {
        // 2000.0 at interval 1 => 40000.0 (> 2000.0)
        Path highFile = dir.resolve("high-server.toml");
        writeToml(highFile, 1, null, "refuse", 2000.0, 1);
        CommentedConfig rawHigh = TomlFormat.instance().createParser().parse(Files.readString(highFile));
        var srcHigh = ConfigMigrationEngine.capturePreCorrection(rawHigh, false, highFile, PATHS, true);
        var resHigh = ConfigMigrationEngine.execute(highFile, srcHigh, PATHS, 3, true, tomlWriter(highFile));
        assertTrue(resHigh.succeeded());
        assertTrue(resHigh.plan().sourceOutOfRange());
        assertEquals(40000.0, resHigh.plan().computedSourceMultiplier(), 1e-9);
        assertEquals(2000.0, resHigh.plan().targetSourceMultiplier(), 1e-9);
        assertFalse(resHigh.plan().sourceMultiplierChanged());
        assertFalse(resHigh.plan().warnings().isEmpty());

        // 0.01 at interval 200 => 0.001 (< 0.01)
        Path lowFile = dir.resolve("low-server.toml");
        writeToml(lowFile, 1, null, "refuse", 0.01, 200);
        CommentedConfig rawLow = TomlFormat.instance().createParser().parse(Files.readString(lowFile));
        var srcLow = ConfigMigrationEngine.capturePreCorrection(rawLow, false, lowFile, PATHS, true);
        var resLow = ConfigMigrationEngine.execute(lowFile, srcLow, PATHS, 3, true, tomlWriter(lowFile));
        assertTrue(resLow.succeeded());
        assertTrue(resLow.plan().sourceOutOfRange());
        assertEquals(0.01, resLow.plan().targetSourceMultiplier(), 1e-9);
    }

    @Test
    void backupFailure_abortsBeforeAnyMutation(@TempDir Path dir) throws Exception {
        Path cfgFile = dir.resolve("readonly-backup.toml");
        writeToml(cfgFile, 0, null, "auto", 5.0, 10);
        String originalContent = Files.readString(cfgFile);
        // Make backup path collide with a non-writable failure by pointing to a file in a non-existent dir
        // or creating a read-only parent directory.
        Path lockedDir = dir.resolve("locked");
        Files.createDirectories(lockedDir);
        Path lockedFile = lockedDir.resolve("ars_n_spells-server.toml");
        Files.writeString(lockedFile, originalContent, StandardCharsets.UTF_8);
        boolean chmodOk = lockedDir.toFile().setWritable(false);
        try {
            if (!chmodOk || Files.isWritable(lockedDir)) {
                return; // skip only if running as root ignoring permissions
            }
            AtomicBoolean writerCalled = new AtomicBoolean(false);
            CommentedConfig raw = TomlFormat.instance().createParser().parse(originalContent);
            var src = ConfigMigrationEngine.capturePreCorrection(raw, false, lockedFile, PATHS, true);
            var res = ConfigMigrationEngine.execute(lockedFile, src, PATHS, 3, true, p -> writerCalled.set(true));
            assertFalse(res.succeeded());
            assertTrue(res.backupFailed());
            assertFalse(writerCalled.get(), "backup failure must abort BEFORE any setting mutation");
        } finally {
            lockedDir.toFile().setWritable(true);
        }
    }

    @Test
    void interruptedWrite_recoversFromJournalWithoutDoubleConversion(@TempDir Path dir) throws Exception {
        Path cfgFile = dir.resolve("crash-server.toml");
        // Original: schema=0, multiplier=5.0, interval=10 => migrated=10.0
        writeToml(cfgFile, 0, null, "auto", 5.0, 10);
        CommentedConfig raw = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        var src = ConfigMigrationEngine.capturePreCorrection(raw, false, cfgFile, PATHS, true);

        // First attempt writes the migrated multiplier (10.0) to disk, then CRASHES before writing schema=3!
        ConfigMigrationEngine.Writer crashingWriter = plan -> {
            try {
                CommentedConfig cfg = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
                cfg.set(PATHS.sourceMultiplier(), plan.targetSourceMultiplier()); // now 10.0 on disk!
                Files.writeString(cfgFile, TomlFormat.instance().createWriter().writeToString(cfg), StandardCharsets.UTF_8);
                throw new RuntimeException("simulated power loss before schema stamp");
            } catch (RuntimeException re) {
                throw re;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };

        var failed = ConfigMigrationEngine.execute(cfgFile, src, PATHS, 3, true, crashingWriter);
        assertFalse(failed.succeeded());
        assertTrue(Files.exists(ConfigMigrationEngine.journalPath(cfgFile)),
            "journal must remain on disk after interrupted write");

        // Second attempt loads the half-written file (which now has multiplier=10.0 and schema=0).
        // Without the journal this would double-convert 10.0 -> 20.0! With the journal it stays 10.0!
        CommentedConfig halfWritten = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        var src2 = ConfigMigrationEngine.capturePreCorrection(halfWritten, false, cfgFile, PATHS, true);
        var recovered = ConfigMigrationEngine.execute(cfgFile, src2, PATHS, 3, true, tomlWriter(cfgFile));

        assertTrue(recovered.succeeded());
        assertTrue(recovered.recoveredFromJournal());
        assertEquals(10.0, recovered.plan().targetSourceMultiplier(), 1e-9,
            "journal recovery must NOT convert source multiplier twice");
        assertFalse(Files.exists(ConfigMigrationEngine.journalPath(cfgFile)));

        CommentedConfig finalParsed = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        assertEquals(3, ((Number) finalParsed.get(PATHS.schemaVersion())).intValue());
        assertEquals(10.0, ((Number) finalParsed.get(PATHS.sourceMultiplier())).doubleValue(), 1e-9);
    }
}
