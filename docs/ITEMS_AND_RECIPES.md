# Items, Recipes & Advancements

This reference documents every block, item, ritual tablet, crafting recipe, Enchanting Apparatus recipe, chest loot modifier, and advancement added by Ars 'n' Spells.

---

## Blocks & Items Overview

| Name | Registry ID | Availability | Purpose |
| --- | --- | --- | --- |
| **Spell Loom** | `ars_n_spells:spell_loom` | Always registered | Workstation for inscribing Ars spells onto scrolls/items, switching schools, and customizing names/icons/backgrounds |
| **Blank Scroll** | `ars_n_spells:blank_scroll` | Always registered | Carrier scroll crafted or looted in chests; receives Ars spells at the Spell Loom |
| **Transcribed Ars Scroll** | `ars_n_spells:transcribed_ars_scroll` | Always registered | Inscribed Ars scroll output (`Ars Scroll: <Spell Name>`), castable directly or bindable into an Iron's spellbook |
| **Glyph Press** | `ars_n_spells:glyph_press` | Block always registered; crafting recipe gated on `irons_spellbooks` | Converts filled Iron's scrolls into learnable Ars Nouveau glyphs using Source & catalysts |
| **Blank Glyph Plate** | `ars_n_spells:blank_glyph_plate` | Always registered | Stamped catalyst carrier consumed (`1` per conversion) inside the Glyph Press |
| **Imported Iron's Glyphs** | **Forge 1.20.1:** `ars_n_spells:iron/<ns>/<path>/level_<n>`<br>**NeoForge 1.21.1:** `ars_n_spells:glyph_iron/<ns>/<path>/level_<n>` | Catalog-registered when Iron's loaded (parts share `ars_n_spells:iron/<ns>/<path>/level_<n>`) | Learnable Ars glyph items created at the Glyph Press (`1,110` base IDs across 111 Iron's spells) |
| **Spell Uninscription** | `ars_n_spells:spell_uninscription` | Always registered | Ritual tablet removing cross-cast payloads and `ars_cross_*` slots cleanly |
| **Spell Transcription** | `ars_n_spells:spell_transcription` | Tablet gated by Iron's-optional ritual + Apparatus recipe | Ritual tablet stamping a spell onto 1 blank target item (`Ars` or `Iron's` source) |
| **Spellbook Binding** | `ars_n_spells:spellbook_binding` | Gated on `irons_spellbooks` | Ritual tablet binding an inscribed Ars scroll onto an Iron's spellbook |
| **Mana Infusion** | `ars_n_spells:mana_infusion` | Gated on `irons_spellbooks` | One-shot ritual tablet restoring instant mana (`500` default) to nearby caster |
| **Mana Well** | `ars_n_spells:mana_well` | Gated on `irons_spellbooks` | Continuous ritual tablet regenerating mana (`2.0/tick` default within `8` blocks) |

---

## Crafting Table Recipes

### Spell Loom (`ars_n_spells:spell_loom`)

**Type:** `minecraft:crafting_shaped` · **Output:** `1 × ars_n_spells:spell_loom`

```text
[           ] [Gold Ingot]  [           ]
[Lapis Laz. ] [   Book   ]  [Lapis Laz. ]
[ Obsidian  ] [ Obsidian ]  [ Obsidian  ]
```

### Glyph Press (`ars_n_spells:glyph_press`)

**Condition:** `irons_spellbooks` loaded (`forge:mod_loaded` / `neoforge:mod_loaded`) · **Type:** `minecraft:crafting_shaped` · **Output:** `1 × ars_n_spells:glyph_press`

```text
[  Gold Ingot  ] [ Source Gem ] [  Gold Ingot  ]
[Archwood Plank] [  Lectern   ] [Archwood Plank]
[   Obsidian   ] [  Obsidian  ] [   Obsidian   ]
```

*(Note: On 1.21.1 NeoForge, the center-top ingredient accepts `#c:gems/source` and the side planks accept `#c:planks/archwood`; on 1.20.1 Forge they use `ars_nouveau:source_gem` and `ars_nouveau:archwood_planks`.)*

### Blank Scroll (`ars_n_spells:blank_scroll`)

**Type:** `minecraft:crafting_shapeless` · **Output:** `1 × ars_n_spells:blank_scroll`

```text
[Blank Parchment (ars_nouveau:blank_parchment)] + [Source Gem (ars_nouveau:source_gem)]
```

### Blank Glyph Plate (`ars_n_spells:blank_glyph_plate`)

**Type:** `minecraft:crafting_shapeless` · **Output:** `2 × ars_n_spells:blank_glyph_plate`

```text
[Smooth Stone] + [Gold Nugget] + [Amethyst Shard]
```

---

## Enchanting Apparatus Ritual Tablet Recipes

All ritual tablets are crafted at Ars Nouveau's **Enchanting Apparatus** (`ars_nouveau:enchanting_apparatus`).

| Tablet | Gated on Iron's? | Center Reagent | Pedestal Items | Source Cost |
| --- | --- | --- | --- | --- |
| **Spell Uninscription** (`ars_n_spells:spell_uninscription`) | No | `ars_nouveau:blank_parchment` | `minecraft:water_bucket`, `ars_nouveau:source_gem`, Archwood Log (`#forge:logs/archwood` / `#c:logs/archwood`) | `500` |
| **Spell Transcription** (`ars_n_spells:spell_transcription`) | **Yes** | `ars_nouveau:novice_spell_book` | `#ars_n_spells:irons_spell_books`, Archwood Log (`#forge:logs/archwood` / `#c:logs/archwood`), `ars_nouveau:source_gem_block` | `2,000` |
| **Spellbook Binding** (`ars_n_spells:spellbook_binding`) | **Yes** | `ars_nouveau:novice_spell_book` | `#ars_n_spells:irons_spell_books`, `irons_spellbooks:scroll`, `ars_nouveau:source_gem_block`, Archwood Log (`#forge:logs/archwood` / `#c:logs/archwood`) | `2,500` |
| **Mana Infusion** (`ars_n_spells:mana_infusion`) | **Yes** | `ars_nouveau:blank_parchment` | `ars_nouveau:source_gem_block`, `ars_nouveau:source_gem`, `irons_spellbooks:arcane_essence`, Archwood Log (`#forge:logs/archwood` / `#c:logs/archwood`) | `1,500` |
| **Mana Well** (`ars_n_spells:mana_well`) | **Yes** | `ars_nouveau:blank_parchment` | `ars_nouveau:source_gem_block`, `irons_spellbooks:arcane_essence`, `minecraft:water_bucket`, Archwood Log (`#forge:logs/archwood` / `#c:logs/archwood`) | `2,000` |

> [!TIP]
> In-game documentation inside Ars Nouveau's **Worn Notebook**:
> - **1.20.1 Forge:** Includes `7` Patchouli entries (`binding`, `glyph_press`, `imported_glyphs`, `loom`, `rules`, `transcription`, `unbind`) under the **Ars 'n' Spells** category covering all five tablets, the workstations, and imported glyphs.
> - **1.21.1 NeoForge:** Registers **Glyph Press** and **Blank Glyph Plate** under **Crafting** (`3.4.7`, updated in `3.4.8` to note Source Gems and Archwood Planks alongside `#c:gems/source` and `#c:planks/archwood`), plus auto-generated glyph documentation pages for imported Iron's glyphs alongside the `7` Patchouli **Ars 'n' Spells** category entries.

---

## Chest Loot Modifiers (`Blank Scroll`)

When **Iron's Spellbooks** is installed, Ars 'n' Spells injects **Blank Scrolls** (`1` per roll) into vanilla and Iron's structure chests via Global Loot Modifiers (`ars_n_spells:blank_scroll`):

| Loot Modifier | Roll Chance | Eligible Structure Chests |
| --- | --- | --- |
| `blank_scroll_library` | **`15%`** | `minecraft:chests/stronghold_library` |
| `blank_scroll_treasure` | **`10%`** | `minecraft:chests/ancient_city`, `minecraft:chests/woodland_mansion` |
| `blank_scroll_irons` | **`6%`** | **26** Iron's Spellbooks chests (`battleground/*`, `catacombs/*`, `citadel/*`, `evoker_fort*`, `ice_spider_den/*`, `impaled_icebreaker/captain_quarters`, `mangrove_hut*`, `mountain_tower`, `priest_house`, `pyromancer_tower/*`) |
| `blank_scroll_common` | **`5%`** | `minecraft:chests/stronghold_corridor`, `stronghold_crossing`, `simple_dungeon`, `abandoned_mineshaft` |

---

## Advancements

Ars 'n' Spells includes **4 progression advancements** (`advancements/` on 1.20.1, `advancement/` on 1.21.1) plus **4 standard recipe-unlock advancements** (`blank_glyph_plate`, `blank_scroll`, `glyph_press`, `spell_loom`):

| Advancement ID | In-Game Title | Frame | How to Unlock |
| --- | --- | --- | --- |
| `ars_n_spells:craft_spell_loom` | **Warp and Weft** | Task | Obtain a `Spell Loom` (`ars_n_spells:spell_loom`) in your inventory |
| `ars_n_spells:transcribe_spell` | **Written in Starlight** | Task | Use the Spell Loom to inscribe an Ars spell onto a Blank Scroll or blank Iron's scroll |
| `ars_n_spells:bind_spell` | **A Foreign Chapter** | Goal | Bind an inscribed scroll into an Iron's spellbook (Inscription Table, Spellbook Binding ritual, or command) |
| `ars_n_spells:first_cross_cast` | **Two Schools, One Voice** | Challenge | Cast a spell across mods (an Ars Nouveau spell through Iron's Spellbooks, or an Iron's spell from an inscribed Ars 'n' Spells item) |
