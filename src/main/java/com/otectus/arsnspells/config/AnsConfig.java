package com.otectus.arsnspells.config;

import net.minecraftforge.common.ForgeConfigSpec;

public class AnsConfig {
    public static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    // ========================================
    // SCHEMA MIGRATION
    // ========================================
    // 3.3.0: the config file now says which schema wrote it, so a key added in this release
    // can resolve a different default for an existing world than for a new install. Without
    // that distinction every migration is a forced choice between breaking existing worlds
    // and shipping the unsafe behaviour to everyone forever.
    public static final ForgeConfigSpec.IntValue CONFIG_SCHEMA_VERSION;
    public static final ForgeConfigSpec.ConfigValue<String> CONVERSION_POLICY;
    public static final ForgeConfigSpec.ConfigValue<String> PAYMENT_OPEN_FAILURE_POLICY;

    /**
     * The schema this build writes. 0 predates 3.3.0; 1 is 3.3.0-3.3.2; 2 is 3.3.3-3.3.4 (Source
     * income per second); 3 is 3.3.5 (inscribed Ars spell cooldown).
     */
    public static final int CURRENT_SCHEMA_VERSION = 3;

    /** The schema that introduced {@code inscribed_ars_default_cooldown_ticks}. */
    public static final int INSCRIBED_COOLDOWN_SCHEMA = 3;

    /**
     * The {@code payment_open_failure_policy} value that means "let the migration decide".
     * Anything else in the file is an explicit choice and is never overridden.
     */
    public static final String PAYMENT_POLICY_AUTO = "auto";

    // ========================================
    // MASTER TOGGLES
    // ========================================
    public static final ForgeConfigSpec.ConfigValue<String> MANA_UNIFICATION_MODE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_MANA_UNIFICATION;
    public static final ForgeConfigSpec.BooleanValue ENABLE_RESONANCE_SYSTEM;
    public static final ForgeConfigSpec.BooleanValue ENABLE_COOLDOWN_SYSTEM;
    public static final ForgeConfigSpec.BooleanValue ENABLE_PROGRESSION_SYSTEM;
    public static final ForgeConfigSpec.BooleanValue ENABLE_AFFINITY_SYSTEM;
    public static final ForgeConfigSpec.BooleanValue DEBUG_MODE;

    // ========================================
    // MANA UNIFICATION SETTINGS
    // ========================================
    public static final ForgeConfigSpec.DoubleValue CONVERSION_RATE_ARS_TO_IRON;
    public static final ForgeConfigSpec.DoubleValue CONVERSION_RATE_IRON_TO_ARS;
    // ANS-MED-031: HYBRID_SYNC_RATE removed — had zero readers, modpack-tuning trap.
    public static final ForgeConfigSpec.ConfigValue<String> HYBRID_MANA_BAR;
    public static final ForgeConfigSpec.BooleanValue HIDE_MANA_BAR_WITH_RING;
    // ANS-MED-031: ALLOW_MANA_OVERFLOW removed — had zero readers.
    public static final ForgeConfigSpec.DoubleValue DUAL_COST_ARS_PERCENTAGE;
    public static final ForgeConfigSpec.DoubleValue DUAL_COST_ISS_PERCENTAGE;
    public static final ForgeConfigSpec.DoubleValue DEFAULT_MAX_MANA;
    public static final ForgeConfigSpec.BooleanValue respectArmorBonuses;
    public static final ForgeConfigSpec.BooleanValue respectEnchantments;
    public static final ForgeConfigSpec.ConfigValue<String> CROSS_SYSTEM_REGEN_CONVERSION;
    public static final ForgeConfigSpec.DoubleValue CROSS_SYSTEM_REGEN_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue CROSS_SYSTEM_REGEN_REFERENCE_POOL;

    // ANS-MED-044: the ARS GLYPH BONUSES section (AMPLIFY_DAMAGE_BONUS,
    // EXTEND_TIME_DURATION_BONUS, SPLIT_PROJECTILE_COUNT, PIERCE_ARMOR_PENETRATION,
    // SENSITIVE_CRIT_BONUS) and the IRON'S SPELLBOOKS SCHOOL BONUSES section
    // (ENABLE_SCHOOL_BONUSES, SCHOOL_BONUS_MULTIPLIER, and the ten
    // *_SCHOOL_*_PER_LEVEL values) were removed — zero readers in the production
    // source; users tuning them saw no effect. Re-add alongside a real
    // implementation, same policy as ANS-HIGH-027.

    // ========================================
    // RESONANCE SYSTEM
    // ========================================
    public static final ForgeConfigSpec.BooleanValue ENABLE_ARS_RESONANCE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_IRONS_RESONANCE;
    public static final ForgeConfigSpec.DoubleValue RESONANCE_STRENGTH;
    public static final ForgeConfigSpec.DoubleValue RESONANCE_THRESHOLD;
    public static final ForgeConfigSpec.IntValue RESONANCE_DURATION;
    public static final ForgeConfigSpec.DoubleValue MAX_DAMAGE_MULTIPLIER;
    // ANS-MED-044: MAX_DURATION_MULTIPLIER, MAX_PROJECTILE_SPLIT, MAX_CHAIN_CHANCE,
    // and MAX_AREA_MULTIPLIER removed — only MAX_DAMAGE_MULTIPLIER is enforced
    // (ResonanceManager); the other four caps were never read.

    // ========================================
    // COOLDOWN SYSTEM
    // ========================================
    public static final ForgeConfigSpec.BooleanValue ENABLE_UNIFIED_COOLDOWNS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CROSS_MOD_COOLDOWNS;
    public static final ForgeConfigSpec.IntValue COOLDOWN_CATEGORY_DURATION;
    public static final ForgeConfigSpec.DoubleValue CROSS_MOD_COOLDOWN_MULTIPLIER;
    // ANS-MED-044: ENABLE_CATEGORY_COOLDOWNS and COOLDOWN_REDUCTION_CAP removed —
    // never read; the unified cooldown path only honors ENABLE_UNIFIED_COOLDOWNS,
    // ENABLE_CROSS_MOD_COOLDOWNS, COOLDOWN_CATEGORY_DURATION, and the multiplier.

    // ========================================
    // PROGRESSION SYSTEM
    // ========================================
    // ANS-MED-031 (verified, 3.0.1 audit): PROGRESSION_XP_MULTIPLIER and
    // MAX_PROGRESSION_LEVEL removed — zero readers; full JUnit + gametest suites
    // pass post-removal. The progression curve lives in
    // ProgressionData.getBonusForSchool (min(0.25, casts * 0.001)); making it
    // configurable again is deliberate feature work, not remediation.
    public static final ForgeConfigSpec.BooleanValue ENABLE_CROSS_MOD_PROGRESSION;
    public static final ForgeConfigSpec.DoubleValue PROGRESSION_BONUS_PER_CAST;
    public static final ForgeConfigSpec.DoubleValue PROGRESSION_BONUS_CAP;

    // ========================================
    // AFFINITY SYSTEM
    // ========================================
    // ANS-MED-031 (verified, 3.0.1 audit): AFFINITY_BONUS_MULTIPLIER and
    // MAX_AFFINITY_BONUS removed — zero readers; suites pass post-removal. The
    // affinity curve lives in AffinityCalculator (0.5% per level).
    public static final ForgeConfigSpec.BooleanValue ENABLE_AFFINITY_DECAY;
    public static final ForgeConfigSpec.DoubleValue AFFINITY_DECAY_RATE;
    public static final ForgeConfigSpec.IntValue AFFINITY_DECAY_INTERVAL_TICKS;

    // ========================================
    // CURIO DISCOUNT SYSTEM
    // ========================================
    public static final ForgeConfigSpec.BooleanValue ENABLE_CURIO_DISCOUNTS;
    public static final ForgeConfigSpec.DoubleValue BLASPHEMY_DISCOUNT;
    public static final ForgeConfigSpec.DoubleValue BLASPHEMY_MATCHING_SCHOOL_BONUS;
    public static final ForgeConfigSpec.DoubleValue VIRTUE_RING_DISCOUNT;
    public static final ForgeConfigSpec.DoubleValue MAX_TOTAL_CURIO_DISCOUNT;
    // ANS-MED-044: ALLOW_DISCOUNT_STACKING removed — never read. The Virtue Ring
    // moved to aura conversion (zeroes cost before CurioDiscountHandler runs), so
    // there is no second discount left to stack with Blasphemy's.
    public static final ForgeConfigSpec.BooleanValue READ_CURIO_ATTRIBUTE_MODIFIERS;
    
    // ========================================
    // CURSED RING LP SYSTEM
    // ========================================
    public static final ForgeConfigSpec.BooleanValue ENABLE_LP_SYSTEM;
    public static final ForgeConfigSpec.ConfigValue<String> LP_SOURCE_MODE;
    public static final ForgeConfigSpec.BooleanValue DEATH_ON_INSUFFICIENT_LP;
    public static final ForgeConfigSpec.BooleanValue SHOW_LP_COST_MESSAGES;
    
    // LP Calculation for Ars Nouveau Spells
    public static final ForgeConfigSpec.DoubleValue ARS_LP_BASE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue ARS_LP_TIER1_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue ARS_LP_TIER2_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue ARS_LP_TIER3_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue ARS_LP_MINIMUM_COST;
    
    // LP Calculation for Iron's Spellbooks Spells
    public static final ForgeConfigSpec.DoubleValue IRONS_LP_BASE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue IRONS_LP_PER_LEVEL_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue IRONS_LP_MINIMUM_COST;
    
    // LP Rarity Multipliers for Iron's Spells
    public static final ForgeConfigSpec.DoubleValue IRONS_LP_COMMON_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue IRONS_LP_UNCOMMON_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue IRONS_LP_RARE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue IRONS_LP_EPIC_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue IRONS_LP_LEGENDARY_MULTIPLIER;

