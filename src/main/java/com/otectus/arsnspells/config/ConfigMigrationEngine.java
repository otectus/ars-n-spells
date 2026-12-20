package com.otectus.arsnspells.config;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.otectus.arsnspells.contract.ConversionKind;
import com.otectus.arsnspells.contract.PaymentOpenFailurePolicy;
import com.otectus.arsnspells.util.SourceSynergyPolicy;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Pure, crash-recoverable server config migration engine (ANS-15).
 *
 * <p>Captures file existence and original key presence BEFORE loader defaults mutate the file,
 * computes the entire migration in memory, backs up the original before any write, validates
 * representability against persisted bounds, journals original values for idempotent retry after
 * an interrupted write, and verifies the persisted schema on disk before logging success.
 */
public final class ConfigMigrationEngine {
    private static final Logger LOGGER = LoggerFactory.getLogger(ConfigMigrationEngine.class);
    public static final double SOURCE_MULTIPLIER_MIN = 0.01;
    public static final double SOURCE_MULTIPLIER_MAX = 2000.0;
    public static final String BACKUP_SUFFIX = ".pre-3.3.0.bak";
    public static final String JOURNAL_SUFFIX = ".migration.journal";

    private ConfigMigrationEngine() {}

    /** Key paths within the NightConfig tree (differs by loader category layout). */
    public record KeyPaths(
        List<String> schemaVersion,
        List<String> cooldownTicks,
        List<String> conversionPolicy,
        @Nullable List<String> paymentPolicy,
        List<String> sourceMultiplier,
        List<String> sourceInterval,
        List<String> manaMode
    ) {}

    /** Raw file state captured BEFORE loader spec correction mutates defaults. */
    public record MigrationSource(
        boolean freshlyGenerated,
        @Nullable byte[] originalBytes,
        int originalSchema,
        boolean hasExplicitCooldown,
        int rawCooldownTicks,
        String rawConversionPolicy,
        @Nullable String rawPaymentPolicy,
        double rawSourceMultiplier,
        int rawSourceIntervalTicks,
        @Nullable String rawManaMode
    ) {}

    /** Complete migration plan computed entirely in memory before any disk mutation. */
    public record MigrationPlan(
        int fromSchema,
        int toSchema,
        boolean freshlyGenerated,
        boolean needsMigration,
        int targetCooldownTicks,
        boolean cooldownChanged,
        ConversionKind effectiveConversion,
        @Nullable PaymentOpenFailurePolicy effectivePaymentPolicy,
        @Nullable String targetPaymentPolicy,
        boolean paymentPolicyChanged,
        double targetSourceMultiplier,
        boolean sourceMultiplierChanged,
        boolean sourceOutOfRange,
        double computedSourceMultiplier,
        boolean needsBackup,
        List<String> reportLines,
        List<String> warnings
    ) {}

    /** Persisted writer/verifier seam so both live Forge/NeoForge specs and unit tests share one path. */
    public interface Writer {
        void apply(MigrationPlan plan);
    }

    public record ExecutionResult(
        boolean succeeded,
        boolean migrated,
        boolean recoveredFromJournal,
        boolean backupFailed,
        boolean verificationFailed,
        @Nullable MigrationPlan plan
    ) {}

