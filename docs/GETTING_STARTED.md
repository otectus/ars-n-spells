# Ars 'n' Spells: Getting Started

**Ars 'n' Spells** turns **Ars Nouveau** and **Iron's Spellbooks** from two parallel magic mods into one cohesive caster toolkit:

- **One mana pool (configurable):** Use Iron's mana bar, Ars Nouveau's mana bar, a unified hybrid bar, separate pools with split costs, or turn mana unification off while keeping everything else.
- **Two-way spell crafting:**
  - **Ars Nouveau -> Iron's Spellbooks:** Use the **Spell Loom** to weave any Ars Nouveau spell onto a scroll (or bind up to 8 Ars spells directly into an Iron's spellbook), pick a mechanical school (Fire, Ice, Lightning, Blood, Ender, Evocation, Holy, Nature, Eldritch, etc.), and cast them from Iron's spell wheel or staves.
  - **Iron's Spellbooks -> Ars Nouveau:** Use the **Glyph Press** to turn Iron's Spellbooks scrolls into real learnable **Ars Nouveau glyphs** (*Firebolt I* through *Firebolt X*), ready to combine inside any Ars spellbook alongside native Ars forms and augments.
- **Two-way combat & progression:** Iron's elemental/generic Spell Power and Ars Nouveau's Spell Damage Bonus reinforce each other, casts build school **Affinity** and **Progression** bonuses, casting near full mana triggers **Resonance**, and nearby Ars Source Jars passively boost regeneration.

---

## Requirements & Supported Platforms

