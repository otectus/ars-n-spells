# FAQ & Troubleshooting

Quick answers for players, server owners, and pack makers, plus what to collect when reporting an issue.

---

## General & Mana Unification

### Why doesn't my Ars mana bar or Iron's mana bar show what I expect?
Check which mode your server is running with `/ans mode`.
- In **`iss_primary`** *(default)*, Iron's mana bar is the single pool for both mods.
- In **`ars_primary`**, Ars Nouveau's mana bar is the single pool.
- In **`hybrid`**, both mods draw from one shared bar (controlled by `hybrid_mana_bar = "irons"` or `"ars"`).
- On **1.20.1 Forge**, wearing a Covenant **Ring of the Seven Curses** or **Ring of Seven Virtues** while `hide_mana_bar_with_ring = true` intentionally hides mana bars because your casts consume LP or Nature's Aura instead.

### Why didn't changing `mana_unification_mode` take effect after editing the config?
Make sure you edited the server config in `<world>/serverconfig/ars_n_spells-server.toml` (not `config/` on Forge 1.20.1, unless NeoForge fallback is active and `<world>/serverconfig/` has no override), or run `/ans mode set <mode>` in-game as an operator. Ensure `enable_mana_unification = true`, since `false` forces `disabled` regardless of mode.

### Do I get double mana bonuses from learning *Firebolt I–X* as imported glyphs?
No — by default `iron_glyph_mana_bonus_policy = "per_spell"`, so all levels of one Iron's spell count together as a single learned spell toward Ars Nouveau's max-mana/regen passive bonus. Pack authors can switch this to `"native_per_variant"` if desired.

---

## Spell Loom & Cross-Casting

