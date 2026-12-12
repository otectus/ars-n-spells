# Hazen 'n Stuff Integration

Ars 'n' Spells 3.4.7 integrates Hazen 'n Stuff (`hazennstuff`) on both loaders. It integrates what each loader's build of Hazen 'n Stuff contains, and the two builds are different mods:

| | Forge 1.20.1 | NeoForge 1.21.1 |
| --- | --- | --- |
| Hazen 'n Stuff build | "Watered Down Edition" `1.1.2`, the only Forge build | `1.4.0.14` |
| Spells | None | 38 Iron's spells, levels I–X |
| Schools | None (gear uses Iron's built-in schools) | Radiance, Shadow, Cosmic (HazentouveLib) and Hydro (Ace's Spell Utils), plus Iron's schools |
| Ars Nouveau compat of its own | None | +120 Ars max mana and +4 Ars mana regen on each armour piece |
| What ANS adds | Gear reaches the shared pool, spell power and glyph scaling through Iron's attributes | A built-in glyph catalog for every spell at every level, plus the above |

Install Hazen 'n Stuff and its own dependencies as usual. ANS needs no extra jar and no configuration.

## Versions and dependencies

| | Forge 1.20.1 | NeoForge 1.21.1 |
| --- | --- | --- |
| Hazen 'n Stuff | `1.1.2` (Modrinth `4opC9DbH`) | `1.4.0.14` (Modrinth `lM9aiPSW`) |
| Iron's Spells 'n Spellbooks | Tested with `1.20.1-3.16.3` | Tested with `1.21.1-3.16.4` |
| Required by Hazen 'n Stuff | GTBC SpellLib (tested `3.0.0-1.20.1`) and GeckoLib, although its `mods.toml` declares neither. The Forge changelog lists SpellLib as required. | HazentouveLib (tested `1.0.8`), Caelus (`7.0.1`), Soul Fire'd (`6.1.0`) with Cobweb (`1.4.0`) and Prometheus (`1.2.5`), Ace's Spell Utils (`1.2.7.5`), AzureLib (`3.2.10`) |
| GameTest profile | `-PwithIrons316RuntimeGameTests -PwithHazenNStuff` | `-PwithIronsRuntimeGameTests -PwithHazenNStuff` |

