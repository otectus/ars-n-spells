# Ars 'n' Spells

**Ars 'n' Spells** bridges [Ars Nouveau](https://www.curseforge.com/minecraft/mc-mods/ars-nouveau) and [Iron's Spells 'n Spellbooks](https://www.curseforge.com/minecraft/mc-mods/irons-spells-n-spellbooks) into one seamless magic experience. Unify your mana, share progression between spell systems, scale your power across both mods — and even weave Ars spells into real Iron's spellbooks, cast straight from Iron's native spell wheel. All fully configurable.

Works with **Minecraft 1.20.1** on **Forge**.

---

## Requirements

| Mod | Required? |
|-----|-----------|
| **Ars Nouveau** (4.12.7+) | Yes |
| **Iron's Spells 'n Spellbooks** (3.15.0 – 3.x) | No — falls back to native Ars behavior if absent. Tested against 3.15.0, 3.16.2, 3.16.3, and 3.16.4; the Glyph Press and Iron's glyphs need it. |
| **Ars Elemental** (0.6.8.0+) | No — glyphs resolve their schools from Ars metadata; filters resolve as generic and do not decide the spell's school. |
| **Ars Zero** (2.0.2+) | No — named effects resolve their schools from Ars metadata; control-flow glyphs resolve as generic and do not decide the spell's school. Requires Forge 47.4.10+. |
| **Covenant of the Seven** (Sanctified Legacy, 2.2.6+) | No — enables LP and aura ring systems; aura is sampled server-side to block casts correctly on dedicated servers. |
| **Blood Magic** | No — optional LP source for Ring of Seven Curses |
| **Apotheosis** + **Apothic Curios** | No — lets affix/socket mana stats on curios feed the unified pool |
| **Too Many Glyphs** | No — supported and covered by the automated test suite |
| **JEI** / **EMI** | No — internal proxy entries are hidden from both when present |

*(Curios is required by Ars Nouveau, so it is always present.)*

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

Conversion rates between the two mana systems are fully configurable, and cross-system mana **regen** is unit-converted properly (Iron's percentage regen vs Ars flat regen) so stacked regen gear never spirals out of control.

The mod automatically hides the redundant mana bar so your HUD stays clean.

**Changing the mode** (applied live, no restart): in singleplayer, open Mods → Ars 'n' Spells → Config and click the **Mana Mode** row to cycle it; server operators can run `/ans mode set <mode>`; or edit the config file directly. Confirm the active mode with `/ans mode`.

---

## Gear & Spell Integration

- **Gear perks cross over** — Ars armor bonuses apply to Iron's mana pool (and vice versa), depending on your active mode.
- **Curios & Apotheosis affixes** — Mana stats on worn curios (rings, amulets, belts) cross over too, including those rolled by **Apotheosis / Apothic Curios** affixes and sockets (and by Magical Jewelry, Jewelcraft, and similar). The read is generic — no hard Apotheosis dependency — and can be turned off with the `read_curio_attribute_modifiers` config. (Combat-only stats like crit or armor pierce are not mana/spell-power and are not bridged.)
- **Spell scaling** — Ars spell potency scales with Iron's spell power attributes using additive stacking (not multiplicative). Elemental bonuses are applied based on your first glyph. A configurable `spell_power_cap` (default 3.0) prevents extreme values.
- **Enchantments** — Mana-related enchantments from both mods are respected regardless of which pool is active.

---

## Resonance

When your mana is nearly full (above 95% by default), you gain a **Resonance bonus** that boosts spell damage. A reward for mana-efficient play. Configurable per mod, with adjustable strength, linger duration, and a damage cap.

---

## Source Jar Synergy

Standing near Ars Nouveau Source Jars passively boosts your mana regeneration. The bonus is configurable via `source_jar_synergy_multiplier` (default 5.0), with tunable scan interval and radius plus a dedicated off switch (`enable_source_jar_synergy`). The scan is position-cached for performance and never force-loads chunks.

---

## Cross-Mod Progression & Affinity

- **Progression sharing** — Casting Ars spells grants Iron's school progression, and vice versa.
- **Affinity tracking** — The mod tracks your spell school usage over time, with optional decay for unused schools.

---

## Cross-Spell Inscription

Cast spells from *either* mod using items from the *other* mod through a tablet-driven inscribe / uninscribe ritual flow. Both ritual tablets are crafted at the **Enchanting Apparatus** and are fully datapack-defined, so pack authors can retune ingredients without code.

### Spell Transcription — bind a foreign spell onto an item

1. **Craft the Spell Transcription tablet.** Reagent: a novice Ars Nouveau spellbook. Pedestals: any tiered Iron's spellbook, an archwood log, and a source gem block. Costs 2000 source.
2. **Set up the brazier.** Place the tablet on a Ritual Brazier and drop two items within ~3 blocks:
   - exactly one **source** — a filled Ars Nouveau spell parchment, focus, or spellbook, or an Iron's Spellbooks scroll
   - exactly one blank **target** item to receive the inscription
3. **Activate.** Strict disambiguation: more than one of either category, or any already-inscribed item in range, fails the ritual with a chat message that names the items it saw and the rule. Items that already carry an Ars Nouveau spell at root NBT are rejected as targets so right-click resolution stays unambiguous. On success the source is consumed, the target gains the cross-cast inscription, and a binding theme of enchantment-glyph particles + the enchantment-table sound marks the inscribe.
4. **Cast.** Right-click the target. Sneak-right-click cycles between multiple inscriptions on the same item.

Mana costs flow through the active unification mode and respect your configured conversion rates. In **Separate** mode, costs split between both pools according to your dual-cost percentages. Cross-cast spells pay an overhead set by `cross_cast_cost_multiplier` (default 1.25 = 25% extra) — applied symmetrically to both directions, once per cast, before mana deduction.

### Spell Uninscription — strip an inscription cleanly

If you change your mind, the **Spell Uninscription** ritual returns an inscribed item to a bit-identical fresh-blank state so it can be re-inscribed cleanly.

1. **Craft the Spell Uninscription tablet.** Reagent: a blank parchment. Pedestals: a water bucket, a source gem, and an archwood log. 500 source.
2. **Activate** with exactly one inscribed item in range and nothing else — sources or stray blanks fail the ritual rather than risk stripping the wrong stack.
3. The cross-cast NBT is removed cleanly (spells list, cycle index, and any empty residual tag), with an ash + smoke dissolution theme.

The uninscribe ritual works without Iron's Spellbooks loaded, so legacy inscribed items can still be cleaned up after Iron's is removed.

---

## The Spell Loom — Export Ars Spells into Iron's Spellbooks *(3.0.0)*

Design a spell with Ars Nouveau's tools, weave it onto a **real Iron's scroll** at the Spell Loom, bind it into a **real Iron's spellbook** — and cast it from **Iron's own native spell wheel**, right alongside your Iron's spells. The Ars spell rides as an Ars 'n' Spells sidecar on the real Iron item, so the book's own Iron's spells are never touched. This leg requires Iron's Spellbooks.

1. **Design** an Ars Nouveau spell with the normal tools.
2. **Get a Blank Scroll.** Craft `ars_n_spells:blank_scroll` from an Ars Nouveau blank parchment and a source gem, or find one in chest loot (stronghold, ancient city, woodland mansion, common dungeons, and a range of Iron's own structure chests — Iron's must be installed). A blank Iron's scroll works too.
3. **Weave.** Craft the **Spell Loom** (gold ingot, 2× lapis, a book, and 3× obsidian on a crafting table) and right-click it. Drop your Ars spell source (parchment, focus, or spellbook) and the Blank Scroll into the slots, then give your spell a **name**, set its **School** (below), optionally **Choose icon…** for the cosmetic icon and background, and press **Inscribe**. Out comes a real Iron's scroll carrying your spell. *(Ops can also use `/ans export_to_irons_scroll [school]` for a quick export with no name, background or icon.)*
4. **Bind — three equivalent routes.** As of 3.3.3, drop the carrier scroll and a spellbook into an **Iron's Inscription Table** and press Inscribe to bind directly, no ritual required. Or run the **Spellbook Binding** ritual (its apparatus tablet appears only when Iron's is installed — 2500 source): throw the scroll and an Iron's spellbook on the ground within **three blocks** of a brazier holding the tablet, then right-click the brazier with an **empty hand** to light it — nothing else may be lying in that radius. Or hold both and run `/ans bind_scroll_to_irons_book`. All three consume one scroll and append the spell with your chosen name, background, icon and school. A spell the book already holds with the same glyphs and the same school is refused as a duplicate, even with a different name, colour, background or icon; the same glyphs with a different school bind as a separate wheel entry.

   > ⚠️ **Not Ars Nouveau's own "Binding" ritual.** Ars ships a ritual named literally **Binding**, which makes Bound Scripts for familiars and ignores scrolls. You want **Spellbook Binding**.
5. **Cast.** Your Ars spell shows up as its **own entry in Iron's native spell-selection wheel**. Select it and right-click like any Iron's spell — it casts the real Ars spell through the full cross-cast pipeline (mana mode, cost multiplier, scaling, cooldowns). Up to **8** Ars spells per book, and your native Iron's spells cast exactly as before. Selecting a bound Ars entry in the table does not offer it back for extraction; use Spell Uninscription to remove one.

### Choosing a spell school *(3.3.7)*

The Loom's **School** button sets the school Ars 'n' Spells uses for the spell. The background under **Choose icon…** is only cosmetic.

- **Automatic (from glyphs)** is the default and works exactly as before: the glyphs decide the school or schools, and multi-school spells keep their usual scaling. Every scroll made before 3.3.7 is Automatic.
- **A chosen school** is the only school used for spell-power scaling, affinity, progression and the Blasphemy matching-school discounts. The glyph schools add nothing on top. The glyphs' effects, damage types and cooldown category never change.
- The picker lists every installed Iron's school with a spell-power attribute, addon schools included.

**To inscribe with a school:** press **School**, pick a school (or Automatic), press **Done**, then **Inscribe**. The tooltip shows, for example, `School: Ice (chosen)`.

**To change a finished scroll:** put it in the Loom's target slot, pick a school, and press **Apply**. Only the school changes, and nothing is consumed. Ops can use `/ans school set <school>|auto [entry]` on a held scroll or spellbook.

The school travels with the spell through export, copying, saving and all three binding routes. It applies to scroll casts and wheel casts, and a delayed effect or projectile keeps the school of the cast that launched it. The server validates every choice; refused requests move and consume nothing. If an addon school is removed, the spell falls back to Automatic.

Pack authors: gate the whole feature with `allow_ars_spells_in_irons_spellbooks`, cap spells per book with `max_ars_cross_spells_per_irons_spellbook`, or set `allow_spell_school_override = false` to allow only Automatic schools (spells that already carry a chosen school then cast as Automatic).

*(Generic inscribed items that aren't Iron's spellbooks still cast via right-click, with sneak-right-click to cycle.)*

---

## Iron's Glyphs & the Glyph Press *(3.4.0)*

Every Iron's player spell can now become a real **Ars Nouveau glyph**, one per level: *Firebolt I* through *Firebolt X*, 111 spells and 777 glyphs at Iron's default maximum levels. Learn a glyph the normal Ars way and add it to your spells like any other glyph.

- **The Glyph Press** makes them. Put a filled Iron's scroll, a blank glyph plate and Source gems in it, keep Source jars nearby, and press **Inscribe Glyph**. Nothing is consumed until the glyph is finished, and Cancel gives everything back.
- **Price by tier:** the glyph's Ars tier follows Iron's rarity for that level. Tier I costs 1 gem and 500 Source, tier II 2 gems and 1,500, tier III 4 gems and 3,000. Servers can retune it with datapacks.
- **Your form aims it:** Self casts on you, Touch on what you touch, Projectile where it lands, Underfoot below you. Caster-only spells such as Heal stay Self-only.
- **Amplify and Dampen** change the cast level within the spell's range.
- **Iron's own rules hold:** its mana cost joins your Ars spell's cost and is paid once, under your mana mode. Learning requirements and per-spell cooldowns apply, and charged and channelled spells charge in Iron's own slot.
- **Safe to remove:** without Iron's, or if the server disables a spell, glyphs go dormant instead of disappearing, and come back when restored.

JEI shows every conversion, and the worn notebook has a Glyph Press chapter.

**Also in 3.4.0:** Touch spells cast from exported scrolls, inscribed items and bound Iron's books now hit what you aim at exactly like a spell book. A miss no longer trains your school or starts a cooldown.

**New in 3.4.6:** Wearing an Iron's spellbook in the Curios slot no longer leaves its spell bar beside the Ars spell book, its Iron's glyph library or its radial menu. The new **Iron's spell bar over Ars books** option in **Personal display** (on by default) controls this; Iron's casting, wheel and the bar in the world are unchanged. **Hidden** now also hides imported glyphs in spell book editors that another mod replaces, and bound Ars spells keep their name and icon in Iron's wheel while you hold a second bound book. Client-only; protocol 11 unchanged.

**New in 3.4.5:** Hardens `/ans glyph inventory export` and `IronsSpellInventory` across modded Iron's addons; adds dedicated integration across supported Iron's addons (`Wind's Spellbooks`, `Cataclysm: Spellbooks`, `Deeper and Darker: Spellbooks`, `Magic From The East`, `GTBC's Geomancy Plus`, `Illage and Spell-age`, `Alshanex's Familiars`, and `Dark Doppelganger`); and bundles every official optional catalog (plus opt-in `irons_envelope_15` for Levels XI–XV via `config/ars_n_spells/bundled_catalogs.json`) directly into the single `ars_n_spells.jar` (auto-activated by addon presence, zero extra catalog jars required).

**New in 3.4.4:** reduces JEI startup overhead on both Forge 1.20.1 and NeoForge 1.21.1 by filtering internal `ars_cross_*` proxy spells upstream from Iron's Arcane Anvil JEI recipes (`MixinIronsArcaneAnvilRecipeMaker`, MixinExtras `@WrapOperation` gated on Iron's + JEI) and eliminating per-recipe list allocations in `IronsProxyRecipeHider`. Also expands and verifies Iron's Spellbooks `3.15.0`–`3.16.4` (`[3.15.0, 4.0.0)`) compatibility across both loaders (`3.15.0`, `3.16.2`, `3.16.3`, `3.16.4` on Forge 1.20.1; `3.15.0`, `3.16.0`, `3.16.2`, `3.16.3`, `3.16.4` on NeoForge 1.21.1).

