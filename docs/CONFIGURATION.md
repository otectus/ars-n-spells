# Configuration

Ars 'n' Spells uses standard Forge / NeoForge TOML configuration files plus two local client JSON files for UI personalization.

---

## File Locations & Reload Behavior

| File | Side | Path & Loader Rules |
| --- | --- | --- |
| **Server Config** | Server (Authoritative) | **1.20.1 Forge:** `<world>/serverconfig/ars_n_spells-server.toml` (put a template in `defaultconfigs/ars_n_spells-server.toml` for all new worlds).<br>**1.21.1 NeoForge:** Checks `<world>/serverconfig/ars_n_spells-server.toml` first; if absent, falls back to `config/ars_n_spells-server.toml`. |
| **Client Config** | Client only | `config/ars_n_spells-client.toml` (also editable in-game via **Mods -> Ars 'n' Spells -> Config**) |
| **Client Glyph Browser** | Client only | `config/ars_n_spells/glyph_browser.json` (stores pinned glyph favorites) |
| **Spell Loom Presets** | Client only | `config/ars_n_spells-loom-presets.json` (stores up to `5` custom name/icon/background presets) |

- **Live Reload:** Nearly every server key reloads dynamically on config edit (and `/ans mode set` / `/ans mana setdefault` push live updates) without restarting Minecraft. The active server applies file edits on its next tick and synchronizes connected players (`SettingsSyncPacket` on `1.20.1` Forge; `SettingsSyncPayload` on `1.21.1` NeoForge), and (`3.4.8`) server config reloads also refresh JEI's Glyph Press recipe cache on Forge. Reload notifications received while a world is stopping are discarded (edits on disk take effect at the next startup).
- **Startup-Only Constraints:** Adding/removing glyph catalog packages or registering new Iron's glyph IDs happens at startup only.

---

## Client Configuration (`ars_n_spells-client.toml`)

![In-game Ars 'n' Spells configuration screen toggling Mana Unification, Resonance, Cooldowns, and Progression](/screenshots/docs/ars-n-spells/client-config-screen.webp "In-game config menu for toggling core cross-mod magic systems and compatibility.")

| Section | Key | Default | Valid Values | Effect |
| --- | --- | --- | --- | --- |
| `[spellbook]` | `iron_glyph_display_mode` | `"grouped"` | `"grouped"`, `"flat"`, `"hidden"` | How imported (converted) Iron's glyphs appear in Ars Nouveau's spell book editors: `grouped` = kept out of the palette and browsed through the **Iron's glyphs** bookmark, one row per spell with a level chooser; `flat` = each available learned level in the ordinary palette; `hidden` = no imported palette entries, bookmark, library or Scribe's Table shortcuts. Saved spells, learned glyphs and casting are never changed. Does not affect the spells of a worn Iron's spellbook (see the next key). |
| `[spellbook]` | `hide_irons_spell_bar_in_ars_books` | `true` | `true`, `false` | *(3.4.6)* Hides Iron's spell bar (the spells of the Iron's spellbook in your Curios spellbook slot) while an Ars spell book editor, its glyph library or its radial menu is open. Purely visual and client-side; Iron's own `spellBarDisplay` setting still controls the bar everywhere else. |

---

## Server Configuration (`ars_n_spells-server.toml`)

All tables below list exact TOML keys, defaults, bounds, and differences between **1.20.1 Forge** and **1.21.1 NeoForge**.

### `[Schema Migration]` (Root level on 1.21.1)

| Key | Default | Valid Values / Range | Loader Notes & Effect |
| --- | --- | --- | --- |
| `config_schema_version` | `0` *(stamped `3` on fresh files)* | `0` – `Integer.MAX_VALUE` | Internal migration tracker distinguishing legacy pre-3.3.0 installs from new defaults. **Do not edit by hand.** Located at TOML root on **1.21.1 NeoForge**. |
| `conversion_policy` | `"flat_legacy"` | `"flat_legacy"`, `"equal_percent"` | How cross-system mana legs are priced: `flat_legacy` multiplies by configured rates; `equal_percent` charges the same percentage of each pool. Located under `[Cross-Cast Inscription]` on **1.21.1 NeoForge**. |
| `payment_open_failure_policy` | `"auto"` | `"auto"`, `"legacy_open"`, `"refuse"`, `"native_fallback"` | **1.20.1 Forge only.** Fallback policy when LP/Aura adapters cannot confirm payment (`auto` resolves to `refuse` on new configs, `legacy_open` on pre-3.3.0 configs). |