    /** Capture original file state from the raw pre-correction NightConfig and optional file bytes. */
    public static MigrationSource capturePreCorrection(UnmodifiableConfig rawConfig,
                                                       boolean freshlyGenerated,
                                                       @Nullable Path configFile,
                                                       KeyPaths paths,
                                                       boolean supportsPaymentPolicy) {
        byte[] originalBytes = null;
        if (!freshlyGenerated && configFile != null && Files.exists(configFile)) {
            try {
                originalBytes = Files.readAllBytes(configFile);
            } catch (IOException ignored) {
                originalBytes = null;
            }
        }
        int originalSchema = intOrDefault(rawConfig, paths.schemaVersion(), 0);
        boolean hasExplicitCooldown = !freshlyGenerated && rawConfig.contains(paths.cooldownTicks());
        int rawCooldown = intOrDefault(rawConfig, paths.cooldownTicks(), AnsConfig.INSCRIBED_ARS_COOLDOWN_DEFAULT_TICKS);
        String rawConversion = stringOrDefault(rawConfig, paths.conversionPolicy(), "flat_legacy");
        String rawPayment = supportsPaymentPolicy && paths.paymentPolicy() != null
            ? stringOrDefault(rawConfig, paths.paymentPolicy(), AnsConfig.PAYMENT_POLICY_AUTO)
            : null;
        double rawSourceMult = doubleOrDefault(rawConfig, paths.sourceMultiplier(), 5.0);
        int rawSourceInterval = intOrDefault(rawConfig, paths.sourceInterval(), 20);
        String rawManaMode = rawConfig.contains(paths.manaMode())
            ? stringOrDefault(rawConfig, paths.manaMode(), null)
            : null;
        // ANS-04: log invalid file value once before loader spec correction replaces it.
        if (rawManaMode != null && ManaUnificationMode.parseOrNull(rawManaMode) == null) {
            ManaUnificationMode.fromString(rawManaMode);
        }
        return new MigrationSource(
            freshlyGenerated,
            originalBytes,
            Math.max(0, originalSchema),
            hasExplicitCooldown,
            rawCooldown,
            rawConversion,
            rawPayment,
            rawSourceMult,
            Math.max(1, rawSourceInterval),
            rawManaMode
        );
    }