**New in 3.4.3** (with the never-published 3.4.1 and 3.4.2): a Projectile spell with an imported Iron's glyph that misses no longer blocks that spell for a minute, and two projectiles of one spell give one effect and one payment. The Ars spellbook gets an **Iron's glyphs** bookmark that groups the levels you know under their original spell; choose **Individual levels** or **Hidden** under Mods → Ars 'n' Spells → Config → Personal display. Imported glyphs follow the server's Iron's settings (maximum level, school, learning), every spell reserves levels up to 10, and Iron's addon spells can be kept cleanly across modpacks. Imported glyphs cast with a Virtue Ring can no longer go off for free after the ring comes off, and Spell Uninscription works on bound books again.

Client and server both need matching protocol 11 versions: 3.4.6 for the current Forge 1.20.1 release (3.4.3–3.4.5 also connect).

---

## Unified Cooldowns

An optional system that groups similar spells across both mods into shared cooldown categories. Prevents spell spam by locking out related spells when one is cast. Disabled by default.

---

## Covenant of the Seven Integration

When **Covenant of the Seven** (Sanctified Legacy) is installed, two powerful ring systems unlock.

### Ring of Seven Curses — Life Point Casting

Wearing the Cursed Ring converts all mana costs into **Life Points (LP)**.

- **Blood Magic Priority** *(default)* — Draws LP from Blood Magic's Soul Network first, falls back to player health.
- **Blood Magic Only** — Soul Network only.
- **Health Only** — Always costs health (100 LP = 5 hearts).

