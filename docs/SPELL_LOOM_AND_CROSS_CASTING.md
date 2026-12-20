# Spell Loom & Cross-Casting

Ars 'n' Spells lets you take any **Ars Nouveau** spell, customize its elemental school and appearance at the **Spell Loom**, and either cast it directly from a scroll/item or bind it permanently into an **Iron's Spellbooks spellbook**.

---

## The Spell Loom (`ars_n_spells:spell_loom`)

The **Spell Loom** is crafted unconditionally (even without Iron's Spellbooks installed) and acts as your primary workstation for inscribing, re-schooling, and reskinning Ars Nouveau spells.

### Slots & Hopper Automation

| Slot | Role | Automation Side | Rules |
| --- | --- | --- | --- |
| **Slot `0` (Top-Left)** | **Source** (Ars Spell Book, Spell Parchment, or Focus) | **Top** (`UP`) | Holds the Ars spell you want to read (`Inscribe` / `Convert`). Unused during `Apply`. |
| **Slot `1` (Bottom-Left)** | **Target** (Blank Scroll or Iron's Scroll) | **Horizontal sides** (`NORTH`, `SOUTH`, `EAST`, `WEST`) | Accepts `Blank Scroll` (`ars_n_spells:blank_scroll`) or `Iron's Scroll` (`irons_spellbooks:scroll` — blank, filled native for `Convert`, or an intact ANS carrier scroll for `Apply` / `Convert`). Arbitrary generic items are inscribed through the **Spell Transcription** ritual instead. Future schemas, undecodable containers, and mixed native+ANS scrolls are refused without mutation. |
| **Slot `2` (Right)** | **Output** | **Bottom** (`DOWN`) | Holds the finished `Ars Scroll`. Unsided pipe connections access both inputs and the output. |

### Actions: `Inscribe`, `Convert`, and `Apply`

![Spell Loom GUI displaying spell name field, source and catalyst slots, Inscribe button, and Convert button](/screenshots/docs/ars-n-spells/spell-loom-inscribe-screen.webp "Spell Loom interface for naming, schooling, and inscribing Ars Nouveau spells.")

- **Inscribe:** Reads the active spell from the **Source** slot and weaves it onto an uninscribed **Blank Scroll** or blank **Iron's Scroll** into the Output slot. Reusable sources (**Ars Spell Book**, **Caster Tome / Focus**) stay intact (`0` consumed), while consumable **Spell Parchment** sources consume `1` parchment per inscribed scroll.
- **Convert:** Explicitly overwrites an already-filled supported **Iron's Spellbooks Scroll** in the Target slot with a newly built carrier scroll for the selected Ars Nouveau spell. Schema, container readability, and blacklisted glyphs are validated before consuming or replacing anything.
- **Apply:** Updates **only the mechanical spell school** (`applySchoolChange`) on an already-inscribed intact **Carrier Scroll** sitting in the Target slot — leaving the spell, custom name, icon, background, native container, and stack size untouched, and consuming nothing. Custom name, icon, and background choices apply when running `Inscribe` or `Convert`.

> [!NOTE]
> Glyphs tagged in `#ars_n_spells:cross_cast_blacklist` (such as Ars Zero's phase-control glyphs: `temporal_context_form`, `anchor_effect`, `select_effect`, `sustain_effect`, `discard_effect`) cannot be exported through the Spell Loom or Spell Transcription because they require an Ars Spell Staff context to run.

### Choosing a Mechanical Spell School

The Loom's **School Picker** defaults to **Automatic**, resolving the school from your spell's glyphs and active datapacks. With `allow_spell_school_override = true` (default), you can override it to any supported Iron's school (`fire`, `ice`, `lightning`, `holy`, `ender`, `blood`, `evocation`, `nature`, `eldritch`, plus registered addon schools that declare a Spell Power attribute).

![Spell Icon Library modal browsing 274 elemental glyphs across 7 pages with Fire frame preview](/screenshots/docs/ars-n-spells/spell-icon-library-picker.webp "Built-in icon library lets players assign custom frames and symbols to woven spells.")

- **What changes:** Which Iron's Spell Power attribute scales the spell, which school receives Affinity & Progression credit, and whether school-matched curio discounts apply.
- **What never changes:** The actual Ars glyph effects, visuals, and elemental damage types stay identical.
- If a server disables `allow_spell_school_override = false`, custom choices stay stored safely on the item while casts fall back to **Automatic** until re-enabled.

### Customization & Local Presets

Inside the Spell Loom UI you can style each scroll cleanly before output:

![Spell Loom Details modal showing synchronized inventory preview and local cosmetic preset slots](/screenshots/docs/ars-n-spells/spell-loom-details-presets.webp "Local cosmetic presets save custom names and icons without altering server rules.")

- **Name:** Custom spell name up to **40 characters**.
- **Icons:** Browse and search **274** built-in spell icons.
- **Backgrounds:** Choose from **11** scroll backgrounds (`none`, `arcane`, `fire`, `ice`, `lightning`, `nature`, `holy`, `blood`, `ender`, `evocation`, `eldritch`).
- **5 Cosmetic Preset Slots:** Save and recall your favorite `(name / icon / background)` combinations locally to `config/ars_n_spells-loom-presets.json`.

---

## Binding Ars Spells into Iron's Spellbooks

Once you have an inscribed **Ars Scroll** (`ars_n_spells:transcribed_ars_scroll` or an inscribed Iron's scroll), you can bind it directly into any Iron's Spellbooks spellbook (`#ars_n_spells:irons_spell_books`) so it appears on **Iron's Spell Wheel**, works with quick-cast hotkeys, and benefits from Iron's staves/gear.

### Three Ways to Bind & Unbind

1. **Iron's Inscription Table *(Recommended)*:** Put your Iron's spellbook and inscribed Ars scroll into Iron's Inscription Table just like a normal Iron's scroll. You can also **unbind individual Ars spells** back out from the Inscription Table without wiping the rest of the book.
2. **Spellbook Binding Ritual (`ars_n_spells:spellbook_binding`):** Place a **Ritual Brazier**, use the Spellbook Binding tablet on it, drop one Iron's spellbook + one inscribed scroll within **3 blocks**, and right-click with an empty hand (~3 seconds).
3. **Operator Command:** Hold an Iron's spellbook in your main hand and an inscribed scroll in your offhand, then run `/ans bind_scroll_to_irons_book` (Op 2).

### Proxy Slots, Caps & Cooldowns

- **8-Slot Proxy Pool (`ars_cross_1` – `ars_cross_8`):** Each Iron's spellbook can hold up to **8** distinct cross-bound Ars spells alongside native Iron's spells. Servers can enforce a lower cap via `max_ars_cross_spells_per_irons_spellbook` (default `-1` = unlimited up to `8`) or disable binding via `allow_ars_spells_in_irons_spellbooks = false`.
- **Preserving `UniqueSpellBook` & Uninitialized Books (`3.4.8`):** When binding onto an uninitialized preset book (such as a `UniqueSpellBook` or fresh tiered Iron's `SpellBook`), Ars 'n' Spells initializes its preset container (`IPresetSpellContainer.initializeSpellContainer`) before calling `ISpellContainer.getOrCreate`, keeping innate preset spells and true slot capacity intact instead of collapsing to a generic 1-slot container.
- **Automatic Deduplication & Duplicate Safety:** Binding an Ars spell with the same glyph sequence and school into the same book won't consume a second proxy slot. If a legacy or edited book contains a duplicate proxy ID on the same slot, Iron's Inscription Table extraction (`IronsTableExtraction.preview`) refuses safely with `message.ars_n_spells.extract.duplicate` without modifying the book and directs you to **Spell Uninscription**.
- **Cooldowns:** Casting a bound Ars spell starts Iron's native cooldown (`inscribed_ars_default_cooldown_ticks`, default `40` ticks = `2 seconds` on fresh configs) on that proxy slot (`ars_cross_N`). Cooldown reduction gear reduces this timer, and the cooldown ring displays directly on Iron's Spell Wheel. Books sharing the same proxy slot share that slot's cooldown.

---

## Cross-Casting on Generic Items & Uninscription

To inscribe spells onto arbitrary compatible items (wands, swords, utility items) instead of scrolls, use the **Spell Transcription (`ars_n_spells:spell_transcription`)** ritual (the Spell Loom accepts scrolls only). Transcription stages changes on a working copy and verifies the written payload before publishing the result or consuming the source, refusing future/unsupported schemas and undecodable containers without mutating any stack.

### Using Inscribed Items

- **`Right-Click` item:** Casts the currently selected Ars spell through the cross-cast pipeline.
- **`Sneak + Right-Click` item:** Cycles to the next inscribed spell slot on multi-spell generic items.
- **Cast Cost Overhead (`cross_cast_cost_multiplier`):** Casting from a non-scroll inscribed item multiplies base mana cost by `1.25` by default (`0.5–5.0`). Rate-limited cleanly (`network_request_rate_per_second = 10`, burst `4`).
- **Scroll Cost Mode (`scroll_cost_mode`):** Casting Iron's scrolls directly supports `"full"` (default — normal mana cost), `"free"` (no mana cost), or `"lp_only"` (mana-free, 1.20.1 Forge Cursed Ring LP still applies).

### Removing Inscribed Spells

Drop a single inscribed item (with **no** blank items or spell sources within 3 blocks) near a Ritual Brazier holding **Spell Uninscription (`ars_n_spells:spell_uninscription`)** and ignite it:

- **Hardened Atomic Cleanup (`3.4.8` / `3.5.0`):** Routed through `IronsBookBindingUtil.removeAllArsEntries`, Uninscription operates on a working copy with **zero partial edits** — stripping all Ars 'n' Spells cross-cast payloads (`arsnspells:cross_spells` / `ars_n_spells:cross_spells`) and every matching `ars_cross_*` Iron's proxy slot (including duplicate or orphaned ANS proxy entries) and only the capacity explicitly tracked as added by ANS (`ANS_ADDED_CAPACITY`), so post-bind Arcane Anvil capacity upgrades survive unbinding. Changes commit only when every verification check succeeds.
- **Safe:** Keeps native Iron's spells, custom item names, and enchantments intact, and works even if Iron's Spellbooks has been uninstalled.
- **Lang-Keyed Safety Refusals:** Rather than silently stripping native spells or corrupting unknown formats, the ritual refuses cleanly without modifying any item when encountering:
  - `error.no_inscribed_only_sources` — dropped native spell container(s) carrying no ANS cross-cast inscription
  - `error.no_inscribed_only_blanks` — dropped blank target item(s) carrying no ANS inscription
  - `error.future_format` — an item inscribed by a newer ANS schema version than your installed build supports
  - `error.unreadable_data` — corrupt or undecodable ANS cross-spell payload data
  - `error.locked_proxy` — a locked `ars_cross_*` wheel slot that cannot be removed (`!canRemove()`)

---

## Mana Rituals

Both mana rituals require **Iron's Spellbooks** loaded (see [Items, Recipes & Advancements](ITEMS_AND_RECIPES.md) for Enchanting Apparatus recipes):

| Ritual Tablet | Effect & Behavior | Config Keys |
| --- | --- | --- |
| **Mana Infusion** (`ars_n_spells:mana_infusion`) | One-shot ritual (~3 s burn): restores **`500`** mana immediately to the activating player (or nearest player within `16` blocks) | `ritual_mana_infusion_amount` (`1.0–10000.0`, default `500.0`) |
| **Mana Well** (`ars_n_spells:mana_well`) | Continuous aura ritual: regenerates **`2.0` mana per tick** (`40 mana/s`) for all players within **`8` blocks** of the active Ritual Brazier | `mana_well_range` (`1–64`, default `8`) · `mana_well_regen_rate` (`0.1–100.0`, default `2.0`) |
