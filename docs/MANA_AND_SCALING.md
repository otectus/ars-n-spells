# Mana, Scaling & Schools

Ars 'n' Spells connects the mana pools, regeneration, combat stats, progression, and cooldown systems of **Ars Nouveau** and **Iron's Spellbooks** so builds in either magic system naturally strengthen the other.

> [!NOTE]
> Most mana and combat scaling rules require both Ars Nouveau and Iron's Spellbooks to be loaded. Two-way combat scaling (`enable_cross_mod_combat_stats`) stays active even if mana unification is set to `disabled`, so attribute bonuses still matter regardless of how mana bars are configured.

---

## Mana Unification Modes

Set `mana_unification_mode` in [Configuration](CONFIGURATION.md) or switch live on a server with `/ans mode set <mode>`:

| Mode | Active Mana Pool | Casting Behavior | HUD Display |
| --- | --- | --- | --- |
| **`iss_primary`** *(Default)* | Iron's Spellbooks Mana (`irons_spellbooks:max_mana`) | All Ars Nouveau and Iron's Spellbooks spells spend from Iron's mana pool | Iron's mana bar |
| **`ars_primary`** | Ars Nouveau Mana | All Ars Nouveau and Iron's Spellbooks spells spend from Ars mana, bounded cleanly by shared ceiling rules | Ars Nouveau mana bar |
| **`hybrid`** | Shared unified pool | Both systems draw from and sync across one shared pool capped at `max(arsMax, ironsOwnMax)` | Configured via `hybrid_mana_bar` (`irons` or `ars`) |
| **`separate`** | Independent Ars & Iron's pools | Dual-cost casting: cross-casting and configurable modes can split costs (`dual_cost_ars_percentage`, `dual_cost_iss_percentage`) | Both native bars |
| **`disabled`** | No mana pooling bridge | Each mod uses only its own mana pool and regen; combat stat scaling and items/glyphs stay active | Both native bars |

### How Pool Size, Armor & Curios Combine

