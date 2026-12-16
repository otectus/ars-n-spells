# Pack Authors & Datapacks

This guide provides complete inline JSON schemas and examples for customizing imported Iron's glyph recipes/availability, mapping addon Ars glyphs to Iron's spell schools, extending tags and recipes across **1.20.1 Forge** and **1.21.1 NeoForge**, and building startup catalog packages for third-party Iron's addons.

---

## Datapack Folder & `pack_format` Reference

| Asset / Data Type | 1.20.1 Forge Path / Format | 1.21.1 NeoForge Path / Format |
| --- | --- | --- |
| **`pack.mcmeta` (`pack_format`)** | `15` | `34` (data `48` via `supported_formats: {"min_inclusive": 34, "max_inclusive": 48}`) |
| **Imported glyph behavior** | `data/<ns>/ans_iron_glyphs/<file>.json` | `data/<ns>/ans_iron_glyphs/<file>.json` |
| **Glyph -> school mappings** | `data/<ns>/ans_glyph_schools/<file>.json` | `data/<ns>/ans_glyph_schools/<file>.json` |
| **Item tags** | `data/<ns>/tags/items/<tag>.json` | `data/<ns>/tags/item/<tag>.json` |
| **Block tags** | `data/<ns>/tags/blocks/<tag>.json` | `data/<ns>/tags/block/<tag>.json` |
| **Recipes** | `data/<ns>/recipes/<file>.json` (`forge:conditional`, `forge:logs/archwood`) | `data/<ns>/recipe/<file>.json` (`neoforge:conditions`, `c:logs/archwood`, `c:gems/source`, `c:planks/archwood`) |
| **Advancements / Loot Tables** | `data/<ns>/advancements/`, `loot_tables/` | `data/<ns>/advancement/`, `loot_table/` |

---

## Imported Iron's Glyph Mappings (`ans_iron_glyphs`)

Files placed under `data/<namespace>/ans_iron_glyphs/**.json` reload cleanly via `/reload` and control availability, Glyph Press Source/duration/catalysts, and Ars glyph tier per spell or tier. They are validated atomically across all packs (up to `2,048` paths, `256 KiB` per file, and `8 MiB` total before JSON parsing): the highest-priority copy of each datapack path is validated first. An invalid reload retains the last accepted mapping generation, while an invalid first load makes imported conversions and casts dormant until corrected (`/ans glyph validate` reports rejected inputs without applying them).

> [!IMPORTANT]
> Datapacks **cannot create new glyph IDs** or switch a spell to an arbitrary different adapter; new IDs belong to startup catalogs (`ans_glyph_catalog`). A datapack may only confirm a spell's catalogued adapter or restrict it to `"ars_n_spells:self"`. Fields starting with `_` are treated as comments; unknown keys fail validation.

### Schema Limits (Canonical `schema_version: 3`)

- `source_cost`: `0 – 100000`
- `duration_ticks`: `1 – 72000` (1 tick to 1 hour)
- `ars_tier`: `1 – 3`
- `catalyst.count`: `0 – 64` (defaults to `tag: "ars_n_spells:glyph_press_catalysts"`)
- **Schema 3 catalyst rule:** Mapping `schema_version: 3` requires `"catalyst": { "count": <n> }` on complete `ars_n_spells:press_tiers` definitions (use an explicit `0` for recipes without a catalyst). Schemas `1` and `2` remain readable with warnings and keep their implicit `0`. Partial spell and `levels` overrides inherit missing fields. Convert legacy tier files with:
  ```bash
  python3 tools/validate_glyph_mappings.py --migrate-tiers INPUT OUTPUT
  ```
- **Press catalyst preloading & tags:** Press automation and shift-clicking preload known catalyst items while the scroll slot is empty; once a scroll identifies a recipe, those routes accept only its positive-count catalyst. Datapacks extending `#ars_n_spells:glyph_press_catalysts` with `"replace": false` retain Source Gem membership.

### 1. Per-Spell Mapping (`"type": "ars_n_spells:spell"`)

`"type": "ars_n_spells:spell"` is optional (it is the default document type). `levels` overrides `defaults`, which overrides tier terms.

```json
{
  "_comment": "Rebalance Firebolt conversion cost and lock level 10",
  "schema_version": 3,
  "type": "ars_n_spells:spell",
  "spell": "irons_spellbooks:firebolt",
  "enabled": true,
  "adapter": "ars_n_spells:projectile",
  "defaults": {
    "ars_tier": 2,
    "source_cost": 1200,
    "duration_ticks": 120,
    "catalyst": {
      "tag": "ars_n_spells:glyph_press_catalysts",
      "count": 2
    }
  },
  "levels": {
    "1": {
      "ars_tier": 1,
      "source_cost": 400,
      "catalyst": { "count": 1 }
    },
    "10": {
      "enabled": false
    }
  }
}
```

