package com.otectus.arsnspells.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public class AnsConfig {
    public static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec SPEC;
    /**
     * The schema this build writes. 2 is 3.3.3-3.3.4 (Source income per second); 3 is 3.3.5
     * (inscribed Ars spell cooldown).
     */
    public static final int CURRENT_SCHEMA_VERSION = 3;
    /** The schema that introduced {@code inscribed_ars_default_cooldown_ticks}. */
    public static final int INSCRIBED_COOLDOWN_SCHEMA = 3;
    public static final ModConfigSpec.IntValue CONFIG_SCHEMA_VERSION;

    // ========================================
    // MASTER TOGGLES
    // ========================================
    public static final ModConfigSpec.ConfigValue<String> MANA_UNIFICATION_MODE;
    public static final ModConfigSpec.BooleanValue ENABLE_MANA_UNIFICATION;
    public static final ModConfigSpec.BooleanValue ENABLE_RESONANCE_SYSTEM;
    public static final ModConfigSpec.BooleanValue ENABLE_COOLDOWN_SYSTEM;
    public static final ModConfigSpec.BooleanValue ENABLE_PROGRESSION_SYSTEM;
    public static final ModConfigSpec.BooleanValue ENABLE_AFFINITY_SYSTEM;
    public static final ModConfigSpec.BooleanValue DEBUG_MODE;

    // ========================================
    // MANA UNIFICATION SETTINGS
    // ========================================
    public static final ModConfigSpec.DoubleValue CONVERSION_RATE_ARS_TO_IRON;
    public static final ModConfigSpec.DoubleValue CONVERSION_RATE_IRON_TO_ARS;
    public static final ModConfigSpec.ConfigValue<String> HYBRID_MANA_BAR;
    public static final ModConfigSpec.DoubleValue DUAL_COST_ARS_PERCENTAGE;
    public static final ModConfigSpec.DoubleValue DUAL_COST_ISS_PERCENTAGE;
    public static final ModConfigSpec.DoubleValue DEFAULT_MAX_MANA;
    public static final ModConfigSpec.BooleanValue respectArmorBonuses;
    public static final ModConfigSpec.BooleanValue respectEnchantments;
    public static final ModConfigSpec.BooleanValue READ_CURIO_ATTRIBUTE_MODIFIERS;
    public static final ModConfigSpec.ConfigValue<String> CROSS_SYSTEM_REGEN_CONVERSION;
    public static final ModConfigSpec.DoubleValue CROSS_SYSTEM_REGEN_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue CROSS_SYSTEM_REGEN_REFERENCE_POOL;

    // ========================================
    // RESONANCE SYSTEM
    // ========================================
    public static final ModConfigSpec.BooleanValue ENABLE_ARS_RESONANCE;
    public static final ModConfigSpec.BooleanValue ENABLE_IRONS_RESONANCE;
    public static final ModConfigSpec.DoubleValue RESONANCE_STRENGTH;
    // These two describe a threshold-gated, lingering resonance and were read by nothing in
    // either line - the value has always scaled linearly from 0% mana with no gate at all.
    // The gate and the curve are orthogonal, though, so rather than removing the keys or
    // rewriting the curve, the gate is now layered on top: the existing proportional bonus
    // applies only while the pool is at or above resonance_threshold, or within
    // resonance_duration ticks of last having been. The default threshold of 0 leaves the
    // gate permanently open, which reproduces the historical behaviour exactly.
    public static final ModConfigSpec.DoubleValue RESONANCE_THRESHOLD;
    public static final ModConfigSpec.IntValue RESONANCE_DURATION;
    public static final ModConfigSpec.DoubleValue MAX_DAMAGE_MULTIPLIER;

    // ========================================
    // COOLDOWN SYSTEM
    // ========================================
    public static final ModConfigSpec.BooleanValue ENABLE_UNIFIED_COOLDOWNS;
    public static final ModConfigSpec.BooleanValue ENABLE_CROSS_MOD_COOLDOWNS;
    public static final ModConfigSpec.IntValue COOLDOWN_CATEGORY_DURATION;
    public static final ModConfigSpec.DoubleValue CROSS_MOD_COOLDOWN_MULTIPLIER;

    // ========================================
    // PROGRESSION SYSTEM
    // ========================================
    public static final ModConfigSpec.BooleanValue ENABLE_CROSS_MOD_PROGRESSION;
    public static final ModConfigSpec.DoubleValue PROGRESSION_BONUS_PER_CAST;
    public static final ModConfigSpec.DoubleValue PROGRESSION_BONUS_CAP;

    // ========================================
    // AFFINITY SYSTEM
    // ========================================
    public static final ModConfigSpec.BooleanValue ENABLE_AFFINITY_DECAY;
    public static final ModConfigSpec.DoubleValue AFFINITY_DECAY_RATE;
    public static final ModConfigSpec.IntValue AFFINITY_DECAY_INTERVAL_TICKS;

    // ========================================
    // CURIO DISCOUNT SYSTEM
    // ========================================
    public static final ModConfigSpec.BooleanValue ENABLE_CURIO_DISCOUNTS;
    public static final ModConfigSpec.DoubleValue VIRTUE_RING_DISCOUNT;
    public static final ModConfigSpec.DoubleValue MAX_TOTAL_CURIO_DISCOUNT;
    // read_curio_attribute_modifiers was removed in the 1.21.1 audit. It was added during the
    // port for config-surface parity and read by nothing. The behaviour it described is not
    // missing - it is unconditional and cannot be separated out: Curios applies its modifiers
    // to the PLAYER's attributes, and EquipmentIntegration mirrors the aggregate
    // PerkAttributes.MAX_MANA / MANA_REGEN_BONUS, so curio-sourced mana gear (Apotheosis
    // affixes, Magical Jewelry, ...) already feeds the bridge with no per-item scan and no
    // toggle to honour.
    public static final ModConfigSpec.ConfigValue<String> SCROLL_COST_MODE;


    // ========================================
    // SPELL SCALING
    // ========================================
    public static final ModConfigSpec.DoubleValue SPELL_POWER_CAP;
    public static final ModConfigSpec.BooleanValue ENABLE_CROSS_MOD_COMBAT_STATS;
    public static final ModConfigSpec.BooleanValue ENABLE_IRONS_POWER_FOR_ARS_DAMAGE;
    public static final ModConfigSpec.BooleanValue ENABLE_ARS_DAMAGE_FOR_IRONS_DAMAGE;
    public static final ModConfigSpec.ConfigValue<String> MULTI_SCHOOL_POWER_POLICY;

    // ========================================
    // SOURCE JAR SYNERGY
    // ========================================
    public static final ModConfigSpec.BooleanValue ENABLE_SOURCE_JAR_SYNERGY;
    public static final ModConfigSpec.IntValue SOURCE_JAR_SCAN_INTERVAL_TICKS;
    public static final ModConfigSpec.IntValue SOURCE_JAR_SCAN_RADIUS;
    public static final ModConfigSpec.DoubleValue SOURCE_JAR_SYNERGY_MULTIPLIER;

    // ========================================
    // RITUALS
    // ========================================
    public static final ModConfigSpec.DoubleValue RITUAL_MANA_INFUSION_AMOUNT;
    public static final ModConfigSpec.IntValue MANA_WELL_RANGE;
    public static final ModConfigSpec.DoubleValue MANA_WELL_REGEN_RATE;

    // ========================================
    // CROSS-CAST INSCRIPTION
    // ========================================
    public static final ModConfigSpec.ConfigValue<String> CONVERSION_POLICY;
    public static final ModConfigSpec.DoubleValue CROSS_CAST_COST_MULTIPLIER;
    public static final ModConfigSpec.IntValue NETWORK_REQUEST_RATE_PER_SECOND;
    public static final ModConfigSpec.IntValue NETWORK_REQUEST_BURST;
    public static final ModConfigSpec.BooleanValue ALLOW_ARS_SPELLS_IN_IRONS_SPELLBOOKS;
    public static final ModConfigSpec.IntValue MAX_ARS_CROSS_SPELLS_PER_IRONS_SPELLBOOK;
    public static final ModConfigSpec.BooleanValue ALLOW_SPELL_SCHOOL_OVERRIDE;

    // 3.4.0: imported Iron's glyphs and the Glyph Press. Availability only: registered glyph ids
    // exist whatever these say, so a world never loses a learned glyph to a config change.
    public static final ModConfigSpec.BooleanValue ENABLE_IRON_GLYPHS;
    public static final ModConfigSpec.BooleanValue ENABLE_GLYPH_PRESS;
    public static final ModConfigSpec.ConfigValue<String> IRON_GLYPH_MANA_BONUS_POLICY;
    public static final ModConfigSpec.IntValue MAX_IMPORTED_EFFECTS_PER_SPELL;
    public static final ModConfigSpec.IntValue MAX_FOREIGN_EMISSIONS_PER_CAST;
    public static final ModConfigSpec.IntValue MAX_ACTIVE_GLYPH_SESSIONS_PER_PLAYER;
    public static final ModConfigSpec.IntValue GLYPH_PRESS_SOURCE_CAPACITY;
    public static final ModConfigSpec.IntValue GLYPH_PRESS_SOURCE_SCAN_INTERVAL_TICKS;
    public static final ModConfigSpec.IntValue GLYPH_PRESS_SOURCE_RADIUS;

    /** Tested hard ceilings: a server setting is clamped to its range and can never exceed these. */
    public static final int MAX_IMPORTED_EFFECTS_CEILING = 8;
    public static final int MAX_FOREIGN_EMISSIONS_CEILING = 64;
    public static final int MAX_GLYPH_SESSIONS_CEILING = 32;
    public static final String MANA_BONUS_PER_SPELL = "per_spell";
    public static final String MANA_BONUS_NATIVE_PER_VARIANT = "native_per_variant";
    public static final ModConfigSpec.IntValue INSCRIBED_ARS_DEFAULT_COOLDOWN_TICKS;
    /** The shipped value; a pre-3.3.5 file holding it received it from NeoForge's correction pass. */
    public static final int INSCRIBED_ARS_COOLDOWN_DEFAULT_TICKS = 40;
    public static final int INSCRIBED_ARS_COOLDOWN_MAX_TICKS = 12000;

    // ========================================
    // PERFORMANCE TUNING
    // ========================================
    public static final ModConfigSpec.DoubleValue SOURCE_JAR_CACHE_MOVE_THRESHOLD;

    static {
        CONFIG_SCHEMA_VERSION = BUILDER
            .comment(
                "Schema version of this config file. 0 means the file was written before 3.3.0,",
                "when this key did not exist; a freshly generated file is stamped with the",
                "current version instead. Keys added in a later release read this to decide",
                "whether to preserve the old behaviour or adopt the new default."
            )
            .defineInRange("config_schema_version", 0, 0, Integer.MAX_VALUE);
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
            .defineInRange("conversion_rate_ars_to_iron", 1.0, 0.01, 10.0);
        
        CONVERSION_RATE_IRON_TO_ARS = BUILDER
            .comment("Conversion rate from Iron's mana to Ars mana (1.0 = 1:1)")
            .defineInRange("conversion_rate_iron_to_ars", 1.0, 0.01, 10.0);
        
        HYBRID_MANA_BAR = BUILDER
            .comment(
                "Which mana bar to display in HYBRID mode:",
                "  irons - Show Iron's Spellbooks mana bar",
                "  ars - Show Ars Nouveau mana bar",
                "Only applies when mana_unification_mode is set to 'hybrid'"
            )
            // Validated, not free-form: the HUD reduces this to a two-way choice, so any other
            // string silently resolved to one of the two bars with nothing in the log to say
            // the key was wrong - and which one it resolved to differed from the 1.20.1 line.
            // A validator makes NeoForge reject the bad value at load and fall back to the
            // default, which is the documented behaviour.
            .define("hybrid_mana_bar", "irons",
                o -> o instanceof String s
                    && ("irons".equalsIgnoreCase(s.trim()) || "ars".equalsIgnoreCase(s.trim())));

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
                "Iron's regen is a percentage-of-pool multiplier; Ars regen is absolute mana/sec.",
                "Without conversion, an Ars enchantment like Mana Regen III applied to Iron's regen",
                "will produce hundreds of mana/sec because the absolute value is misread as a percentage.",
                "  EQUAL_EFFECT  - Convert by the target system's current max pool (DEFAULT, recommended).",
                "                  Preserves equivalent mana/sec on both sides at any pool size.",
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

        // ANS-MED-044 / audit F4 tombstones — sections removed because no code
        // ever read them (setting them had zero effect):
        //   "Ars Glyph Bonuses" (amplify/extend/split/pierce/sensitive bonuses),
        //   "Iron's School Bonuses" (enable_school_bonuses + per-school keys),
        //   resonance caps (max_duration_multiplier, max_projectile_split,
        //     max_chain_chance, max_area_multiplier),
        //   category cooldowns (enable_category_cooldowns, cooldown_reduction_cap),
        //   allow_discount_stacking, "Performance" keys (mana_sync_interval,
        //     enable_caching, cache_duration), hybrid_sync_rate, allow_mana_overflow.
        // Also removed on the NeoForge 1.21.1 line only — the backing subsystems
        // (Blood Magic LP, Covenant of the Seven aura/rings) have no 1.21.1 build:
        //   "Cursed Ring LP System" (lp_source_mode + all *_lp_* keys),
        //   "Aura System", "Blasphemy Ring Discounts", hide_mana_bar_with_ring,
        //   scroll_cost_mode (ANS-MED-043: reader mixin was never ported; re-add
        //     key + MixinScrollItem together if the feature returns).
        // Re-add any of these alongside an implementation if/when shipped.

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
        
        ENABLE_CROSS_MOD_COOLDOWNS = BUILDER
            .comment("CRITICAL: Enable cross-mod cooldown interference (false = each mod has independent cooldowns)")
            .define("enable_cross_mod_cooldowns", false);
        
        COOLDOWN_CATEGORY_DURATION = BUILDER
            .comment("Base category cooldown duration (ticks, 20 = 1 second)")
            .defineInRange("cooldown_category_duration", 100, 0, 10000);
        
        CROSS_MOD_COOLDOWN_MULTIPLIER = BUILDER
            .comment("Multiplier for cross-mod cooldowns (0.5 = 50% of normal)")
            .defineInRange("cross_mod_cooldown_multiplier", 0.5, 0.0, 10.0);
        
        BUILDER.pop();

        // ========================================
        // PROGRESSION SYSTEM
        // ========================================
        BUILDER.push("Progression System");
        BUILDER.comment(
            "Cross-mod progression allows spell usage to grant XP in both systems.",
            "Requires ENABLE_PROGRESSION_SYSTEM master toggle."
        );
        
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
            .comment("Enable mana cost discounts from curios tagged #ars_n_spells:curio_spell_discount.")
            .define("enable_curio_discounts", true);
        
        // The key name is a leftover from when this was Covenant of the Seven's Ring of Virtue.
        // It is now the generic per-curio discount and is renamed only in the comment: renaming
        // the key itself would silently reset the setting on every server that has tuned it.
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
        // SCROLL COST SYSTEM
        // ========================================
        BUILDER.push("Scroll Cost System");
        BUILDER.comment("Controls what an Iron's Spellbooks scroll costs to use.");

        SCROLL_COST_MODE = BUILDER
            .comment(
                "Cost mode for Iron's Spellbooks scroll usage:",
                "  full - Scrolls cost the same as casting the spell normally",
                "  lp_only - Scrolls are free of mana cost but still consume LP if Cursed Ring equipped",
                "  free - Scrolls have no resource cost (LP from Cursed Ring still applies)",
                "Note: wearing the Cursed Ring (with enable_lp_system on) makes LP REPLACE mana,",
                "exactly as it does for normal casting - a ring wearer is never charged both.",
                "The LP half of this setting is inert on 1.21.1: Covenant of the Seven has no",
                "1.21.1 release, so lp_only behaves as free until that integration returns."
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
            .comment("Amount of mana added by the Ritual of Mana Infusion")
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
            .define("conversion_policy", "flat_legacy", value -> value instanceof String text
                && ("flat_legacy".equals(text) || "equal_percent".equals(text)));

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
                "native-wheel proxy pool size ("
                    + com.otectus.arsnspells.spell.CrossModSpellComponents.PROXY_POOL_SIZE + "): only that many",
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

        BUILDER.pop();

        // ========================================
        // IMPORTED IRON'S GLYPHS (3.4.0)
        // ========================================
        BUILDER.push("Imported Iron's Glyphs");
        BUILDER.comment(
            "The Glyph Press turns a filled Iron's scroll into a learnable Ars glyph for that spell at",
            "that level. These settings decide availability and bounds. Glyph ids are registered at",
            "startup whatever they say: turning a feature off leaves learned glyphs and stored items",
            "in place as dormant, and turning it back on restores them without relearning.",
            "Per-spell tuning (enabled, tier, Press cost and time) lives in data packs under",
            "data/<namespace>/ans_iron_glyphs/; see docs/3.4.0/config-reference.md."
        );
        ENABLE_IRON_GLYPHS = BUILDER
            .comment("Allow imported Iron's glyphs to be learned and to resolve in Ars spells. Off: learned",
                "glyphs stay known but are dormant, spells containing them are refused with an explanation,",
                "and no imported effect runs. Server-owned; live reload.")
            .define("enable_iron_glyphs", true);
        ENABLE_GLYPH_PRESS = BUILDER
            .comment("Allow the Glyph Press to start new conversions. Off: a running job is cancelled and its",
                "items stay in the Press, recoverable by hand or automation. Server-owned; live reload.")
            .define("enable_glyph_press", true);
        IRON_GLYPH_MANA_BONUS_POLICY = BUILDER
            .comment("How learned imported glyphs count toward Ars Nouveau's glyph-knowledge mana bonus:",
                "  per_spell          - all level variants of one Iron's spell count as one glyph (DEFAULT).",
                "  native_per_variant - every level variant counts, as Ars counts any glyph.",
                "Every variant stays genuinely learned either way; only the bonus contribution differs.")
            .define("iron_glyph_mana_bonus_policy", MANA_BONUS_PER_SPELL,
                v -> MANA_BONUS_PER_SPELL.equals(v) || MANA_BONUS_NATIVE_PER_VARIANT.equals(v));
        MAX_IMPORTED_EFFECTS_PER_SPELL = BUILDER
            .comment("Most imported Iron's effects one Ars spell may contain. Tested ceiling "
                + MAX_IMPORTED_EFFECTS_CEILING + ".")
            .defineInRange("max_imported_effects_per_spell", 4, 1, MAX_IMPORTED_EFFECTS_CEILING);
        MAX_FOREIGN_EMISSIONS_PER_CAST = BUILDER
            .comment("Most imported-effect executions one root cast may make, counting every split, pierce,",
                "area and repeated delivery. Each execution is paid separately. Tested ceiling "
                + MAX_FOREIGN_EMISSIONS_CEILING + ".")
            .defineInRange("max_foreign_emissions_per_cast", 16, 1, MAX_FOREIGN_EMISSIONS_CEILING);
        MAX_ACTIVE_GLYPH_SESSIONS_PER_PLAYER = BUILDER
            .comment("Most casts containing imported effects one player may have in flight at once (projectiles,",
                "delays, charges and channels still to resolve). Tested ceiling "
                + MAX_GLYPH_SESSIONS_CEILING + ".")
            .defineInRange("max_active_glyph_sessions_per_player", 8, 1, MAX_GLYPH_SESSIONS_CEILING);
        GLYPH_PRESS_SOURCE_CAPACITY = BUILDER
            .comment("Internal Source buffer of each Glyph Press. Must cover the most expensive enabled",
                "conversion (3000 by default) or that conversion can never start; the Press reports it.")
            .defineInRange("glyph_press_source_capacity", 4000, 1000, 100000);
        GLYPH_PRESS_SOURCE_SCAN_INTERVAL_TICKS = BUILDER
            .comment("How often a Press that is short of Source for a waiting job pulls from nearby Source",
                "jars. An idle Press never scans.")
            .defineInRange("glyph_press_source_scan_interval_ticks", 20, 5, 200);
        GLYPH_PRESS_SOURCE_RADIUS = BUILDER
            .comment("Radius, in blocks, a Press searches for Source jars in already-loaded chunks.")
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
            // "lp" removed: the LP system (Blood Magic / Cursed Ring) has no
            // NeoForge 1.21.1 build; enable_lp_system was deleted with it.
            default: return false;
        }
    }
    
    /**
     * The dual-cost split as fractions that sum to exactly 1.
     *
     * <p>{@code dual_cost_ars_percentage} and {@code dual_cost_iss_percentage} are
     * independently range-checked [0,1], so a pair summing to 1.2 is a perfectly valid
     * config and the init-time sum check only WARNs about it. Every consumer previously
     * multiplied the raw percentages straight into the cost, so such a config silently
     * overcharged by 20% on every cast (and an under-1.0 pair undercharged). Normalising in
     * one place keeps the two spend paths - {@code BridgeManager.consumeManaForMode} and the
     * cross-cast cost-calc handler - from disagreeing about what a cast costs.
     *
     * @return {@code {arsShare, issShare}}, summing to 1.0
     */
    public static double[] dualCostSplit() {
        double arsPct;
        double issPct;
        try {
            arsPct = DUAL_COST_ARS_PERCENTAGE.get();
            issPct = DUAL_COST_ISS_PERCENTAGE.get();
        } catch (IllegalStateException configNotLoaded) {
            return new double[] {0.5, 0.5};
        }
        double total = arsPct + issPct;
        if (!(total > 0.0)) {
            // Degenerate config (both zero, or NaN): charge the whole cost Ars-side rather
            // than making every spell free.
            return new double[] {1.0, 0.0};
        }
        return new double[] {arsPct / total, issPct / total};
    }

    /**
     * Read a boolean key without ever throwing.
     *
     * <p>{@code ModConfigSpec.ConfigValue#get()} throws {@link IllegalStateException} when the
     * owning config has not been loaded. That is reachable in normal play, not just in
     * pathological cases: the SERVER spec is not loaded on a client sitting at the main menu
     * or during a world transition, and several of this mod's reads happen on the client
     * render thread (the spell wheel and the inscription table both call into spell-power
     * calculation). A throw there is a hard crash of the render loop.
     *
     * <p>The stale {@code value != null} idiom this replaces does not help: the field is
     * assigned at class-init, so it is non-null long before the config is loaded, and the
     * check passes right up to the {@code get()} that throws.
     */
    public static boolean flag(ModConfigSpec.BooleanValue value, boolean fallback) {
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
     * Migrate a config file written by an earlier schema.
     *
     * <p>Schema 2 (3.3.3): Source income moved from per discovery scan to per second, preserving
     * the average income independently of scan cadence. Schema 3 (3.3.5): the inscribed Ars spell
     * cooldown key; see {@link #resolveInscribedCooldownTicks}.
     */
    private static volatile java.nio.file.Path loadedPath;
    private static final java.util.concurrent.atomic.AtomicBoolean MIGRATION_IN_PROGRESS =
        new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final java.util.concurrent.atomic.AtomicReference<ConfigMigrationEngine.MigrationSource>
        PENDING_ACCEPTED_SOURCE = new java.util.concurrent.atomic.AtomicReference<>();

    /** Wrapper spec registered with NeoForge to capture original file existence and raw keys before correction. */
    public static final net.neoforged.fml.config.IConfigSpec MIGRATING_SPEC = new MigratingConfigSpec(SPEC);

    /** True while an ANS config migration write is in progress (guards reload callbacks against recursion). */
    public static boolean isMigrationInProgress() {
        return MIGRATION_IN_PROGRESS.get();
    }

    static ConfigMigrationEngine.KeyPaths migrationKeyPaths() {
        return new ConfigMigrationEngine.KeyPaths(
            CONFIG_SCHEMA_VERSION.getPath(),
            INSCRIBED_ARS_DEFAULT_COOLDOWN_TICKS.getPath(),
            CONVERSION_POLICY.getPath(),
            SOURCE_JAR_SYNERGY_MULTIPLIER.getPath(),
            SOURCE_JAR_SCAN_INTERVAL_TICKS.getPath(),
            MANA_UNIFICATION_MODE.getPath()
        );
    }

    static void recordAcceptedSnapshot(ConfigMigrationEngine.MigrationSource source) {
        PENDING_ACCEPTED_SOURCE.set(source);
    }

    private static final class MigratingConfigSpec implements net.neoforged.fml.config.IConfigSpec {
        private final ModConfigSpec delegate;
        private final ThreadLocal<Boolean> pendingFresh = new ThreadLocal<>();
        private final ThreadLocal<ConfigMigrationEngine.MigrationSource> pendingSource = new ThreadLocal<>();

        MigratingConfigSpec(ModConfigSpec delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean isEmpty() {
            return delegate.isEmpty();
        }

        @Override
        public void validateSpec(net.neoforged.fml.config.ModConfig config) {
            delegate.validateSpec(config);
        }

        @Override
        public boolean isCorrect(com.electronwill.nightconfig.core.UnmodifiableCommentedConfig config) {
            if (!isMigrationInProgress() && !Boolean.TRUE.equals(pendingFresh.get()) && !config.isEmpty()) {
                byte[] rawBytes = null;
                try {
                    rawBytes = com.electronwill.nightconfig.toml.TomlFormat.instance()
                        .createWriter().writeToString(config).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    rawBytes = null;
                }
                ConfigMigrationEngine.MigrationSource captured = ConfigMigrationEngine.capturePreCorrection(
                    config, false, null, migrationKeyPaths());
                pendingSource.set(new ConfigMigrationEngine.MigrationSource(
                    captured.freshlyGenerated(),
                    rawBytes,
                    captured.originalSchema(),
                    captured.hasExplicitCooldown(),
                    captured.rawCooldownTicks(),
                    captured.rawConversionPolicy(),
                    captured.rawSourceMultiplier(),
                    captured.rawSourceIntervalTicks(),
                    captured.rawManaMode()
                ));
            }
            return delegate.isCorrect(config);
        }

        @Override
        public void correct(com.electronwill.nightconfig.core.CommentedConfig config) {
            if (!isMigrationInProgress()) {
                if (config.isEmpty()) {
                    pendingFresh.set(Boolean.TRUE);
                    pendingSource.remove();
                } else if (pendingSource.get() == null) {
                    byte[] rawBytes = null;
                    try {
                        rawBytes = com.electronwill.nightconfig.toml.TomlFormat.instance()
                            .createWriter().writeToString(config).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    } catch (Exception ignored) {
                        rawBytes = null;
                    }
                    ConfigMigrationEngine.MigrationSource captured = ConfigMigrationEngine.capturePreCorrection(
                        config, false, null, migrationKeyPaths());
                    pendingSource.set(new ConfigMigrationEngine.MigrationSource(
                        false,
                        rawBytes,
                        captured.originalSchema(),
                        captured.hasExplicitCooldown(),
                        captured.rawCooldownTicks(),
                        captured.rawConversionPolicy(),
                        captured.rawSourceMultiplier(),
                        captured.rawSourceIntervalTicks(),
                        captured.rawManaMode()
                    ));
                }
            }
            delegate.correct(config);
        }

        @Override
        public void acceptConfig(@org.jetbrains.annotations.Nullable ILoadedConfig config) {
            delegate.acceptConfig(config);
            boolean fresh = Boolean.TRUE.equals(pendingFresh.get());
            ConfigMigrationEngine.MigrationSource captured = pendingSource.get();
            pendingFresh.remove();
            pendingSource.remove();
            if (config != null && !isMigrationInProgress()) {
                if (fresh) {
                    ConfigMigrationEngine.MigrationSource freshSource = ConfigMigrationEngine.capturePreCorrection(
                        config.config(), true, null, migrationKeyPaths());
                    recordAcceptedSnapshot(freshSource);
                } else if (captured != null) {
                    recordAcceptedSnapshot(captured);
                }
            }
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
            var logger = org.slf4j.LoggerFactory.getLogger(AnsConfig.class);
            ConfigMigrationEngine.MigrationSource source = PENDING_ACCEPTED_SOURCE.getAndSet(null);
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
                plan -> {
                    synchronized (SAVE_LOCK) {
                        if (plan.cooldownChanged()) {
                            INSCRIBED_ARS_DEFAULT_COOLDOWN_TICKS.set(plan.targetCooldownTicks());
                        }
                        if (plan.sourceMultiplierChanged()) {
                            SOURCE_JAR_SYNERGY_MULTIPLIER.set(plan.targetSourceMultiplier());
                        }
                        CONFIG_SCHEMA_VERSION.set(plan.toSchema());
                        SPEC.save();
                    }
                }
            );

            if (result.succeeded() && result.migrated() && result.plan() != null) {
                logger.info("ANS config migrated from schema {} to schema {}:",
                    result.plan().fromSchema(), result.plan().toSchema());
                for (String line : result.plan().reportLines()) {
                    logger.info(line);
                }
            }
        } finally {
            MIGRATION_IN_PROGRESS.set(false);
        }
    }

    /**
     * Resolve {@code inscribed_ars_default_cooldown_ticks} for the file being loaded.
     *
     * <p>A file stamped with schema 3 or later, or one generated by this load, is taken as
     * written. A file from before 3.3.5 never contained the key: the correction pass filled in the
     * shipped default, so that value resolves to 0 and the world keeps its cooldown-free inscribed
     * casts. Any other value in such a file was typed by hand and is kept.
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
     * Whether {@code configFile} was created by the load that is running right now. Every failure
     * resolves to "not fresh", the direction that preserves an existing world's behaviour.
     */
    public static boolean isFreshlyGeneratedConfig(java.nio.file.Path configFile) {
        if (configFile == null) return false;
        try {
            java.nio.file.attribute.BasicFileAttributes attrs =
                java.nio.file.Files.readAttributes(configFile, java.nio.file.attribute.BasicFileAttributes.class);
            long jvmStart = java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime();
            return attrs.creationTime().toMillis() >= jvmStart;
        } catch (Exception unreadable) {
            return false;
        }
    }

    /**
     * Every write of the ANS server config that ANS itself starts goes through this lock (3.4.1 review
     * CONFIG-01), as on Forge. NeoForge writes the file atomically, so overlapping writers cannot
     * corrupt it, but a save on another thread could still serialise a half-applied request; one lock
     * and one thread per write keep what is saved equal to what was applied.
     */
    public static final Object SAVE_LOCK = new Object();

    /** Save the config now, on the caller's thread, serialised with every other ANS write. Failures are logged. */
    public static void safeSave() {
        synchronized (SAVE_LOCK) {
            try {
                SPEC.save();
            } catch (Exception e) {
                org.slf4j.LoggerFactory.getLogger(AnsConfig.class).warn("Config save failed: {}", e.getMessage(), e);
            }
        }
    }
    public static com.otectus.arsnspells.contract.ConversionKind getConversionKind() {
        return parseConversionPolicy(CONVERSION_POLICY.get());
    }

    /**
     * Parse a {@code conversion_policy} value; anything but {@code equal_percent} prices as
     * {@code flat_legacy}, so a typo can never silently reprice a pack. Same rule as the Forge
     * 1.20.1 build (whose key has no validator and logs the fallback).
     */
    public static com.otectus.arsnspells.contract.ConversionKind parseConversionPolicy(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
        return "equal_percent".equals(value)
            ? com.otectus.arsnspells.contract.ConversionKind.EQUAL_PERCENT
            : com.otectus.arsnspells.contract.ConversionKind.FLAT_LEGACY;
    }

}