If you run out of LP:
- **Safe Mode** *(default)* — Spell is cancelled, you take minor damage (you will never die from this).
- **Death Mode** — The spell casts... but it kills you.

LP costs scale with configurable base multipliers, per-tier scaling for Ars glyphs, and per-level plus rarity scaling for Iron's spells. The whole system has a master toggle (`enable_lp_system`) that every LP path honors — scrolls included.

### Ring of Seven Virtues — Aura Casting

Wearing the Virtue Ring converts your **Ars** mana costs into **Aura** — Covenant of the Seven's own regenerating resource, complete with its own HUD bar. Covenant owns the pool, regen, and persistence; Ars 'n' Spells simply maps the mana cost onto it, scaled by `ars_virtue_aura_multiplier`. Iron's spells under the ring are handled natively by Covenant. If you run dry, the spell simply fails.

**Ring Conflict:** Wearing both rings at the same time cancels both effects — you'll use normal mana instead, and receive a warning notification.

### Blasphemy Curios — School Discounts

Thirteen Blasphemy curio variants (Fire, Ice, Lightning, Holy, Ender, Blood, Evocation, Nature, Eldritch, Aqua, Geo, Wind, Dormant) each provide:

- **15% base mana discount** on all spells
- **+10% bonus** when the spell's school matches the curio's element (25% total)