    /** Compute the entire migration plan in memory without touching any config or file. */
    public static MigrationPlan plan(MigrationSource source, int targetSchema, boolean supportsPaymentPolicy) {
        int fromSchema = Math.max(0, source.originalSchema());
        ConversionKind conversion = AnsConfig.parseConversionPolicy(source.rawConversionPolicy());
        PaymentOpenFailurePolicy paymentPolicy = supportsPaymentPolicy
            ? AnsConfig.resolvePaymentOpenFailurePolicy(source.rawPaymentPolicy(), fromSchema, source.freshlyGenerated())
            : null;

        if (fromSchema >= targetSchema) {
            return new MigrationPlan(
                fromSchema, targetSchema, source.freshlyGenerated(), false,
                clampCooldown(source.rawCooldownTicks()), false,
                conversion, paymentPolicy, source.rawPaymentPolicy(), false,
                source.rawSourceMultiplier(), false, false, source.rawSourceMultiplier(),
                false, List.of(), List.of()
            );
        }

        List<String> report = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        int currentCooldown = clampCooldown(source.rawCooldownTicks());
        int targetCooldown = currentCooldown;
        boolean cooldownChanged = false;
        if (fromSchema < AnsConfig.INSCRIBED_COOLDOWN_SCHEMA) {
            if (source.hasExplicitCooldown()) {
                targetCooldown = currentCooldown;
                report.add("  inscribed_ars_default_cooldown_ticks: " + targetCooldown + " (explicit value kept)");
            } else {
                targetCooldown = AnsConfig.resolveInscribedCooldownTicks(currentCooldown, fromSchema, source.freshlyGenerated());
                cooldownChanged = targetCooldown != currentCooldown;
                report.add("  inscribed_ars_default_cooldown_ticks: (absent) -> " + targetCooldown + (source.freshlyGenerated()
                    ? " (freshly generated config: the shipped default)"
                    : targetCooldown == 0 ? " (config written before 3.3.5: no native cooldown, as before)"
                        : " (explicit value kept)"));
            }
        }

        if (fromSchema < 1) {
            report.add("  conversion_policy: " + source.rawConversionPolicy()
                + " (effective " + conversion + "; preserves pre-3.3.0 pricing)");
        }

        String targetPayment = source.rawPaymentPolicy();
        boolean paymentChanged = false;
        if (supportsPaymentPolicy && paymentPolicy != null
            && AnsConfig.PAYMENT_POLICY_AUTO.equalsIgnoreCase(source.rawPaymentPolicy())) {
            targetPayment = paymentPolicy.name().toLowerCase(Locale.ROOT);
            paymentChanged = true;
            report.add("  payment_open_failure_policy: " + AnsConfig.PAYMENT_POLICY_AUTO + " -> "
                + paymentPolicy + (source.freshlyGenerated()
                    ? " (freshly generated config: the safe policy)"
                    : " (config written before 3.3.0: existing behaviour preserved)"));
        }

        double targetSourceMult = source.rawSourceMultiplier();
        double computedSourceMult = source.rawSourceMultiplier();
        boolean sourceChanged = false;
        boolean sourceOutOfRange = false;
        if (fromSchema < 2 && !source.freshlyGenerated()) {
            computedSourceMult = SourceSynergyPolicy.migratePerScanMultiplier(
                source.rawSourceMultiplier(), Math.max(1, source.rawSourceIntervalTicks()));
            if (Double.isFinite(computedSourceMult)
                && computedSourceMult >= SOURCE_MULTIPLIER_MIN
                && computedSourceMult <= SOURCE_MULTIPLIER_MAX) {
                targetSourceMult = computedSourceMult;
                sourceChanged = Math.abs(targetSourceMult - source.rawSourceMultiplier()) > 1.0e-12;
                report.add("  source_jar_synergy_multiplier: " + source.rawSourceMultiplier()
                    + " per scan (interval " + source.rawSourceIntervalTicks() + "t) -> "
                    + targetSourceMult + " per second (average income preserved)");
            } else {
                sourceOutOfRange = true;
                targetSourceMult = source.rawSourceMultiplier();
                sourceChanged = false;
                String warning = "source_jar_synergy_multiplier " + source.rawSourceMultiplier()
                    + " at interval " + source.rawSourceIntervalTicks() + "t converts to "
                    + computedSourceMult + " per second, outside the supported range ["
                    + SOURCE_MULTIPLIER_MIN + ", " + SOURCE_MULTIPLIER_MAX
                    + "]. Original value " + source.rawSourceMultiplier()
                    + " was preserved; adjust manually if equal historical income is desired.";
                warnings.add(warning);
                report.add("  source_jar_synergy_multiplier: preserved at " + source.rawSourceMultiplier()
                    + " (computed equivalent " + computedSourceMult + " outside ["
                    + SOURCE_MULTIPLIER_MIN + ", " + SOURCE_MULTIPLIER_MAX + "])");
            }
        }

        boolean needsBackup = !source.freshlyGenerated() && fromSchema < targetSchema;
        report.add("  config_schema_version: " + fromSchema + " -> " + targetSchema
            + " (migration completed; subsequent loads do not repeat it)");

        return new MigrationPlan(
            fromSchema, targetSchema, source.freshlyGenerated(), true,
            targetCooldown, cooldownChanged,
            conversion, paymentPolicy, targetPayment, paymentChanged,
            targetSourceMult, sourceChanged, sourceOutOfRange, computedSourceMult,
            needsBackup, List.copyOf(report), List.copyOf(warnings)
        );
    }