### `[Master Toggles]`

| Key | Default | Valid Values / Range | Effect |
| --- | --- | --- | --- |
| `mana_unification_mode` | `"iss_primary"` | `"iss_primary"`, `"ars_primary"`, `"hybrid"`, `"separate"`, `"disabled"` | Primary mana bridge behavior |
| `enable_mana_unification` | `true` | `true` / `false` | Master kill switch; setting `false` forces `disabled` regardless of `mana_unification_mode` |
| `enable_resonance_system` | `true` | `true` / `false` | Enables Resonance full-mana bonus multipliers |
| `enable_cooldown_system` | `false` | `true` / `false` | Master switch for optional unified/cross-mod category cooldowns |
| `enable_progression_system` | `true` | `true` / `false` | Master switch for per-school cast-count bonuses |
| `enable_affinity_system` | `true` | `true` / `false` | Master switch for per-school Affinity bonuses |
| `debug_mode` | `false` | `true` / `false` | Enables verbose diagnostic logging in `logs/latest.log` |

### `[Mana Unification]`

| Key | Default | Valid Values / Range | Loader Notes & Effect |
| --- | --- | --- | --- |
| `conversion_rate_ars_to_iron` | `1.0` | `0.01–10.0` | Conversion multiplier from Ars mana to Iron's mana |
| `conversion_rate_iron_to_ars` | `1.0` | `0.01–10.0` | Conversion multiplier from Iron's mana to Ars mana |
| `hybrid_mana_bar` | `"irons"` | `"irons"`, `"ars"` | Which mana bar HUD to show while `mana_unification_mode = "hybrid"` |
| `hide_mana_bar_with_ring` | `true` | `true` / `false` | **1.20.1 Forge only.** Hides both mana bars while wearing Cursed Ring (LP) or Virtue Ring (Aura) |
| `dual_cost_ars_percentage` | `0.5` | `0.0–1.0` | Share of Ars pool paid in `separate` dual-cost mode |
| `dual_cost_iss_percentage` | `0.5` | `0.0–1.0` | Share of Iron's pool paid in `separate` dual-cost mode |
| `default_max_mana` | `100.0` | `1.0–100000.0` | Fallback max mana when native attribute/cap lookup returns empty |
| `respect_armor_bonuses` | `true` | `true` / `false` | Include armor max-mana / regen bonuses across bridge |
| `respect_enchantments` | `true` | `true` / `false` | Include Ars Mana Boost / Mana Regen enchantments across bridge |
| `cross_system_regen_conversion` | `"EQUAL_EFFECT"` | `"EQUAL_EFFECT"`, `"REFERENCE_POOL"`, `"DISABLED"` | Translates real mana/sec between Ars nominal regen and Iron's percentage regen |
| `cross_system_regen_multiplier` | `1.0` | `0.0–100.0` | Global multiplier applied to cross-system regen translations |
| `cross_system_regen_reference_pool` | `100.0` | `1.0–100000.0` | Reference pool used only when `cross_system_regen_conversion = "REFERENCE_POOL"` |

### `[Resonance System]`

| Key | Default | Valid Values / Range | Effect |
| --- | --- | --- | --- |
| `enable_ars_resonance` | `true` | `true` / `false` | Enable Resonance bonus for Ars Nouveau spells |
| `enable_irons_resonance` | `true` | `true` / `false` | Enable Resonance bonus for Iron's Spellbooks spells |
| `resonance_strength` | `1.0` | `0.0–10.0` | Multiplier inside `1 + manaFraction * resonance_strength * 0.2` |
| `resonance_threshold` | `0.95` | `0.0–1.0` | Minimum pool fraction (`0.95` = `95%` full) required to activate Resonance (`0.0` = always open) |
| `resonance_duration` | `100` | `0–1200` ticks | How long Resonance lingers (`100` ticks = `5 s` at 40-tick recompute resolution) after dropping below threshold |
| `max_damage_multiplier` | `5.0` | `1.0–100.0` | Ceiling on Resonance damage multiplier |

### `[Cooldown System]`

| Key | Default | Valid Values / Range | Effect |
| --- | --- | --- | --- |
| `enable_unified_cooldowns` | `false` | `true` / `false` | Enables shared category cooldowns (requires `enable_cooldown_system = true`) |
| `enable_cross_mod_cooldowns` | `false` | `true` / `false` | Makes Ars casts trigger Iron's category cooldowns and vice versa |
| `cooldown_category_duration` | `100` | `0–10000` ticks | Base category cooldown duration (`5 s` default) |
| `cross_mod_cooldown_multiplier` | `0.5` | `0.0–10.0` | Multiplier applied to cross-mod category cooldown length |