Discounts stack multiplicatively with ring costs, and a matching Blasphemy also deeply discounts LP costs (`blasphemy_lp_discount`, default 85% off).

---

## Scroll Cost Enforcement

Iron's Spellbooks scrolls respect your resource costs. **This has only actually worked since 3.2.1** — in every earlier build the enforcement silently did nothing and scrolls cast for free.

| Mode | Behavior |
|------|----------|
| **Full** *(default)* | Scrolls consume mana and LP/aura like normal casting. |
| **LP Only** | Scrolls are mana-free, but LP is still consumed for Cursed Ring wearers. |
| **Free** | No resource cost for scrolls (LP from Cursed Ring still applies). |

---

## Configuration

Everything is configurable via the per-world server config `<world>/serverconfig/ars_n_spells-server.toml` (server-authoritative and auto-synced — on multiplayer the in-game config screen is read-only). Major options include:

- **Master toggles** for mana unification, resonance, cooldowns, progression, affinity, LP, and aura
- **Mana conversion rates**, dual-cost split percentages, and cross-system regen conversion
- **LP system** — source mode, death penalty, base/tier/rarity multipliers, minimum costs
- **Aura system** — master toggle and mana→aura cost multiplier (the pool itself belongs to Covenant)
- **Curio discounts** — base discount, matching-school bonus, Blasphemy LP discount
- **Curio attribute bridge** — `read_curio_attribute_modifiers` (default on): mirror Apotheosis/Apothic Curios affix & socket mana stats across the unified pool
- **Spell scaling** — power cap for Iron's attribute stacking
- **Source Jar synergy** — off switch, regen multiplier, scan interval and radius
- **Cross-casting** — cost multiplier, spellbook-binding toggle, and per-book spell cap
- **Scroll cost mode**
- **Debug mode** with end-to-end cross-cast tracing for troubleshooting