| Platform / Dependency | Side | Required? | Supported Versions & Notes |
| --- | --- | --- | --- |
| **Minecraft 1.20.1 + Forge** | Client & Server | Release target A | Built against Forge `47.4.10` (`[47,)`, Iron's Spellbooks jars require `47.4.0+`), Java 17, mod version `3.5.1`, network protocol `14` |
| **Minecraft 1.21.1 + NeoForge** | Client & Server | Release target B | Separate NeoForge build (`21.1.248`, `[21.1.0,21.2)`), Java 21, mod version `3.5.1`, network protocol `15` |
| **Ars Nouveau** | Client & Server | **Mandatory** | Forge 1.20.1: `[4.12.7,4.13)` · NeoForge 1.21.1: `[5.13,6.0)` (includes GeckoLib & Curios runtime dependencies) |
| **Iron's Spellbooks** | Client & Server | **Optional** (Core bridge) | Forge 1.20.1: `[1.20.1-3.15.0,1.20.1-4.0.0)` (tested on `3.15.0`, `3.16.2`, `3.16.3`, `3.16.4`) · NeoForge 1.21.1: `[1.21.1-3.15.0,1.21.1-4.0.0)` (tested on `3.15.0`, `3.16.0`, `3.16.2`, `3.16.3`, `3.16.4`). Without Iron's installed, the Spell Loom and cross-cast inscription onto items still work cleanly. |
| **JEI / EMI** | Client (mostly) | Optional | JEI `15.49+` (1.20.1) / `19.44+` (1.21.1) shows custom Glyph Press conversion recipes |
| **Covenant of the Seven / Enigmatic Legacy / Blood Magic** | Client & Server | Optional (**1.20.1 Forge only**) | Adds Cursed Ring LP casting, Blood Magic Soul Network integration, Virtue Ring aura casting, and Blasphemy discounts |
| **Ars Addons & Iron's Addons** | Client & Server | Optional | Built-in support for **Ars Elemental**, **Ars Zero**, **Too Many Glyphs** (1.20.1), **Ars Elemancy** (1.21.1), **Ars Affinity** (1.21.1), and **13 integrated Iron's Spellbooks addons**: **10** bundled glyph catalogs on Forge 1.20.1 (`alshanex_familiars`, `cataclysm_spellbooks`, `dacxirons`, `darkdoppelganger`, `darkermagic`, `gtbcs_geomancy_plus`, `ias_spellbooks`, `iss_magicfromtheeast`, `legendary_spellbooks`, `wind_spellbooks`) plus equipment-only **Hazen 'n Stuff** (`1.1.2` Watered Down Edition), and **11** bundled glyph catalogs on NeoForge 1.21.1 (same 8 core addons minus `ias_spellbooks`/`dacxirons`, plus `chronomancy`, `discerning_the_eldritch`, `hazennstuff` `1.4.0.14`, and `legendary_spellbooks` `0.4.0`) — plus opt-in `irons_envelope_15` on both |

> [!IMPORTANT]
> **Multiplayer installations:** Install the **exact same version** of Ars 'n' Spells (and any optional catalog overrides such as `config/ars_n_spells/bundled_catalogs.json` or custom JSONs under `config/ars_n_spells/glyph_catalogs/`) on both the server and every connecting client. Incompatible versions are rejected at login.

---

## Controls & In-Game UI

Ars 'n' Spells registers **zero custom keybinds**, relying directly on vanilla controls and each magic mod's native hotkeys:

| Action | Control / UI Location | Notes |
| --- | --- | --- |
| **Open Spell Loom / Glyph Press** | `Right-Click` block | Works from any side |
| **Cast an Ars spell bound onto a generic item** | `Right-Click` item | Uses Iron's-style cross-cast pipeline; scrolls and Iron's books still use their native casting controls |
| **Cycle spells on a multi-spell generic item** | `Sneak + Right-Click` item | Switches the active inscribed Ars spell slot |
| **Cast Ars spells bound in an Iron's spellbook** | Iron's Spell Wheel / Quick-Cast keys | Bound Ars spells appear as native entries on the Iron's spell wheel |
| **Activate an Ars 'n' Spells ritual** | `Right-Click` Ars Ritual Brazier with an empty main hand | After dropping/tossing the required ritual tablet onto the brazier |
| **Browse / hide imported Iron's glyphs** | Ars Spellbook -> **Iron's glyphs** bookmark | Change grouping (`Organized` / `Individual levels` / `Hidden`) in **Mods -> Ars 'n' Spells -> Config -> Personal display** (client-side); also works inside **Ars Curio Spellbook** (`CurioSpellBookScreen`) |
| **Hide a worn Iron's book's spell bar over the Ars book** | Automatic while an Ars spell book screen is open | Toggle **Iron's spell bar over Ars books** in **Personal display** (client-side, `3.4.6`; also covers Curios-equipped Ars spellbook radial menus in `3.5.0`) |
| **Inspect or export a Curios-worn Ars Spellbook** | `/ans inspect`, `/ans glyph inspect`, `/ans export_to_irons_scroll` | With an empty main hand, commands automatically fall back to your equipped Curios Ars Spellbook (`3.5.0`) |
| **Check your mana, schools & bonuses** | `/ans inspect` or `/ans journal view` | Opens a player diagnostic journal or prints a clean chat breakdown |

---

## Your First 10 Minutes

Follow either track below depending on which direction you want to explore first. You can also open the **Ars 'n' Spells** chapter inside Ars Nouveau's **Worn Notebook** in-game at any time.

### Track A: Weave Ars Nouveau Spells into Iron's Gear

![Spell Loom workstation block placed outdoors on grass with amethyst corner posts and gold filigree](/screenshots/docs/ars-n-spells/spell-loom-workstation-world.webp "The Spell Loom block weaves Ars Nouveau spells onto Iron's scrolls and spellbooks.")

1. **Craft a Spell Loom (`ars_n_spells:spell_loom`):** Combine `1 Gold Ingot`, `2 Lapis Lazuli`, `1 Book`, and `3 Obsidian` on a crafting table (see [Items, Recipes & Advancements](ITEMS_AND_RECIPES.md) for the exact grid).
2. **Prepare a Blank Scroll:** Find a **Blank Scroll (`ars_n_spells:blank_scroll`)** in dungeon/stronghold/Iron's structure chests, craft one from `Blank Parchment` + `Source Gem`, or grab an uninscribed **Iron's Scroll** (`irons_spellbooks:scroll`).
3. **Inscribe your Ars spell:**
   - Place your Ars Nouveau spellbook (with your chosen spell slot selected) in the top-left **Source** slot of the Spell Loom.
   - Place the Blank Scroll (or blank Iron's scroll) in the bottom **Target** slot.
   - Optionally pick a custom **School** (to determine which Iron's Spell Power attribute scales it), choose a custom name, icon, and scroll background, and click **Inscribe**.
4. **Cast or bind into an Iron's spellbook:**
   - Right-click the finished `Ars Scroll` directly, or place it alongside an Iron's spellbook in an **Iron's Inscription Table** to bind it permanently into your spell wheel.
   - Alternatively, craft the **Spellbook Binding (`ars_n_spells:spellbook_binding`)** ritual tablet on an Enchanting Apparatus and run it at a Ritual Brazier.

### Track B: Turn Iron's Spells into Ars Nouveau Glyphs

*Requires Iron's Spellbooks installed alongside Ars Nouveau.*

1. **Craft a Glyph Press (`ars_n_spells:glyph_press`):** Combine `2 Gold Ingots`, `1 Source Gem`, `2 Archwood Planks`, `1 Lectern`, and `3 Obsidian`. Place the Press within **4 blocks** of a filled **Source Jar** (configurable up to 8 blocks).
2. **Craft Blank Glyph Plates (`ars_n_spells:blank_glyph_plate`):** Combine `Smooth Stone` + `Gold Nugget` + `Amethyst Shard` anywhere in a crafting grid to get `2` Blank Glyph Plates.
3. **Press a filled Iron's scroll:**
   - Put a **filled Iron's Spellbooks Scroll** (for example, *Firebolt I* or *Teleport V*) in the top cradle slot. *(Note: Eldritch and Ancient spells marked by Iron's as requiring learning must be learned in Iron's first before you can press them.)*
   - Put a **Blank Glyph Plate** in the plate slot and the required **Source Gems** in the catalyst slot (Tier I takes `1` gem + `500` Source; Tier II takes `2` + `1,500`; Tier III takes `4` + `3,000`).
   - Click **Inscribe Glyph**. Nothing is consumed until the engraving bar completes (`5–10 seconds` by default).
4. **Learn and cast the glyph:** Right-click the finished glyph item to learn it like any native Ars Nouveau glyph, add it into a **Projectile**, **Touch**, or **Self** spell inside your Ars spellbook, and cast away!

---

## Next Steps

- Learn how the unified mana pool, Source Jars, and two-way damage multipliers work in [Mana, Scaling & Schools](MANA_AND_SCALING.md).
- Master hopper automation, presets, and multi-spell item binding in [Spell Loom & Cross-Casting](SPELL_LOOM_AND_CROSS_CASTING.md).
- Explore augment rules, channelled Iron's glyphs, and spellbook browser filtering in [Glyph Press & Iron's Glyphs](GLYPH_PRESS_AND_IRON_GLYPHS.md).