### `[Progression System]` & `[Affinity System]`

| Section | Key | Default | Valid Values / Range | Effect |
| --- | --- | --- | --- | --- |
| `[Progression System]` | `enable_cross_mod_progression` | `true` | `true` / `false` | Ars casts build Iron's school progression and vice versa |
| `[Progression System]` | `progression_bonus_per_cast` | `0.001` | `0.0–0.1` | Attribute bonus per cast (`0.001` = `+0.1%` / cast) |
| `[Progression System]` | `progression_bonus_cap` | `0.25` | `0.0–2.0` | Max progression multiplier (`0.25` = `+25%` at 250 casts) |
| `[Affinity System]` | `enable_affinity_decay` | `false` | `true` / `false` | Slowly decays unused school Affinity over time |
| `[Affinity System]` | `affinity_decay_rate` | `0.01` | `0.0–1.0` | Fraction lost per in-game day (`24,000` ticks) |
| `[Affinity System]` | `affinity_decay_interval_ticks` | `1200` | `20–24000` ticks | Ticks between Affinity decay sweeps (`60 s` default) |

### `[Curio Discount System]`

| Key | Default | Valid Values / Range | Loader Notes & Effect |
| --- | --- | --- | --- |
| `enable_curio_discounts` | `true` | `true` / `false` | Enables cost discounts from `#ars_n_spells:curio_spell_discount` (and Blasphemy on 1.20.1) |
| `blasphemy_discount` | `0.15` | `0.0–1.0` | **1.20.1 Forge only.** Base discount from Blasphemy curios (`15%`) |
| `blasphemy_matching_school_bonus` | `0.10` | `0.0–1.0` | **1.20.1 Forge only.** Extra discount when Blasphemy matches spell school (`+10%`) |
| `virtue_ring_discount` | `0.20` | `0.0–1.0` | Multiplicative per-curio discount (`x0.80`) for items in `#ars_n_spells:curio_spell_discount` |
| `max_total_curio_discount` | `0.50` | `0.0–1.0` | Hard cap on combined `#ars_n_spells:curio_spell_discount` reduction (`50%` floor) |
| `read_curio_attribute_modifiers` | `true` | `true` / `false` | Mirrors max-mana / mana-regen attributes from worn Curios (e.g., Apotheosis / Magical Jewelry) into the unified pool |

### Cursed Ring, LP, Virtue Ring & Blasphemy (1.20.1 Forge Only)

All 5 sections below are omitted on **1.21.1 NeoForge** because Covenant of the Seven, Enigmatic Legacy, and Blood Magic integrations target 1.20.1 Forge only:

| Section | Key | Default | Valid Values / Range | Effect |
| --- | --- | --- | --- | --- |
| `[Cursed Ring LP System]` | `enable_lp_system` | `true` | `true` / `false` | Master toggle replacing mana with LP while wearing Ring of the Seven Curses |
| `[Cursed Ring LP System]` | `lp_source_mode` | `"BLOOD_MAGIC_PRIORITY"` | `"BLOOD_MAGIC_PRIORITY"`, `"BLOOD_MAGIC_ONLY"`, `"HEALTH_ONLY"` | Where LP draws from (`10 LP = 1 HP`) |
| `[Cursed Ring LP System]` | `death_on_insufficient_lp` | `false` | `true` / `false` | `false` cancels unpaid casts cleanly; `true` executes cast and kills the caster |
| `[Cursed Ring LP System]` | `show_lp_cost_messages` | `true` | `true` / `false` | Shows action-bar LP cost messages when casting |
| `[LP Calculation - Ars Nouveau]` | `ars_lp_base_multiplier` | `1.0` | `0.1–100.0` | Base multiplier for `LP = (mana * base) * tier_mult` |
| `[LP Calculation - Ars Nouveau]` | `ars_lp_tier1_multiplier` | `1.5` | `0.1–10.0` | Tier 1 Ars glyph multiplier |
| `[LP Calculation - Ars Nouveau]` | `ars_lp_tier2_multiplier` | `2.0` | `0.1–10.0` | Tier 2 Ars glyph multiplier |
| `[LP Calculation - Ars Nouveau]` | `ars_lp_tier3_multiplier` | `2.5` | `0.1–10.0` | Tier 3 Ars glyph multiplier |
| `[LP Calculation - Ars Nouveau]` | `ars_lp_minimum_cost` | `10` | `1–10000` | Minimum LP cost for any Ars cast |
| `[LP Calculation - Iron's Spellbooks]` | `irons_lp_base_multiplier` | `0.5` | `0.1–100.0` | Base multiplier inside `(mana * base) * (1 + lvl * per_lvl) * rarity` |
| `[LP Calculation - Iron's Spellbooks]` | `irons_lp_per_level_multiplier` | `0.1` | `0.0–10.0` | Added LP multiplier per spell level |
| `[LP Calculation - Iron's Spellbooks]` | `irons_lp_minimum_cost` | `10` | `1–10000` | Minimum LP cost for any Iron's cast |
| `[LP Rarity Multipliers - Iron's Spells]` | `irons_lp_common_multiplier` | `1.0` | `0.1–100.0` | Rarity multiplier: Common |
| `[LP Rarity Multipliers - Iron's Spells]` | `irons_lp_uncommon_multiplier` | `1.5` | `0.1–100.0` | Rarity multiplier: Uncommon |
| `[LP Rarity Multipliers - Iron's Spells]` | `irons_lp_rare_multiplier` | `2.0` | `0.1–100.0` | Rarity multiplier: Rare |
| `[LP Rarity Multipliers - Iron's Spells]` | `irons_lp_epic_multiplier` | `3.0` | `0.1–100.0` | Rarity multiplier: Epic |
| `[LP Rarity Multipliers - Iron's Spells]` | `irons_lp_legendary_multiplier` | `5.0` | `0.1–100.0` | Rarity multiplier: Legendary |
| `[Virtue Ring]` | `enable_virtue_aura_system` | `true` | `true` / `false` | Converts Ars mana costs into Covenant / Nature's Aura checks |
| `[Virtue Ring]` | `ars_virtue_aura_multiplier` | `1.0` | `0.1–10.0` | Aura multiplier per Ars mana unit |
| `[Virtue Ring]` | `aura_failure_mode` | `"open"` | `"open"`, `"closed"` | Fallback if Covenant/Nature's Aura adapter fails (`open` allows cast; `closed` blocks) |
| `[Blasphemy Ring Discounts]` | `blasphemy_lp_discount` | `0.85` | `0.0–1.0` | LP cost discount when matching Blasphemy is equipped (`0.85` = pay `15%`) |

### `[Scroll Cost System]`

| Key | Default | Valid Values | Effect |
| --- | --- | --- | --- |
| `scroll_cost_mode` | `"full"` | `"full"`, `"lp_only"`, `"free"` | Iron's scroll cast cost (`"full"` = normal mana; `"free"` = no mana cost; `"lp_only"` skips mana while keeping 1.20.1 LP costs — acts identically to `"free"` on 1.21.1) |

### `[Spell Scaling]`

| Key | Default | Valid Values / Range | Effect |
| --- | --- | --- | --- |
| `spell_power_cap` | `3.0` | `1.0–10.0` | Hard cap on Iron's -> Ars damage multiplier |
| `enable_cross_mod_combat_stats` | `true` | `true` / `false` | Master switch for two-way combat scaling (active even when mana unification is disabled) |
| `enable_irons_power_for_ars_damage` | `true` | `true` / `false` | Scales Ars damage using Iron's global + school Spell Power, Affinity, and Resonance |
| `enable_ars_damage_for_irons_damage` | `true` | `true` / `false` | Adds Ars Spell Damage Bonus perk as flat bonus to Iron's spells |
| `multi_school_power_policy` | `"primary"` | `"primary"`, `"max"`, `"average"` | How multi-school Ars spells pick Iron's elemental power (unknown values fall back to `"max"`) |

### `[Source Jar Synergy]` & `[Rituals]`