All options ship with balanced defaults — install and play, or fine-tune to your liking.

---

## Commands

| Command | Permission | Description |
|---------|------------|-------------|
| `/ans mode` | -- | Show current mana unification mode |
| `/ans mode set <mode>` | Op 2 | Switch the mana unification mode live (no restart) |
| `/ans mana getdefault` | -- | View the current default max mana |
| `/ans mana setdefault <value>` | Op 2 | Set the default max mana |
| `/ans info <player>` | Op 2 | Show mana, aura, resonance, and ring status |
| `/ans debug` | Op 2 | Toggle debug mode at runtime |
| `/ans aura` | -- | Show your own current aura |
| `/ans export_to_irons_scroll [school]` | Op 2 | Export the held Ars spell onto a real Iron's scroll — the **Spell Loom** is the survival route |
| `/ans school list` | -- | List the spell schools the server accepts |
| `/ans school show` | -- | Show the school of each Ars spell on the held item |
| `/ans school set <school>\|auto [entry]` | Op 2 | Change a held item's Ars spell school without rebuilding it |
| `/ans bind_scroll_to_irons_book` | Op 2 | Bind a held exported scroll into a held Iron's spellbook |
| `/ans diagnose` / `/ans inspect` | -- | In-game self-check and live mana/scaling/discount inspection |
| `/ans journal [view]` / `/ans schools` | -- | Print per-school affinity & progression in chat, or open the GUI Journal (`view`) |
| `/ans removal_report` | -- | Summarize impact of removing Iron's Spellbooks or Ars 'n' Spells |
| `/ans glyph inspect` | -- | What the Glyph Press would make of your held scroll, or what a held glyph does |
| `/ans glyph last` | -- | Show trace/status from your most recent imported Iron's glyph cast |
| `/ans glyph catalog\|coverage\|mappings` | Op 2 | Imported-glyph catalog, per-spell coverage and the datapack overrides in force |
| `/ans glyph press <pos>` | Op 2 | One Glyph Press's state and job |
| `/ans glyph report\|explain\|validate` | Op 2 | Server catalog report, spell/level breakdown, and datapack validation |
| `/ans glyph inventory export` | Op 2 | Export loaded Iron's & addon spell inventory JSON |

