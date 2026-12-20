# Glyph Press & Iron's Glyphs

With **Iron's Spellbooks** installed, Ars 'n' Spells lets you convert filled Iron's scrolls at the **Glyph Press** into permanent, learnable **Ars Nouveau glyphs** — one per spell level (for example, *Firebolt I* through *Firebolt X*).

Once learned, an imported Iron's glyph works inside any Ars spellbook right beside native Ars forms, augments, and effects.

---

## The Glyph Press (`ars_n_spells:glyph_press`)

Craft the **Glyph Press** (requires Iron's Spellbooks loaded) and place it near filled **Ars Nouveau Source Jars** (default search radius `4` blocks, configurable `1–8`).

### Slots & Hopper Automation

| Slot | Contents | Max Stack | Hopper Side |
| --- | --- | --- | --- |
| **Slot `0` (Cradle)** | Filled Iron's Scroll (never Iron's `none` placeholder) | `1` | **Top** (`UP`) |
| **Slot `1` (Plate)** | **Blank Glyph Plate** (`ars_n_spells:blank_glyph_plate`) | `64` | **Horizontal sides** (`NORTH`, `SOUTH`, `EAST`, `WEST`) |
| **Slot `2` (Catalyst)** | **Source Gems** (`#ars_n_spells:glyph_press_catalysts`, or custom catalyst from datapack) | `64` | **Horizontal sides** (`NORTH`, `SOUTH`, `EAST`, `WEST`) |
| **Slot `3` (Output)** | Completed Iron's Glyph item | `64` | **Bottom** (`DOWN`) |

- **Safe commitment (Cancel vs. Break):** Nothing (scroll, plate, catalyst, or Source) is consumed when starting a job or while engraving.
  - **Cancel** (or cancelling via a disabling config/datapack change) unlocks all input slots and **returns all reserved Source to the Press's internal buffer** (keeping any overcapacity buffer intact until used).
  - **Breaking / Explosions** drop all input and output stacks once (`dropContents`), while **buffered and reserved Source stored in the block entity dissipates** when the Press is broken.
- **Waiting job recheck (`3.4.7`) & request generation (`3.5.0`):** Jobs waiting for Source or authoritative Iron's server configuration automatically re-verify their effective recipe terms whenever mappings, datapacks, or server config change (and invalidate open viewer plans when the player learns a glyph). A persisted `job_generation` token ensures delayed Cancel/Start requests from an earlier job cannot cancel or overwrite a newer job (`B2`), unknown action payloads do nothing, and completion verifies full stack/component compatibility and stack limits (`B3`).
- **Player-started jobs & synchronized 40-slot menu (`3.5.0`):** Hoppers and pipes can load ingredients and extract finished glyphs, while a player manually clicks **Inscribe Glyph** in the Press UI. Both Forge `1.20.1` and NeoForge `1.21.1` construct all `4` Press slots plus `36` player slots unconditionally on client and server, synchronize slot-locking and cradle stack limit `1`, and reject operations against a detached block entity (`B1`).
- **Source capacity & relays:**
  - Default internal Source buffer: `4,000` (`glyph_press_source_capacity`). While idle, the Press never scans for jars; while working, it pulls Source every `20` ticks (`glyph_press_source_scan_interval_ticks`) and credits only confirmed transfers from finite Source providers (`Integer.MAX_VALUE`-overflow safe).
  - **1.20.1 Forge note:** Ars Nouveau 4.12.7 Source Relays bind only to `AbstractSourceMachine` tiles, so point relays at Source Jars placed next to your Glyph Press rather than directly at the Press.
  - **1.21.1 NeoForge note:** `GlyphPressBlockEntity` exposes `CapabilityRegistry.SOURCE_CAPABILITY`, so relays can push directly into the Press as well as into nearby jars.

### Conversion Tiers, Learning Gate & Refusals

Each spell level's **Ars Glyph Tier** (Tier `1`, `2`, or `3`) matches Iron's rarity for that level unless overridden by a datapack:

| Press Tier | Default Catalyst (`#ars_n_spells:glyph_press_catalysts`) | Default Source Cost | Default Duration |
| --- | --- | --- | --- |
| **Tier I** | `1 ×` Source Gem | `500` Source | `100` ticks (`5 s`) |
| **Tier II** | `2 ×` Source Gem | `1,500` Source | `140` ticks (`7 s`) |
| **Tier III** | `4 ×` Source Gem | `3,000` Source | `200` ticks (`10 s`) |