### 2. Tier Defaults (`"type": "ars_n_spells:press_tiers"`)

Overrides the base Glyph Press price, time, and catalyst for Tiers `1`, `2`, and `3` (every complete tier entry must declare `"catalyst": { "count": <n> }`):

```json
{
  "schema_version": 3,
  "type": "ars_n_spells:press_tiers",
  "tiers": {
    "1": {
      "source_cost": 500,
      "duration_ticks": 100,
      "catalyst": { "tag": "ars_n_spells:glyph_press_catalysts", "count": 1 }
    },
    "2": {
      "source_cost": 1500,
      "duration_ticks": 140,
      "catalyst": { "tag": "ars_n_spells:glyph_press_catalysts", "count": 2 }
    },
    "3": {
      "source_cost": 3000,
      "duration_ticks": 200,
      "catalyst": { "tag": "ars_n_spells:glyph_press_catalysts", "count": 4 }
    }
  }
}
```

### 3. Allow / Deny Policy (`"type": "ars_n_spells:policy"`)

Policies from all loaded datapacks merge together. **Precedence:** explicit deny (`deny_spells` / `deny_schools`) beats any allow (`allow_spells` / `allow_schools`); if any allow list is non-empty across packs, only named spells or schools are permitted; Iron's own disabled spells always remain disabled.

```json
{
  "schema_version": 3,
  "type": "ars_n_spells:policy",
  "deny_spells": [
    "irons_spellbooks:abyssal_shroud"
  ],
  "deny_schools": [
    "irons_spellbooks:eldritch"
  ]
}
```

*(Pack makers can validate datapacks offline before shipping using `python3 tools/validate_glyph_mappings.py <pack_zip_or_dir>` inside this repository, or test live with `/ans glyph validate` and `/ans glyph explain <spell> [level]`.)*

---

## Glyph & School Mappings (`ans_glyph_schools`)

Files under `data/<namespace>/ans_glyph_schools/<name>.json` assign Iron's / addon school IDs to Ars glyphs and Ars school identifiers for damage scaling, Affinity, Progression, and school-matched Curio discounts.

- **Built-in short school keys:** `fire`, `ice`, `lightning`, `nature`, `holy`, `ender`, `blood`, `evocation`, `eldritch`, `generic` (`ars_n_spells:generic`). Any custom Iron's addon school must use its full namespaced ID (e.g. `wind_spellbooks:wind`).
- **Limits:** Up to `4,096` entries per merge, `1–16` school memberships per entry, and `32,768` UTF-16 characters per section.
- **Deterministic merge:** Higher `priority` wins; ties resolve to lexically later file IDs. Optional `"requires_mods": ["modid"]` skips the file cleanly when that mod is absent.
- **`roles` (`schema_version: 2` only):** Accepted roles are `"payload"`, `"filter"`, `"augment"`, `"cast_method"`, `"control"`. Entries without `"payload"` resolve cleanly to `ars_n_spells:generic` so helper/control glyphs don't grant accidental elemental Affinity.

```json
{
  "schema_version": 2,
  "priority": 10,
  "requires_mods": ["ars_zero"],
  "glyphs": {
    "ars_zero:effect_conjure_blight": "eldritch",
    "ars_zero:anchor_effect": {
      "roles": ["control"],
      "schools": ["ender"]
    },
    "myaddon:glyph_frostfire_burst": ["fire", "ice"]
  },
  "ars_schools": {
    "myaddon:storm": ["lightning", "wind_spellbooks:wind"]
  }
}
```

*(Schema 1 files also work cleanly using flat `"glyphs": { "mod:glyph": "fire" }` strings without arrays or `"roles"` objects.)*

---

## Custom Tags

Remember the vanilla directory split between loaders (`tags/items/` + `tags/blocks/` on **1.20.1** vs `tags/item/` + `tags/block/` on **1.21.1**):

