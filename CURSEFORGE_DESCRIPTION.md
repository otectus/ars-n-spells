# Ars 'n' Spells

**Ars 'n' Spells** bridges [Ars Nouveau](https://www.curseforge.com/minecraft/mc-mods/ars-nouveau) and [Iron's Spells 'n Spellbooks](https://www.curseforge.com/minecraft/mc-mods/irons-spells-n-spellbooks) into one seamless magic experience. Unify your mana, share progression between spell systems, and scale your power across both mods — all fully configurable.

Works with **Minecraft 1.21.1** on **NeoForge**.

> **Version note (3.4.5, NeoForge 1.21.1).** This build matches the Forge 1.20.1 **3.4.5** release. Mana unification, cross-cast invocation, Ars spells in Iron's native spell wheel, the Spell Loom, the Glyph Press, built-in optional Iron's addon catalogs, rituals, cooldowns, progression, resonance and equipment scaling are all live. The **Covenant of the Seven** (Sanctified Legacy) integration — Ring of Seven Curses, Ring of Seven Virtues, Blasphemy curios, LP and aura systems — remains **removed**, because Covenant of the Seven has no NeoForge 1.21.1 build. Compile targets: Ars Nouveau 5.13.1.1400, Iron's Spells 1.21.1-3.16.3 (optional range `[1.21.1-3.15.0,1.21.1-4.0.0)`), NeoForge 21.1.248.

---

## What's new in 3.4.5

- **Hardened `/ans glyph inventory export` and `IronsSpellInventory`.** Per-spell error isolation and null-safe school/rarity/recast fallbacks across modded Iron's addons so one broken addon spell never aborts inventory export.
- **Single-jar built-in optional Iron's addon catalogs & `irons_envelope_15`.** Dedicated NeoForge 1.21.1 integration for `Wind's Spellbooks`, `Cataclysm: Spellbooks`, `Chronomancy`, `Darker Magic`, `Discerning The Eldritch`, `Magic From The East`, `GTBC's Geomancy Plus`, `Alshanex's Familiars v5.1`, and `Dark Doppelganger` (including `ChronomancyCompat`, `DiscerningEldritchCompat`, and `MixinClipContextGlyph`), bundled directly inside `ars_n_spells-3.4.5.jar` and auto-activated by addon presence (plus opt-in `irons_envelope_15` via `config/ars_n_spells/bundled_catalogs.json`) with zero extra catalog jars required. Network protocol remains version 13 (compatible with 3.4.3–3.4.4).

---

## What's new in 3.4.4

Full NeoForge 1.21.1 parity with Forge 3.4.4 (network protocol remains version 13, compatible with 3.4.3):

- **Expanded Iron's Spellbooks compatibility (`3.15.0` – `3.x`).** Lowered the optional Iron's Spellbooks dependency floor from `1.21.1-3.16.3` to `[1.21.1-3.15.0,1.21.1-4.0.0)` with compatibility shims for `3.15.0`–`3.15.4`, so modpacks pinned to `3.16.2` or earlier `3.15.x`/`3.16.x` builds load cleanly without version-mismatch errors. Verified against Iron's `1.21.1-3.15.0`, `3.16.0`, `3.16.2`, `3.16.3`, and `3.16.4`.
- **JEI Arcane Anvil startup optimization.** Excludes internal `ars_cross_*` proxy spells upstream before Iron's `ArcaneAnvilRecipeMaker` builds JEI recipes (`MixinIronsArcaneAnvilRecipeMaker`, MixinExtras `@WrapOperation` gated on Iron's + JEI) and removes per-recipe list allocations in `IronsProxyRecipeHider`.

---

## What's new in 3.4.3

3.4.3 also ships 3.4.1 and 3.4.2, which were never published. Client and server both need 3.4.3.

**Missed projectiles no longer lock the spell.** A Projectile spell with an imported Iron's glyph that hit nothing kept that Iron's spell blocked, and used up one of your active casts, until Ars removed the projectile, a minute by default. You can now cast it again at once. Iron's cooldown is checked where the glyph lands, so two projectiles give one effect and one payment, and the same glyph twice in one spell now runs twice.

**An Iron's glyphs bookmark in the Ars spellbook.** By default it groups the levels you know under their original spell, with search, school and book-tier filters and favorites. Choose **Individual levels** or **Hidden** under Mods → Ars 'n' Spells → Config → Personal display.

**Iron's server settings apply to imported glyphs.** Amplify can no longer take a cast past the server's maximum level, a spell moved to another school counts as that school, and Iron's learning rules and equipment level bonuses apply. Every spell reserves glyphs up to level 10, and Iron's addon spells are integrated cleanly with persistent world-safe identities.

**Fixes.** Spell Uninscription works on bound books again, native recasts are free again, and fake players can no longer cast imported glyphs. HYBRID honours Ars Mana Regen potions, and cross-system regeneration delivers the same mana per second in both directions.

---

## What's new in 3.4.0

**Touch spells on scrolls work.** An Ars spell with Touch on a Spell Loom scroll, an inscribed item or a bound Iron's spell book now strikes the block or creature you aim at, exactly as from an Ars spell book. If nothing is in reach, it costs nothing. Existing scrolls work without being remade.

**The Glyph Press.** This new workstation turns a filled Iron's scroll into a **learnable Ars glyph** for that spell at the scroll's level: a Firebolt III scroll becomes a Glyph of Firebolt III. Each glyph uses a Blank Glyph Plate, Source Gems, and Source from nearby Source Jars or a Source Relay. Learn the glyph by using it, then build it into your own Ars spells:

- **Self** for buffs;
- **Touch** or **Projectile** for creatures, blocks and places;
- **augments** such as Amplify or Accelerate change the level, the charge time or a channel's length.

The Iron's spell keeps its own cast time, cooldown, recasts and learning rules, and each imported effect is charged once in your mana mode. All 111 ordinary Iron's spells have glyphs. JEI shows every conversion. Client and server both need 3.4.0.

---

## What's new in 3.2.4

**If you were using the rituals and nothing was happening, they work now.** The Spellbook Binding, Spell Transcription, Spell Uninscription, and Mana Infusion rituals were completely broken since version 3.0.0 — you could light the brazier, but it would stay lit forever and never consume the items or produce a result. The rituals now complete properly after burning for about three seconds. Ritual tablets are consumed but not returned, matching how Ars Nouveau's own rituals work.

**Ritual feedback now follows you.** When a ritual completes, the success or failure message used to go to whichever player was closest to the brazier at that moment. If you stepped away while it was burning, you'd get no message at all. Rituals now remember who lit them and send the report to that player, no matter how far away they've wandered — or to the nearest player if the original lighter has logged off.

A third fix closes a loophole: the `/ans bind_scroll_to_irons_book` command now respects the `allow_ars_spells_in_irons_spellbooks=false` config option and says the feature is disabled immediately rather than asking you to provide items it will never accept.

On the server side, the Mana Well ritual no longer scans every entity section within its range on every tick; instead it walks the player list and checks each player's position. The potion regeneration bridge also switched from querying NeoForge's mod list on every call to using a cached answer, so both paths are significantly faster. No gameplay changes outside the ritual fixes above, and no config, packet, or save-format changes.

---

## What's new in 3.2.2

**If you have found strange "Ars Spell" scrolls in loot chests, this is the release that stops them.** Exploration chests, Mystery Scroll Pouches, magic-mob drops and wandering traders could hand you a spell scroll whose tooltip showed a raw line of code rather than a description, and which did nothing at all when used. Those were Ars 'n' Spells' internal proxy spells — the hidden slots that let an Ars Nouveau spell show up in Iron's spell wheel — and they are meaningless outside a spellbook that carries the matching spell.

Ars 'n' Spells does not modify any loot table and never has. Iron's Spellbooks picks a random spell from its own registry, and a spell is eligible unless it opts out. Ours opted out of the Scroll Forge but never out of loot, and because they are Common rarity they were among the *most* likely things to be rolled. They now opt out properly, so no new one can be generated.

A stray scroll already sitting in your world is not stuck there: right-click it once and it turns into a blank Iron's scroll. Unopened chests were never affected, since loot is decided when a chest is first opened. The eight missing spell descriptions have been added too, so nothing shows a raw translation key any more.

---

## What's new in 3.2.1

**If you run One Mana Bar, this is why your game would not start.** Ars 'n' Spells adjusted the mana value Iron's reads when it decides whether you can cast, and did it by targeting one specific instruction inside that check. One Mana Bar replaces that whole method, so the instruction was gone — and Mixin treats that as fatal rather than something to skip. The adjustment now attaches to the start and end of the method instead, which is allowed even when another mod has replaced it.

Also in this release: mixins targeting Iron's Spellbooks — an optional dependency — moved into a separate, non-required layer, so a future conflict there skips one piece with a warning instead of aborting startup for every mod in the chain. Plus fixes for uninscription leaving unusable entries in the spell wheel, the Spell Transcription ritual destroying stacked source scrolls, ARS_PRIMARY deleting mana above Iron's own ceiling, and three ritual tablets rendering with the wrong art.

---

## Requirements

| Mod | Required? |
|-----|-----------|
| **Minecraft (NeoForge)** 1.21.1 / 21.1.84+ | Yes |
| **Java 21** | Yes |
| **Ars Nouveau** 5.13+ (built against 5.13.1.1400) | Yes |
| **Iron's Spells 'n Spellbooks** 1.21.1-3.15.0 up to, not including, 4.0.0 (compiled against 3.16.3; tested against 3.15.0, 3.16.0, 3.16.2, 3.16.3, and 3.16.4) | No — falls back to native Ars behavior if absent |

The mod will not load on Forge or on Minecraft versions other than 1.21.1.

---

## Mana Unification

The core of Ars 'n' Spells: **five configurable modes** that control how the two mana pools interact.

| Mode | How it works |
|------|-------------|
| **ISS Primary** *(default)* | Iron's mana is the single source of truth. Ars reads and drains from Iron's pool. |
| **Ars Primary** | Ars mana is authoritative. Iron's spells drain from Ars mana. |
| **Hybrid** | Shared bidirectional pool. Choose which HUD bar to display. |
| **Separate** | Independent pools. Cross-mod casts split costs between both (configurable split). |
| **Disabled** | No integration — each mod uses its own pool. |

Conversion rates between the two mana systems are fully configurable.

The mod hides the redundant mana bar so your HUD stays clean.

---

## Gear & Spell Integration

- **Gear perks cross over** — Ars armor bonuses apply to Iron's mana pool (and vice versa), depending on your active mode.
- **Curios & curio attribute modifiers** — Mana stats on worn curios (including curio attributes from Apotheosis / mod affixes or sockets) cross over when `read_curio_attribute_modifiers` is enabled (default `true`), and worn curios in `#ars_n_spells:curio_spell_discount` grant configurable per-curio discounts (`virtue_ring_discount`, capped by `max_total_curio_discount`).
- **Spell scaling** — Ars spell potency scales with Iron's spell power attributes using additive stacking (not multiplicative). Elemental bonuses are applied based on your first glyph (or explicit chosen school). A configurable `spell_power_cap` (default 3.0) prevents extreme values.
- **Enchantments** — Mana-related enchantments from both mods are respected regardless of which pool is active.
- **Mana potions feed the unified pool** — in ISS Primary, Ars's `mana_regen` and `mana_boost` effects are mirrored onto Iron's mana-regen / max-mana attributes, so Ars mana potions raise the pool you actually cast from.

---

## Resonance

When your mana is nearly full (above 95% by default), you gain a **Resonance bonus** that boosts Iron's spell damage. A reward for mana-efficient play.

---

## Source Jar Synergy

Standing near Ars Nouveau Source Jars passively boosts Iron's mana regeneration. The bonus is configurable via `source_jar_synergy_multiplier` (default 5.0). The scan is position-cached for performance.

---

## Cross-Mod Progression & Affinity

- **Progression sharing** — Casting Ars spells grants Iron's school progression, and vice versa.
- **Affinity tracking** — The mod tracks your spell school usage over time, with optional decay for unused schools (`affinity_decay_interval_ticks`, default 1200 ticks).

Player state is stored in NeoForge entity attachments. Affinity and progression carry through death/respawn; cooldowns intentionally reset on respawn.

---

## Cross-Spell Inscription

Cast spells from *either* mod using items from the *other* mod through a tablet-driven inscribe / uninscribe ritual flow. Both ritual tablets are crafted at the **Enchanting Apparatus** and are fully datapack-defined, so pack authors can retune ingredients without code.

### Spell Transcription — bind a foreign spell onto an item

1. **Craft the Spell Transcription tablet.** Reagent: a novice Ars Nouveau spellbook. Pedestals: an Iron's Spellbooks spellbook, an archwood log, and a source gem block. Costs 2000 source. The recipe is gated on Iron's Spellbooks being installed.
2. **Set up the brazier.** Place the tablet on a Ritual Brazier and drop two items within ~3 blocks:
   - exactly one **source** — a filled Ars Nouveau spell parchment, focus, or spellbook, or an Iron's Spellbooks scroll
   - exactly one blank **target** item to receive the inscription
3. **Activate.** Strict disambiguation: more than one of either category, or any already-inscribed item in range, fails the ritual with a chat message that names the items it saw and the rule.
4. **Cast.** Right-click the target. Sneak-right-click cycles between multiple inscriptions on the same item.

Mana costs flow through the active unification mode and respect your configured conversion rates. In **Separate** mode, costs split between both pools according to your dual-cost percentages. Cross-cast spells pay an overhead set by `cross_cast_cost_multiplier` (default 1.25 = 25% extra) — applied symmetrically to both directions, once per cast, before mana deduction.

The inscription itself is stored as a vanilla **DataComponent** (`ars_n_spells:cross_spells`) on the item — moving forward on 1.21.1 we use the modern data model instead of root NBT.

### Spell Uninscription — strip an inscription cleanly

If you change your mind, the **Spell Uninscription** ritual returns an inscribed item to a bit-identical fresh-blank state so it can be re-inscribed cleanly.

1. **Craft the Spell Uninscription tablet.** Reagent: a blank parchment. Pedestals: a water bucket, a source gem, and an archwood log. 500 source.
2. **Activate** with exactly one inscribed item in range and nothing else — sources or stray blanks fail the ritual rather than risk stripping the wrong stack.
3. The cross-cast component is removed cleanly, with an ash + smoke dissolution theme.

The uninscribe ritual works without Iron's Spellbooks loaded, so legacy inscribed items can still be cleaned up after Iron's is removed.

### Spellbook Binding — bind an exported Ars spell into an Iron's spellbook *(3.0.0 / 3.3.3)*

Turn an Ars Nouveau spell into an entry in **Iron's native spell-selection wheel**:

1. **Craft the Spell Loom** (gold ingot, 2× lapis, book, 3× obsidian) and weave your Ars spell source onto a Blank Scroll (`ars_n_spells:blank_scroll`) or blank Iron's scroll, choosing a name, cosmetic icon/background, and **School** (`/ans export_to_irons_scroll [school]` is the op shortcut).
2. **Bind — three equivalent routes:**
   - **Iron's Inscription Table (3.3.3):** place the carrier scroll and target Iron's spellbook in an Inscription Table and press Inscribe — no ritual needed.
   - **Spellbook Binding ritual:** craft the tablet (novice Ars spellbook + tiered Iron's spellbook, Iron's scroll, source gem block, archwood log; 2500 source), drop the carrier scroll and spellbook within 3 blocks of the brazier, and light it with an empty hand. *(Note: do not confuse with Ars Nouveau's own "Binding" ritual.)*
   - **Command (Op 2):** hold both and run `/ans bind_scroll_to_irons_book`.
3. **Cast.** Your Ars spell joins Iron's native wheel cleanly alongside Iron's spells (up to 8 bound Ars entries per book; full mana/cooldown/scaling pipeline). Choosing a bound entry at the Inscription Table offers it back as a scroll cleanly; **Spell Uninscription** strips all ANS inscriptions from an item.

### Choosing a spell school *(3.3.7)*

The Spell Loom's **School** button sets the school Ars 'n' Spells uses for the spell. The background under **Choose icon…** is only cosmetic.

- **Automatic (from glyphs)** is the default and works exactly as before: the glyphs decide the school or schools, and multi-school spells keep their usual scaling. Every scroll made before 3.3.7 is Automatic.
- **A chosen school** is the only school used for spell-power scaling, affinity and progression. The glyph schools add nothing on top. The glyphs' effects, damage types and cooldown category never change.
- The picker lists every installed Iron's school with a spell-power attribute, addon schools included.

**To inscribe with a school:** at the Loom, press **School**, pick a school (or Automatic), press **Done**, then **Inscribe**. The tooltip shows, for example, `School: Ice (chosen)`.

**To change a finished scroll:** put it in the Loom's target slot, pick a school, and press **Apply**. Only the school changes, and nothing is consumed. Ops can use `/ans school set <school>|auto [entry]` on a held scroll or spellbook.

The school travels with the spell through export, copying, saving and every binding route. It applies to scroll casts and wheel casts, and a delayed effect or projectile keeps the school of the cast that launched it. Binding refuses a spell the book already holds with the same glyphs and school, even if its name, colour, background or icon differ; the same glyphs with a different school bind as a separate wheel entry. The server validates every choice, and refused requests move and consume nothing. If an addon school is removed, the spell falls back to Automatic. Server owners can set `allow_spell_school_override = false` to allow only Automatic; spells that already carry a chosen school then cast as Automatic.

---

## Iron's Glyphs & the Glyph Press *(3.4.0 – 3.4.5)*

Every ordinary Iron's Spellbooks spell — plus supported Iron's addons — can become a learnable **Ars Nouveau glyph**, one per level (*Firebolt I* through *Firebolt X*, up to 1,110 core reserved variants, or up to XV with `irons_envelope_15`):

- **The Glyph Press** converts a filled Iron's scroll + a Blank Glyph Plate + Source Gems + nearby Source into a learnable Ars glyph without consuming inputs until finished.
- **Augments & forms aim and scale it:** **Self**, **Touch**, or **Projectile**; **Amplify**/**Dampen** adjust level; **Accelerate**/**Decelerate** and **Extend Time**/**Duration Down** affect charges/channels while respecting Iron's cooldowns, learning rules, and single-charge mana billing.
- **Single-jar built-in addon support (3.4.5):** Official catalogs for `Wind's Spellbooks`, `Cataclysm: Spellbooks`, `Chronomancy`, `Darker Magic`, `Discerning The Eldritch`, `Magic From The East`, `GTBC's Geomancy Plus`, `Alshanex's Familiars v5.1`, `Dark Doppelganger`, and opt-in `irons_envelope_15` ship inside `ars_n_spells.jar` (auto-enabled by addon presence, safe dormancy when removed).

---

## Unified Cooldowns

An optional system that groups similar spells across both mods into shared cooldown categories (OFFENSIVE, DEFENSIVE, UTILITY, MOVEMENT). When enabled, cooldowns are **global per category by design** — an Ars OFFENSIVE cast and an Iron's OFFENSIVE cast intentionally collide on the same slot. Disabled by default.

---

## Configuration

An **in-game config screen** is available from the mod list (**Mods → Ars 'n' Spells → Config**) for the master toggles, the mana mode (click to cycle), and the gear/debug switches — Save/Reset apply in singleplayer; on a server, edit the `.toml` or use `/ans`. Everything is also configurable in the world's `serverconfig/ars_n_spells-server.toml` (`defaultconfigs/` for new worlds). Major options include:

- **Master toggles** for mana unification, resonance, cooldowns, progression, and affinity
- **Mana conversion rates** and dual-cost split percentages
- **Spell scaling** — power cap for Iron's attribute stacking
- **Source Jar synergy** — proximity regen multiplier
- **Affinity decay** — opt-in tick handler with configurable interval
- **Cross-cast** — overhead multiplier on cross-cast spell costs
- **Debug mode** for troubleshooting

All options ship with balanced defaults — install and play, or fine-tune to your liking.

---

## Commands

| Command | Permission | Description |
|---------|------------|-------------|
| `/ans mode` | — | Show current mana unification mode |
| `/ans mode set <mode>` | Op 2 (or SP host) | Live-switch mana unification mode (`iss_primary`, `ars_primary`, `hybrid`, `separate`, `disabled`) |
| `/ans mana getdefault` | — | View the current default max mana |
| `/ans mana setdefault <value>` | Op 2 | Set the default max mana |
| `/ans diagnose` | — | Run an in-game self-check of active mods, mana mode, pools, and issues |
| `/ans inspect` | — | Print your live Ars/Iron's mana pools, regen, scaling, and discounts |
| `/ans journal [view]` / `/ans schools` | — | Summarize or open the GUI Journal of per-school affinity & progression |
| `/ans removal_report` | — | Summarize the impact of removing Iron's Spellbooks or Ars 'n' Spells |
| `/ans school list` | — | List the spell schools the server accepts |
| `/ans school show` | — | Show the school of each Ars spell on the held item |
| `/ans school set <school>\|auto [entry]` | Op 2 | Change a held item's Ars spell school without rebuilding it |
| `/ans export_to_irons_scroll [school]` | Op 2 | Export the held Ars spell onto a real Iron's scroll |
| `/ans bind_scroll_to_irons_book` | Op 2 | Bind an offhand carrier scroll into a mainhand Iron's spellbook |
| `/ans glyph inspect` | — | Inspect a held imported glyph or imported glyphs in the held spell |
| `/ans glyph sessions [player]` | — (Op 2 for others) | List active in-flight / channelled imported-glyph sessions |
| `/ans glyph coverage` | Op 2 | Print imported-glyph catalog coverage and mapping status |
| `/ans glyph report\|explain\|validate` | Op 2 | Generate the server catalog report, explain one spell/level, or validate `ans_iron_glyphs` datapacks |
| `/ans glyph inventory export` | Op 2 | Export the loaded native & addon Iron's spell inventory to JSON |
| `/ans info <player>` | Op 2 | Show mana, resonance, and affinity for `<player>` |
| `/ans debug [combat]` | Op 2 | Toggle debug mode or print cross-mod combat scaling math |

---

## Features removed in the NeoForge 1.21.1 port

Because **Covenant of the Seven** (Sanctified Legacy) has no NeoForge 1.21.1 release, its coupled subsystems from Forge 1.20.1 are absent in this build:

- **Ring of Seven Curses (LP costs).** LP-based casting from Blood Magic Soul Network or player health.
- **Ring of Seven Virtues (Aura costs).** Covenant aura resource, HUD bar, and imported-glyph aura payment.
- **Covenant Blasphemy curios.** Per-element Covenant Blasphemy items (on NeoForge, generic curio discounts use `#ars_n_spells:curio_spell_discount` with `virtue_ring_discount` / `max_total_curio_discount`, and generic curio attribute modifiers remain live via `read_curio_attribute_modifiers`).
- **LP-only scroll mode (`lp_only`).** `scroll_cost_mode` (`full` and `free`) remains live for mana-based scroll billing; `lp_only` is inert and behaves as `free`.

If Covenant of the Seven ships a NeoForge 1.21.1 build, the Covenant adapter can be revisited.

---

## FAQ / Troubleshooting

**Q: Ars mana isn't changing in ISS Primary mode.**
A: Make sure Iron's Spells 'n Spellbooks (1.21.1-3.15.0+) is installed. Check logs for mixin load failures.

**Q: I see two mana bars.**
A: Verify your mana mode is set correctly, and check for overlay conflicts from other UI mods. Ars 'n' Spells hides the redundant bar per mode via NeoForge's `RenderGuiLayerEvent`; in `separate` and `disabled` modes both bars are shown by design.

**Q: Cross-casting an inscribed item does nothing.**
A: Cross-cast invocation is live — right-click an inscribed item to cast, sneak-right-click to cycle inscriptions. If nothing happens, confirm the item actually carries an inscription (re-run the Transcription ritual) and that the spell's mana cost can be paid from the active pool.

**Q: I found spell scrolls called "Ars Spell" in a loot chest, and their tooltip is a line of code.**
A: Fixed in 3.2.2. Those were internal proxy spells that should never have been eligible for loot. Update the mod and no new one can generate; right-click one you already have and it becomes a blank Iron's scroll.

**Q: The mod on Forge 1.20.1 supported Covenant of the Seven (LP / Aura) — where is it?**
A: Covenant of the Seven has not shipped on NeoForge 1.21.1. Stay on the Forge 1.20.1 `3.4.5` release if you require LP/Aura casting with Covenant of the Seven.

---

## License

GNU GPLv3