On NeoForge the catalog's adapters are verified for Hazen 'n Stuff `1.4.0.14` only (`verified_mod_versions` in `ars_n_spells/bundled_catalogs/hazennstuff.json`). With any other installed version, the 380 glyph IDs stay registered but dormant, and the log names the installed version and the verified pin. A pack can opt in to a version it has reviewed with a custom startup catalog ([Pack authors](PACK_AUTHORS.md#built-in-optional--custom-addon-catalogs)).

## NeoForge 1.21.1: spells as Ars glyphs

The built-in catalog `hazennstuff` activates when Hazen 'n Stuff is loaded. It registers 380 glyph IDs, `ars_n_spells:iron/hazennstuff/<spell>/level_<n>` for levels I–X of all 38 spells. Each spell's levels above its own maximum are registered but dormant, as for Iron's spells. Disable the catalog with `"disable": ["hazennstuff"]` in `config/ars_n_spells/bundled_catalogs.json`.

- **Adapters:** 24 projectile, 5 self, 4 channel, 2 teleport, 2 entity, 1 summon. No spell is restricted.
- **Levels and augments:** Amplify raises a glyph by up to two levels and never above the spell's maximum; Dampen lowers it, but not below the spell's minimum. A glyph's native level also passes through Iron's own `getLevelFor` once per cast, like a native cast.
- **Learning:** Soul Seekers keeps Hazen's `requires_learning`. The Glyph Press refuses it with "not learned" until the player has learned the spell in Iron's.
- **Scrolls:** The Press takes Hazen scrolls like Iron's scrolls. Fiery Dagger has `allow_crafting` and `allow_looting` off upstream, so survival players have no scroll source for it. Endraconic Meteor, Fiery Dagger, Golden Shower, Night's Edge Strike, Scorching Slash, Soul Seekers and Violent Regurgitation have `allow_looting` off.
- **Schools:** Radiance (`hazentouvelib:radiance`), Shadow (`hazentouvelib:shadow`), Cosmic (`hazentouvelib:cosmic`) and Hydro (`aces_spell_utils:hydro`) are read from the live registries. Each uses its own power and resistance attributes, and glyphs of that school train affinity under that school's ID. None of them counts as an Iron's school. Spells in Iron's schools (Fire, Nature, Lightning and the rest) resolve to those schools.
- **Removal:** ANS keeps a copy of the active catalog in `config/ars_n_spells/retained_glyph_catalogs/`. If Hazen 'n Stuff is removed, the 380 IDs stay registered and dormant ("package missing"), and saved spells that use them still load. They work again once it is reinstalled.

### Coverage

Every spell runs as a GameTest at its lowest and highest level (`glyph_smoke_hazennstuff_<spell>` and `..._max`). A survival caster casts each one through an Ars spell book. A scenario passes only when the ANS runtime records the effect (a completed channel for channel spells) and the world shows the effect:

- **Damage:** a 500-health pig in front of the caster loses health.
- **Teleport:** Iron's teleport for the caster is requested two blocks away. A GameTest player cannot really move, so the evidence is Iron's own `SpellTeleportEvent`.
- **Summon:** a Hazen entity appears.
- **Effect:** the caster gains Moonkissed.
- **Parry:** an arrow aimed at the caster comes under the caster's ownership.
- **Launch:** Dazzling Obliteration's blade is launched, flies, and is owned by the caster (see Limitations).

In the table, "pig −N" is the health the 500-health pig lost. Notes give Hazen's own scroll flags.

| Spell | School | Cast type | Levels | Adapter (target) | Notes | Lowest level | Highest level |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Arcane Cards (`arcane_cards`) | Shadow | Instant | 1–10 | projectile (any) | — | pig −18.0 | pig −73.6 |
| Bone Bolt (`bone_bolt`) | Blood | Instant | 1–10 | projectile (any) | — | pig −6.0 | pig −10.5 |
| Call Forth Terraprisma (`call_forth_terraprisma`) | Radiance | Long | 1–5 | summon (position) | — | summoned terraprisma | summoned terraprisma |
| Cinderous Step (`cinderous_step`) | Fire | Instant | 1–5 | teleport (position) | — | teleport 2.00 blocks | teleport 2.00 blocks |
| Cosmic Bolt (`cosmic_bolt`) | Cosmic | Instant | 1–6 | projectile (any) | — | pig −6.0 | pig −8.5 |
| Spider Lily Counterspell (`counterspell_spider_lily`) | Nature | Instant | 1–5 | projectile (any) | — | pig −5.0 | pig −7.0 |
| Dazzling Obliteration (`dazzling_obliteration`) | Lightning | Instant | 1–5 | entity (entity) | — | blade launched | blade launched |
| Death Sentence (`death_sentence`) | Nature | Long | 1–5 | projectile (any) | — | pig −8.0 | pig −12.8 |
| Endraconic Meteor (`endraconic_meteor`) | Ender | Long | 1–5 | projectile (any) | no looting | pig −8.5 | pig −29.2 |
| Energy Burst (`energy_burst`) | Lightning | Instant | 1–5 | projectile (any) | — | pig −6.0 | pig −7.2 |
| Evercomet Barrage (`evercomet_barrage`) | Cosmic | Continuous | 1–6 | channel (self) | — | pig −50.1 | pig −126.2 |
| Fiery Dagger (`fiery_dagger`) | Fire | Instant | 1–5 | projectile (any) | no crafting, no looting | pig −4.0 | pig −6.0 |
| Golden Shower (`golden_shower`) | Holy | Continuous | 1–5 | channel (self) | no looting | pig −41.4 | pig −72.1 |
| Hailstorm (`hailstorm`) | Ice | Continuous | 1–10 | channel (position) | — | pig −32.0 | pig −85.1 |
| Horn Shell (`horn_shell`) | Hydro | Long | 1–10 | projectile (any) | — | pig −0.5 | pig −5.0 |
| Hydrobullet (`hydrobullet`) | Hydro | Instant | 1–10 | projectile (any) | — | pig −7.2 | pig −12.6 |
| Ice Arrow (`ice_arrow`) | Ice | Long | 1–10 | projectile (any) | — | pig −11.0 | pig −20.0 |
| Ionic Slash (`ionic_slash`) | Lightning | Long | 1–5 | self (self) | — | pig −5.0 | pig −13.0 |
| Moonkissed (`moonkissed`) | Cosmic | Long | 1–3 | self (self) | — | Moonkissed amp 0 | Moonkissed amp 2 |
| Night's Edge Strike (`nights_edge_strike`) | Shadow | Long | 1–5 | projectile (any) | no looting | pig −8.0 | pig −12.8 |
| Parry (`parry`) | Evocation | Instant | 1–1 | self (self) | — | arrow re-owned | (single level) |
| Prismatic Shift (`prismatic_shift`) | Radiance | Instant | 1–3 | teleport (position) | — | teleport 2.00 blocks | teleport 2.00 blocks |
| Razorblade Typhoon (`razorblade_typhoon`) | Hydro | Long | 1–10 | projectile (any) | — | pig −0.5 | pig −5.0 |
| Scorching Slash (`scorching_slash`) | Fire | Long | 1–3 | projectile (any) | no looting | pig −8.5 | pig −11.3 |
| Shadow Reaver (`shadow_reaver`) | Shadow | Long | 1–6 | projectile (any) | — | pig −10.0 | pig −35.0 |
| Shard Sword (`shard_sword`) | Nature | Long | 1–5 | self (self) | — | pig −5.0 | pig −13.0 |
| Shooting Star (`shooting_star`) | Cosmic | Instant | 1–10 | entity (entity) | — | pig −9.6 | pig −16.8 |
| Soul Flame Bolt (`soul_flame_bolt`) | Fire | Instant | 1–10 | projectile (any) | — | pig −9.8 | pig −13.4 |
| Soul Flaming Strike (`soul_flaming_strike`) | Fire | Long | 1–5 | self (self) | — | pig −5.0 | pig −13.0 |
| Soul Seekers (`soul_seekers`) | Eldritch | Long | 1–5 | projectile (any) | requires learning, no looting | pig −11.3 | pig −11.3 |
| Spectral Axe (`spectral_axe`) | Evocation | Instant | 1–8 | projectile (any) | — | pig −6.0 | pig −8.1 |
| Syringe Barrage (`syringe_barrage`) | Radiance | Instant | 1–10 | projectile (any) | — | pig −3.6 | pig −6.3 |
| Terraprismic Barrage (`terraprismic_barrage`) | Radiance | Long | 1–5 | projectile (any) | — | pig −6.0 | pig −8.0 |
| Thorn Chakram (`thorn_chakram`) | Nature | Instant | 1–10 | projectile (any) | — | pig −5.0 | pig −9.5 |
| Trident Jetstream (`trident_jetstream`) | Hydro | Continuous | 1–10 | channel (self) | — | pig −24.0 | pig −112.1 |
| Umbrashift Barrage (`umbrashift_barrage`) | Shadow | Instant | 1–5 | projectile (any) | — | pig −3.6 | pig −42.0 |
| Violent Regurgitation (`violent_regurgitation`) | Blood | Long | 1–5 | projectile (any) | no looting | pig −10.0 | pig −30.0 |
| Water Bolt (`water_bolt`) | Hydro | Instant | 1–10 | projectile (any) | — | pig −4.8 | pig −8.4 |

## Equipment, mana and scaling (both loaders)

ANS adds no Hazen-specific item code. Hazen's gear uses Iron's own attributes (and on NeoForge, Hazen's own Ars attributes), and ANS reads those as it reads any other gear:

- **Armour:** school and generic spell power, max mana, cooldown and cast-time reduction apply as in Iron's. A school's armour raises only that school's power. Tested with Radiant Crystal (Radiance) and Shadow Jester (Shadow) on NeoForge, and the Pyromancer-material chestplate (Fire, not Ice) on Forge.
- **Max mana counts once:** on NeoForge, Hazen's own Ars compat gives each armour piece +120 Ars max mana and +4 Ars mana regen. Some pieces, such as the Infestation set, also carry Iron's max mana. In the default `iss_primary` mode, the Ars bonus counts once in the Ars maximum and the Iron's bonus once in Iron's own maximum. The pool then follows the usual rule, `max(arsMax × rate, ironsOwnMax + arsGear × rate)` ([Mana & scaling](MANA_AND_SCALING.md#how-pool-size-armor--curios-combine)). Neither bonus is duplicated, and unequipping restores the bare pool. On Forge, the Watered Down Edition adds no Ars max mana, and its Iron's bonus counts once.
- **Staves and weapons:** staff and weapon attributes (school power, spell resistance, and SpellLib's spell crit on Forge) apply while held, like any Iron's staff. Tested on Forge with the Divine Scepter, which raises Holy power only.
- **Spellbooks and curios (NeoForge):** Hazen's spellbooks are Iron's spellbooks. ANS binds Ars spells into them with the binding ritual, command or Inscription Table, and casts them from them. Tested with the Energized Core Spellbook. Hazen's curios, sheaths and wings provide attributes through Curios, which ANS already reads (`read_curio_attribute_modifiers`). They were not tested individually.
- **Glyph scaling:** an imported glyph uses its spell's school power. A caster with +1.0 Radiance power deals more Syringe Barrage damage than one without, and the cast trains Radiance affinity. On Forge, the Pyromancer-material chestplate raises an imported Firebolt's damage.

## Forge 1.20.1: what is and is not integrated

The Watered Down Edition contains armour, SpellLib staves, weapons and blocks, with no spells, schools or Ars compat. Therefore:

- No Hazen glyph catalog ships for Forge. The NeoForge catalog describes a different mod and would only add dormant IDs.
- Hazen's gear reaches the shared pool, school power and imported-glyph scaling through Iron's attributes (above).
- The Forge GameTests (`hnsWateredDown_*`) check the following with Hazen `1.1.2` loaded: no Hazen spell or glyph exists and no Hazen catalog is bundled; the gear raises only its own school; Iron's max mana counts once; and the gear scales an imported glyph.

## Tests

| Loader | Command | Result (2026-12-10) |
| --- | --- | --- |
| NeoForge | `gradlew-quiet.sh <repo> runGameTestServer -PwithIronsRuntimeGameTests -PwithHazenNStuff` | All 607 required tests passed; 474 optional scenarios executed, 60 not exercised |
| NeoForge | the same with every other add-on profile flag | All 607 required tests passed; 505 optional scenarios executed, 29 not exercised |
| NeoForge | Hazen removed from a world that used it, then reinstalled (same run directory) | Removed: all 532 required tests passed and `hnsRemoved_*` ran. Reinstalled: all 607 passed, 474 executed, 60 not exercised |
| Forge | `gradlew-quiet.sh <repo> runGameTestServer -PwithIrons316RuntimeGameTests -PwithHazenNStuff` | All 400 required tests passed; 274 optional scenarios executed, 62 not exercised |

CI runs a `hazennstuff` GameTest profile on both loaders (`.github/workflows/ci.yml`). `tools/verify_gametest_log.py` checks its counts against `tools/gametest_profiles.json`. Without Hazen 'n Stuff, every Hazen test records a skip.

## Limitations

- **Forge has no Hazen spells to integrate.** The only Forge build contains no spells (see above).
- **Held-weapon level bonuses apply only on a physical client.** Hazen adds +1 level to a weapon's spell while the weapon is held (for example Thorn Chakram, Starfury, Terraprisma, Night's Edge), but it registers those listeners for the client side only. In single player and on a LAN host they apply to native casts. On a dedicated server they apply to neither native casts nor glyphs. Glyphs resolve their level through Iron's `getLevelFor`, so they always match a native cast on the same side. The GameTest checks this on the server side only. The client side was not run.
- **Dazzling Obliteration in tests:** its blades spawn three blocks to the caster's side and turn wider than a 5×5 test platform, both from a native cast and from a glyph. The test therefore proves the cast and the launched, caster-owned blade, not a hit.
- **Test geometry follows the spell, not the glyph:** cast natively at a target two blocks away, Cosmic Bolt and Razorblade Typhoon do not register the hit either. Their scenarios fire across the platform diagonal, Razorblade Typhoon and Cosmic Bolt through an Ars projectile, and Trident Jetstream aims one block high. This geometry was measured, not assumed.
- **Fiery Dagger has no survival scroll source upstream** (`allow_crafting` and `allow_looting` are off), so pressing it needs a scroll from creative, commands or a pack recipe.
- **Ionic Slash keeps Hazen's item swap:** in Hazen's code, the spell turns a held dormant Ionic Splitter into the active one. A glyph runs the same `onCast`, so it does the same. This was not tested separately.
- **Self spells stay self spells:** Parry, Shard Sword, Ionic Slash, Soul Flaming Strike and Moonkissed use the self adapter. They act from the caster and in the caster's facing, as they do natively, and the tests cast them with Self.
- **Ace's Spell Utils example spells:** Ace's Spell Utils, a Hazen dependency, registers two example spells of its own (`aces_spell_utils:example_advanced_spells` and `example_advanced_tp`). They are not Hazen spells, and the `hazennstuff` catalog does not cover them. `/ans glyph report` lists them as `not_catalogued`, and a pack that wants them can generate a catalog for `aces_spell_utils`.
- **Version pin:** only `1.4.0.14` is verified. Other versions keep their glyph IDs registered but dormant until an adapter is reviewed for them.