    /**
     * Execute a planned migration with backup-before-mutation, atomic recovery journal, and
     * post-write TOML verification on disk.
     */
    public static ExecutionResult execute(@Nullable Path configFile,
                                          MigrationSource capturedSource,
                                          KeyPaths paths,
                                          int targetSchema,
                                          boolean supportsPaymentPolicy,
                                          Writer writer) {
        Path journalPath = configFile == null ? null : journalPath(configFile);
        boolean recoveredFromJournal = false;
        MigrationSource effectiveSource = capturedSource;

        if (journalPath != null && Files.exists(journalPath)) {
            MigrationSource fromJournal = readJournal(journalPath, supportsPaymentPolicy);
            if (fromJournal != null) {
                effectiveSource = fromJournal;
                recoveredFromJournal = true;
                LOGGER.warn("Recovering interrupted Ars 'n' Spells config migration from journal {} (original schema {})",
                    journalPath, fromJournal.originalSchema());
            } else {
                LOGGER.error("Unreadable migration journal {}; refusing to guess migration state", journalPath);
                return new ExecutionResult(false, false, false, false, true, null);
            }
        }

        MigrationPlan plan = plan(effectiveSource, targetSchema, supportsPaymentPolicy);
        if (!plan.needsMigration()) {
            deleteQuietly(journalPath);
            return new ExecutionResult(true, false, recoveredFromJournal, false, false, plan);
        }

        // 1. Back up the original file BEFORE any mutation occurs (cooldown, source, payment, or schema).
        if (plan.needsBackup() && configFile != null) {
            Path backupPath = backupPath(configFile);
            try {
                if (!Files.exists(backupPath)) {
                    if (effectiveSource.originalBytes() != null) {
                        Files.write(backupPath, effectiveSource.originalBytes());
                    } else if (Files.exists(configFile)) {
                        Files.copy(configFile, backupPath);
                    }
                }
            } catch (IOException error) {
                LOGGER.error("Config backup failed; aborting migration before mutating any setting: {}",
                    backupPath, error);
                return new ExecutionResult(false, false, recoveredFromJournal, true, false, plan);
            }
        }

        // 2. Write a recoverable journal BEFORE any config write so a mid-write crash retries
        //    idempotently from original values and never converts rates twice.
        if (journalPath != null && !recoveredFromJournal) {
            try {
                writeJournalAtomic(journalPath, effectiveSource, targetSchema);
            } catch (IOException error) {
                LOGGER.error("Failed to write migration journal {}; aborting migration before mutating any setting",
                    journalPath, error);
                return new ExecutionResult(false, false, false, true, false, plan);
            }
        }

        // 3. Apply all computed values via the loader's safe writer.
        try {
            writer.apply(plan);
        } catch (RuntimeException failure) {
            LOGGER.error("Config migration write failed; journal {} retained for idempotent retry",
                journalPath, failure);
            return new ExecutionResult(false, false, recoveredFromJournal, false, true, plan);
        }

        // 4. Verify the persisted file on disk BEFORE removing the journal or logging success.
        if (configFile != null && !verifyPersisted(configFile, paths, plan, supportsPaymentPolicy)) {
            LOGGER.error("Config migration persistence verification failed for {}; journal {} retained for retry",
                configFile, journalPath);
            return new ExecutionResult(false, false, recoveredFromJournal, false, true, plan);
        }

        deleteQuietly(journalPath);
        for (String warning : plan.warnings()) {
            LOGGER.warn("Ars 'n' Spells config migration warning: {}", warning);
        }
        return new ExecutionResult(true, true, recoveredFromJournal, false, false, plan);
    }

    /** Re-parse {@code configFile} from disk and verify the persisted schema and migrated values. */
    public static boolean verifyPersisted(Path configFile, KeyPaths paths, MigrationPlan plan,
                                          boolean supportsPaymentPolicy) {
        if (configFile == null || !Files.exists(configFile)) {
            return false;
        }
        try {
            String text = Files.readString(configFile, StandardCharsets.UTF_8);
            Config parsed = TomlFormat.instance().createParser().parse(text);
            int persistedSchema = intOrDefault(parsed, paths.schemaVersion(), -1);
            if (persistedSchema != plan.toSchema()) {
                return false;
            }
            int persistedCooldown = intOrDefault(parsed, paths.cooldownTicks(), -1);
            if (persistedCooldown != plan.targetCooldownTicks()) {
                return false;
            }
            if (plan.sourceMultiplierChanged()) {
                double persistedMult = doubleOrDefault(parsed, paths.sourceMultiplier(), Double.NaN);
                if (!Double.isFinite(persistedMult) || Math.abs(persistedMult - plan.targetSourceMultiplier()) > 1.0e-6) {
                    return false;
                }
            }
            if (supportsPaymentPolicy && plan.paymentPolicyChanged() && paths.paymentPolicy() != null) {
                String persistedPolicy = stringOrDefault(parsed, paths.paymentPolicy(), "");
                if (!plan.targetPaymentPolicy().equalsIgnoreCase(persistedPolicy)) {
                    return false;
                }
            }
            return true;
        } catch (Exception unreadable) {
            return false;
        }
    }

