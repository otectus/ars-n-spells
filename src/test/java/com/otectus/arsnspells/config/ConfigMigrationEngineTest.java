package com.otectus.arsnspells.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-15 regression tests (NeoForge 1.21.1): fresh vs copied schema-0/1/2/3 configs, explicit
 * cooldown survival, representability validation on rate extremes, backup-before-mutation abort,
 * crash recovery from journal without double conversion, and persistence verification.
 */
class ConfigMigrationEngineTest {

    private static final ConfigMigrationEngine.KeyPaths PATHS = new ConfigMigrationEngine.KeyPaths(
        List.of("config_schema_version"),
        List.of("Cross-Cast Inscription", "inscribed_ars_default_cooldown_ticks"),
        List.of("Cross-Cast Inscription", "conversion_policy"),
        List.of("Source Jar Synergy", "source_jar_synergy_multiplier"),
        List.of("Source Jar Synergy", "source_jar_scan_interval_ticks"),
        List.of("Master Toggles", "mana_unification_mode")
    );

    private static void writeToml(Path file, int schema, Integer cooldown,
                                  double mult, int interval) throws Exception {
        CommentedConfig cfg = CommentedConfig.inMemory();
        cfg.set(PATHS.schemaVersion(), schema);
        if (cooldown != null) {
            cfg.set(PATHS.cooldownTicks(), cooldown);
        }
        cfg.set(PATHS.conversionPolicy(), "flat_legacy");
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
                cfg.set(PATHS.schemaVersion(), plan.toSchema());
                Files.writeString(file, TomlFormat.instance().createWriter().writeToString(cfg), StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
    }

    @Test
    void freshConfig_skipsLegacySourceArithmetic(@TempDir Path dir) throws Exception {
        Path cfgFile = dir.resolve("ars_n_spells-server.toml");
        writeToml(cfgFile, 0, 40, 5.0, 10);

        CommentedConfig emptyBeforeLoad = CommentedConfig.inMemory();
        var src = ConfigMigrationEngine.capturePreCorrection(emptyBeforeLoad, true, cfgFile, PATHS);
        var res = ConfigMigrationEngine.execute(cfgFile, src, PATHS, 3, tomlWriter(cfgFile));

        assertTrue(res.succeeded());
        assertTrue(res.migrated());
        assertEquals(40, res.plan().targetCooldownTicks());
        assertFalse(res.plan().sourceMultiplierChanged(), "NeoForge fresh files must skip legacy Source arithmetic");
        assertFalse(Files.exists(ConfigMigrationEngine.backupPath(cfgFile)));
        assertFalse(Files.exists(ConfigMigrationEngine.journalPath(cfgFile)));

        CommentedConfig reloaded = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        var src2 = ConfigMigrationEngine.capturePreCorrection(reloaded, false, cfgFile, PATHS);
        var res2 = ConfigMigrationEngine.execute(cfgFile, src2, PATHS, 3, tomlWriter(cfgFile));
        assertTrue(res2.succeeded());
        assertFalse(res2.migrated());
    }

    @Test
    void copiedLegacySchemaZeroAndExplicitCooldown(@TempDir Path dir) throws Exception {
        Path cfgFile = dir.resolve("ars_n_spells-server.toml");
        writeToml(cfgFile, 0, null, 5.0, 10);

        CommentedConfig raw = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        var src = ConfigMigrationEngine.capturePreCorrection(raw, false, cfgFile, PATHS);
        var res = ConfigMigrationEngine.execute(cfgFile, src, PATHS, 3, tomlWriter(cfgFile));

        assertTrue(res.succeeded());
        assertTrue(res.migrated());
        assertEquals(0, res.plan().targetCooldownTicks());
        assertEquals(10.0, res.plan().targetSourceMultiplier(), 1e-9);
        assertTrue(Files.exists(ConfigMigrationEngine.backupPath(cfgFile)));

        Path explicitFile = dir.resolve("explicit-server.toml");
        writeToml(explicitFile, 2, 40, 5.0, 20);
        CommentedConfig rawExplicit = TomlFormat.instance().createParser().parse(Files.readString(explicitFile));
        var srcExp = ConfigMigrationEngine.capturePreCorrection(rawExplicit, false, explicitFile, PATHS);
        var resExp = ConfigMigrationEngine.execute(explicitFile, srcExp, PATHS, 3, tomlWriter(explicitFile));
        assertTrue(resExp.succeeded());
        assertEquals(40, resExp.plan().targetCooldownTicks());
    }

    @Test
    void outOfRangeSourceMigration_preservesOriginalAndWarns(@TempDir Path dir) throws Exception {
        Path highFile = dir.resolve("high-server.toml");
        writeToml(highFile, 1, null, 2000.0, 1);
        CommentedConfig rawHigh = TomlFormat.instance().createParser().parse(Files.readString(highFile));
        var srcHigh = ConfigMigrationEngine.capturePreCorrection(rawHigh, false, highFile, PATHS);
        var resHigh = ConfigMigrationEngine.execute(highFile, srcHigh, PATHS, 3, tomlWriter(highFile));
        assertTrue(resHigh.succeeded());
        assertTrue(resHigh.plan().sourceOutOfRange());
        assertEquals(40000.0, resHigh.plan().computedSourceMultiplier(), 1e-9);
        assertEquals(2000.0, resHigh.plan().targetSourceMultiplier(), 1e-9);
        assertFalse(resHigh.plan().sourceMultiplierChanged());
        assertFalse(resHigh.plan().warnings().isEmpty());

        Path lowFile = dir.resolve("low-server.toml");
        writeToml(lowFile, 1, null, 0.01, 200);
        CommentedConfig rawLow = TomlFormat.instance().createParser().parse(Files.readString(lowFile));
        var srcLow = ConfigMigrationEngine.capturePreCorrection(rawLow, false, lowFile, PATHS);
        var resLow = ConfigMigrationEngine.execute(lowFile, srcLow, PATHS, 3, tomlWriter(lowFile));
        assertTrue(resLow.succeeded());
        assertTrue(resLow.plan().sourceOutOfRange());
        assertEquals(0.01, resLow.plan().targetSourceMultiplier(), 1e-9);
    }

    @Test
    void backupFailure_abortsBeforeAnyMutation(@TempDir Path dir) throws Exception {
        Path lockedDir = dir.resolve("locked");
        Files.createDirectories(lockedDir);
        Path lockedFile = lockedDir.resolve("ars_n_spells-server.toml");
        writeToml(lockedFile, 0, null, 5.0, 10);
        String originalContent = Files.readString(lockedFile);
        boolean chmodOk = lockedDir.toFile().setWritable(false);
        try {
            if (!chmodOk || Files.isWritable(lockedDir)) {
                return;
            }
            AtomicBoolean writerCalled = new AtomicBoolean(false);
            CommentedConfig raw = TomlFormat.instance().createParser().parse(originalContent);
            var src = ConfigMigrationEngine.capturePreCorrection(raw, false, lockedFile, PATHS);
            var res = ConfigMigrationEngine.execute(lockedFile, src, PATHS, 3, p -> writerCalled.set(true));
            assertFalse(res.succeeded());
            assertTrue(res.backupFailed());
            assertFalse(writerCalled.get());
        } finally {
            lockedDir.toFile().setWritable(true);
        }
    }

    @Test
    void interruptedWrite_recoversFromJournalWithoutDoubleConversion(@TempDir Path dir) throws Exception {
        Path cfgFile = dir.resolve("crash-server.toml");
        writeToml(cfgFile, 0, null, 5.0, 10);
        CommentedConfig raw = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        var src = ConfigMigrationEngine.capturePreCorrection(raw, false, cfgFile, PATHS);

        ConfigMigrationEngine.Writer crashingWriter = plan -> {
            try {
                CommentedConfig cfg = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
                cfg.set(PATHS.sourceMultiplier(), plan.targetSourceMultiplier());
                Files.writeString(cfgFile, TomlFormat.instance().createWriter().writeToString(cfg), StandardCharsets.UTF_8);
                throw new RuntimeException("simulated power loss before schema stamp");
            } catch (RuntimeException re) {
                throw re;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };

        var failed = ConfigMigrationEngine.execute(cfgFile, src, PATHS, 3, crashingWriter);
        assertFalse(failed.succeeded());
        assertTrue(Files.exists(ConfigMigrationEngine.journalPath(cfgFile)));

        CommentedConfig halfWritten = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        var src2 = ConfigMigrationEngine.capturePreCorrection(halfWritten, false, cfgFile, PATHS);
        var recovered = ConfigMigrationEngine.execute(cfgFile, src2, PATHS, 3, tomlWriter(cfgFile));

        assertTrue(recovered.succeeded());
        assertTrue(recovered.recoveredFromJournal());
        assertEquals(10.0, recovered.plan().targetSourceMultiplier(), 1e-9);
        assertFalse(Files.exists(ConfigMigrationEngine.journalPath(cfgFile)));

        CommentedConfig finalParsed = TomlFormat.instance().createParser().parse(Files.readString(cfgFile));
        assertEquals(3, ((Number) finalParsed.get(PATHS.schemaVersion())).intValue());
        assertEquals(10.0, ((Number) finalParsed.get(PATHS.sourceMultiplier())).doubleValue(), 1e-9);
    }
}
