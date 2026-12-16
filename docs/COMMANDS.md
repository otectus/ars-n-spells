# Commands

All Ars 'n' Spells commands sit under the single root literal **`/ans`**. Self-service inspection and diagnostic commands require **no operator permissions** (`Level 0`), configuration edits, spellbook binding helpers, and server-wide glyph reports require **Op Level 2** (or Singleplayer host), and world-migration & payment-recovery commands require **Op Level 4**.

---

## Player Self-Service & Journal Commands

| Command | Permission | Loader | Description |
| --- | --- | --- | --- |
| `/ans mode` | All (`0`) | Both | Prints the active `mana_unification_mode` |
| `/ans mana getdefault` | All (`0`) | Both | Prints the configured `default_max_mana` fallback |
| `/ans school list` | All (`0`) | Both | Lists all registered Iron's / addon school IDs usable for spell school overrides |
| `/ans school show` | All (`0`) | Both | Shows the resolved school and any explicit override on your held spell/scroll |
| `/ans diagnose` | All (`0`) | Both | Runs an in-game self-check covering active mods (including `ars_curio_spellbook`), mana mode, pools, and held/Curios spellbook carrier |
| `/ans inspect` | All (`0`) | Both | Prints your live Ars/Iron's mana pools, effective regen, scaling multipliers, resonance, curio discounts, and main-hand / Curios Ars spellbook summary |
| `/ans schools` | All (`0`) | Both | Prints your Affinity and Cross-Mod Progression cast counts & bonuses per school *(alias for `/ans journal`)* |
| `/ans journal` | All (`0`) | Both | Summarizes your school Affinity and Progression levels in chat |
| `/ans journal view` | All (`0`) | Both | Opens the graphical **Ars 'n' Spells Journal** screen showing your per-school Affinity & Progression breakdown |
| `/ans removal_report` | All (`0`) | Both | Summarizes what happens if Iron's Spellbooks or Ars 'n' Spells is removed from your save |
| `/ans glyph inspect` | All (`0`) | Both | Inspects the held (or, with empty main hand, equipped Curios Ars spellbook) Ars/Iron's item, imported Iron's glyph, or spell's cross-cast compatibility |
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
| `/ans export_to_irons_scroll [school]` | Op `2` | Both | Converts the Ars spell in your held (or, with empty main hand, equipped Curios) Ars spellbook into a filled cross-cast Iron's scroll (optionally setting `<school>`) |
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

---

## World Migration & Payment Recovery (Op Level 4)

| Command | Permission | Loader | Description |
| --- | --- | --- | --- |
| `/ans glyph_identities export` | Op `4` | Both | Exports `world-identities-*.json` into `<world>/data/ars_n_spells-catalog-bundle/` for migrating worlds with optional catalogs |
| `/ans glyph_identities preflight` | Op `4` | Both | Validates the loaded world's `ars_n_spells_glyph_identities` ledger against currently active/dormant registered glyph IDs without mutating the save |
| `/ans payment_recovery status [page <n> \| player <uuid> [page <n>]]` | Op `4` | Both | Lists all unresolved native/alternative obligations and quarantined records (`32` rows/page, filterable by player UUID) |
| `/ans payment_recovery acknowledge <attempt>` | Op `4` | Both | Audits and clears an eligible quarantined or unrecoverable obligation (`<attempt>` = UUID); refuses live retryable debts |

### World Migration & Recovery Boundaries

- **`/ans glyph_identities preflight` (Op `4`, no arguments):** Scans `ars_n_spells_glyph_identities` against `ImportedGlyphCatalog` and lists any spell ranges missing from startup registration before a world migration or addon removal. Does not modify world data; when starting a server with unretained missing identities, explicit override requires `-Dars_n_spells.acceptMissingGlyphIdentities=true`.
- **`/ans payment_recovery status` (Op `4`):** Supports `page <page>` (`1+`, `32` obligations per page) and `player <uuid> [page <page>]`. Reports quarantined journal entries (`QUARANTINED`), uncertain external movements (`UNKNOWN_MOVEMENT`), missing/unavailable providers (`PROVIDER_UNAVAILABLE`), and retryable pending credits (`AWAITING_RETRY`), covering all obligations past row `32`.
- **`/ans payment_recovery acknowledge <attempt>` (Op `4`, `<attempt>` = UUID):** Logs `[CastPayment] Operator ... reconciled ...` at `WARN` and persists the updated dual-slot checksummed journal (`<world>/data/ars_n_spells-payment-recovery.json`). Accepts quarantined records, entries with unknown/uncertain movements, alternative `LP`/`AURA` legs whose provider cannot credit while the player is online, and debts whose mod/provider was removed (e.g. `IRONS_MANA` after Iron's removal). Refuses retryable known debts whose provider is still installed.
- **Durability boundary:** Committed refunds and uncertain movements checkpoint atomically to the dual-slot checksummed recovery journal. Session-local alternative payment receipts (`LP`, `AURA`) quarantine across restarts rather than replaying blindly against a different provider. Pre-checkpoint in-flight reservations interrupted by an unclean JVM kill before checkpoint completion are outside the journal boundary and cannot be reconstructed automatically.
