# Commands

All Ars 'n' Spells commands sit under the single root literal **`/ans`**. Self-service inspection and diagnostic commands require **no operator permissions** (`Level 0`), while configuration edits, spellbook binding helpers, and server-wide glyph reports require **Op Level 2** (or Singleplayer host).

---

## Player Self-Service & Journal Commands

| Command | Permission | Loader | Description |
| --- | --- | --- | --- |
| `/ans mode` | All (`0`) | Both | Prints the active `mana_unification_mode` |
| `/ans mana getdefault` | All (`0`) | Both | Prints the configured `default_max_mana` fallback |
| `/ans school list` | All (`0`) | Both | Lists all registered Iron's / addon school IDs usable for spell school overrides |
| `/ans school show` | All (`0`) | Both | Shows the resolved school and any explicit override on your held spell/scroll |
| `/ans diagnose` | All (`0`) | Both | Runs an in-game self-check covering active mods, mana mode, pools, and common issues |
| `/ans inspect` | All (`0`) | Both | Prints your live Ars/Iron's mana pools, effective regen, scaling multipliers, resonance, and curio discounts |
| `/ans schools` | All (`0`) | Both | Prints your Affinity and Cross-Mod Progression cast counts & bonuses per school *(alias for `/ans journal`)* |
| `/ans journal` | All (`0`) | Both | Summarizes your school Affinity and Progression levels in chat |
| `/ans journal view` | All (`0`) | Both | Opens the graphical **Ars 'n' Spells Journal** screen showing your per-school Affinity & Progression breakdown |
| `/ans removal_report` | All (`0`) | Both | Summarizes what happens if Iron's Spellbooks or Ars 'n' Spells is removed from your save |
| `/ans glyph inspect` | All (`0`) | Both | Inspects the held Ars/Iron's item, imported Iron's glyph, or held spell's cross-cast compatibility |
| `/ans aura` | All (`0`) | **1.20.1 Forge only** | Displays Virtue Ring / Covenant of the Seven & Nature's Aura status |
| `/ans glyph last` | All (`0`) | **1.20.1 Forge only** | Shows detailed trace/status from your most recent imported Iron's glyph cast |
| `/ans glyph sessions` | All (`0`) | **1.21.1 NeoForge only** | Lists your own active in-flight / channelled imported glyph sessions (see admin syntax below for targeting others) |

---

## Mode, Mana & Cross-Casting Management

| Command | Permission | Loader | Description |
| --- | --- | --- | --- |
| `/ans mode set <mode>` | Op `2` (or SP host) | Both | Live-switches `mana_unification_mode` (`iss_primary`, `ars_primary`, `hybrid`, `separate`, `disabled`) and syncs clients |
| `/ans mana setdefault <value>` | Op `2` | Both | Updates `default_max_mana` (`1.0–100000.0`) at runtime |
| `/ans school set auto [entry]` | Op `2` | Both | Clears explicit school override on held item (or entry index `1–64` on a multi-spell item / bound book) |
| `/ans school set <school> [entry]` | Op `2` | Both | Overrides the mechanical school of the held inscribed item/scroll (or entry index `1–64`) |
| `/ans export_to_irons_scroll [school]` | Op `2` | Both | Converts the Ars spell in your held Ars spellbook into a filled cross-cast Iron's scroll (optionally setting `<school>`) |
| `/ans bind_scroll_to_irons_book` | Op `2` | Both | Binds the inscribed scroll in your **offhand** onto the Iron's spellbook in your **main hand** |

---

## Operator & Pack-Maker Diagnostics

| Command | Permission | Loader | Description |
| --- | --- | --- | --- |
| `/ans debug` | Op `2` | Both | Prints full internal bridge state for the executing player / server |
| `/ans debug combat` | Op `2` | Both | Prints live two-way Spell Power & Ars Spell Damage Bonus math |
| `/ans info <player>` | Op `2` | Both | Inspects unified mana, resonance, curio, and bridge state for `<player>` |
| `/ans glyph report` | Op `2` | Both | Generates a concise server report of loaded catalogs, mapping status, and errors |
| `/ans glyph explain <spell> [level]` | Op `2` | Both | Explains exact availability, Press tier, Source/catalyst cost, adapter, and any deny/override winner for `<spell>` (`1–99` on Forge; `1–MAX_LEVEL` on NeoForge) |
| `/ans glyph validate` | Op `2` | Both | Validates active `ans_iron_glyphs` datapack files and prints errors or winners |
| `/ans glyph inventory export` | Op `2` | Both | Exports a JSON inventory of all loaded Iron's & addon spells on the running server (used with `tools/generate_iron_glyph_catalog.py pack`) |
| `/ans glyph coverage [spell]` | Op `2` | **Both** *(with diff)* | Prints imported-glyph coverage summary. **1.20.1 Forge** accepts optional `[spell]` filter; **1.21.1 NeoForge** prints overall coverage + mapping winners/errors without `[spell]` |
| `/ans glyph catalog` | Op `2` | **1.20.1 Forge only** | Lists loaded startup/addon glyph catalogs, versions, and digests |
| `/ans glyph mappings` | Op `2` | **1.20.1 Forge only** | Lists active `ans_iron_glyphs` mapping file winners and policy lists |
| `/ans glyph press <pos>` | Op `2` | **1.20.1 Forge only** | Inspects internal state, buffered Source, and active job of the Glyph Press at block `<pos>` |
| `/ans glyph sessions <player>` | Op `2` | **1.21.1 NeoForge only** | Lists active imported-glyph casting sessions for `<player>` |