| Section | Key | Default | Valid Values / Range | Effect |
| --- | --- | --- | --- | --- |
| `[Source Jar Synergy]` | `enable_source_jar_synergy` | `true` | `true` / `false` | Enables passive mana regen near `#ars_n_spells:source_jars` (one loaded block sufficient regardless of fill; non-stacking; does not withdraw Source) |
| `[Source Jar Synergy]` | `source_jar_scan_interval_ticks` | `20` | `1–200` | Ticks between jar scans (`20` = once per second) |
| `[Source Jar Synergy]` | `source_jar_scan_radius` | `4` | `1–8` blocks | Horizontal scan radius around caster (never loads chunks) |
| `[Source Jar Synergy]` | `source_jar_synergy_multiplier` | `5.0` | `0.01–2000.0` | Added regen (`conversion_rate_ars_to_iron * multiplier` / sec) |
| `[Rituals]` | `ritual_mana_infusion_amount` | `500.0` | `1.0–10000.0` | Mana restored by **Mana Infusion** |
| `[Rituals]` | `mana_well_range` | `8` | `1–64` blocks | Radius of active **Mana Well** ritual |
| `[Rituals]` | `mana_well_regen_rate` | `2.0` | `0.1–100.0` | Mana granted per tick (`2.0/tick = 40 mana/s`) inside Mana Well |

### `[Cross-Cast Inscription]`

| Key | Default | Valid Values / Range | Effect |
| --- | --- | --- | --- |
| `conversion_policy` *(1.21.1 section location)* | `"flat_legacy"` | `"flat_legacy"`, `"equal_percent"` | See `[Schema Migration]` above |
| `cross_cast_cost_multiplier` | `1.25` | `0.5–5.0` | Mana multiplier for casting from generic inscribed items |
| `network_request_rate_per_second` | `10` | `1–20` | Sustained cross-cast / item-cycle packets allowed per second |
| `network_request_burst` | `4` | `1–20` | Burst packet allowance per player |
| `allow_ars_spells_in_irons_spellbooks` | `true` | `true` / `false` | Allows binding Ars spells into Iron's spellbooks (`false` stops new binds; existing binds still cast) |
| `max_ars_cross_spells_per_irons_spellbook` | `-1` | `-1` to `64` | Max Ars spells bindable per Iron's book (`-1` = unlimited up to the `8`-slot proxy pool `ars_cross_1..8`) |
| `allow_spell_school_override` | `true` | `true` / `false` | Lets Spell Loom / `/ans school set` assign a custom school (if `false`, casts revert to `Auto` while stored tags stay intact) |
| `inscribed_ars_default_cooldown_ticks` | `40` *(or `0` if pre-3.3.5 migrated)* | `0–12000` ticks | Native Iron's proxy cooldown (`2 s` default) after casting a bound Ars spell from an Iron's wheel |

### `[Imported Iron's Glyphs]` & `[Performance]`

| Section | Key | Default | Valid Values / Range | Effect |
| --- | --- | --- | --- | --- |
| `[Imported Iron's Glyphs]` | `enable_iron_glyphs` | `true` | `true` / `false` | Enables learning/casting imported Iron's glyphs (`false` makes glyphs dormant safely without deleting IDs) |
| `[Imported Iron's Glyphs]` | `enable_glyph_press` | `true` | `true` / `false` | Allows starting new Glyph Press jobs (`false` safely cancels running jobs and preserves items/Source) |
| `[Imported Iron's Glyphs]` | `iron_glyph_mana_bonus_policy` | `"per_spell"` | `"per_spell"`, `"native_per_variant"` | Whether multiple levels of one Iron's spell count as `1` glyph (`per_spell`) or separately toward Ars max mana |
| `[Imported Iron's Glyphs]` | `max_imported_effects_per_spell` | `4` | `1–8` | Maximum imported Iron's glyphs allowed inside one Ars spell |
| `[Imported Iron's Glyphs]` | `max_foreign_emissions_per_cast` | `16` | `1–64` | Maximum Iron's spell executions triggered across split/burst/linger per single Ars cast |
| `[Imported Iron's Glyphs]` | `max_active_glyph_sessions_per_player` | `8` | `1–32` | Maximum concurrent in-flight/channelled imported glyph sessions per player |
| `[Imported Iron's Glyphs]` | `glyph_press_source_capacity` | `4000` | `1000–100000` | Internal Source storage capacity of the Glyph Press |
| `[Imported Iron's Glyphs]` | `glyph_press_source_scan_interval_ticks` | `20` | `5–200` | Ticks between active Glyph Press Source pulls from nearby jars |
| `[Imported Iron's Glyphs]` | `glyph_press_source_radius` | `4` | `1–8` blocks | Range for Glyph Press nearby Source Jar lookup |
| `[Performance]` | `source_jar_cache_move_threshold` | `4.0` | `1.0–32.0` blocks | Distance a player must move before invalidating cached nearby Source Jar scan |