### Why won't my Ars spell export at the Spell Loom or Spell Transcription ritual?
- Check whether it contains any glyph tagged in `#ars_n_spells:cross_cast_blacklist` (by default, Ars Zero's phase-control glyphs: `temporal_context_form`, `anchor_effect`, `select_effect`, `sustain_effect`, `discard_effect`, which require an Ars Spell Staff context).
- Run `/ans glyph inspect` while holding the spell item to see the exact validation failure.
- Check whether `allow_ars_spells_in_irons_spellbooks = true` (required for Iron's book binding) and whether your book already hit all `8` proxy slots (`ars_cross_1..8`) or a lower server `max_ars_cross_spells_per_irons_spellbook` limit.

### How do I remove an Ars spell from an Iron's spellbook or item?
- **From an Iron's Spellbook:** Open Iron's **Inscription Table** and unbind individual entries, or run the **Spell Uninscription** ritual (`ars_n_spells:spell_uninscription`) to strip all cross-cast Ars spells from the item cleanly without affecting native Iron's spells.

---

## Glyph Press & Imported Iron's Glyphs

### My Glyph Press won't start or refuses a scroll! What's wrong?
Read the refusal banner inside the Press UI (or have an op run `/ans glyph explain <spell> [level]`):
- **"Must be learned first":** Ancient/Eldritch Iron's spells flagged `requires_learning = true` must be learned by your character inside Iron's Spellbooks before pressing or casting their glyph.
- **No Source:** Ensure a filled **Source Jar** sits within **`4` blocks** (`glyph_press_source_radius`). On **1.20.1 Forge**, Source Relays must feed an adjacent Source Jar rather than linking straight to the Press; on **1.21.1 NeoForge**, relays can feed either.
- **Blocked by server policy / config:** An admin set `enable_glyph_press = false`, `enable_iron_glyphs = false`, disabled the spell in Iron's config, or denied it via `ans_iron_glyphs` datapacks.
- **Not enough capacity:** If a pack raised `source_cost` above `4000`, raise `glyph_press_source_capacity` in `ars_n_spells-server.toml`.

### Why did my imported Iron's glyph turn "dormant"?
Your server either set `enable_iron_glyphs = false`, lowered the spell's max level, or added a datapack deny rule. Learned glyphs and spells inside spellbooks are **never deleted** — dormant glyphs simply refuse cleanly before taking mana or cooldowns and immediately reactivate when re-enabled.

### Does Ars 'n' Spells work with Ars Curio Spellbook (`ars_curio_spellbook`)?
Yes (since `3.5.0`):
- **Glyph Library & Display modes:** Opening the Curio spellbook screen exposes the **Iron's glyphs** bookmark and obeys **Organized**, **Individual levels**, and **Hidden**.
- **HUD visibility:** Opening the radial menu of a Curios-equipped Ars spellbook hides Iron's spell bar when `hide_irons_spell_bar_in_ars_books = true`.
- **Quick-casts & commands:** On `1.20.1` Forge, `CurioSpellbookActionPacket` casts restore `SpellContext.casterTool` to the worn Curios book (so holding another item in your main hand does not break casting context) and immediately reconcile shared-pool book tier and max mana. Commands (`/ans diagnose`, `/ans inspect`, `/ans glyph inspect`, `/ans export_to_irons_scroll`) fall back to the equipped Curios Ars spellbook when your main hand is empty.

### Why aren't all 1,110 imported glyphs cluttering my Ars Spellbook?
By default (`iron_glyph_display_mode = "grouped"`), Ars 'n' Spells collapses learned levels per spell into clean grouped rows under the **Iron's glyphs** bookmark tab. Open **Mods -> Ars 'n' Spells -> Config -> Personal display** to toggle between **Organized (`grouped`)**, **Individual levels (`flat`)**, or **Hidden (`hidden`)** at any time.

### I chose **Hidden**, but Iron's spells still show while my Ars spell book is open. Why?
**Hidden** governs glyphs converted from Iron's spells. If you wear an Iron's spellbook in the Curios spellbook slot, the row of spell icons near your hotbar is Iron's own **spell bar**, which lists that book's spells. Minecraft draws the HUD underneath every open screen, so before 3.4.6 the bar stayed on screen beside the Ars spell book, its glyph library and its radial menu in every display mode. Since 3.4.6 the client option **Iron's spell bar over Ars books** (`hide_irons_spell_bar_in_ars_books`, on by default) hides it while those screens are open; turn it off under **Personal display** to see the bar there again. It changes nothing about casting or Iron's wheel. To hide or fade the bar in the world as well, use Iron's own client setting `spellBarDisplay` (`Contextual` or `Never`) in `irons_spellbooks-client.toml`.

Glyphs already placed in a saved spell are deliberately still shown in that spell's recipe row (and its radial-menu icon) in every mode, so you can see exactly what the spell casts.

### Why does wearing both a Cursed Ring and a Virtue Ring stop special ring casting (1.20.1 Forge)?
Equipping both Enigmatic Legacy's Ring of the Seven Curses and Covenant of the Seven's Ring of Seven Virtues simultaneously cancels both ring override systems by design, returning casts to normal mana rules.

---

## Multiplayer, Startup & World Safety

### Why does my world refuse to load with a missing glyph identity error?
Ars 'n' Spells normally retains copies of activated optional addon catalogs under `config/ars_n_spells/retained_glyph_catalogs/` so removing an addon mod keeps its glyph IDs safely dormant. Only if an optional catalog (such as `irons_envelope_15` or a custom catalog in `config/ars_n_spells/glyph_catalogs/`) **and** its retained copy were both removed will Ars 'n' Spells halt world startup instead of letting Minecraft permanently delete those learned glyph items from player inventories and spellbooks. Re-enable the catalog in `config/ars_n_spells/bundled_catalogs.json` (or restore the catalog JSON under `config/ars_n_spells/glyph_catalogs/`), or if you intentionally removed it and accept item loss, launch once with:
```text
-Dars_n_spells.acceptMissingGlyphIdentities=true
```

### Multiplayer login fails with a network/protocol mismatch
Make sure client and server run the **same Ars 'n' Spells version** (`3.5.1` / protocol `14` on `1.20.1` Forge; `3.5.1` / protocol `15` on `1.21.1` NeoForge; `3.5.1` widened Forge `GlyphPressMenu` progress/duration sync slots to full 32-bit integers) and matching optional catalog settings (`config/ars_n_spells/bundled_catalogs.json` / `config/ars_n_spells/glyph_catalogs/`).

---

## Bug Report Checklist

Before filing an issue or asking in support, please gather:
1. **Minecraft version, loader, and exact mod versions** (`Ars 'n' Spells`, `Ars Nouveau`, `Iron's Spellbooks`, plus any addons).
2. **In-game diagnostic output:** Run `/ans diagnose`, `/ans inspect`, and (if relevant to imported glyphs) `/ans glyph report` + `/ans glyph validate` (as Op 2). On 1.20.1, also grab `/ans glyph last` right after reproducing a glyph issue.
3. **Debug logs:** Temporarily set `debug_mode = true` in `ars_n_spells-server.toml`, reproduce the issue once, and attach `logs/latest.log` along with `<world>/serverconfig/ars_n_spells-server.toml`.