---

## FAQ / Troubleshooting

**Q: Ars mana isn't changing in ISS Primary mode.**
A: Make sure Iron's Spells 'n Spellbooks (3.15.0+) is installed. Check logs for mixin load failures.

**Q: I can't craft the Spell Transcription or Spellbook Binding tablet.**
A: Fixed in 3.0.1 — update the mod. The recipes accept any tiered Iron's spellbook.

**Q: My game crashes when I put an exported scroll in Iron's Inscription Table.**
A: Fixed in 3.1.0. Older scrolls are repaired automatically the first time the mod touches them. As of 3.3.3 the table also binds a valid carrier scroll directly into the spellbook you place alongside it — the Spellbook Binding ritual and `/ans bind_scroll_to_irons_book` still work too, all three are equivalent.

**Q: A spell in my wheel does nothing when I select it.**
A: If you unbound it earlier, that's a leftover ghost entry from a pre-3.1.0 version; bind anything to that book and it gets cleaned up. Otherwise check the log for `ars_cross_` warnings, which name the exact cause.

**Q: I see weird `ars_cross_1` scrolls in JEI/EMI.**
A: Fixed in 3.1.0 — those are internal plumbing and are now hidden from recipe viewers and the creative menu.

**Q: My Ars spells cost nothing while wearing the Ring of Seven Virtues.**
A: Fixed in 3.1.0. With `enable_virtue_aura_system` disabled, nothing was charging aura *or* mana. Normal mana is now used, as the setting describes.

**Q: An addon glyph is treated as the wrong element.**
A: Override it with a datapack — no mod update needed. See the *Spell schools* section of the README.

**Q: I see two mana bars.**
A: Verify your mana mode is set correctly. Check for overlay conflicts from other UI mods.

**Q: "Insufficient LP" even though I have enough hearts.**
A: Make sure `lp_source_mode` isn't set to `BLOOD_MAGIC_ONLY` without Blood Magic installed. The default (`BLOOD_MAGIC_PRIORITY`) falls back to health.

**Q: Scrolls are casting for free.**
A: Check that `scroll_cost_mode` is set to `full` (the default).

---

## License

GNU GPLv3