Common refusal reasons shown directly inside the Press GUI:
- **Needs learning first:** Eldritch / Ancient spells that Iron's marks `requires_learning = true` must be learned inside Iron's Spellbooks before that character can press or use that spell's glyph.
- **Disabled / unsupported / policy denied:** Either `enable_glyph_press = false`, `enable_iron_glyphs = false`, Iron's own server config disabled that spell, or a server datapack policy denied the spell/school (check `/ans glyph explain <spell> [level]` as an operator).
- **Not enough Source or capacity too small:** Add filled Source Jars nearby or raise `glyph_press_source_capacity` if a datapack sets a cost higher than `4,000`.
- **JEI recipe viewer (`3.4.8` parity):** Install **JEI** (`Just Enough Items`) to browse every enabled Glyph Press conversion with its Source cost, catalyst count, duration, and tier directly in-game. Both Forge `1.20.1` and NeoForge `1.21.1` respect `enable_glyph_press` and `enable_iron_glyphs` and automatically refresh JEI's Glyph Press recipe cache on server config reload.
- **Creative tab & Search parity (`3.4.8` NeoForge):** Active imported Iron's glyphs remain visible in Ars Nouveau's glyph tab and creative Search whenever Iron's Spellbooks is loaded, while dormant reserved levels above Iron's default max (or when Iron's is absent) are hidden from both display and Search.

---

## Casting Imported Iron's Glyphs

Right-click a finished glyph item to learn it like any Ars Nouveau glyph. Every imported glyph casts its real underlying Iron's Spellbooks spell through Ars Nouveau's form, targeting, cooldown, and resource rules:

### Glyphs, Levels & Augments

- **Fixed spell level per glyph:** *Firebolt I* casts level 1 *Firebolt*; *Firebolt V* casts level 5 *Firebolt*. Higher-level glyphs cost a higher Ars glyph tier, Press Source, and cast price.
- **Ars Augmentation (`Amplify` / `Dampen` / Timing):**
  - **`Amplify` / `Dampen`:** Raises or lowers the effective Iron's cast level dynamically! On **1.20.1 Forge**, `Amplify` can reach up to Iron's live max level for that spell (`liveMax - base`); on **1.21.1 NeoForge**, `Amplify` bonus levels are capped at `min(2, liveMax - base)` per spell balance rules (`Dampen` floors cleanly at level `1`).
  - **Timing augments *(1.21.1 NeoForge)*:** `Extend Time` / `Duration Down` scale channel durations (up to 3 augments), and `Accelerate` / `Decelerate` adjust cast time on charged/projectile forms (up to 2 augments).
- **Multi-hit, Split & Lingering Emissions:**
  - If you combine an Iron's glyph with `Split`, `Pierce`, `Linger`, or `Repeat`, **each emission pays its own cast price** and counts toward the per-cast emission cap (`max_foreign_emissions_per_cast`, default `16`, hard cap `64`). Once the budget runs out, remaining emissions do nothing.
  - Up to `max_imported_effects_per_spell` (`4` default, ceiling `8`) imported Iron's glyphs may be placed in one Ars spell.
- **Projectiles & Delayed Casts:**
  - Missing with a `Projectile` spell containing an imported Iron's glyph **does not** lock Iron's cooldown or charge extra cooldowns (`3.4.3+`); Iron's cooldown and payment are evaluated cleanly where/when the glyph resolves.
  - Up to `max_active_glyph_sessions_per_player` (`8` default, ceiling `32`) in-flight/channelled sessions may run concurrently per player.
  - Fake players (e.g., automated Ars Turrets or Deployers) are blocked from triggering imported Iron's glyphs to protect player-bound cooldown, learning, and LP/Aura rules.
- **Charged & Channeled Spells:** Holding cast sustains channeled Iron's spells cleanly until released, duration expires, or mana/LP runs out (on **1.21.1 NeoForge**, charged/channeled glyphs run on an isolated detached casting session slot so they never clobber your active Iron's spellbook state).

### Dormant Glyphs (Never Lost on Config Change)

Every registered imported glyph spell-part ID (`ars_n_spells:iron/<namespace>/<path>/level_<n>`) and NeoForge `1.21.1` registered glyph item ID (`ars_n_spells:glyph_iron/<namespace>/<path>/level_<n>`) stays in your save even if an admin sets `enable_iron_glyphs = false`, lowers a max level, or adds a datapack deny rule:

- Existing learned glyphs and saved Ars spellbook recipes remain stored safely.
- Casting a spell containing a dormant glyph simply cancels cleanly with an explanation before consuming mana, cooldown, or reagents, and automatically starts working again if re-enabled.

---

## Ars Spellbook Display, Personal Filter & Favorites