    // ========================================
    // VIRTUE RING (Ring of Seven Virtues) - aura cost knob
    // ========================================
    // Covenant of the Seven owns the aura state, regen, max pool, and HUD. We only
    // need to know how to map an Ars Nouveau mana cost to an aura cost when the
    // Virtue Ring is worn — Covenant has no native getAuraCost(ArsSpell) method.
    // Master on/off switch for the aura path; mirrors ENABLE_LP_SYSTEM for the Cursed Ring.
    public static final ForgeConfigSpec.BooleanValue ENABLE_VIRTUE_AURA_SYSTEM;
    public static final ForgeConfigSpec.DoubleValue ARS_VIRTUE_AURA_MULTIPLIER;
    public static final ForgeConfigSpec.ConfigValue<String> AURA_FAILURE_MODE;

    // ========================================
    // SCROLL COST SYSTEM
    // ========================================
    public static final ForgeConfigSpec.ConfigValue<String> SCROLL_COST_MODE;

    // ========================================
    // SPELL SCALING
    // ========================================
    public static final ForgeConfigSpec.DoubleValue SPELL_POWER_CAP;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CROSS_MOD_COMBAT_STATS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_IRONS_POWER_FOR_ARS_DAMAGE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ARS_DAMAGE_FOR_IRONS_DAMAGE;
    public static final ForgeConfigSpec.ConfigValue<String> MULTI_SCHOOL_POWER_POLICY;

    // ========================================
    // BLASPHEMY RING DISCOUNTS
    // ========================================
    public static final ForgeConfigSpec.DoubleValue BLASPHEMY_LP_DISCOUNT;

    // ========================================
    // SOURCE JAR SYNERGY
    // ========================================
    public static final ForgeConfigSpec.BooleanValue ENABLE_SOURCE_JAR_SYNERGY;
    public static final ForgeConfigSpec.IntValue SOURCE_JAR_SCAN_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue SOURCE_JAR_SCAN_RADIUS;
    public static final ForgeConfigSpec.DoubleValue SOURCE_JAR_SYNERGY_MULTIPLIER;

    // ========================================
    // RITUALS
    // ========================================
    public static final ForgeConfigSpec.DoubleValue RITUAL_MANA_INFUSION_AMOUNT;
    public static final ForgeConfigSpec.IntValue MANA_WELL_RANGE;
    public static final ForgeConfigSpec.DoubleValue MANA_WELL_REGEN_RATE;

    // ========================================
    // CROSS-CAST INSCRIPTION
    // ========================================
    public static final ForgeConfigSpec.DoubleValue CROSS_CAST_COST_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue NETWORK_REQUEST_RATE_PER_SECOND;
    public static final ForgeConfigSpec.IntValue NETWORK_REQUEST_BURST;
    public static final ForgeConfigSpec.BooleanValue ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS;
    public static final ForgeConfigSpec.IntValue MAX_ARS_CROSS_SPELLS_PER_IRONS_SPELLBOOK;
    public static final ForgeConfigSpec.BooleanValue ALLOW_SPELL_SCHOOL_OVERRIDE;
    public static final ForgeConfigSpec.IntValue INSCRIBED_ARS_DEFAULT_COOLDOWN_TICKS;
    /** The shipped value; a pre-3.3.5 file holding it received it from Forge's correction pass. */
    public static final int INSCRIBED_ARS_COOLDOWN_DEFAULT_TICKS = 40;
    public static final int INSCRIBED_ARS_COOLDOWN_MAX_TICKS = 12000;
    // ANS-HIGH-027: ENABLE_PER_CAST_REAGENT removed — was a reserved hook with zero
    // readers; setting it had no effect. If the per-cast reagent feature ever lands,
    // re-add the key alongside the implementation.

    // ========================================
    // IMPORTED IRON'S GLYPHS AND THE GLYPH PRESS (3.4.0)
    // ========================================
    public static final ForgeConfigSpec.BooleanValue ENABLE_IRON_GLYPHS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_GLYPH_PRESS;
    public static final ForgeConfigSpec.ConfigValue<String> IRON_GLYPH_MANA_BONUS_POLICY;
    public static final ForgeConfigSpec.IntValue MAX_IMPORTED_EFFECTS_PER_SPELL;
    public static final ForgeConfigSpec.IntValue MAX_FOREIGN_EMISSIONS_PER_CAST;
    public static final ForgeConfigSpec.IntValue MAX_ACTIVE_GLYPH_SESSIONS_PER_PLAYER;
    public static final ForgeConfigSpec.IntValue GLYPH_PRESS_SOURCE_CAPACITY;
    public static final ForgeConfigSpec.IntValue GLYPH_PRESS_SOURCE_SCAN_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue GLYPH_PRESS_SOURCE_RADIUS;
    /** Tested hard ceilings: a server setting is clamped to its range and can never exceed these. */
    public static final int MAX_IMPORTED_EFFECTS_CEILING = 8;
    public static final int MAX_FOREIGN_EMISSIONS_CEILING = 64;
    public static final int MAX_GLYPH_SESSIONS_CEILING = 32;
    public static final String MANA_BONUS_PER_SPELL = "per_spell";
    public static final String MANA_BONUS_NATIVE_PER_VARIANT = "native_per_variant";

    // ========================================
    // PERFORMANCE TUNING
    // ========================================
    public static final ForgeConfigSpec.DoubleValue SOURCE_JAR_CACHE_MOVE_THRESHOLD;
    // ANS-MED-044: MANA_SYNC_INTERVAL, ENABLE_CACHING, and CACHE_DURATION removed —
    // never read. Sync cadence and the equipment/curio caches use fixed internal
    // constants (e.g. EquipmentIntegration.CACHE_DURATION_MS).