    public static Path backupPath(Path configFile) {
        return configFile.resolveSibling(configFile.getFileName() + BACKUP_SUFFIX);
    }

    public static Path journalPath(Path configFile) {
        return configFile.resolveSibling(configFile.getFileName() + JOURNAL_SUFFIX);
    }

    static void writeJournalAtomic(Path journalPath, MigrationSource source, int targetSchema) throws IOException {
        Properties props = new Properties();
        props.setProperty("fresh", Boolean.toString(source.freshlyGenerated()));
        props.setProperty("original_schema", Integer.toString(source.originalSchema()));
        props.setProperty("has_explicit_cooldown", Boolean.toString(source.hasExplicitCooldown()));
        props.setProperty("original_cooldown", Integer.toString(source.rawCooldownTicks()));
        props.setProperty("original_conversion_policy", source.rawConversionPolicy() == null ? "flat_legacy" : source.rawConversionPolicy());
        if (source.rawPaymentPolicy() != null) {
            props.setProperty("original_payment_policy", source.rawPaymentPolicy());
        }
        props.setProperty("original_source_multiplier", Double.toString(source.rawSourceMultiplier()));
        props.setProperty("original_source_interval", Integer.toString(source.rawSourceIntervalTicks()));
        props.setProperty("target_schema", Integer.toString(targetSchema));

        StringWriter sw = new StringWriter();
        props.store(sw, "Ars 'n' Spells recoverable config migration journal");
        Path tmp = journalPath.resolveSibling(journalPath.getFileName() + ".tmp");
        Files.writeString(tmp, sw.toString(), StandardCharsets.UTF_8);
        try {
            Files.move(tmp, journalPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException fallback) {
            Files.move(tmp, journalPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static @Nullable MigrationSource readJournal(Path journalPath, boolean supportsPaymentPolicy) {
        try {
            String text = Files.readString(journalPath, StandardCharsets.UTF_8);
            Properties props = new Properties();
            props.load(new StringReader(text));
            boolean fresh = Boolean.parseBoolean(props.getProperty("fresh", "false"));
            int schema = Integer.parseInt(props.getProperty("original_schema"));
            boolean hasCooldown = Boolean.parseBoolean(props.getProperty("has_explicit_cooldown", "false"));
            int cooldown = Integer.parseInt(props.getProperty("original_cooldown"));
            String conv = props.getProperty("original_conversion_policy", "flat_legacy");
            String payment = supportsPaymentPolicy
                ? props.getProperty("original_payment_policy", AnsConfig.PAYMENT_POLICY_AUTO)
                : null;
            double mult = Double.parseDouble(props.getProperty("original_source_multiplier"));
            int interval = Integer.parseInt(props.getProperty("original_source_interval"));
            if (!Double.isFinite(mult) || mult < 0 || interval < 1 || schema < 0) {
                return null;
            }
            return new MigrationSource(fresh, null, schema, hasCooldown, cooldown, conv, payment, mult, interval, null);
        } catch (Exception malformed) {
            return null;
        }
    }

    private static void deleteQuietly(@Nullable Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    private static int clampCooldown(int ticks) {
        return Math.max(0, Math.min(AnsConfig.INSCRIBED_ARS_COOLDOWN_MAX_TICKS, ticks));
    }

    private static int intOrDefault(UnmodifiableConfig config, List<String> path, int fallback) {
        Object val = config.get(path);
        if (val instanceof Number n) return n.intValue();
        return fallback;
    }

    private static double doubleOrDefault(UnmodifiableConfig config, List<String> path, double fallback) {
        Object val = config.get(path);
        if (val instanceof Number n) return n.doubleValue();
        return fallback;
    }

    private static String stringOrDefault(UnmodifiableConfig config, List<String> path, String fallback) {
        Object val = config.get(path);
        return val instanceof String s ? s : fallback;
    }
}