| Tag ID | Target Registry | Default Entries & Purpose |
| --- | --- | --- |
| `ars_n_spells:curio_spell_discount` | Items | `#irons_spellbooks:school_focus`. Equipped Curios apply `virtue_ring_discount` up to `max_total_curio_discount`. |
| `ars_n_spells:cross_cast_blacklist` | Items | `ars_zero:temporal_context_form`, `anchor_effect`, `select_effect`, `sustain_effect`, `discard_effect`. Blocks glyphs that cannot execute outside an Ars Spell Staff. |
| `ars_n_spells:glyph_press_catalysts` | Items | `ars_nouveau:source_gem`. Accepted by default as Glyph Press catalyst items. |
| `ars_n_spells:irons_spell_books` | Items | Lists all 16 Iron's Spellbooks books (`wimpy_spell_book` through `legendary_spell_book`) eligible for Apprentice/Ritual binding. |
| `ars_n_spells:source_jars` | Blocks | `ars_nouveau:source_jar`, `ars_nouveau:creative_source_jar`. Eligible blocks for passive Source Jar proximity regen synergy. |
| `ars_n_spells:cursed_rings` | Items *(1.20.1)* | `enigmaticlegacy:cursed_ring`. Enables LP spell payment. |
| `ars_n_spells:virtue_rings` | Items *(1.20.1)* | `covenant_of_the_seven:virtue_ring`. Enables Nature's Aura payment via Covenant. |
| `ars_n_spells:blasphemy_curios` & `blasphemy/<school>` | Items *(1.20.1)* | Covenant of the Seven blasphemy charms across 12 schools (`aqua`, `blood`, `eldritch`, `ender`, `evocation`, `fire`, `geo`, `holy`, `ice`, `lightning`, `nature`, `wind`) plus `dormant_blasphemy`. |

Example item tag overriding `#ars_n_spells:curio_spell_discount` (`data/ars_n_spells/tags/items/curio_spell_discount.json` on 1.20.1, or `tags/item/` on 1.21.1):

```json
{
  "replace": false,
  "values": [
    { "id": "#irons_spellbooks:school_focus", "required": false },
    { "id": "my_mod:archmage_signet", "required": false }
  ]
}
```

---

## Recipe Customization (1.20.1 vs 1.21.1 Inline Examples)

Pack authors can override Crafting Table or Enchanting Apparatus recipes cleanly:

### 1.20.1 Forge Apparatus Override (`data/ars_n_spells/recipes/apparatus/spell_transcription.json`)

```json
{
  "type": "forge:conditional",
  "recipes": [
    {
      "conditions": [
        { "type": "forge:mod_loaded", "modid": "irons_spellbooks" }
      ],
      "recipe": {
        "type": "ars_nouveau:enchanting_apparatus",
        "keepNbtOfReagent": false,
        "output": { "item": "ars_n_spells:spell_transcription" },
        "reagent": [{ "item": "ars_nouveau:novice_spell_book" }],
        "pedestalItems": [
          { "tag": "ars_n_spells:irons_spell_books" },
          { "tag": "forge:logs/archwood" },
          { "item": "ars_nouveau:source_gem_block" }
        ],
        "sourceCost": 2000
      }
    }
  ]
}
```

### 1.21.1 NeoForge Apparatus Override (`data/ars_n_spells/recipe/apparatus/spell_transcription.json`)

```json
{
  "neoforge:conditions": [
    { "type": "neoforge:mod_loaded", "modid": "irons_spellbooks" }
  ],
  "type": "ars_nouveau:enchanting_apparatus",
  "keepNbtOfReagent": false,
  "reagent": { "item": "ars_nouveau:novice_spell_book" },
  "pedestalItems": [
    { "tag": "ars_n_spells:irons_spell_books" },
    { "tag": "c:logs/archwood" },
    { "item": "ars_nouveau:source_gem_block" }
  ],
  "result": { "id": "ars_n_spells:spell_transcription", "count": 1 },
  "sourceCost": 2000
}
```

### Minimal `pack.mcmeta`

- **1.20.1 Forge:**
  ```json
  {
    "pack": {
      "description": "Ars 'n' Spells Pack Overrides",
      "pack_format": 15
    }
  }
  ```
- **1.21.1 NeoForge:**
  ```json
  {
    "pack": {
      "description": "Ars 'n' Spells Pack Overrides",
      "pack_format": 34,
      "supported_formats": { "min_inclusive": 34, "max_inclusive": 48 }
    }
  }
  ```

---

## Built-in Optional & Custom Addon Catalogs

Ars 'n' Spells bundles all official Iron's addon catalogs and extended-level catalogs directly inside the main `ars_n_spells` jar (`ars_n_spells/bundled_catalogs/`) — **no separate `ans_catalog_*.jar` mods are required**.