- **`iss_primary` capacity:** Iron's effective `max_mana` scales from both sides: `max(arsMax * conversion_rate_ars_to_iron, ironsOwnMax + arsGear * conversion_rate_ars_to_iron)`. Ars armor, glyph knowledge bonuses, and Ars mana enchantments carry over into your Iron's pool.
- **Gear with both kinds of max mana** (for example Hazen 'n Stuff armour on NeoForge, which carries Ars max mana from Hazen's own Ars compat and, on some pieces, Iron's max mana) counts each bonus once: the Ars bonus in `arsMax` and `arsGear`, the Iron's bonus in `ironsOwnMax`.
- **`hybrid` / `ars_primary` ceiling:** Uses the higher of your effective Ars max mana and Iron's own max mana so neither side caps you below the other.
- **Conversion rates & policies:**
  - `conversion_rate_ars_to_iron` (default `1.0`) and `conversion_rate_iron_to_ars` (default `1.0`) scale mana translations (`0.01–10.0`).
  - `conversion_policy` controls cross-leg pricing (`flat_legacy` multiplies by the conversion rate; `equal_percent` charges the same fraction of each pool, ignoring directional rates).
- **Equipment & Curio attributes:**
  - `respect_armor_bonuses` (`true`), `respect_enchantments` (`true`), and `read_curio_attribute_modifiers` (`true`) mirror max-mana and mana-regen attributes across equipped armor, held gear, and Curios (including Apothic Curios/Apotheosis affixes, sockets, and accessory mods).

### Imported Iron's Glyphs & Ars Max Mana

By default (`iron_glyph_mana_bonus_policy = "per_spell"`), learning multiple levels of the same imported Iron's spell (e.g., *Firebolt I–X*) counts as **one spell** toward Ars Nouveau's per-glyph max-mana and regen bonus. Pack makers wanting Ars Nouveau's standard per-glyph scaling can set it to `"native_per_variant"`.

---

## Regeneration Bridge & Source Jar Synergy

### Cross-System Mana Regeneration

Ars Nouveau measures regen as a nominal rate per interval, while Iron's Spellbooks expresses regen as a percentage of max mana every 10 ticks. Ars 'n' Spells converts between real **mana per second** rather than raw numbers (`cross_system_regen_conversion`):

- **`EQUAL_EFFECT` *(Default)*:** Converts regen relative to your live pool size so an Ars Mana Regen III enchant or Iron's regen gear adds equivalent real mana/sec on both sides.
- **`REFERENCE_POOL`:** Translates using a fixed reference pool (`cross_system_regen_reference_pool`, default `100.0`).
- **`DISABLED`:** Keeps Ars and Iron's regeneration bonuses separate.
- `cross_system_regen_multiplier` (default `1.0`) scales translated regen up or down globally.
- **Ars Mana Regen potion & effects:** Properly feed unified pools in `iss_primary`, `ars_primary`, and `hybrid` modes.

### Source Jar Proximity Synergy

Standing near any qualifying loaded **`#ars_n_spells:source_jars`** block (`ars_nouveau:source_jar` or `ars_nouveau:creative_source_jar`) passively boosts your mana regeneration (`enable_source_jar_synergy = true`):

- **Proximity rule:** One qualifying loaded block within range is sufficient regardless of Source fill level; multiple jars do not stack or multiply the bonus, and this passive proximity synergy **does not withdraw Source** (unlike the **Glyph Press** workstation, which consumes real Source from nearby filled jars).
- **Scan radius:** `4` blocks (`source_jar_scan_radius`, range `1–8`).
- **Check cadence:** Every `20` ticks / 1 second (`source_jar_scan_interval_ticks`), skipping unloaded chunks with bounded staggered backoff (`<= min(interval, 5)` ticks) and caching until you move `4.0` blocks (`source_jar_cache_move_threshold`).
- **Over-cap & stasis safety:** Passive regeneration credits only finite positive headroom up to your maximum pool, never lowers an over-cap pool, and respects Chronomancy mana-regen stasis (as does periodic **Mana Well** regeneration).
- **Bonus formula:** `conversion_rate_ars_to_iron * source_jar_synergy_multiplier` (default `5.0` mana/sec).
- For mobile or permanent regeneration zones without jars, see the **Mana Infusion** and **Mana Well** rituals in [Spell Loom & Cross-Casting](SPELL_LOOM_AND_CROSS_CASTING.md#mana-rituals).

---

## Spell Power & Two-Way Combat Scaling

Enable/disable globally via `enable_cross_mod_combat_stats` (`true`).

### Direction 1: Iron's Spell Power -> Ars Nouveau Spell Damage

Enabled by `enable_irons_power_for_ars_damage = true`. Ars Nouveau spell damage scales using your matching Iron's Spell Power attributes plus Ars 'n' Spells bonuses:

```text
multiplier = clamp((globalSpellPower + (schoolSpellPower - 1.0)) * affinityMultiplier * resonanceMultiplier, 0.0, spell_power_cap)
```

- `spell_power_cap` defaults to `3.0` (`1.0–10.0`).
- **School mapping:** Every Ars glyph resolves to an Iron's school (for example, Harm/Ignite -> Fire, Freeze -> Ice, Lightning -> Lightning, Heal -> Holy, Blink/Ender -> Ender, Ars Zero *Conjure Blight* -> Eldritch). If a spell has **multiple schools**, `multi_school_power_policy` selects which elemental power applies:
  - **`primary` *(Default)*:** Uses only the first resolved payload school (matching Affinity and Progression credit).
  - **`max`:** Uses the highest matching elemental power attribute.
  - **`average`:** Averages all matching elemental power attributes.
  - *(A `sum` option is deliberately omitted so multi-element glyphs cannot double-dip across schools.)*
- **Add-on schools:** imported glyphs from an Iron's add-on school (for example Hazen 'n Stuff's Radiance, Shadow and Cosmic, or Ace's Spell Utils' Hydro) scale with that school's own power attribute and train affinity under that school's ID. An add-on school whose name matches an Iron's school never counts as that Iron's school.

### Direction 2: Ars Spell Damage Bonus -> Iron's Spells

Enabled by `enable_ars_damage_for_irons_damage = true`. Your Ars Nouveau `PerkAttributes.SPELL_DAMAGE_BONUS` perk value is added directly as a **flat damage bonus** to Iron's Spellbooks spell damage, matching native Ars behavior (and not clamped by `spell_power_cap`).

---

## Affinity, Progression & Resonance

Check your exact per-school numbers at any time with `/ans inspect`, `/ans schools`, or `/ans journal view`.

| System | How You Gain It | Bonus Formula | Persistence & Notes |
| --- | --- | --- | --- |
| **School Affinity** (`enable_affinity_system = true`) | Casting spells grants Affinity (`0–100` scale) toward that spell's resolved school | `+0.5%` damage multiplier per Affinity level (`+50%` at `100`) | Persists across deaths. Optional decay (`enable_affinity_decay = false`, `0.01`/day default) |
| **Cross-Mod Progression** (`enable_cross_mod_progression = true`) | Casting spells in either mod increments persistent per-school cast counts | `+0.1%` per cast (`progression_bonus_per_cast = 0.001`), capped at `+25%` (`progression_bonus_cap = 0.25`, reached at 250 casts) | Recomputed dynamically from cast count; changing config rescales bonuses immediately |
| **Mana Resonance** (`enable_resonance_system = true`) | Casting while your mana fraction is at or above `resonance_threshold` (default `0.95`, i.e., `95%` full) | `min(max_damage_multiplier, 1.0 + manaFraction * resonance_strength * 0.2)` (defaults: up to `+20%`, max `5.0x`) | Lingers for `resonance_duration` (`100` ticks = 5s, at 40-tick recompute resolution) so spending mana below threshold doesn't cancel mid-cast |

> [!TIP]
> You can check your exact live Resonance state, Affinity breakdown, and active multipliers inside `/ans inspect` or with `/ans debug combat` (operator).

---

## Curio Discounts & Special Equipment

### Tagged Discount Curios

With `enable_curio_discounts = true`, any equipped Curio in `#ars_n_spells:curio_spell_discount` (by default `#irons_spellbooks:school_focus`) reduces mana costs for **both** Ars Nouveau and Iron's Spellbooks spells:

- Each matching curio multiplies cost by `(1.0 - virtue_ring_discount)` (`0.80x` at the default `0.20` per curio).
- Total reduction from this curio pool cannot drop cost below `(1.0 - max_total_curio_discount)` (`0.50` = 50% floor by default), and spells costing > 0 mana never drop below `1` mana.

### Covenant of the Seven & Blood Magic Rings (1.20.1 Forge Only)

On **1.20.1 Forge**, optional integrations with **Covenant of the Seven**, **Enigmatic Legacy**, and **Blood Magic** add specialized ring casting mechanics:

- **Blasphemy Curios (`#ars_n_spells:blasphemy_curios`):** Grant `15%` base mana discount (`blasphemy_discount`), plus an extra `10%` (`blasphemy_matching_school_bonus`, up to `25%` / `0.95` cap) when the curio's school tag matches the spell's school, plus an `85%` LP cost discount (`blasphemy_lp_discount`) with a Cursed Ring.
- **Ring of the Seven Curses (`#ars_n_spells:cursed_rings`):** With `enable_lp_system = true`, spell casts consume **Life Points (LP)** from Blood Magic's Soul Network or player health (`10 LP = 1 HP = 0.5 hearts`, `BLOOD_MAGIC_PRIORITY` by default) instead of mana. See [Configuration](CONFIGURATION.md#cursed-ring-lp-virtue-ring--blasphemy-1201-forge-only) for full Ars/Iron's LP formulas.
- **Ring of Seven Virtues (`#ars_n_spells:virtue_rings`):** With `enable_virtue_aura_system = true`, Ars casts draw **Nature's Aura** through Covenant of the Seven's aura pool (`ars_virtue_aura_multiplier = 1.0`). Wearing **both** a Cursed Ring and a Virtue Ring cancels both ring payment systems.

---

## Cooldowns

Ars 'n' Spells keeps two distinct cooldown settings separate:

1. **Inscribed Ars Spells in Iron's Books (`inscribed_ars_default_cooldown_ticks`):** Defaults to `40` ticks (`2 seconds`) on fresh installs (`0` if migrated from pre-3.3.5 configs). Applies Iron's native cooldown pipeline (including cooldown reduction gear and spell-wheel timer display) to the bound proxy slot `ars_cross_1`–`ars_cross_8`. Failed or unpaid casts do not trigger a cooldown.
2. **Optional Unified / Cross-Mod Category Cooldowns (`enable_cooldown_system = false`):** Off by default (`enable_unified_cooldowns = false`, `enable_cross_mod_cooldowns = false`). When enabled by pack makers, adds shared cooldown windows (`cooldown_category_duration = 100` ticks, `cross_mod_cooldown_multiplier = 0.5`) across spell categories to curb rapid cross-mod spam.
