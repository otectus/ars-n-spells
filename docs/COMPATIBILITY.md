# Compatibility & 1.21.1 Port

Ars 'n' Spells maintains active releases on **Minecraft 1.20.1 (Forge)** and **Minecraft 1.21.1 (NeoForge)**. Both editions implement the core mana bridge, Spell Loom, cross-casting, combat scaling, and Glyph Press imported glyphs, while optional third-party ecosystem integrations reflect what each mod ships for that Minecraft version.

---

## Companion Mods & Tested Ecosystem

| Companion Mod | 1.20.1 Forge | 1.21.1 NeoForge | Integration Details |
| --- | --- | --- | --- |
| **Ars Nouveau** | **Required** (`4.12.7`) | **Required** (`5.13.1+`) | Core glyph, Spellbook, Source Jar, Enchanting Apparatus, and Ritual framework |
| **Iron's Spellbooks** | `3.15.0–3.x` (tested `3.15.0`, `3.16.2`, `3.16.3`, `3.16.4`) | `3.15.0–3.x` (tested `3.15.0`, `3.16.0`, `3.16.2`, `3.16.3`, `3.16.4`) | Full two-way mana, regen, scaling, Inscription Table binding, and 111-spell Glyph Press catalog (`[3.15.0, 4.0.0)` on both loaders; spells added in newer Iron's releases stay safely dormant on older builds). Mod starts cleanly without Iron's too! |
| **Curios API** | Bundled (`5.14.1`) | Bundled (`9.3.1`) | Mirrors attribute modifiers from mana rings/amulets/accessories into unified mana pools and applies `#ars_n_spells:curio_spell_discount` |
| **Ars Curio Spellbook (`ars_curio_spellbook`)** | Verified (`1.1.0`) on Singleplayer/Client & GameTests (dev side-guard) | Supported (`ars_spellbook` / `spell_book`) | Curios Ars spellbook slot discovery, Glyph Library bookmark & Personal display inside `CurioSpellBookScreen` (and Curios-backed `GuiSpellBook` on `1.21.1`), radial spell-bar hiding, Forge server cast fidelity (`SpellContext.casterTool` & immediate tier sync), and empty-main-hand `/ans` fallbacks. *(Upstream `arscuriospellbook-1.1.0.jar` `CurioBookSyncPacket` directly references `Screen` on Forge dedicated servers; dedicated GameTests use a dev-only side guard.)* |
| **Apotheosis / Apothic Curios** | Supported | Supported | Custom max-mana and mana-regen affixes & sockets mirror across both systems when `read_curio_attribute_modifiers = true` |
| **Ars Elemental** | Tested (`0.6.8.0`) | Tested (`0.7.10.1`) | Elemental foci, glyphs, and armor stats map cleanly across schools |
| **Ars Zero** | Tested (`2.0.2`, Forge `47.4.10+`) | Tested (`2.0.2`) | Ships built-in `ans_glyph_schools/ars_zero.json` mappings (`effect_conjure_blight` -> Eldritch) and `#ars_n_spells:cross_cast_blacklist` for phase-control staff glyphs |
| **Wind's Spellbooks** | Tested (`wind_spellbooks`) | Tested (`wind_spellbooks`) | Built-in optional catalog (`6` of `7` spells castable as imported glyphs including `Tornado`; `Iron Slash` stays safely dormant) |
| **Cataclysm: Spellbooks** | Tested | Tested | Built-in optional catalog (`58` supported / `9` restricted on `1.20.1`; `56` supported / `3` restricted on `1.21.1`) |
| **Iron's Spells 'n Spellbooks: Chronomancy** | *Not on 1.20.1 Forge* | Tested | Built-in optional catalog (`16` supported, `2` restricted) + `ChronomancyCompat` stasis & Rift Heart hooks |
| **Deeper and Darker: Spellbooks (`darkermagic`)** | GameTests with a dev-only side guard | Tested | Forge `1.4.0-1.20.1` fails in dedicated production because the add-on accesses a client armor renderer. NeoForge's optional catalog has four supported spells. |
| **Discerning The Eldritch** | *Not on 1.20.1 Forge* | Tested | Built-in optional catalog (`15` supported, `7` restricted) + `DiscerningEldritchCompat` resonance/harmony rules |
| **Magic From The East (`iss_magicfromtheeast`)** | Tested | Tested | Built-in optional catalog (`22` supported spells) |
| **GTBC's Geomancy Plus (`gtbcs_geomancy_plus`)** | Tested | Tested | Built-in optional catalog (`16` supported on `1.20.1`; `12` supported on `1.21.1`) |
| **Illage and Spell-age (`ias_spellbooks`)** | Tested | *Not on 1.21.1* | Built-in optional catalog (`11` supported spells) |
| **Alshanex's Familiars** | Tested (`v4.1.2`) | Tested (`v5.1`) | Built-in optional catalog (`8` supported, `6` restricted on `1.20.1`; `7` upstream-restricted familiar/tome spells enforced on `1.21.1`) |
| **Dark Doppelganger** | Tested | Tested | Built-in optional catalog (`2` supported spells) |
| **Dungeons And Combat x Iron's Spells (`dacxirons`)** | Tested (`1.5.4`) | *Not on 1.21.1* | Built-in optional catalog (`13` supported spells) |
| **Legendary Spellbooks (`legendary_spellbooks`)** | Tested (`0.4.1`) | Tested (`0.4.0`) | Built-in optional catalog (`29` supported, `1` restricted: `annihilation_geyser` requires `annihilators_protocol`) |
| **Hazen 'n Stuff (`hazennstuff`)** | Tested (`1.1.2` Watered Down Edition: equipment only, no spells) | Tested (`1.4.0.14`) | NeoForge: built-in optional catalog (`38` supported spells, 380 glyph IDs; Radiance, Shadow, Cosmic and Hydro schools). Both: gear feeds the pool and scaling through its attributes. See [Hazen 'n Stuff](HAZEN_N_STUFF.md) |
| **Too Many Glyphs** | Tested (`2.3.2`) | *Not on 1.21.1* | Glyph forms/effects map automatically into Iron's schools |
| **Ars Elemancy** | — | Tested (`[1.18.3,)`) | Compatible optional addon schools & glyphs on NeoForge 1.21.1 |
| **Ars Affinity** | *Not on 1.20.1 Forge* | Tested (`1.1.1`) | Coexists cleanly on NeoForge 1.21.1 |
| **Covenant of the Seven** | Optional (`2.2.6+`) | *Not on 1.21.1* | Adds Ring of Seven Virtues (Nature's Aura casting) & Blasphemy curio discounts |
| **Enigmatic Legacy + Blood Magic** | Optional | *Not on 1.21.1* | Ring of the Seven Curses triggers LP casting via Blood Magic Soul Network (`BLOOD_MAGIC_PRIORITY`) or player health |
| **JEI / EMI** | Tested (`JEI 15.49+`) | Tested (`JEI 19.44+`) | Displays custom Glyph Press conversion category with Source cost, duration, catalyst, and tier |

---

On Forge, Iron's 3.15.0 reports parse errors for `irons_spellbooks:expulsion_ring`, `irons_spellbooks:chests/citadel/citadel_tomes`, and `irons_spellbooks:chests/trial_chambers/additional_ominous_vault_loot`. The same three errors reproduced on an Ars and Iron's server with ANS removed. Iron's 3.16.4 is the recommended Forge verification pin. The supported minimum remains 3.15.0.

The `3.5.1` builds advance data integrity, workstation recovery, integration isolation, combat/mana numeric safety, and dual-loader parity checks across Forge `47.4.10` (declared `[47,)`, with tested Iron's Spellbooks jars requiring `47.4.0+`; `3.15.0` compile pin, verified `3.15.0`–`3.16.4`, protocol `14`) and NeoForge `21.1.248` (`[21.1.0,21.2)`; `3.16.3` compile pin, verified `3.15.0`–`3.16.4`, protocol `15`). Forge `3.15.0` upstream recipe/loot parse warnings (`expulsion_ring`, `citadel_tomes`, `additional_ominous_vault_loot`) and Deeper and Darker `1.4.0-1.20.1` dedicated-server `HumanoidModel` crashes remain upstream issues reproducible with ANS removed.

### One Mana Bar Compatibility (`#12`)

Ars 'n' Spells hooks `AbstractSpell.canBeCastedBy` using a MixinExtras `@WrapMethod` inside the non-required `ars_n_spells.compat.mixins.json` (`defaultRequire = 0`). Replacing earlier instruction-level injections avoids startup crashes when mods replace or wrap `canBeCastedBy` (the `3.2.1` crash path). However, mods that install a mutually exclusive mana-pool UI/cast-validation overhaul (such as One Mana Bar replacing Iron's mana display/validation assumptions) should not be combined expecting dual mana-bar control.

Bundled add-on adapters activate for the exact add-on versions recorded in `ars_n_spells/bundled_catalogs/index.json`. An unverified version retains dormant identities and logs the installed version and verified pins. Custom startup catalogs remain the way to opt in to a reviewed third-party adapter.

## Multiplayer, Sync & Safe Removal

- **Strict Protocol Enforcement:** Server and all connecting clients must run matching mod versions and matching glyph identities and adapter contracts (**Protocol `13`** on Forge `1.20.1`; **Protocol `15`** on NeoForge `1.21.1`). Mismatches are rejected on join with an explicit diagnostic message.
- **Live Server-to-Client Config Sync:** Changing `mana_unification_mode` (`/ans mode set`) or server config values automatically updates clients (Forge `SettingsSyncPacket`, NeoForge `SettingsSyncPayload`), keeping client mana HUD bars, Spell Loom previews, and tooltips accurate without relogging.
- **Uninstalling Iron's Spellbooks:** Players retain any Ars items safely; use the **Spell Uninscription** ritual (`ars_n_spells:spell_uninscription`) to strip orphaned cross-cast tags cleanly without requiring Iron's installed. Check impact in-game beforehand with `/ans removal_report`.
- **Missing Glyph Identity Guard:** Every world records a ledger of registered imported Iron's glyph IDs (`ars_n_spells:glyph_identity_ledger.txt` + world record). Ars 'n' Spells automatically archives every activated optional catalog under `config/ars_n_spells/retained_glyph_catalogs/`, so removing an addon mod later leaves its glyph IDs registered as dormant instead of breaking worlds. Only if both an external catalog and its retained copy are removed so previously existing item IDs would vanish does the world **refuse to start** rather than deleting glyphs from saves. To intentionally override after an acknowledged removal, launch with JVM flag:
  ```text
  -Dars_n_spells.acceptMissingGlyphIdentities=true
  ```
  *(To keep glyphs cleanly in saves as dormant without losing IDs, ship only ANS's retained catalog copy or keep the catalog installed and toggle availability via config/datapack policy.)*

---

## 1.21.1 NeoForge Port Notes

The companion **Minecraft 1.21.1 (NeoForge `21.1.248+`)** port is maintained alongside Forge 1.20.1 with clean platform adaptations:

1. **Item Data Components instead of NBT:** Cross-bound spell payloads use NeoForge `DataComponentType<CrossModSpellList>` (`ars_n_spells:cross_spells`) rather than raw `CompoundTag` NBT.
2. **Data Attachments instead of Capabilities:** Player Affinity and Progression persist across death via NeoForge `AttachmentTypes` (`copyOnDeath`); active cooldown timers reset cleanly on respawn.
3. **Detached Charged/Channeled Casts & Timing Augments:**
   - NeoForge 1.21.1 runs charged and channelled imported Iron's glyphs in an isolated detached casting session (tracking active sessions via `/ans glyph sessions [player]`).
   - Supports **Timing Augments**: `Extend Time` / `Duration Down` (up to `3` augments on channels) and `Accelerate` / `Decelerate` (up to `2` augments on charged/projectile forms).
   - `Amplify` bonus levels are capped at `min(2, liveMax - base)` on NeoForge `1.21.1` (whereas Forge `1.20.1` allows up to `liveMax - base`).
4. **8 Specialized Glyph Adapters:** Splits Forge's 5 adapters into `self`, `projectile`, `entity`, `position`, `block`, `teleport`, `summon`, and `channel` for cleaner 1.21.1 targeting.
5. **Glyph Press Relays & Item IDs:**
   - `GlyphPressBlockEntity` registers `CapabilityRegistry.SOURCE_CAPABILITY`, allowing Ars 1.21.1 Source Relays to push Source directly into the Press (whereas 1.20.1 relays must point at adjacent Source Jars).
   - Imported glyph item IDs are prefixed with `glyph_iron/` on NeoForge (`ars_n_spells:glyph_iron/<ns>/<path>/level_<n>`), while spell parts share `ars_n_spells:iron/<ns>/<path>/level_<n>`.
6. **Datapack & Config Path Changes:**
   - NeoForge checks `<world>/serverconfig/ars_n_spells-server.toml` first and falls back to `config/ars_n_spells-server.toml`.
   - `config_schema_version` sits at TOML root and `conversion_policy` sits under `[Cross-Cast Inscription]` (Covenant/LP/Aura sections are omitted).
   - Datapack folders follow Minecraft 1.21.1 singular naming (`recipe/`, `advancement/`, `loot_table/`, `tags/item/`, `tags/block/`), `pack_format = 34` (`48` supported for data), `neoforge:conditions`, and `#c:` common tags (`#c:gems/source`, `#c:planks/archwood`, `#c:logs/archwood`).
   - Mixins split into `ars_n_spells.mixins.json` (required) and `ars_n_spells.compat.mixins.json` (optional compatibility).