- **Built-in Addon Catalogs *(auto-activated when the addon mod is installed)*:**
  - `wind_spellbooks` (6 supported, 1 dormant)
  - `cataclysm_spellbooks` (58 supported / 9 restricted on Forge; 56 supported / 3 restricted on NeoForge)
  - `chronomancy` (16 supported, 2 restricted; NeoForge 1.21.1)
  - `darkermagic` (4 supported)
  - `discerning_the_eldritch` (15 supported, 7 restricted; NeoForge 1.21.1)
  - `iss_magicfromtheeast` (22 supported)
  - `gtbcs_geomancy_plus` (16 supported on Forge; 12 supported on NeoForge)
  - `ias_spellbooks` (11 supported; Forge 1.20.1)
  - `alshanex_familiars` (8 supported / 6 restricted on Forge; 7 restricted on NeoForge)
  - `dacxirons` (13 supported; Forge 1.20.1, verified for `1.5.4`)
  - `darkdoppelganger` (2 supported)
  - `legendary_spellbooks` (29 supported / 1 restricted; Forge 1.20.1 verified for `0.4.1`, NeoForge 1.21.1 verified for `0.4.0`)
  - `hazennstuff` (38 supported; NeoForge 1.21.1, verified for Hazen 'n Stuff `1.4.0.14`; see [Hazen 'n Stuff](HAZEN_N_STUFF.md))
- **Built-in Opt-In Extensions (`config/ars_n_spells/bundled_catalogs.json`):**
  - **`irons_envelope_15`:** Reserves imported glyph IDs up to **Level XV (`15`)** across all 111 core Iron's spells for servers raising Iron's maximum spell level above 10. Off by default; enable identically on the server and every client with `config/ars_n_spells/bundled_catalogs.json`:
    ```json
    {
      "enable": ["irons_envelope_15"]
    }
    ```
    *(You can also list any bundled catalog in `"disable"` if you wish to turn off a built-in addon catalog manually.)*
- **Create Your Own Catalog for Unlisted Addons:**
  Ars 'n' Spells still loads custom catalogs from any third-party jar's `ans_glyph_catalog/<name>.json` or `config/ars_n_spells/glyph_catalogs/<name>.json`:
  1. Launch the modpack once and run `/ans glyph inventory export` as Op `2`.
  2. Author an `adapters.json` mapping each new spell ID to a loader adapter (`1.20.1 Forge`: `caster`, `aimed`, `projectile`, `movement`, `summon`; `1.21.1 NeoForge`: `self`, `projectile`, `entity`, `position`, `block`, `teleport`, `summon`, `channel`), plus `"adapter_version": 1` and `"reason"`.
  3. Generate the catalog JSON (or optional standalone catalog mod jar for modpack distribution):
     ```bash
     python3 tools/generate_iron_glyph_catalog.py pack \
       --inventory <exported_inventory.json> \
       --adapters adapters.json \
       --name my_addon \
       --out dist/ \
       --loader forge
     ```
  4. Place the generated JSON under `config/ars_n_spells/glyph_catalogs/<name>.json` identically on the server and every client, then restart. Ars 'n' Spells keeps retained copies under `config/ars_n_spells/retained_glyph_catalogs/` so worlds never lose registered glyph identities if an addon or catalog is later removed.

### Moving Worlds & Restoring Glyph Identities

When migrating a world that uses optional or custom glyph catalogs to a new server/modpack installation:

1. Run `/ans glyph_identities export` *(Op `4`)* on the source server before moving the world.
2. Copy the generated `world-identities-*.json` from `<world>/data/ars_n_spells-catalog-bundle/` into the destination installation's `config/ars_n_spells/glyph_catalogs/` before startup, keeping the full filename so its checksum can be verified.
3. The manifest restores dormant identities cleanly, and matching live catalogs automatically reactivate them when their add-ons are installed. Run `/ans glyph_identities preflight` *(Op `4`)* on the destination server to verify the loaded world ledger. *(Note: Iron's dimensions still require their original dimension provider.)*

---

## Server Config Presets & Optional Resource Packs

- **Reviewed Config Presets (`tools/pack_presets.py`):** Preview or apply curated server config presets (`legacy`, `conservative`, `cooperative`, `expert`) across Forge or NeoForge via `python3 tools/pack_presets.py --list`.
- **Optional Spell Loom Icon Resource Packs (`resourcepacks/`):**
  - `ars-n-spells-icons-hd32.zip` — higher-resolution 32px spell Loom icons
  - `ars-n-spells-icons-high-contrast.zip` — high-contrast icon set for accessibility
  - `ars-n-spells-icons-monochrome.zip` — clean monochrome icon theme

---

## Payment Recovery & World Backups

- Run `/ans payment_recovery status` *(Op `4`)* to inspect deferred cast refunds and quarantined external-provider movements.
- Keep both recovery slots inside `<world>/data/` alongside your world backups. If both files in `data/` are unwritable, Ars 'n' Spells can fall back to an emergency recovery slot at the world root.
- Because Ars 'n' Spells and an external resource provider save independently, an interrupted provider update can leave an uncertain movement quarantined. After reviewing and resolving that movement at its provider, run `/ans payment_recovery acknowledge <attempt>` *(Op `4`, `<attempt>` = UUID)* to record the manual reconciliation.