    static {
        // ========================================
        // SCHEMA MIGRATION
        // ========================================
        BUILDER.push("Schema Migration");
        BUILDER.comment(
            "How this file is migrated between Ars 'n' Spells versions.",
            "Do not edit config_schema_version by hand: it is how the mod tells an existing",
            "world apart from a new install when it resolves a new key's default."
        );

        CONFIG_SCHEMA_VERSION = BUILDER
            .comment(
                "Schema version of this config file. 0 means the file was written before 3.3.0,",
                "when this key did not exist; a freshly generated file is stamped with the",
                "current version instead. Keys added in a later release read this to decide",
                "whether to preserve the old behaviour or adopt the new default."
            )
            .defineInRange("config_schema_version", 0, 0, Integer.MAX_VALUE);

        CONVERSION_POLICY = BUILDER
            .comment(
                "Which policy prices a cross-system mana leg:",
                "  flat_legacy   - Multiply the cross leg by the configured directional rate.",
                "                  The historical arithmetic (DEFAULT; preserves current pricing).",
                "  equal_percent - Each pool pays the same percentage of the spell's own price;",
                "                  the directional rates are not consulted.",
                "These are deliberately separate policies, not two spellings of one. They agree",
                "only while both conversion rates are 1.0.",
                "Server-owned. A quote captures the selected policy; reloading does not reprice a committed cast."
            )
            .define("conversion_policy", "flat_legacy");

        PAYMENT_OPEN_FAILURE_POLICY = BUILDER
            .comment(
                "What happens when an alternative payment (Cursed Ring LP, Virtue Ring aura)",
                "cannot be confirmed because its backing mod's adapter did not verify:",
                "  legacy_open     - Log and cast anyway. The pre-3.3.0 behaviour, which made the",
                "                    spell free whenever the adapter was broken.",
                "  refuse          - Refuse the cast. The safe policy.",
                "  native_fallback - Charge the native mana cost instead.",
                "  auto            - Resolve at load time (DEFAULT): legacy_open for a config file",
                "                    written before 3.3.0, refuse for a freshly generated one.",
                "                    Existing worlds keep their behaviour; new installs get the",
                "                    safe policy."
            )
            .define("payment_open_failure_policy", PAYMENT_POLICY_AUTO);

        BUILDER.pop();

        // ========================================
        // MASTER TOGGLES
        // ========================================
        BUILDER.push("Master Toggles");
        BUILDER.comment(
            "Master control switches for major systems.",
            "Disabling a master toggle will disable all related features."
        );
        
        MANA_UNIFICATION_MODE = BUILDER
            .comment(
                "Mana Unification Mode - Controls how Ars Nouveau and Iron's Spellbooks mana systems interact:",
                "  iss_primary - Iron's Spellbooks mana is the single source (DEFAULT)",
                "  ars_primary - Ars Nouveau mana is the single source",
                "  hybrid - Both systems share a unified mana pool",
                "  separate - Separate pools with dual-cost mechanics",
                "  disabled - No mana integration at all",
                "Runtime changes are applied on the server thread and synchronized to connected clients."
            )
            .define("mana_unification_mode", "iss_primary", ManaUnificationMode::isValidConfigValue);
        
        ENABLE_MANA_UNIFICATION = BUILDER
            .comment("Master toggle for all mana unification features.",
                "NOTE: when false, mana_unification_mode is forced to DISABLED regardless",
                "of its configured value. Prefer mana_unification_mode = \"disabled\" for",
                "the canonical 'off' state — this boolean is the master kill-switch.")
            .define("enable_mana_unification", true);
        // ANS-MED-033: comment expanded so modpack authors understand the precedence.
        
        ENABLE_RESONANCE_SYSTEM = BUILDER
            .comment("Master toggle for the Resonance system (full mana bonuses)")
            .define("enable_resonance_system", true);
        
        ENABLE_COOLDOWN_SYSTEM = BUILDER
            .comment("Master toggle for unified cooldown system")
            .define("enable_cooldown_system", false);
        
        ENABLE_PROGRESSION_SYSTEM = BUILDER
            .comment("Master toggle for cross-mod progression system")
            .define("enable_progression_system", true);
        
        ENABLE_AFFINITY_SYSTEM = BUILDER
            .comment("Master toggle for affinity/attunement system")
            .define("enable_affinity_system", true);
        
        DEBUG_MODE = BUILDER
            .comment("Enable debug logging for troubleshooting")
            .define("debug_mode", false);
        
        BUILDER.pop();

        // ========================================
        // MANA UNIFICATION SETTINGS
        // ========================================
        BUILDER.push("Mana Unification");
        BUILDER.comment(
            "Fine-tune how mana conversion and synchronization works.",
            "These settings only apply when mana unification is enabled."
        );
        
        CONVERSION_RATE_ARS_TO_IRON = BUILDER
            .comment("Conversion rate from Ars mana to Iron's mana (1.0 = 1:1)")
            // ANS-MED-032: tightened upper bound from 100 to 10 — a 100x conversion
            // combined with other multipliers could blow past Float.MAX_VALUE in
            // pathological stacking. 10x covers any reasonable rebalance.
            .defineInRange("conversion_rate_ars_to_iron", 1.0, 0.01, 10.0);

        CONVERSION_RATE_IRON_TO_ARS = BUILDER
            .comment("Conversion rate from Iron's mana to Ars mana (1.0 = 1:1)")
            .defineInRange("conversion_rate_iron_to_ars", 1.0, 0.01, 10.0);

        // ANS-MED-031: HYBRID_SYNC_RATE registration removed — no readers.

        HYBRID_MANA_BAR = BUILDER
            .comment(
                "Which mana bar to display in HYBRID mode:",
                "  irons - Show Iron's Spellbooks mana bar",
                "  ars - Show Ars Nouveau mana bar",
                "Only applies when mana_unification_mode is set to 'hybrid'"
            )
            .define("hybrid_mana_bar", "irons",
                o -> o instanceof String s
                    && ("irons".equalsIgnoreCase(s.trim()) || "ars".equalsIgnoreCase(s.trim())));

        HIDE_MANA_BAR_WITH_RING = BUILDER
            .comment(
                "Hide the Ars Nouveau and Iron's Spellbooks mana bars while wearing the",
                "Ring of the Seven Curses (LP) or Ring of the Seven Virtues (Aura).",
                "Spells consume LP/Aura instead of mana when these rings are equipped,",
                "so displaying a mana bar is misleading."
            )
            .define("hide_mana_bar_with_ring", true);

        // ANS-MED-031: ALLOW_MANA_OVERFLOW registration removed — no readers.

        DUAL_COST_ARS_PERCENTAGE = BUILDER
            .comment("Percentage of Ars mana cost in SEPARATE mode (0.5 = 50%)")
            .defineInRange("dual_cost_ars_percentage", 0.5, 0.0, 1.0);
        
        DUAL_COST_ISS_PERCENTAGE = BUILDER
            .comment("Percentage of ISS mana cost in SEPARATE mode (0.5 = 50%)")
            .defineInRange("dual_cost_iss_percentage", 0.5, 0.0, 1.0);
        
        DEFAULT_MAX_MANA = BUILDER
            .comment("Default maximum mana fallback when the native system returns no value.",
                     "Can be changed at runtime with /ans mana setdefault <value>",
                     "Applies to both Ars Nouveau and Iron's Spellbooks bridge fallbacks.")
            // ANS-MED-029: comment corrected /arsnspells -> /ans (the actual command root).
            .defineInRange("default_max_mana", 100.0, 1.0, 100000.0);

        respectArmorBonuses = BUILDER
            .comment("Include armor bonuses in unified mana calculations")
            .define("respect_armor_bonuses", true);
        
        respectEnchantments = BUILDER
            .comment("Include enchantment bonuses in unified mana calculations")
            .define("respect_enchantments", true);

        CROSS_SYSTEM_REGEN_CONVERSION = BUILDER
            .comment(
                "How mana regen values are translated when crossing the Ars / Iron's boundary.",
                "Iron's regen is a percentage-of-pool multiplier; Ars regen is a nominal rate. Both are",
                "converted to the real mana per second their native schedulers deliver: Ars's update",
                "interval, and Iron's 10-tick cadence and its own manaRegenMultiplier, are read live.",
                "Without conversion, an Ars enchantment like Mana Regen III applied to Iron's regen",
                "will produce hundreds of mana/sec because the nominal value is misread as a percentage.",
                "  EQUAL_EFFECT  - Convert by the target system's current max pool (DEFAULT, recommended).",
                "                  Preserves equivalent real mana/sec on both sides at any pool size.",
                "  REFERENCE_POOL - Convert using a fixed reference pool (see cross_system_regen_reference_pool).",
                "                   Predictable but ignores the wearer's actual pool size.",
                "  DISABLED      - Do not translate cross-system regen at all. Mana Regen enchantments",
                "                  on Ars only affect Ars; Iron's gear regen only affects Iron's."
            )
            .define("cross_system_regen_conversion", "EQUAL_EFFECT");

        CROSS_SYSTEM_REGEN_MULTIPLIER = BUILDER
            .comment(
                "Global dampener applied to every cross-system regen translation.",
                "Use to tone down or boost the strength of cross-mod regen bonuses without",
                "disabling them entirely. 1.0 = full strength, 0.5 = half, 2.0 = double."
            )
            .defineInRange("cross_system_regen_multiplier", 1.0, 0.0, 100.0);

        CROSS_SYSTEM_REGEN_REFERENCE_POOL = BUILDER
            .comment(
                "Reference pool size used by REFERENCE_POOL conversion mode.",
                "Has no effect when cross_system_regen_conversion is EQUAL_EFFECT or DISABLED."
            )
            .defineInRange("cross_system_regen_reference_pool", 100.0, 1.0, 100000.0);

        BUILDER.pop();

        // ANS-MED-044: "Ars Glyph Bonuses" and "Iron's School Bonuses" sections
        // removed — see the field-declaration note above.

        // ========================================
        // RESONANCE SYSTEM
        // ========================================
        BUILDER.push("Resonance System");
        BUILDER.comment(
            "Resonance grants bonuses when mana is at maximum.",
            "Requires ENABLE_RESONANCE_SYSTEM master toggle."
        );
        
        ENABLE_ARS_RESONANCE = BUILDER
            .comment("Enable resonance bonuses for Ars Nouveau spells")
            .define("enable_ars_resonance", true);
        
        ENABLE_IRONS_RESONANCE = BUILDER
            .comment("Enable resonance bonuses for Iron's Spellbooks spells")
            .define("enable_irons_resonance", true);
        
        RESONANCE_STRENGTH = BUILDER
            .comment("Global multiplier for all resonance bonuses")
            .defineInRange("resonance_strength", 1.0, 0.0, 10.0);
        
        RESONANCE_THRESHOLD = BUILDER
            .comment("Mana fraction at or above which resonance applies (0.95 = 95% full).",
                     "The bonus itself still scales with how full the pool is; this only",
                     "gates whether it applies at all.",
                     "Set 0.0 to leave the gate open.",
                     "Existing saved values are preserved.")
            .defineInRange("resonance_threshold", 0.95, 0.0, 1.0);
        
        RESONANCE_DURATION = BUILDER
            .comment("How long resonance keeps applying after the pool drops below",
                     "resonance_threshold, in ticks (20 = 1 second).",
                     "This is what makes a raised threshold playable: spending mana to cast",
                     "necessarily drops you below it, so without a linger the bonus would",
                     "switch off on the very cast that earned it.",
                     "Has no effect while resonance_threshold is 0.",
                     "Resolution is the recompute interval (40 ticks), so the effective",
                     "linger is this value give or take one interval.")
            .defineInRange("resonance_duration", 100, 0, 1200);
        
        MAX_DAMAGE_MULTIPLIER = BUILDER
            .comment("Maximum damage multiplier from resonance")
            .defineInRange("max_damage_multiplier", 5.0, 1.0, 100.0);

        // ANS-MED-044: max_duration_multiplier, max_projectile_split,
        // max_chain_chance, max_area_multiplier removed — never enforced.

        BUILDER.pop();

        // ========================================
        // COOLDOWN SYSTEM
        // ========================================
        BUILDER.push("Cooldown System");
        BUILDER.comment(
            "Unified cooldown system prevents spell spam across mods.",
            "Requires ENABLE_COOLDOWN_SYSTEM master toggle."
        );
        
        ENABLE_UNIFIED_COOLDOWNS = BUILDER
            .comment("Enable cross-mod cooldown sharing")
            .define("enable_unified_cooldowns", false);
        
        // ANS-MED-044: enable_category_cooldowns removed — never read.

        ENABLE_CROSS_MOD_COOLDOWNS = BUILDER
            .comment("CRITICAL: Enable cross-mod cooldown interference (false = each mod has independent cooldowns)")
            .define("enable_cross_mod_cooldowns", false);
        
        COOLDOWN_CATEGORY_DURATION = BUILDER
            .comment("Base category cooldown duration (ticks, 20 = 1 second)")
            .defineInRange("cooldown_category_duration", 100, 0, 10000);
        
        CROSS_MOD_COOLDOWN_MULTIPLIER = BUILDER
            .comment("Multiplier for cross-mod cooldowns (0.5 = 50% of normal)")
            .defineInRange("cross_mod_cooldown_multiplier", 0.5, 0.0, 10.0);
        
        // ANS-MED-044: cooldown_reduction_cap removed — never enforced.

        BUILDER.pop();

        // ========================================
        // PROGRESSION SYSTEM
        // ========================================
        BUILDER.push("Progression System");
        BUILDER.comment(
            "Cross-mod progression allows spell usage to grant XP in both systems.",
            "Requires ENABLE_PROGRESSION_SYSTEM master toggle."
        );
        
        // ANS-MED-031 (verified): PROGRESSION_XP_MULTIPLIER and MAX_PROGRESSION_LEVEL
        // registrations removed — see field-declaration comment above.


        ENABLE_CROSS_MOD_PROGRESSION = BUILDER
            .comment("Allow Ars spells to grant ISS XP and vice versa")
            .define("enable_cross_mod_progression", true);

        PROGRESSION_BONUS_PER_CAST = BUILDER
            .comment("Attribute bonus gained per cast in a school (audit F4 — was hardcoded 0.001).",
                     "0.001 = +0.1% per cast. The bonus is transient (derived from the persistent",
                     "cast count), so changing this immediately rescales every player's bonus.")
            .defineInRange("progression_bonus_per_cast", 0.001, 0.0, 0.1);

        PROGRESSION_BONUS_CAP = BUILDER
            .comment("Cap on the per-school progression attribute bonus (audit F4 — was hardcoded 0.25).",
                     "0.25 = +25% maximum, reached after bonus_cap / bonus_per_cast casts",
                     "(250 casts at defaults).")
            .defineInRange("progression_bonus_cap", 0.25, 0.0, 2.0);

        BUILDER.pop();

        // ========================================
        // AFFINITY SYSTEM
        // ========================================
        BUILDER.push("Affinity System");
        BUILDER.comment(
            "Affinity system tracks spell school preferences and grants bonuses.",
            "Requires ENABLE_AFFINITY_SYSTEM master toggle."
        );
        
        // ANS-MED-031 (verified): AFFINITY_BONUS_MULTIPLIER and MAX_AFFINITY_BONUS
        // registrations removed — see field-declaration comment above.


        ENABLE_AFFINITY_DECAY = BUILDER
            .comment("Enable affinity decay when not casting matching-school spells.",
                     "Default changed to false in 1.9.0 — the previous true default was a no-op",
                     "(decay was never implemented), so flipping it on by default would surprise",
                     "existing players. Existing config files retain their previous value.")
            .define("enable_affinity_decay", false);

        AFFINITY_DECAY_RATE = BUILDER
            .comment("Fraction of current affinity to lose per Minecraft day (24000 ticks).",
                     "0.01 = lose 1% of each school's affinity per in-game day; with the default",
                     "interval (1200 ticks = 60s), each tick window decays roughly 0.05% of current.")
            .defineInRange("affinity_decay_rate", 0.01, 0.0, 1.0);

        AFFINITY_DECAY_INTERVAL_TICKS = BUILDER
            .comment("Ticks between AffinityDecayHandler runs (20 = 1s, 1200 = 60s). Decay per run is prorated from AFFINITY_DECAY_RATE.")
            .defineInRange("affinity_decay_interval_ticks", 1200, 20, 24000);

        BUILDER.pop();

        // ========================================
        // CURIO DISCOUNT SYSTEM
        // ========================================
        BUILDER.push("Curio Discount System");
        BUILDER.comment(
            "Mana cost discounts from Covenant of the Seven curios.",
            "Ring of Virtue and Blasphemy curios can reduce Ars Nouveau spell costs."
        );
        
        ENABLE_CURIO_DISCOUNTS = BUILDER
            .comment("Enable mana cost discounts from curios tagged #ars_n_spells:curio_spell_discount",
                     "and, with Covenant of the Seven installed, from Blasphemy curios.",
                     "Note: the Ring of Virtue is not a mana discount - it converts mana to aura via",
                     "VirtueRingHandler.")
            .define("enable_curio_discounts", true);

        BLASPHEMY_DISCOUNT = BUILDER
            .comment("Base mana cost discount from Blasphemy curios (0.15 = 15% reduction)")
            .defineInRange("blasphemy_discount", 0.15, 0.0, 1.0);
        
        BLASPHEMY_MATCHING_SCHOOL_BONUS = BUILDER
            .comment("Additional discount when Blasphemy school matches spell school (0.10 = 10% extra)")
            .defineInRange("blasphemy_matching_school_bonus", 0.10, 0.0, 1.0);
        
        // ANS-MED-044: allow_discount_stacking removed — never read (the Virtue
        // Ring's aura conversion leaves no second discount to stack).

        // The key name is a leftover from Covenant's Ring of Virtue (removed in 1.10.0 and
        // reintroduced in 3.3.5 with this meaning). It is kept identical to the NeoForge 1.21.1
        // build's key so one config applies to both.
        VIRTUE_RING_DISCOUNT = BUILDER
            .comment("Per-curio mana cost discount for items in #ars_n_spells:curio_spell_discount",
                     "(0.20 = each tagged curio multiplies cost by 0.80). Applies to both Ars and",
                     "Iron's Spellbooks casts.")
            .defineInRange("virtue_ring_discount", 0.20, 0.0, 1.0);

        MAX_TOTAL_CURIO_DISCOUNT = BUILDER
            .comment("Hard cap on the COMBINED tagged-curio discount across all worn curios",
                     "(0.50 = spells never cost less than 50% after curio discounts). Prevents",
                     "stacked discount curios from trivialising mana cost.")
            .defineInRange("max_total_curio_discount", 0.50, 0.0, 1.0);

        READ_CURIO_ATTRIBUTE_MODIFIERS = BUILDER
            .comment("Read max-mana / mana-regen attribute modifiers from worn Curios (rings, amulets,",
                     "belts) and mirror them across the unified mana pool, the same way armor/weapon",
                     "modifiers are handled. This is what lets Apotheosis (Apothic Curios) affixes and",
                     "sockets, as well as other curio mana gear (Magical Jewelry, Jewelcraft, etc.),",
                     "feed the Ars <-> Iron's bridge. Disable if a curio affix balance proves overpowered.")
            .define("read_curio_attribute_modifiers", true);
        
        BUILDER.pop();

        // ========================================
        // CURSED RING LP SYSTEM
        // ========================================
        BUILDER.push("Cursed Ring LP System");
        BUILDER.comment(
            "Controls behavior when casting spells with insufficient LP (Cursed Ring).",
            "Applies to both Ars Nouveau and Iron's Spellbooks spells."
        );

        ENABLE_LP_SYSTEM = BUILDER
            .comment("Master toggle for the Cursed Ring LP system.",
                     "When disabled, spells use normal mana even with Cursed Ring equipped.")
            .define("enable_lp_system", true);

        LP_SOURCE_MODE = BUILDER
            .comment(
                "Where to consume LP from when wearing the Cursed Ring:",
                "  BLOOD_MAGIC_PRIORITY - Use Blood Magic if available, fall back to health (DEFAULT)",
                "  BLOOD_MAGIC_ONLY - Only use Blood Magic Soul Network (fails if Blood Magic not installed)",
                "  HEALTH_ONLY - Always use player health (100 LP = 10 health = 5 hearts)"
            )
            .define("lp_source_mode", "BLOOD_MAGIC_PRIORITY");

        DEATH_ON_INSUFFICIENT_LP = BUILDER
            .comment(
                "What happens when the Cursed Ring's LP cost cannot be paid:",
                "  false (default) - The cast is refused before anything is taken (no LP, health or mana).",
                "  true            - The spell casts, and the player dies after its effect.",
                "payment_open_failure_policy can change the false case: native_fallback pays the native",
                "mana cost instead; legacy_open drains whatever LP there is and casts anyway."
            )
            .define("death_on_insufficient_lp", false);

        SHOW_LP_COST_MESSAGES = BUILDER
            .comment("Show LP cost messages in action bar when casting spells")
            .define("show_lp_cost_messages", true);

        BUILDER.pop();
        
        // ========================================
        // LP CALCULATION - ARS NOUVEAU SPELLS
        // ========================================
        BUILDER.push("LP Calculation - Ars Nouveau");
        BUILDER.comment(
            "Configure how LP costs are calculated for Ars Nouveau spells.",
            "Formula: LP = (Mana Cost × Base Multiplier) × Tier Multiplier",
            "Health cost = LP / 10 (so 10 LP = 1 health = 0.5 hearts)",
            "Minimum LP cost is enforced after all calculations."
        );

        ARS_LP_BASE_MULTIPLIER = BUILDER
            .comment("Base LP multiplier (Mana × this value = base LP cost)",
                "Default 1.0: A 20 mana spell costs ~30 LP = 3 health (1.5 hearts)")
            .defineInRange("ars_lp_base_multiplier", 1.0, 0.1, 100.0);

        ARS_LP_TIER1_MULTIPLIER = BUILDER
            .comment("LP multiplier for Tier 1 glyphs")
            .defineInRange("ars_lp_tier1_multiplier", 1.5, 0.1, 10.0);

        ARS_LP_TIER2_MULTIPLIER = BUILDER
            .comment("LP multiplier for Tier 2 glyphs")
            .defineInRange("ars_lp_tier2_multiplier", 2.0, 0.1, 10.0);

        ARS_LP_TIER3_MULTIPLIER = BUILDER
            .comment("LP multiplier for Tier 3 glyphs")
            .defineInRange("ars_lp_tier3_multiplier", 2.5, 0.1, 10.0);

        ARS_LP_MINIMUM_COST = BUILDER
            .comment("Minimum LP cost for any Ars Nouveau spell (10 LP = 1 health)")
            .defineInRange("ars_lp_minimum_cost", 10, 1, 10000);

        BUILDER.pop();

        // ========================================
        // LP CALCULATION - IRON'S SPELLBOOKS SPELLS
        // ========================================
        BUILDER.push("LP Calculation - Iron's Spellbooks");
        BUILDER.comment(
            "Configure how LP costs are calculated for Iron's Spellbooks spells.",
            "Formula: LP = (Mana Cost × Base Multiplier) × (1 + Level × Level Multiplier) × Rarity Multiplier",
            "Health cost = LP / 10 (so 10 LP = 1 health = 0.5 hearts)",
            "Minimum LP cost is enforced after all calculations."
        );

        IRONS_LP_BASE_MULTIPLIER = BUILDER
            .comment("Base LP multiplier (Mana × this value = base LP cost)",
                "Default 0.5: Iron's spells have higher base mana costs, so use lower multiplier")
            .defineInRange("irons_lp_base_multiplier", 0.5, 0.1, 100.0);

        IRONS_LP_PER_LEVEL_MULTIPLIER = BUILDER
            .comment("Additional LP cost per spell level (0.1 = 10% per level)")
            .defineInRange("irons_lp_per_level_multiplier", 0.1, 0.0, 10.0);

        IRONS_LP_MINIMUM_COST = BUILDER
            .comment("Minimum LP cost for any Iron's Spellbooks spell (10 LP = 1 health)")
            .defineInRange("irons_lp_minimum_cost", 10, 1, 10000);
        
        BUILDER.pop();
        
        // ========================================
        // LP RARITY MULTIPLIERS - IRON'S SPELLS
        // ========================================
        BUILDER.push("LP Rarity Multipliers - Iron's Spells");
        BUILDER.comment(
            "Multipliers based on spell rarity for Iron's Spellbooks.",
            "Higher rarity = higher LP cost."
        );
        
        IRONS_LP_COMMON_MULTIPLIER = BUILDER
            .comment("LP multiplier for COMMON rarity spells")
            .defineInRange("irons_lp_common_multiplier", 1.0, 0.1, 100.0);
        
        IRONS_LP_UNCOMMON_MULTIPLIER = BUILDER
            .comment("LP multiplier for UNCOMMON rarity spells")
            .defineInRange("irons_lp_uncommon_multiplier", 1.5, 0.1, 100.0);
        
        IRONS_LP_RARE_MULTIPLIER = BUILDER
            .comment("LP multiplier for RARE rarity spells")
            .defineInRange("irons_lp_rare_multiplier", 2.0, 0.1, 100.0);
        
        IRONS_LP_EPIC_MULTIPLIER = BUILDER
            .comment("LP multiplier for EPIC rarity spells")
            .defineInRange("irons_lp_epic_multiplier", 3.0, 0.1, 100.0);
        
        IRONS_LP_LEGENDARY_MULTIPLIER = BUILDER
            .comment("LP multiplier for LEGENDARY rarity spells")
            .defineInRange("irons_lp_legendary_multiplier", 5.0, 0.1, 100.0);

        BUILDER.pop();

        // ========================================
        // VIRTUE RING (Ring of Seven Virtues)
        // ========================================
        // The parallel aura subsystem (max pool, regen, HUD, rarity/tier tables) was
        // removed because Covenant of the Seven already owns all of those. The only
        // knob we still need is the Ars-mana → aura-cost mapping, since Covenant has
        // no native ars-spell cost function.
        BUILDER.push("Virtue Ring");
        BUILDER.comment(
            "Cost-mapping knob for Ars Nouveau spells cast while wearing the Ring of",
            "Seven Virtues. Covenant of the Seven owns the actual aura pool, regen,",
            "max, and HUD — we only decide how to translate an Ars mana cost into an",
            "aura cost. Iron's Spellbooks spells are handled entirely by Covenant's",
            "native integration and do not use this knob."
        );

        ENABLE_VIRTUE_AURA_SYSTEM = BUILDER
            .comment("Master toggle for the Virtue Ring (Ring of Seven Virtues) aura-cost path.",
                     "When false, Ars Nouveau spells cast while wearing the Virtue Ring use normal",
                     "mana instead of Covenant aura. Mirrors enable_lp_system for the Cursed Ring,",
                     "giving server owners a way to disable the aura path entirely.")
            .define("enable_virtue_aura_system", true);

        ARS_VIRTUE_AURA_MULTIPLIER = BUILDER
            .comment("Multiplier applied to Ars Nouveau mana cost to derive the Covenant-aura cost.",
                     "1.0 = aura cost equals mana cost. Tune up to make the Virtue Ring path more",
                     "expensive than vanilla casting, or down to make it cheaper.")
            .defineInRange("ars_virtue_aura_multiplier", 1.0, 0.1, 10.0);

        AURA_FAILURE_MODE = BUILDER
            .comment("What happens to Virtue Ring aura-cost checks when the Covenant/Nature's Aura",
                     "reflection bridge is unavailable (e.g. an untested Covenant update changed",
                     "its internals):",
                     "  open   - allow the cast without an aura check (availability over economy;",
                     "           casts are effectively free while degraded — pre-3.0.2 behavior)",
                     "  closed - block Virtue Ring casts until the bridge works again",
                     "Either way the first degraded decision per session is logged at WARN.")
            .define("aura_failure_mode", "open",
                o -> o instanceof String s
                    && (s.equalsIgnoreCase("open") || s.equalsIgnoreCase("closed")));

        BUILDER.pop();

        // ========================================
        // SCROLL COST SYSTEM
        // ========================================
        BUILDER.push("Scroll Cost System");
        BUILDER.comment(
            "Controls resource costs when casting Iron's Spellbooks spells from scrolls."
        );

        SCROLL_COST_MODE = BUILDER
            .comment(
                "Cost mode for Iron's Spellbooks scroll usage:",
                "  full - Scrolls cost the same as casting the spell normally",
                "  lp_only - Scrolls are free of mana cost but still consume LP if Cursed Ring equipped",
                "  free - Scrolls have no resource cost (LP from Cursed Ring still applies)",
                "Note: wearing the Cursed Ring (with enable_lp_system on) makes LP REPLACE mana,",
                "exactly as it does for normal casting - a ring wearer is never charged both."
            )
            .define("scroll_cost_mode", "full");

        BUILDER.pop();

        // ========================================
        // SPELL SCALING
        // ========================================
        BUILDER.push("Spell Scaling");
        BUILDER.comment("Controls how spell power from Iron's attributes scales Ars spells.");

        SPELL_POWER_CAP = BUILDER
            .comment("Maximum total spell power multiplier from Iron's attributes.",
                     "Prevents stacking from exceeding this value. Set higher to allow more scaling.")
            .defineInRange("spell_power_cap", 3.0, 1.0, 10.0);

        ENABLE_CROSS_MOD_COMBAT_STATS = BUILDER
            .comment("Master switch for both directions of cross-mod spell damage scaling:",
                     "Iron's spell power scaling Ars spell damage, and Ars' Spell Damage Bonus",
                     "perk adding to Iron's spell damage.",
                     "This is independent of the mana-unification mode: both directions stay",
                     "active even when mana unification is DISABLED, because a player who earned",
                     "the stats on either side should keep them regardless of how mana is pooled.")
            .define("enable_cross_mod_combat_stats", true);

        ENABLE_IRONS_POWER_FOR_ARS_DAMAGE = BUILDER
            .comment("Iron's -> Ars direction: scale Ars Nouveau spell damage by the caster's",
                     "Iron's spell power attributes (generic + the matching school), affinity and",
                     "resonance, capped by spell_power_cap.",
                     "Independent of the mana-unification mode; active even when mana",
                     "unification is DISABLED.")
            .define("enable_irons_power_for_ars_damage", true);

        ENABLE_ARS_DAMAGE_FOR_IRONS_DAMAGE = BUILDER
            .comment("Ars -> Iron's direction: add the caster's Ars Nouveau Spell Damage Bonus",
                     "perk value to Iron's spell damage as a flat addition, matching how Ars",
                     "itself applies that attribute. Not affected by spell_power_cap, which is a",
                     "multiplier cap and must not clamp a flat bonus.",
                     "Independent of the mana-unification mode; active even when mana",
                     "unification is DISABLED.")
            .define("enable_ars_damage_for_irons_damage", true);

        MULTI_SCHOOL_POWER_POLICY = BUILDER
            .comment("How a spell that resolves to more than one school picks the Iron's elemental",
                     "spell power attribute it scales with (dual-element and compound-element",
                     "addon glyphs, and recipes that chain effects from different schools):",
                     "  primary (default) - only the first-resolved school scales the spell, the same one",
                     "            affinity and progression credit",
                     "  max - the single strongest matching elemental attribute",
                     "  average - the mean of all matching elemental attributes",
                     "There is deliberately no 'sum' option: adding every matching bonus would",
                     "make a spell stronger purely for carrying more school labels, so an",
                     "all-element glyph would collect fire, ice, lightning and nature power at",
                     "once. Unknown values fall back to 'max'.")
            .define("multi_school_power_policy", "primary");

        BUILDER.pop();

        // ========================================
        // BLASPHEMY RING DISCOUNTS
        // ========================================
        BUILDER.push("Blasphemy Ring Discounts");
        BUILDER.comment(
            "Independent discount rates for LP and Aura costs when Blasphemy curios are equipped.",
            "These are separate from the mana discount (configured in Curio Discount System)."
        );

        BLASPHEMY_LP_DISCOUNT = BUILDER
            .comment("LP cost discount when matching Blasphemy is equipped (0.85 = 85% discount, pay only 15%)")
            .defineInRange("blasphemy_lp_discount", 0.85, 0.0, 1.0);

        // Aura Blasphemy discount removed alongside the parallel aura subsystem.
        // Covenant of the Seven applies its own Blasphemy-based aura discount natively.

        BUILDER.pop();

        // ========================================
        // SOURCE JAR SYNERGY
        // ========================================
        BUILDER.push("Source Jar Synergy");
        BUILDER.comment("Controls the passive mana regen bonus when near Ars Nouveau Source Jars.");

        ENABLE_SOURCE_JAR_SYNERGY = BUILDER
            .comment("Master kill switch for the Source Jar proximity regen synergy.",
                     "Any single qualifying loaded #ars_n_spells:source_jars block in range grants the passive bonus",
                     "regardless of Source fill; multiple jars do not stack and this passive effect never withdraws Source.",
                     "Set false to disable the periodic block scan entirely (zero per-tick cost).",
                     "This is the supported way to turn the feature off;",
                     "source_jar_synergy_multiplier keeps its 0.01 minimum. (ANS-CRIT-005 / ANS-21)")
            .define("enable_source_jar_synergy", true);

        SOURCE_JAR_SCAN_INTERVAL_TICKS = BUILDER
            .comment("Ticks between Source Jar proximity checks per player (20 = once per second).",
                     "Raise on busy servers to reduce scan cost.")
            .defineInRange("source_jar_scan_interval_ticks", 20, 1, 200);

        SOURCE_JAR_SCAN_RADIUS = BUILDER
            .comment("Horizontal scan radius in blocks around the player.",
                     "Any value up to the hard cap of 8 covers at most a 2x2 chunk area.",
                     "The scan never loads chunks - cycles near unloaded chunks are skipped and retried.")
            .defineInRange("source_jar_scan_radius", 4, 1, 8);

        SOURCE_JAR_SYNERGY_MULTIPLIER = BUILDER
            .comment("Multiplier for Source Jar proximity regen bonus.",
                     "Higher values = stronger regen when standing near Source Jars.",
                     "Final bonus = CONVERSION_RATE_ARS_TO_IRON * this value per second.",
                     "To disable the feature use enable_source_jar_synergy = false, not a zero multiplier.")
            .defineInRange("source_jar_synergy_multiplier", 5.0, 0.01, 2000.0);

        BUILDER.pop();

        // ========================================
        // RITUALS
        // ========================================
        BUILDER.push("Rituals");
        BUILDER.comment("Configuration for Ars 'n' Spells custom rituals.");

        RITUAL_MANA_INFUSION_AMOUNT = BUILDER
            .comment("Amount of mana added by the Ritual of Mana Infusion.",
                "Capped at 10000 to prevent trivial infinite-mana from repeat casts.")
            // ANS-MED-034: upper bound tightened from 100000 to 10000.
            .defineInRange("ritual_mana_infusion_amount", 500.0, 1.0, 10000.0);

        MANA_WELL_RANGE = BUILDER
            .comment("Radius in blocks for Mana Well ritual effect")
            .defineInRange("mana_well_range", 8, 1, 64);

        MANA_WELL_REGEN_RATE = BUILDER
            .comment("Mana per tick granted to players within Mana Well range")
            .defineInRange("mana_well_regen_rate", 2.0, 0.1, 100.0);

        BUILDER.pop();

        // ========================================
        // CROSS-CAST INSCRIPTION
        // ========================================
        BUILDER.push("Cross-Cast Inscription");
        BUILDER.comment(
            "Controls spells cast from items inscribed via the Spell Transcription ritual.",
            "The inscription mechanic itself lives in the datapack recipe under",
            "data/ars_n_spells/recipes/apparatus/ -- pack authors can swap ingredients there."
        );

        CROSS_CAST_COST_MULTIPLIER = BUILDER
            .comment(
                "Multiplier applied to the base mana cost of a spell cast from an inscribed item.",
                "Represents the overhead of casting through a foreign mod's form. 1.0 = no overhead,",
                "1.25 = 25% extra cost (default). Applied once, after base cost calculation and",
                "before mana deduction. Routed through BridgeManager, so it composes with the",
                "active mana unification mode and SEPARATE-mode dual-cost splitting."
            )
            .defineInRange("cross_cast_cost_multiplier", 1.25, 0.5, 5.0);

        NETWORK_REQUEST_RATE_PER_SECOND = BUILDER
            .comment("Maximum sustained cross-cast/cycle requests per player per second. Server-owned; live reload.",
                "Repeated request IDs are ignored independently for 60 seconds. Does not limit native casts.")
            .defineInRange("network_request_rate_per_second", 10, 1, 20);
        NETWORK_REQUEST_BURST = BUILDER
            .comment("Immediate cross-cast/cycle request burst per player. Allows ordinary double clicks and latency bursts.")
            .defineInRange("network_request_burst", 4, 1, 20);

        ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS = BUILDER
            .comment(
                "Allow Ars Nouveau spells to be bound onto Iron's Spellbooks spellbooks, where",
                "they appear as their own entries in Iron's native spell wheel and cast through",
                "Ars 'n Spells' cross-cast pipeline. Disabling rejects new binds with a clear",
                "message; spells already bound keep working. No effect without Iron's installed."
            )
            .define("allow_ars_spells_in_irons_spellbooks", true);

        MAX_ARS_CROSS_SPELLS_PER_IRONS_SPELLBOOK = BUILDER
            .comment(
                "Maximum number of Ars spells that may be bound onto a single Iron's spellbook.",
                "-1 = no cap (default). Whatever the value, it is bounded at runtime by the",
                "native-wheel proxy pool size (" + com.otectus.arsnspells.spell.CrossCastNbt.PROXY_POOL_SIZE + "): only that many",
                "Ars entries can be shown as distinct entries in Iron's spell wheel per book."
            )
            .defineInRange("max_ars_cross_spells_per_irons_spellbook", -1, -1, 64);

        ALLOW_SPELL_SCHOOL_OVERRIDE = BUILDER
            .comment(
                "Allow a custom Ars spell to carry an explicit spell school, chosen at the Spell Loom",
                "(or by an operator with /ans school set). An explicit school replaces the schools the",
                "glyphs would give for Ars 'n Spells' own mechanics: spell-power scaling, affinity,",
                "progression and school-matched discounts. Glyph effects and damage types never change.",
                "false = the Loom's school selector stays on Automatic, explicit requests are refused",
                "without consuming anything, and spells that already carry a chosen school cast as",
                "Automatic (from glyphs). The stored choice stays on the item and applies again if this",
                "is re-enabled. Read on every cast and request."
            )
            .define("allow_spell_school_override", true);

        INSCRIBED_ARS_DEFAULT_COOLDOWN_TICKS = BUILDER
            .comment(
                "Iron's native cooldown, in game ticks (20 ticks = 1 second at the normal tick rate),",
                "started after an Ars Nouveau spell bound into an Iron's spellbook casts successfully",
                "from Iron's spell wheel. It is applied to that wheel slot's proxy spell",
                "(ars_n_spells:ars_cross_N) through Iron's own cooldown pipeline, so Iron's cooldown",
                "reduction attribute, the spell wheel's cooldown display and persistence across relogs",
                "all apply. A failed, refused or unpaid cast starts no cooldown. Books that bind",
                "different Ars spells to the same proxy slot share that slot's cooldown.",
                "0 = no native cooldown, the behaviour before 3.3.5. This is the only source of the",
                "proxies' cooldown: Iron's own per-spell config files are not consulted for them.",
                "Freshly generated configs use 40 (2 seconds); configs from earlier versions are",
                "migrated to 0 so existing worlds keep their behaviour. Read on every cast: an edit",
                "applies to the next cast after the config reloads, and running cooldowns keep their",
                "length. Never applies to ordinary Ars casts, ordinary Iron's spells, or Iron's spells",
                "inscribed into Ars items. The optional category cooldowns remain a separate gate."
            )
            .defineInRange("inscribed_ars_default_cooldown_ticks", INSCRIBED_ARS_COOLDOWN_DEFAULT_TICKS,
                0, INSCRIBED_ARS_COOLDOWN_MAX_TICKS);

        // ANS-HIGH-027: ENABLE_PER_CAST_REAGENT registration removed — had no readers,
        // setting it had zero effect. Re-add alongside an implementation if/when shipped.

        BUILDER.pop();

        // ========================================
        // IMPORTED IRON'S GLYPHS AND THE GLYPH PRESS (3.4.0)
        // ========================================
        BUILDER.push("Imported Iron's Glyphs");
        BUILDER.comment("Iron's spells pressed into learnable Ars glyphs at the Glyph Press.",
            "Every glyph id stays registered whatever these say: they control availability only,",
            "so a world never loses a learned glyph or a saved spell because a setting changed.");

        ENABLE_IRON_GLYPHS = BUILDER
            .comment(
                "Allow imported Iron's glyphs to be learned and cast, and the Glyph Press to make them.",
                "false = every imported glyph is dormant: learned glyphs stay known, spells and items",
                "that contain them are kept, and a cast that contains one is refused with an explanation",
                "before anything is paid. Turning it back on restores them without relearning.",
                "Read on every cast and request."
            )
            .define("enable_iron_glyphs", true);

        ENABLE_GLYPH_PRESS = BUILDER
            .comment(
                "Allow the Glyph Press to start new conversions. false = no new jobs; a job in progress",
                "is cancelled with its inputs and Source kept, and every item in a Press stays",
                "recoverable. Existing glyphs are unaffected."
            )
            .define("enable_glyph_press", true);

        IRON_GLYPH_MANA_BONUS_POLICY = BUILDER
            .comment(
                "How learned imported glyphs count toward Ars Nouveau's per-glyph maximum-mana and",
                "regeneration bonus. per_spell (default): all levels of one Iron's spell together count",
                "as one glyph, so learning Firebolt I to X does not give ten glyphs' worth of mana.",
                "native_per_variant: every learned level counts like any other Ars glyph.",
                "Applied in the mana calculation each time; learned glyphs are never removed."
            )
            .define("iron_glyph_mana_bonus_policy", MANA_BONUS_PER_SPELL,
                v -> MANA_BONUS_PER_SPELL.equals(v) || MANA_BONUS_NATIVE_PER_VARIANT.equals(v));

        MAX_IMPORTED_EFFECTS_PER_SPELL = BUILDER
            .comment("Most imported Iron's glyphs one Ars spell may contain. Enforced by the spell editor",
                "and again at cast time. Hard ceiling " + MAX_IMPORTED_EFFECTS_CEILING + ".")
            .defineInRange("max_imported_effects_per_spell", 4, 1, MAX_IMPORTED_EFFECTS_CEILING);

        MAX_FOREIGN_EMISSIONS_PER_CAST = BUILDER
            .comment("Most Iron's spell executions one Ars cast may produce, counting every target of a",
                "split, burst, linger or repeated delivery. Each execution is priced and paid; once the",
                "budget is spent further deliveries do nothing. Hard ceiling " + MAX_FOREIGN_EMISSIONS_CEILING + ".")
            .defineInRange("max_foreign_emissions_per_cast", 16, 1, MAX_FOREIGN_EMISSIONS_CEILING);

        MAX_ACTIVE_GLYPH_SESSIONS_PER_PLAYER = BUILDER
            .comment("Most Ars casts with imported glyphs still in flight (projectiles, delays, channels)",
                "one player may have at once. A further cast is refused before anything is paid.",
                "Hard ceiling " + MAX_GLYPH_SESSIONS_CEILING + ".")
            .defineInRange("max_active_glyph_sessions_per_player", 8, 1, MAX_GLYPH_SESSIONS_CEILING);

        GLYPH_PRESS_SOURCE_CAPACITY = BUILDER
            .comment("Source a Glyph Press can hold. Must cover the most expensive enabled conversion;",
                "a conversion that costs more is reported as unavailable instead of starting.")
            .defineInRange("glyph_press_source_capacity", 4000, 1000, 100000);

        GLYPH_PRESS_SOURCE_SCAN_INTERVAL_TICKS = BUILDER
            .comment("Ticks between a working Press's requests for Source from nearby jars. An idle Press",
                "never looks for Source.")
            .defineInRange("glyph_press_source_scan_interval_ticks", 20, 5, 200);

        GLYPH_PRESS_SOURCE_RADIUS = BUILDER
            .comment("How far a working Press looks for Source jars, through Ars's own Source lookup",
                "(loaded positions only). Ars 4.12.7 relays bind only to Ars's own machines, so a relay",
                "feeds the jars beside a Press rather than the Press itself.")
            .defineInRange("glyph_press_source_radius", 4, 1, 8);

        BUILDER.pop();

        // ========================================
        // PERFORMANCE TUNING
        // ========================================
        BUILDER.push("Performance");
        BUILDER.comment("Performance optimization settings");

        SOURCE_JAR_CACHE_MOVE_THRESHOLD = BUILDER
            .comment("Distance in blocks a player must move before re-scanning for Source Jars.",
                     "Higher values = less scanning but slower detection of jar changes.")
            .defineInRange("source_jar_cache_move_threshold", 4.0, 1.0, 32.0);
        
        // ANS-MED-044: mana_sync_interval, enable_caching, and cache_duration
        // removed — never read; sync cadence and cache TTLs are fixed internal
        // constants.

        BUILDER.pop();

        SPEC = BUILDER.build();
    }
    