Because importing every Iron's spell up to level 10 creates up to `1,110` registered glyphs (`777` unlocked at Iron's default max levels), Ars 'n' Spells adds a dedicated browser experience inside the Ars Nouveau Spellbook:

- **Dedicated Bookmark:** Open your Ars Spellbook (or **Ars Curio Spellbook** `CurioSpellBookScreen` / Curios-backed `GuiSpellBook`, supported since `3.5.0`) and select the **Iron's glyphs** bookmark tab to keep Ars and Iron's glyphs cleanly separated.
- **Personal Display Mode (`ars_n_spells-client.toml` -> `[spellbook].iron_glyph_display_mode`):** Configure in-game via **Mods -> Ars 'n' Spells -> Config -> Personal display**, or **Display settings…** inside the library (no restart or reconnect required; an open spellbook updates on the next tick):
  - **`grouped` *(Organized, Default)*:** Imported glyphs stay out of the ordinary glyph palette. The **Iron's glyphs** bookmark opens the library, which groups the learned levels of each Iron's spell into one row with a level chooser.
  - **`flat` *(Individual levels)*:** Every learned, currently available level (`*Firebolt I*`, `*Firebolt II*`, ...) appears in the ordinary palette like a standard Ars glyph.
  - **`hidden` *(Hidden)*:** Imported glyphs are kept out of the palette, and the bookmark, the library and the Scribe's Table import shortcuts are removed too. This also applies to spell book editors that another mod replaces ANS's library in (since 3.4.6); the other two modes leave such an editor's own palette as it is.
  - In every mode your learned glyphs, Iron's spell progression and saved spells are untouched: a glyph already in a saved spell stays visible in that spell's recipe so you can see exactly what it casts, and it still casts.
- **Iron's spell bar over Ars books (`[spellbook].hide_irons_spell_bar_in_ars_books`, default `true`, since 3.4.6; Curios radial support since `3.5.0`):** The display modes above govern only glyphs converted from Iron's spells. The spells of an Iron's spellbook you wear in the Curios spellbook slot are Iron's own spell bar, a HUD element Minecraft draws underneath every open screen, so before 3.4.6 they stayed visible beside the Ars spell book whatever mode you chose. This option hides only that bar, only while an Ars spell book editor (including `CurioSpellBookScreen`), its glyph library, its Personal display layer or its radial menu (held or worn in Curios) is open. Iron's spells, its spell wheel, its casting keys and the bar in the world are unchanged; Iron's own `spellBarDisplay` client setting (`Always` / `Contextual` / `Never`) still decides everywhere else. Toggle it with **Iron's spell bar over Ars books** in **Personal display**.
- **Favorites:** Client favorites are stored automatically in `config/ars_n_spells/glyph_browser.json`.

---

## Coverage & Adapter Families

Across tested Iron's Spellbooks `3.15.0–3.16.4` on both Forge `1.20.1` and NeoForge `1.21.1`:

- **111 Iron's spells** are mapped and supported out of the box (`777` default levels, `1,110` registered IDs reserving levels `1–10` per spell for servers that raise Iron's maximum spell levels).
- **`irons_spellbooks:none` (empty slot placeholder)** and **`ars_n_spells:ars_cross_*` (exported-spell proxies)** are explicitly excluded so they never recurse or appear as bogus glyphs.
- **1.20.1 Forge Adapters (`5`):** `ars_n_spells:caster` (self/aura/targeted instant & channels), `ars_n_spells:aimed` (ray/beam/targeted), `ars_n_spells:projectile`, `ars_n_spells:movement`, and `ars_n_spells:summon`.
- **1.21.1 NeoForge Adapters (`8`):** `self`, `projectile`, `entity`, `position`, `block`, `teleport`, `summon`, and `channel` (with explicit `target` routing).
- **Addon Spells & Levels XI–XV:** Supported Iron's addon mods (such as **Wind's Spellbooks**, **Cataclysm: Spellbooks**, **Chronomancy**, **Discerning The Eldritch**, **Darker Magic**, **Magic From The East**, **GTBC's Geomancy Plus**, **Illage and Spell-age**, **Alshanex's Familiars**, **Dark Doppelganger**, and **Hazen 'n Stuff** (`hazennstuff` on NeoForge `1.21.1`, see [Hazen 'n Stuff](HAZEN_N_STUFF.md))) are built directly into the single `ars_n_spells` jar and activate automatically when installed; extended **Levels XI–XV** (`irons_envelope_15`) and unlisted custom catalogs can be enabled via `config/ars_n_spells/bundled_catalogs.json` or `config/ars_n_spells/glyph_catalogs/`. See [Pack Authors & Datapacks](PACK_AUTHORS.md#built-in-optional--custom-addon-catalogs).