    // ========================================
    // HELPER METHODS
    // ========================================
    
    /**
     * Get the current mana unification mode
     */
    public static ManaUnificationMode getManaMode() {
        if (!ENABLE_MANA_UNIFICATION.get()) {
            return ManaUnificationMode.DISABLED;
        }
        return ManaUnificationMode.fromString(MANA_UNIFICATION_MODE.get());
    }

    /**
     * Get the aggregation policy for spells that resolve to several schools.
     *
     * <p>The same read {@code SpellScalingUtil} performs, named here so command and UI callers
     * do not each repeat the parse. Unknown or removed values degrade to
     * {@link MultiSchoolPowerPolicy#MAX} rather than throwing, so an edited config never takes
     * damage scaling down.
     */
    public static MultiSchoolPowerPolicy getMultiSchoolPowerPolicy() {
        return MultiSchoolPowerPolicy.fromString(MULTI_SCHOOL_POWER_POLICY.get());
    }

    /**
     * Read a boolean key without ever throwing.
     *
     * <p>{@code ForgeConfigSpec.ConfigValue#get()} throws {@link IllegalStateException} when
     * the owning config has not been loaded, which is reachable on a client at the main menu or
     * during a world transition. The combat bridges read their toggles through this so a hit
     * processed then cannot crash.
     */
    public static boolean flag(ForgeConfigSpec.BooleanValue value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return value.get();
        } catch (IllegalStateException configNotLoaded) {
            return fallback;
        }
    }

    /** {@link #flag} for the debug toggle, whose fallback is always "off". */
    public static boolean debugEnabled() {
        return flag(DEBUG_MODE, false);
    }

    /**
     * Check if a specific system is enabled
     */
    /**
     * @deprecated Read the typed {@code ENABLE_*} config flags directly (ANS-28).
     */
    @Deprecated(since = "3.5.1")
    public static boolean isSystemEnabled(String systemName) {
        switch (systemName.toLowerCase(java.util.Locale.ROOT)) {
            case "mana": return ENABLE_MANA_UNIFICATION.get();
            case "resonance": return ENABLE_RESONANCE_SYSTEM.get();
            case "cooldown": return ENABLE_COOLDOWN_SYSTEM.get();
            case "progression": return ENABLE_PROGRESSION_SYSTEM.get();
            case "affinity": return ENABLE_AFFINITY_SYSTEM.get();
            case "lp": return ENABLE_LP_SYSTEM.get();
            case "virtue":
            case "aura": return ENABLE_VIRTUE_AURA_SYSTEM.get();
            default: return false;
        }
    }
    
    // ========================================
    // SCHEMA MIGRATION (3.3.0)
    // ========================================

    private static final org.slf4j.Logger MIGRATION_LOG =
        org.slf4j.LoggerFactory.getLogger(AnsConfig.class);

    private static final java.util.concurrent.atomic.AtomicBoolean MIGRATION_REPORTED =
        new java.util.concurrent.atomic.AtomicBoolean(false);

    private static volatile com.otectus.arsnspells.contract.ConversionKind EFFECTIVE_CONVERSION_KIND =
        com.otectus.arsnspells.contract.ConversionKind.FLAT_LEGACY;

    private static volatile com.otectus.arsnspells.contract.PaymentOpenFailurePolicy EFFECTIVE_PAYMENT_POLICY =
        com.otectus.arsnspells.contract.PaymentOpenFailurePolicy.LEGACY_OPEN;

    /** The conversion policy in force, resolved at config load. */
    public static com.otectus.arsnspells.contract.ConversionKind getConversionKind() {
        return EFFECTIVE_CONVERSION_KIND;
    }

    /** The alternative-payment failure policy in force, resolved at config load. */
    public static com.otectus.arsnspells.contract.PaymentOpenFailurePolicy getPaymentOpenFailurePolicy() {
        return EFFECTIVE_PAYMENT_POLICY;
    }

    /**
     * Parse {@code conversion_policy}. An unrecognised value falls back to the shipped default
     * rather than to whichever enum constant happens to be first, so a typo cannot silently
     * reprice every spell in the pack.
     */
    public static com.otectus.arsnspells.contract.ConversionKind parseConversionPolicy(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
        if ("equal_percent".equals(value)) {
            return com.otectus.arsnspells.contract.ConversionKind.EQUAL_PERCENT;
        }
        if (!"flat_legacy".equals(value)) {
            MIGRATION_LOG.warn(
                "Unknown conversion_policy '{}', falling back to flat_legacy. "
                    + "Valid values: flat_legacy, equal_percent.", raw);
        }
        return com.otectus.arsnspells.contract.ConversionKind.FLAT_LEGACY;
    }

    /**
     * Resolve {@code payment_open_failure_policy}.
     *
     * <p>An explicit value in the file always wins. {@link #PAYMENT_POLICY_AUTO} is the
     * migration case: a file written before 3.3.0 keeps {@code legacy_open} so an existing
     * world behaves exactly as it did, and a freshly generated file gets {@code refuse} so a
     * new install is not shipped the free-cast behaviour.
     *
     * <p>Pure, so the migration decision is unit-testable without a mod loading context.
     *
     * @param raw          the value read from the file
     * @param schemaRead   the {@code config_schema_version} read from the file
     * @param freshlyGenerated whether the file was created by this load
     */
    public static com.otectus.arsnspells.contract.PaymentOpenFailurePolicy resolvePaymentOpenFailurePolicy(
            String raw, int schemaRead, boolean freshlyGenerated) {
        String value = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
        if ("legacy_open".equals(value)) {
            return com.otectus.arsnspells.contract.PaymentOpenFailurePolicy.LEGACY_OPEN;
        }
        if ("refuse".equals(value)) {
            return com.otectus.arsnspells.contract.PaymentOpenFailurePolicy.REFUSE;
        }
        if ("native_fallback".equals(value)) {
            return com.otectus.arsnspells.contract.PaymentOpenFailurePolicy.NATIVE_FALLBACK;
        }
        if (!PAYMENT_POLICY_AUTO.equals(value)) {
            MIGRATION_LOG.warn(
                "Unknown payment_open_failure_policy '{}', resolving it as 'auto'. "
                    + "Valid values: legacy_open, refuse, native_fallback, auto.", raw);
        }
        boolean writtenByThisSchema = freshlyGenerated || schemaRead >= 1;
        return writtenByThisSchema
            ? com.otectus.arsnspells.contract.PaymentOpenFailurePolicy.REFUSE
            : com.otectus.arsnspells.contract.PaymentOpenFailurePolicy.LEGACY_OPEN;
    }

    /**
     * Resolve {@code inscribed_ars_default_cooldown_ticks} for the file being loaded.
     *
     * <p>A file stamped with schema 3 or later, or one generated by this load, is taken as
     * written. A file from before 3.3.5 never contained the key: Forge's correction pass filled in
     * the shipped default, so that value resolves to 0 and the world keeps its cooldown-free
     * inscribed casts. Any other value in such a file was typed by hand and is kept.
     *
     * <p>Pure, so the migration decision is unit-testable without a mod loading context.
     */
    public static int resolveInscribedCooldownTicks(int fileTicks, int schemaRead, boolean freshlyGenerated) {
        int bounded = Math.max(0, Math.min(INSCRIBED_ARS_COOLDOWN_MAX_TICKS, fileTicks));
        if (schemaRead >= INSCRIBED_COOLDOWN_SCHEMA || freshlyGenerated) return bounded;
        return bounded == INSCRIBED_ARS_COOLDOWN_DEFAULT_TICKS ? 0 : bounded;
    }

    /**
     * The configured inscribed-spell cooldown in ticks, or 0 while no server config is loaded
     * (a client on the title screen, or before the server has started).
     */
    public static int inscribedArsCooldownTicks() {
        try {
            if (!SPEC.isLoaded()) return 0;
            return Math.max(0, INSCRIBED_ARS_DEFAULT_COOLDOWN_TICKS.get());
        } catch (IllegalStateException notLoaded) {
            return 0;
        }
    }

    /**
     * Whether {@code configFile} was created by the load that is running right now.
     *
     * <p>This is the one thing Forge does not tell us. A SERVER config lives in the world's
     * {@code serverconfig} directory, which does not exist until the server is already starting,
     * so no mod code runs between "the path is knowable" and "Forge has written the file". By
     * the time {@code ModConfigEvent.Loading} fires, a brand-new file and a corrected 3.2.x file
     * look identical: both contain {@code config_schema_version = 0}, one because the spec
     * default was written and one because the missing key was corrected to the spec default.
     *
     * <p>The file's creation timestamp does separate them: a pre-existing file was created in an
     * earlier session, even though the correction pass just rewrote its contents.
     *
     * <p>Every failure mode resolves to "not fresh", which is the direction that preserves an
     * existing world's behaviour. A filesystem with no birth time (some ext4 configurations)
     * reports the modification time instead; in that case the answer may be wrong once, on the
     * first 3.3.0 load, and a pack author who cares should set
     * {@code payment_open_failure_policy} explicitly.
     */
    public static boolean isFreshlyGeneratedConfig(java.nio.file.Path configFile) {
        if (configFile == null) {
            return false;
        }
        try {
            java.nio.file.attribute.BasicFileAttributes attrs =
                java.nio.file.Files.readAttributes(configFile, java.nio.file.attribute.BasicFileAttributes.class);
            long created = attrs.creationTime().toMillis();
            long jvmStart = java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime();
            return created >= jvmStart;
        } catch (Exception unreadable) {
            return false;
        }
    }

    /**
     * Resolve the migrated keys and log the migration report once per game session.
     *
     * <p>Called from the mod's {@code ModConfigEvent.Loading} listener (MOD bus). The report
     * names only the keys whose effective value came from migration rather than from the file,
     * with the previous and the new effective value, so a server owner reading the log can see
     * exactly what the upgrade decided on their behalf.
     *
     * @param configFile the path Forge loaded, used only for the freshness probe
     */
    /**
     * 3.4.1 review CONFIG-01: re-resolve the derived policies from the values in force now. Called on
     * a config reload and by the settings apply service; before this, a changed
     * {@code payment_open_failure_policy} or {@code conversion_policy} only took effect at the next
     * start. {@code auto} was replaced by its resolution when the file was loaded, so it is left as
     * resolved; an explicit value always wins.
     */
    public static void refreshResolvedPolicies() {
        // ANS-12: any config reload can flip gear-policy toggles; drop cached bonuses immediately.
        com.otectus.arsnspells.equipment.EquipmentIntegration.clearAllCaches();
        try {
            EFFECTIVE_CONVERSION_KIND = parseConversionPolicy(CONVERSION_POLICY.get());
            String raw = PAYMENT_OPEN_FAILURE_POLICY.get();
            if (!PAYMENT_POLICY_AUTO.equalsIgnoreCase(raw))
                EFFECTIVE_PAYMENT_POLICY = resolvePaymentOpenFailurePolicy(raw, CURRENT_SCHEMA_VERSION, false);
        } catch (IllegalStateException notLoaded) {
            // The SERVER config is not loaded (a client without a world): nothing to resolve.
        }
    }

    private static volatile java.nio.file.Path loadedPath;
    private static final java.util.concurrent.atomic.AtomicBoolean MIGRATION_IN_PROGRESS =
        new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final java.util.concurrent.ConcurrentHashMap<java.nio.file.Path, ConfigMigrationEngine.MigrationSource>
        PRE_LOAD_SNAPSHOTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Wrapper spec registered with Forge to capture original file existence and raw keys before correction. */
    public static final net.minecraftforge.fml.config.IConfigSpec<?> MIGRATING_SPEC = new MigratingConfigSpec(SPEC);

    /** Unwrap {@link #MIGRATING_SPEC} back to the underlying {@link ForgeConfigSpec}. */
    public static ForgeConfigSpec unwrapSpec(net.minecraftforge.fml.config.IConfigSpec<?> spec) {
        if (spec instanceof MigratingConfigSpec wrapper) {
            return wrapper.delegate();
        }
        return spec instanceof ForgeConfigSpec fcs ? fcs : null;
    }

    /** True while an ANS config migration write is in progress (guards reload callbacks against recursion). */
    public static boolean isMigrationInProgress() {
        return MIGRATION_IN_PROGRESS.get();
    }

    static ConfigMigrationEngine.KeyPaths migrationKeyPaths() {
        return new ConfigMigrationEngine.KeyPaths(
            CONFIG_SCHEMA_VERSION.getPath(),
            INSCRIBED_ARS_DEFAULT_COOLDOWN_TICKS.getPath(),
            CONVERSION_POLICY.getPath(),
            PAYMENT_OPEN_FAILURE_POLICY.getPath(),
            SOURCE_JAR_SYNERGY_MULTIPLIER.getPath(),
            SOURCE_JAR_SCAN_INTERVAL_TICKS.getPath(),
            MANA_UNIFICATION_MODE.getPath()
        );
    }

    static void recordPreLoadSnapshot(java.nio.file.Path path, ConfigMigrationEngine.MigrationSource source) {
        if (path != null && source != null) {
            PRE_LOAD_SNAPSHOTS.put(path.toAbsolutePath().normalize(), source);
        }
    }

    private static final class MigratingConfigSpec
            extends com.electronwill.nightconfig.core.utils.UnmodifiableConfigWrapper<com.electronwill.nightconfig.core.UnmodifiableConfig>
            implements net.minecraftforge.fml.config.IConfigSpec<MigratingConfigSpec> {
        private final ForgeConfigSpec delegate;

        MigratingConfigSpec(ForgeConfigSpec delegate) {
            super(delegate);
            this.delegate = delegate;
        }

        ForgeConfigSpec delegate() {
            return delegate;
        }

        @Override
        public void acceptConfig(com.electronwill.nightconfig.core.CommentedConfig data) {
            if (data instanceof com.electronwill.nightconfig.core.file.CommentedFileConfig fileConfig
                && !isMigrationInProgress()) {
                java.nio.file.Path path = fileConfig.getNioPath();
                boolean fresh = data.isEmpty();
                ConfigMigrationEngine.MigrationSource snapshot = ConfigMigrationEngine.capturePreCorrection(
                    data, fresh, path, migrationKeyPaths(), true);
                recordPreLoadSnapshot(path, snapshot);
            }
            delegate.acceptConfig(data);
        }

        @Override
        public boolean isCorrecting() {
            return delegate.isCorrecting();
        }

        @Override
        public boolean isCorrect(com.electronwill.nightconfig.core.CommentedConfig commentedFileConfig) {
            return delegate.isCorrect(commentedFileConfig);
        }

        @Override
        public int correct(com.electronwill.nightconfig.core.CommentedConfig commentedFileConfig) {
            return delegate.correct(commentedFileConfig);
        }

        @Override
        public void afterReload() {
            delegate.afterReload();
        }
    }

    /** The SERVER config file this world loaded, or null before one has loaded. */
    public static java.nio.file.Path loadedPath() {
        return loadedPath;
    }

    public static void onConfigLoaded(java.nio.file.Path configFile) {
        if (!MIGRATION_IN_PROGRESS.compareAndSet(false, true)) {
            return;
        }
        try {
            loadedPath = configFile;
            ConfigMigrationEngine.MigrationSource source = configFile == null ? null
                : PRE_LOAD_SNAPSHOTS.remove(configFile.toAbsolutePath().normalize());
            if (source == null) {
                int schemaRead = CONFIG_SCHEMA_VERSION.get();
                boolean fresh = schemaRead == 0 && isFreshlyGeneratedConfig(configFile);
                source = new ConfigMigrationEngine.MigrationSource(
                    fresh,
                    null,
                    schemaRead,
                    false,
                    INSCRIBED_ARS_DEFAULT_COOLDOWN_TICKS.get(),
                    CONVERSION_POLICY.get(),
                    PAYMENT_OPEN_FAILURE_POLICY.get(),
                    SOURCE_JAR_SYNERGY_MULTIPLIER.get(),
                    SOURCE_JAR_SCAN_INTERVAL_TICKS.get(),
                    MANA_UNIFICATION_MODE.get()
                );
            }

            ConfigMigrationEngine.ExecutionResult result = ConfigMigrationEngine.execute(
                configFile,
                source,
                migrationKeyPaths(),
                CURRENT_SCHEMA_VERSION,
                true,
                plan -> {
                    synchronized (SAVE_LOCK) {
                        if (plan.cooldownChanged()) {
                            INSCRIBED_ARS_DEFAULT_COOLDOWN_TICKS.set(plan.targetCooldownTicks());
                        }
                        if (plan.sourceMultiplierChanged()) {
                            SOURCE_JAR_SYNERGY_MULTIPLIER.set(plan.targetSourceMultiplier());
                        }
                        if (plan.paymentPolicyChanged() && plan.targetPaymentPolicy() != null) {
                            PAYMENT_OPEN_FAILURE_POLICY.set(plan.targetPaymentPolicy());
                        }
                        CONFIG_SCHEMA_VERSION.set(plan.toSchema());
                    }
                }
            );

            if (result.plan() != null) {
                EFFECTIVE_CONVERSION_KIND = result.plan().effectiveConversion();
                if (result.plan().effectivePaymentPolicy() != null) {
                    EFFECTIVE_PAYMENT_POLICY = result.plan().effectivePaymentPolicy();
                }
            } else {
                refreshResolvedPolicies();
            }

            if (result.succeeded() && result.migrated() && result.plan() != null
                && !result.plan().reportLines().isEmpty()
                && MIGRATION_REPORTED.compareAndSet(false, true)) {
                MIGRATION_LOG.info("Ars 'n' Spells config migration report (schema {} -> {}):",
                    result.plan().fromSchema(), result.plan().toSchema());
                for (String line : result.plan().reportLines()) {
                    MIGRATION_LOG.info(line);
                }
            }
        } finally {
            MIGRATION_IN_PROGRESS.set(false);
        }
    }

    /**
     * Every change of the ANS server config that ANS itself makes holds this lock (3.4.1 review
     * CONFIG-01), so two ANS writers never overlap.
     *
     * <p>Forge 1.20.1 writes a SERVER config file synchronously inside every {@code ConfigValue.set}
     * (autosave), non-atomically (truncate, then write; NightConfig 3.6 has no atomic mode), and its
     * file watcher re-reads the file on another thread after each write, "correcting" and rewriting a
     * file it read half-written. A second writer can therefore leave a file with every table declared
     * twice, or values silently reset to defaults. ANS used to add exactly such a writer: an
     * asynchronous {@code safeSave()} that saved again, on its own thread, after a {@code set} had
     * already saved. It is gone: a {@code set} is the save.
     */
    public static final Object SAVE_LOCK = new Object();

    /** Whether imported glyph mana bonuses count once per Iron's spell (the default) rather than per level. */
    public static boolean ironGlyphBonusPerSpell() {
        try {
            return !MANA_BONUS_NATIVE_PER_VARIANT.equals(IRON_GLYPH_MANA_BONUS_POLICY.get());
        } catch (IllegalStateException unloaded) {
            return true;
        }
    }

    /** {@link #ENABLE_IRON_GLYPHS}, or its default before the server config has loaded. */
    public static boolean ironGlyphsEnabled() {
        try {
            return ENABLE_IRON_GLYPHS.get();
        } catch (IllegalStateException unloaded) {
            return true;
        }
    }

    /** {@link #ENABLE_GLYPH_PRESS}, or its default before the server config has loaded. */
    public static boolean glyphPressEnabled() {
        try {
            return ENABLE_GLYPH_PRESS.get();
        } catch (IllegalStateException unloaded) {
            return true;
        }
    }
}
