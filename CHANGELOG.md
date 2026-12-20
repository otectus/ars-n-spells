# Changelog - Ars 'n' Spells

All notable changes to this project will be documented in this file.


## [3.5.1] - 2026-12-20

### Fixed
- **Data Integrity & Login (`ANS-01`–`ANS-04`, `ANS-15`):**
  - **Corrupt sidecar & spellbook preservation (`ANS-01`):** `IronsProxySlotWriter` and `IronsBookBindingUtil` refuse unreadable Iron's spell containers instead of silently resetting existing spells and verify post-write non-proxy spell snapshots before committing.
  - **Read-only legacy carrier inspection (`ANS-02`):** `IronsScrollFactory` distinguishes absent/empty/present/unreadable native containers, `IronsInscriptionPolicy.evaluate` is strictly read-only, and legacy carrier repair runs on a staged copy only at server bind commit.
  - **Workstation inventory recovery (`ANS-03`):** `WorkstationInventoryCodec` preserves fixed slot counts for `SpellLoomBlockEntity` and `GlyphPressBlockEntity`, retains out-of-range/duplicate-slot/corrupt items in bounded `ans_recovery_items` (pausing Press jobs while recovery items are pending and dropping them once on break).
  - **UTF-8 login snapshot clamping (`ANS-04`):** `AnsSettings.Snapshot` enforces UTF-8 byte-safe string clamping, safe `ClientPolicy` `"irons"` fallback, and packet size bounds on both encode and decode so oversized config strings never break login.
  - **Transactional config migration (`ANS-15`):** `ConfigMigrationEngine` captures pre-correction file existence and keys before defaults mutate them, skips legacy arithmetic on freshly generated files, backs up originals before mutation, validates Source range representability without silent income loss, writes an atomic `.migration.journal`, re-parses the persisted schema from disk, and guards reload callbacks against recursive migration.
- **Integration Boundaries (`ANS-20`, `ANS-30`):**
  - **Curios adapter isolation (`ANS-20`):** Moved all `top.theillusivec4.curios.*` imports and `CurioChangeEvent` registration into `CuriosEquipmentAdapter` (registered once behind `ModPresence.isLoaded("curios")`), with native-type-free `CuriosAccess` returning structured `LookupStatus` and per-concrete-class/public-interface reflective bindings.
  - **Mixin target contracts & school API (`ANS-30`):** `ArsNSpellsMixinPlugin` never suppresses required Ars mixins (removed `require = 0` on required `MixinManaCapability` methods), matches optional mixins to exact target classes (`MixinUtilsTargetBlockGlyph` vs `MixinRaycastBuilderGlyph` boundary), `MixinSelfCheck` validates required Ars hooks on load, and `IronsSchoolAttributes` prefers public `SchoolType#getPowerFor` / `getResistanceFor` with independently type-checked fallback slots.
- **Inscription, Workstations, Assets & Proxy Resolution (`ANS-05`–`ANS-08`, `ANS-16`, `ANS-18`, `ANS-32`):**
  - **Stacked spellbook guard (`ANS-05`):** Refuses binding into `book.getCount() != 1` across `IronsBookBindingUtil`, `IronsSpellbookBinder`, `SpellbookBindingRitual`, `/ans bind_scroll_to_irons_book`, and Iron's Inscription Table with localized errors.
  - **Transactional Iron's Inscription Table (`ANS-06`):** `IronsTableBindHandler` guards reentrancy per menu, snapshots full slot state/DataComponents before posting `InscribeSpellEvent` once on a defensive copy, aborts without overwriting listener mutations on cancel/close/change, stages binding on a working copy, and commits atomically.
  - **Extension preservation across bind/rebind (`ANS-07`):** `CrossModSpellComponents.withValidatedArsEntry` and `IronsBookBindingUtil.appendArsEntryToBook` preserve portable extensions, `castSource`, and `unknownFields` while stripping container-local metadata and assigning fresh book-local `proxyPoolId`.
  - **Slot-scoped proxy resolution (`ANS-08`):** `CrossModSpellComponents.findEntryByProxyPoolId` requires a unique match (`count == 1`), `ProxyCarrierResolver` resolves exact indexed Curios slots (`<id>_<index>`) without falling back across books on stale/ambiguous slots, and `MixinSpellWheelOverlayIconContext` / `MixinSpellBarOverlayIconContext` push `CarrierRenderContext` scopes.
  - **Pending-config Press pause & working-state reconciliation (`ANS-16`):** `GlyphPressBlockEntity` reconciles saved `WORKING` blockstate on the first server tick even when `job == null`, pauses all job work (reserve, pull, progress, sounds, complete) while `ironsConfigPending()` is true, and re-resolves terms before resuming.
  - **Restored Glyph Press textures, `neoforge_data` emissivity & model alignment (`ANS-18`):** Restored `glyph_press_{stone,wood,plate,plate_active}.png` + `glyph_press_plate_active.png.mcmeta`, removed 7 unreferenced legacy Press textures, replaced invalid `forge_data` with `neoforge_data` in `glyph_press_working.json`, aligned `tools/generate_glyph_press.py` (including `z = 12.98` Z-fighting fix) with shipped geometry, narrowed `PRESS_GEOMETRY` parity exemptions, and added `tools/test_model_textures.py`.
  - **Single-decode Loom planning (`ANS-32`):** `LoomInscription.planOperation` decodes one validated spell from a defensive copy without unchecked `.orElseThrow()`, and `apply` verifies `inventoryRevision()` and exact slot snapshots before writing.
- **Mana, Combat, Lifecycle & Data Parity (`ANS-11`, `ANS-13`, `ANS-17`, `ANS-19`, `ANS-21`, `ANS-23`–`ANS-29`, `ANS-33`):**
  - **Checked pool reads & over-cap passive regen (`ANS-11`):** `IManaBridge.readCheckedPool` skips writes on missing capability/attribute, exception, non-finite values, invalid max, or unknown routing; passive Source Jar regen credits only finite positive headroom and never lowers an over-cap pool, while `ModeChangeCleanup` keeps deliberate clamping on legitimate cap/mode transitions.
  - **Locale-invariant identifiers (`ANS-13`):** Switched remaining default-locale `.toUpperCase()` / `.toLowerCase()` calls on machine tokens (`ManaRegenBridge.ConversionMode`, `AnsConfig`, `CrossCastTrace`) to `Locale.ROOT`.
  - **Mana Well stasis parity (`ANS-17`):** `ManaWellRitual` now consults `ChronomancyCompat.isManaRegenFrozen(player)` and skips recurring credit for frozen recipients while keeping active recipients and one-shot Mana Infusion unchanged.
  - **Cross-version Iron's chest loot (`ANS-19`):** `blank_scroll_irons.json` now includes both `irons_spellbooks:chests/catacombs/crypt_loot` and `irons_spellbooks:chests/catacombs/dead_king_vault` once under the single `0.06` roll; removed `REMOVED_LOOT` parity exemption.
  - **Source Jar proximity docs & unloaded-chunk backoff (`ANS-21`, `ANS-25`):** Documented non-stacking, fill-independent, non-withdrawing `#ars_n_spells:source_jars` proximity semantics and added bounded staggered unloaded-chunk retry (`<= min(scanInterval, 5)` ticks) in `RegenSynergyHandler`.
  - **Lifecycle, memory, overflow & combat guards (`ANS-23`, `ANS-24`, `ANS-26`–`ANS-29`, `ANS-33`):** Evicted `PaymentTimeline` on logout (after session close), `ServerStoppingEvent`/`ServerStoppedEvent`, and `debug_mode` off; consolidated `EquipmentIntegration.applyArsBonusesToIrons` to a single `EquipmentSnapshot` per pass; deduplicated login + tick-1 deferred snapshot packets while retaining cooldown sync; removed duplicate 1,200-tick resonance sweep in `ResonanceEvents`; made `ArsRegenTickScope` reentrant (`run`); added `ClientConnectionEpoch` and client-only disconnect reset; removed dead private proxy helpers & unified `AffinityBonuses` onto `AffinityCalculator.getDamageBonus`; promoted `AffinityData.addLevel` addition to `long` to prevent overflow wrap; and added finite-value, zero-hit preservation, and nonnegative-floor guards in `SpellScalingUtil`, `ArsDamageBridge`, and `IronsDamageBridge`.

### Changed
- Kept NeoForge `1.21.1` network protocol at `"15"` (paired Forge `1.20.1` bumped to `"14"`).
- Synchronized documentation, configuration references, compatibility notes, and `update.json` metadata (`ANS-22`).


## [3.5.0] - 2026-12-16

### Added
- **Full Ars Curio Spellbook (`ars_curio_spellbook`) integration (`CompatIds.ARS_CURIO_SPELLBOOK`):**
  - **Curios spellbook slot discovery (`CuriosAccess`):** Supports both NeoForge (`ars_spellbook`) and Forge (`spell_book`) slot layouts plus generic Curios fallback with zero hard Curios or Ars Curio Spellbook runtime dependencies.
  - **Glyph Library & Personal display in Curios spellbook screens (`CurioEditorSupport` + `MixinGuiSpellBookGlyphBrowser`):** Recognizes `CurioSpellBookScreen` (deferring initialization until `init()` `HEAD`), handles Curios-backed `GuiSpellBook` stacks (`!ItemStack.matches(held, bookStack)`), enforces `HIDDEN` on unsupported subclasses cleanly, and maintains live Curios slot ownership across packet syncs.
  - **HUD & radial spell-bar hiding (`IronsSpellBarVisibility`):** Hides Iron's spell bar over Ars radial menus (`GuiRadialMenu`) triggered for a Curios-equipped Ars spellbook when `hide_irons_spell_bar_in_ars_books` is enabled.
  - **Commands & Compatibility UI (`CompatibilityScreen`, `/ans diagnose`, `/ans inspect`, `/ans glyph inspect`, `/ans export_to_irons_scroll`):** Lists `ars_curio_spellbook` in Compatibility & `/ans diagnose` and falls back to the equipped Curios Ars spellbook when main hand is empty.

### Fixed
- **A1 (Loom & Transcription Safety):** Validate schema version, container readability, and native/ANS payload compatibility before copying or blanking inputs in `LoomInscription` and `SpellTranscriptionRitual`, refusing invalid or mixed targets without consuming ingredients (`ScrollKind.INVALID` preservation).
- **A2 & #14 (Spellbook Binding & Uninscription):** Stage Iron's proxy slot removal on a copy and track ANS-added capacity separately (`ModDataComponents.ANS_ADDED_CAPACITY`) so Uninscription removes duplicate/all ANS proxies while preserving post-bind Arcane Anvil capacity upgrades, unrelated spells, and order.
- **A3–A6 (Payment Ledger, LP & Recovery):** Settle float-backed native credits against exact provider representation, return explicit failure reasons for `death_on_insufficient_lp`, isolate provider/location refund receipts (`AlternativeResourceAccess`) across relog/respawn/dimension travel, and support paginated Op 4 `/ans payment_recovery status` and safe `acknowledge` recovery.
- **B1–B3 (Glyph Press & Menus):** Construct a consistent 40-slot `GlyphPressMenu` on client and server with synchronized locks, reject stale or unknown actions in `GlyphPressRequestHandler`/`GlyphPressActionPayload`, enforce full stack/component compatibility at plan and completion, clamp overcapacity safely, and document break vs. cancel Source handling.
- **C1–C4 (#4–#9, #12):** Enforce positive-cost minimum `1` rounding and lazy cross-pool `EQUAL_PERCENT` ceiling checks in `StandardQuotePolicy`; enforce exact native write verification and idempotent `COMMITTED` settlement; gate Ars affinity/progression spend (`MixinSpellResolverMana.expendMana`) and bidirectional `first_cross_cast` advancement on resolved cast/effect boundaries; throttle denial feedback (#7) via `DenialFeedbackThrottle`; chunk 256-entry affinity bulk sync (`AffinitySnapshotAssembler`) with `MAX_ID_LENGTH = 256`; preserve online fractional `decayTicks`; harden `SettingsReloadQueue` recovery; verify armor/book mana lifecycle fixes (#4, #6, #8, #9) and MixinExtras `@WrapMethod` compatibility (#12).
- **D2 (CI & GameTest Hardening):** Harden `verify_gametest_log.py` scenario accounting and ANS error detection, and remove duplicate `withLegendarySpellbooks` dependency block in `build.gradle`.

### Changed
- Bumped mod version to `3.5.0` and NeoForge network protocol to `"15"` (paired Forge protocol `"13"`).
- Reconciled metadata (5-ritual `mod_description`), docs (`SPELL_LOOM_AND_CROSS_CASTING.md`, `GLYPH_PRESS_AND_IRON_GLYPHS.md`, `COMMANDS.md`, `COMPATIBILITY.md`, `README.md`, `TESTING_GUIDE.md`, `MODMAP.md`), translations, `verify_loader_parity.py`, and CI paired `loader-parity` checks (`D1`, `D3`).


## [3.4.9] - 2026-12-15

3.4.7 and 3.4.8 were never published separately; 3.4.9 ships everything listed under them below.

### Added

- **Built-in optional catalog for Legendary Spellbooks (`legendary_spellbooks` `0.4.0`) on NeoForge `1.21.1` (full parity with Forge `3.4.9`).**
  - Adds `29` supported imported Iron's glyphs (`290` glyph IDs across `ars_n_spells:self`, `ars_n_spells:projectile`, `ars_n_spells:entity`, `ars_n_spells:position`, and `ars_n_spells:summon`, including `legendary_spellbooks:annihilation` school support), auto-activated when `legendary_spellbooks` is loaded, while keeping `legendary_spellbooks:annihilation_geyser` strictly restricted (requires `legendary_spellbooks:annihilators_protocol` equipped in Curios).
  - Dungeons And Combat x Iron's Spells (`dacxirons` `1.5.4`) remains Forge `1.20.1`-only as it has no NeoForge `1.21.1` port.
  - Updated `BundledCatalogsTest` to verify all `12` NeoForge bundled catalogs (`11` Iron's addons + opt-in `irons_envelope_15`), added the `-PwithLegendarySpellbooks` GameTest profile and `LegendarySpellbooksGameTests` (verified live against Legendary Spellbooks `0.4.0` + Legendary Monsters `2.2.4`), and added `GlyphPressGameTests#ironsLoaded_jeiPressRecipesRespectPressEnabledConfig` for JEI/viewer `enable_glyph_press` config-gate parity. Network protocol `14` unchanged.


## [3.4.8] - Unreleased

### Fixed

- **NeoForge Ars Nouveau creative tab and search parity for imported Iron's glyphs.** `ModCreativeTabs.removeFromArsNouveauTabs` now keeps available imported glyphs in `ars_nouveau:glyphs` when Iron's Spellbooks is installed (matching Forge), removes dormant reserved levels and all dormant imported glyphs when Iron's is absent from both the tab display and creative search index, and keeps non-glyph ANS items hidden only from Ars's visible tabs while searchable through `ars_n_spells:general`.
- **Unique and uninitialized Iron's spellbooks preserve innate locked spells and capacity when binding.** `IronsProxySlotWriter.addProxySlot` now calls `IPresetSpellContainer.initializeSpellContainer` before `ISpellContainer.getOrCreate`, preventing Iron's from overwriting an uninitialized `UniqueSpellBook` or tiered `SpellBook` with a generic 1-slot container.
- **Hardened NeoForge binding and Spell Uninscription atomicity and obstruction messages.** `IronsBookBindingUtil` now guards `appendToWorkingCopy` against future schema versions, reconciles orphan slots before allocating pool IDs, checks `addArsEntryWithMeta` before writing native slots, and commits working copies via `PatchedDataComponentMap.restorePatch` so deleted components are not dropped on merge. `SpellUninscriptionRitual` and `IronsBookBindingUtil.removeAllArsEntries` now refuse future schema and locked ANS proxy slots atomically and distinguish native-only items, blank-only items, and extra-item obstructions clearly. `IronsProxySlotWriter` and `IronsTableExtraction.preview` also handle duplicate proxy slots safely.
- **Fixed `GlyphPressMenu` client/server slot mismatch on NeoForge 1.21.1 when the BlockEntity has not synced yet.** `GlyphPressMenu` now unconditionally builds all 40 slots (4 Press slots backed by an `ItemStackHandler` fallback on the client plus 36 player inventory slots), preventing a `Network Protocol Error` (`IndexOutOfBoundsException: Index 36 out of bounds for length 36`) disconnect when opening a newly placed or unsynced Glyph Press.
- **Clarified Worn Notebook Glyph Press crafting guide text.** Updated `ars_n_spells.book.glyph_press.1` on NeoForge to name Source Gems and Archwood Planks alongside `#c:gems/source` and `#c:planks/archwood`.

### Added

- Regression coverage for single-Ars-spell / zero-native uninscription across all binding routes, `UniqueSpellBook` locked-innate preservation, obstruction feedback and safety refusal cases, `#c:gems/source` / `#c:planks/archwood` recipe resolution and survival pickaxe recovery, creative tab / search visibility, and atomic teardown / future-schema bind refusals.

## [3.4.7] - Unreleased

- Applies live settings on the server tick and discards updates for a stopping world.
- Journals unresolved cast refunds across restarts, quarantines uncertain provider movements, and returns staged payment when imported-glyph admission fails.
- Keeps imported glyph IDs while denying unreadable Iron's learning rules and isolating unverified bundled add-on versions.
- Validates glyph mapping generations before publishing, reuses encoded snapshots, and matches adapter contracts across multiplayer connections.
- Adds explicit Press tier catalyst counts in mapping schema 3, keeps the previous schemas readable, and rechecks waiting Press jobs when accepted terms change.
- Adds portable dormant glyph catalogs, in-game identity preflight, and replacement snapshots for category cooldowns.
- Combines the Scribe's Table ingredient tooltip and spellbook visibility fixes. NeoForge also restores both Worn Notebook guide entries.
- Adds Hazen 'n Stuff support. On NeoForge, a built-in `hazennstuff` catalog (verified for `1.4.0.14`) turns all 38 spells into Ars glyphs at every level. They use the Radiance, Shadow, Cosmic and Hydro schools; Hazen's own Ars armour mana counts once in the shared pool; Hazen spellbooks take bound Ars spells; and the glyph IDs stay dormant if the mod is removed. On Forge, the equipment-only Watered Down Edition (`1.1.2`) feeds the pool, school power and glyph scaling through Iron's attributes. Each loader adds a `hazennstuff` GameTest profile. See [Hazen 'n Stuff](docs/HAZEN_N_STUFF.md).
- NeoForge: an imported glyph from an add-on school whose path matches a built-in school (for example `x:fire`) no longer counts as that Iron's school. Forge already handled this.

Clients and servers both need 3.4.7. The gameplay protocols are Forge 12 and NeoForge 14.

## [3.4.5] - 2026-12-06

Single-jar Iron's Spellbooks add-on integration and spell-inventory hardening release for NeoForge 1.21.1 (protocol 13, unchanged).

### Fixed

- **Hardened `/ans glyph inventory export` and native `IronsSpellInventory` reading.**
  - `GlyphReportCommands.exportInventory` now calls `IronGlyphBridges.get().inventory()` inside the guarded block and catches/logs `RuntimeException` with null-safe component messages instead of failing with Minecraft's generic command error.
  - Per-spell reads are now isolated (`SpellInventoryReader`): `getRecastCount` guards entity-dependent overrides, `SchoolType` / `requiresLearning()` / `allowLooting()` handle null or missing schools cleanly, rarity calculations fall back safely, and broken addon spells skip individually with warnings instead of aborting export.

### Added

- **Single-jar built-in optional catalogs (`ars_n_spells/bundled_catalogs/`).** All official Iron's add-on catalogs and `irons_envelope_15` now ship directly inside `ars_n_spells-3.4.5.jar` — no companion `ans_catalog_*.jar` mods are required.
  - Add-on catalogs activate automatically only when their add-on mod is loaded (`ModList.get().isLoaded(...)`), and remain non-`required` so `RetainedCatalogs` automatically archives them for SAVE-01 world safety if an add-on is later removed.
  - `irons_envelope_15` (levels XI–XV across all 111 core Iron's spells) ships opt-in via `config/ars_n_spells/bundled_catalogs.json` (`{"enable": ["irons_envelope_15"]}`) or `-Dans.bundledCatalogs=irons_envelope_15`.
- **Dedicated integration for nine Iron's Spellbooks add-ons on NeoForge 1.21.1** (part of the 10-addon cross-loader initiative):
  - **Wind's Spellbooks** (`6` supported including `Tornado`, `1` dormant `Iron Slash`)
  - **Cataclysm: Spellbooks** (`56` supported, `3` restricted)
  - **Iron's Spells 'n Spellbooks: Chronomancy** (`16` supported, `2` restricted, plus `ChronomancyCompat` and Rift Heart / Clock Hand stasis integration)
  - **Deeper and Darker: Spellbooks (`darkermagic`)** (`4` supported)
  - **Discerning The Eldritch** (`15` supported, `7` restricted, plus `DiscerningEldritchCompat` resonance/harmony gating)
  - **Magic From The East** (`22` supported)
  - **GTBC's Geomancy Plus** (`12` supported)
  - **Alshanex's Familiars (`v5.1`)** (`7` upstream familiar/tome-restricted spells enforced via `RESTRICTED_UPSTREAM`)
  - **Dark Doppelganger** (`2` supported)
  - Added `MixinClipContextGlyph` for raycast targeting compatibility.

### For developers

- 17 new add-on GameTests (`519` required total) plus JUnit unit suites for `IronsSpellInventory`, `GlyphReportCommands` error handling, and `BundledCatalogs` gating.

## [3.4.4] - 2026-12-05

NeoForge 1.21.1 parity release for 3.4.4 (expanded Iron's Spellbooks compatibility and JEI Arcane Anvil performance). Network protocol remains version 13.

### Performance

- **Filter `ars_cross_*` proxy recipes upstream in Iron's Arcane Anvil JEI registration.** `MixinIronsArcaneAnvilRecipeMaker` drops internal proxy scroll and affinity-attunement recipes inside `ArcaneAnvilRecipeMaker.getScrollRecipes` and `getAffinityAttuneRecipes` before JEI indexes them (hardened with MixinExtras `@WrapOperation` and gated on Iron's + JEI presence), and `IronsProxyRecipeHider` avoids per-recipe `ArrayList` allocations when hiding remaining proxy recipes.

### Compatibility

- **Lowered Iron's Spellbooks optional-dependency floor to `[1.21.1-3.15.0,1.21.1-4.0.0)`** (was `[1.21.1-3.16.3,1.21.1-4.0.0)`), matching Forge 1.20.1 so packs pinned to `3.16.2` or earlier `3.15.x`/`3.16.x` releases load cleanly without a version-mismatch error.
- Added compatibility shims for `1.21.1-3.15.0`–`3.15.4`: `ArsCrossProxyHiding.neutralizeStrayProxyScroll` removes `ComponentRegistry.SPELL_CONTAINER` directly (`ISpellContainer.remove` was added in `3.15.1`), `MixinRaycastBuilderGlyph` targets `RaycastBuilder` by name and is gated on its presence (`3.15.5+`), and `MixinUtilsTargetBlockGlyph` adds a `Utils.internalRaycastForEntity` fallback for `3.15.0`–`3.15.4`.
- Verified all 500 required GameTests (and clean `[SelfCheck]`) against Iron's `1.21.1-3.15.0`, `1.21.1-3.16.0`, `1.21.1-3.16.2`, `1.21.1-3.16.3`, and `1.21.1-3.16.4`.

## [3.4.3] - 2026-11-27

**Client and server both need 3.4.3.** The network protocol is version 13; 3.4.0 used 9. 3.4.3 also ships everything listed under 3.4.2 and 3.4.1 below, since neither was published. It is the NeoForge port of the Forge 3.4.3 fix.

### Fixed

- **A missed projectile no longer blocks its spell.** A projectile carrying an imported Iron's glyph that hits nothing flies on until Ars removes it, a minute by default. Every cast of that Iron's spell in that time was refused with "… is already waiting to go off from an earlier cast." Each miss also took one of the player's `max_active_glyph_sessions_per_player` slots. The new cast now goes ahead at once, and what the missed one still held for the spell is given back. If the earlier projectile does land later, it pays then, like any later hit. The session limit now counts only casts that still hold a payment or run a charge or channel. Only a charge or channel of the same spell still blocks a second cast while it runs. That message now reads "… is still being cast from an earlier spell."
- **Imported glyphs follow Iron's cooldown where they land, once per cast.** Two projectiles of one spell give one effect and one payment, and the second is refused on the cooldown the first started. The same glyph twice in one recipe now runs twice, as it does on Forge. Before, the second occurrence was refused on the cooldown the first had just started. A spell's further hits in the same cast (a split, pierce or area fan-out) still run, as before.
- **Projectiles that fly for more than 90 seconds still cast their glyph.** Servers can raise Ars's projectile lifespan (`max_lifespan`). A cast now stays valid for that long plus 15 seconds, at least 90 seconds and at most 10 minutes. Before, a projectile that landed after 90 seconds was refused with "That imported glyph was not part of an accepted cast." Anything that arrives after its cast has expired now says so: "… did nothing: it arrived after its cast had expired."

### For developers

- 7 new required GameTests (500 in total), with the same names as the Forge tests, every one cast by a paying survival player. `ironsLoaded_glyphBoundsRefuseWithoutCharging` now fills the session limit with a different spell, since a second cast of a charging spell is refused as pending first.
- Evidence: [docs/3.4.3/testing.md](docs/3.4.3/testing.md). The rules are in [docs/3.4.1/casting-contract.md](docs/3.4.1/casting-contract.md).
- `tools/generate_release_references.py` keeps numeric constants written into config comments. The 3.4.2 configuration reference showed "Tested ceiling  ." with no value for `max_imported_effects_per_spell`, `max_foreign_emissions_per_cast` and `max_active_glyph_sessions_per_player`; it now gives 8, 64 and 32, and lists the glyph library's smoke check among the readers of `enable_iron_glyphs`.

## [3.4.2] - Unreleased

**Client and server both need 3.4.2.** The network protocol is now version 13. The server sends the live minimum spell level alongside the maximum and syncs the mana-bar display setting. 3.4.2 also contains every 3.4.1 change below, since 3.4.1 was never published. It ports the Forge remediation of the 2026-11-17 audit (findings ANS-001 to ANS-015) to NeoForge. ANS-001, ANS-003 and ANS-008 concern Covenant of the Seven and the Cursed and Virtue Rings, which have no 1.21.1 build, so they do not apply here. ANS-006 was already correct on NeoForge and now has a test.

### Spellbook display

- **Organized** is the default personal display for imported Iron's glyphs. The Ars spellbook's **Iron's glyphs** bookmark groups learned levels under the original spell. Search by spell or source, filter by school and book tier, and favorite a spell across worlds.
- **Individual levels** restores available level entries to the ordinary palette. **Hidden** removes imported browsing and acquisition shortcuts for that player. Each mode preserves the exact glyphs in saved spells and all learned levels.
- Open **Dormant** to inspect unavailable levels and their reasons. Newly learned levels and changes to the server's spell settings refresh the open editor. [Personal settings and configuration](docs/3.4.2/glyph-browser.md)

### Fixed

- **Automation could cast imported glyphs** (ANS-002). NeoForge fake players and Ars Nouveau's own fake player are now refused, both when the cast is admitted and at every later stage.
- **HYBRID ignored Ars Mana Regen potions** (ANS-004). The potion's regeneration now reaches the paying pool once, as in ISS_PRIMARY. Max mana is still not added a second time.
- **Multi-school glyphs could train one school and be discounted as another** (ANS-005). Discounts, progression, affinity and scaling now all use one primary school: the first school the glyph declares or a data pack lists. Before, the winner was the earliest school in ANS's own school order. Every school stays a member for multi-school damage.
- **Remote clients kept a stale mana-bar setup after a config reload** (ANS-007). `hybrid_mana_bar` is now sent to clients on login, on every change and on every config file reload.
- **The Spell Loom showed "Ready" after the server had refused** (ANS-009). A server refusal is now shown for Inscribe, Convert and Apply School until anything in the request changes. A temporary refusal keeps the button usable and asks again once, and a name the server would reject is flagged at once.
- **The Spell Loom menu could build a different slot layout on the client** (ANS-012) when the block entity had not arrived yet. Both sides now always have the same slots, and the client plans from its own synchronized copy.
- **Books whose ANS sidecar was entirely gone kept dead wheel entries** (ANS-010). Reconciliation now removes ANS proxy slots that no entry backs, even when the sidecar component is missing or empty. Native spells, other entries and future-schema items are left alone.
- **Cross-system regeneration was mis-converted** (ANS-011, measured against both mods' schedulers). The conversion now follows Ars Nouveau 5's update interval and its once-per-tick handler, Iron's 10-tick cadence and its `manaRegenMultiplier`. With Iron's regeneration disabled it converts to nothing. On NeoForge this also changes the defaults: before, Iron's regeneration reached Ars at half its real rate, and Ars regeneration reached Iron's at double.
- **Iron's empty placeholder spell could pass as a spell** (ANS-014). A stored Iron's spell id that Iron's no longer registers was already refused; Iron's own `none` id is now refused the same way, before any payment. The entry is kept, so reinstalling the addon restores it.

### Changed

- `glyph_press_source_capacity` accepts 1000-100000, as on Forge (was 500-100000). NeoForge corrects a saved value below 1000 when the config loads.
- The Glyph Press engraving and completion sounds are now Forge's.

### For developers

- 21 new required GameTests (493 in total), with the same names as the Forge tests. Imported-glyph tests now cast with real `ServerPlayer`s (`TestPlayers`) instead of NeoForge fake players.
- `AttemptLedger` is the shared Forge contract again: a negative attempt TTL is rejected instead of clamped.
- `tools/generate_icons.py --check` compares decoded pixels, and CI installs the pinned `tools/requirements-icons.txt` (ANS-013). CI checks the real GameTest counts again.
- `tools/verify_loader_parity.py` no longer lists the audit's GameTests as one-sided.
- Evidence: [docs/3.4.2/testing.md](docs/3.4.2/testing.md). Config reference: [docs/3.4.2/config-reference.md](docs/3.4.2/config-reference.md).

## [3.4.1] - Unreleased

Client and server both need 3.4.1: the network protocol changed (version 11), because the server now also sends each spell's live maximum, school and learning rule, and settings changed from the in-game screen are applied and synced through the server.

### Fixed

- **Spell Uninscription works on bound books again** (#14). It refused with "spell-bearing item(s) in range" because the bound book itself was counted as a spell source. Native spells, the book's name and its capacity are kept; an unrelated item in range still refuses it, and nothing changes.
- **Iron's server settings are respected by imported glyphs.**
  - Amplify can no longer push a cast past Iron's maximum level for the spell. Such a cast is refused before anything is paid, instead of being quietly cast at a lower level.
  - Amplify follows the server's maximum (at most two levels), so raising the maximum makes higher casts possible without a restart.
  - A spell moved to another school in Iron's config counts as that school for allow and deny lists, progression, discounts and explanations.
  - Learning requirements follow Iron's live rule in the Glyph Press as well as when casting.
- **Equipment and events that change an Iron's spell's level apply to imported glyphs**, once per glyph (for example Curios affinity); before, they were ignored. The level Iron's cast event settles on is the level cast, and each pulse of a channelled spell uses its own event's level as well as its cost.
- **Native recasts are free again.** Recasting an imported glyph whose Iron's spell grants recasts reserves nothing, as in Iron's; before, it was refused when you could not afford the original price.
- **Glyph Press.**
  - A conversion that needs no catalyst starts with an empty catalyst slot.
  - A damaged saved job returns only a reservation it can prove, and the Source buffer is bounded on load. Damaged data can no longer create Source.

### Added

- **Every imported spell reserves levels up to 10.** Servers that raise Iron's maximum level get working glyphs without a new catalog: 1,110 glyph ids, up from 777. The extra levels stay dormant until the server allows them.
- **Glyph ids are permanent.** ANS ships a ledger of every id it has published and refuses to start with a catalog that lost one. An `unsupported` spell now keeps its glyph ids too, and a spell that leaves its catalog stays as a dormant "retired" glyph. Each world remembers the glyph ids it has used and warns at startup if any go missing.
- **Addon spells.** Catalogs are also read from `config/ars_n_spells/glyph_catalogs/`, besides `ans_glyph_catalog/*.json` in mod jars. A catalog may add spells and extend levels but never remove or reassign ids; a broken optional catalog is rejected whole with the reason, and a broken ANS catalog stops startup. `tools/generate_iron_glyph_catalog.py pack` builds an addon catalog, optionally as a catalog-only jar, from `/ans glyph inventory export`. Guide: `docs/3.4.1/catalog-packages.md`.
- **One mapping schema on both loaders** (schema 2, 3.4.0 files still accepted): namespaced `ars_n_spells:policy` and `ars_n_spells:press_tiers` documents, a Self-only restriction (`"adapter": "ars_n_spells:self"`), and unknown fields reported with their file and field instead of ignored. A higher-priority pack overrides a lower one; two conflicting files at the same priority disable that spell until fixed. Reference: `docs/3.4.1/mapping-schema.md`.
- **New operator commands.** `/ans glyph report`, `explain <spell> [level]`, `validate` (a dry run of the loaded mapping files) and `inventory export`. `/ans glyph inspect` shows the registered and live maximum. Offline: `tools/validate_glyph_mappings.py`.

### For developers

- New GameTests cover the zero catalyst, forged Press reservations, uninscription through the real brazier with a really bound book (and with a stray item in both drop orders), native level events, channel pulse levels, free recasts, live maximum and school changes and the registry order behind early identities: 419 required.
- Shared fixtures in `src/test/resources/ans_shared_fixtures` (catalogs, mapping schema, effective levels, policies and Press terms) are run by both loaders' unit tests and by the offline validator. `tools/verify_loader_parity.py --section behaviour` checks that they and the shared tools are identical in both checkouts.
- The ritual GameTests no longer drop items where they could fall out of range.
- Evidence: `docs/3.4.1/testing.md`. Contracts: `docs/3.4.1/identity-and-levels.md`, `docs/3.4.1/casting-contract.md`.

## [3.4.0] - 2026-10-21

Client and server both need 3.4.0: the network protocol changed (version 9). It includes every 3.3.7 change below.

### Fixed

- **Touch spells cast from scrolls now work.** An Ars spell with **Touch** did nothing when cast from a Spell Loom scroll, an item inscribed by the Spell Transcription ritual, or a spell bound into an Iron's spell book. It now behaves as it does in an Ars spell book: right-clicking strikes the block or creature you are aiming at, within normal reach. This works from the hand, the Iron's spell wheel, a staff and the Curios spell book slot.
  - With nothing in reach, the cast is refused and costs nothing, and no cooldown starts.
  - Sensitive behaves as in Ars and can touch air or water.
  - The server chooses the target, so a modified client cannot aim at something out of reach, out of sight, or in another dimension.
  - One click casts once. A block's own interaction still comes first (a crafting table opens), and the scroll's own item action no longer runs alongside the cast. Sneak-right-click still switches between a carrier's spells.
  - Self, Projectile and other forms behave as before. Existing scrolls and books work without being remade.
- Ars spells cast at a block from an Ars spell book released their mana hold at the end of the tick instead of when the cast finished. They now release it straight away.

### Added

- **The Glyph Press.** A new workstation that turns a filled Iron's scroll into a **learnable Ars glyph** for that spell at the scroll's level. A Firebolt III scroll becomes a Glyph of Firebolt III, never another level.
  - **Crafting:** gold ingots, a Source Gem, archwood planks, a lectern and obsidian. The recipe needs Iron's Spells 'n Spellbooks installed.
  - **Each glyph uses:** the scroll, one **Blank Glyph Plate** (smooth stone, a gold nugget and an amethyst shard make two), Source Gems, and Source.
  - **Cost by tier:** tier I needs 1 gem, 500 Source and 5 seconds; tier II 2 gems, 1,500 Source and 7 seconds; tier III 4 gems, 3,000 Source and 10 seconds. The tier follows the spell level's rarity in Iron's. There is no chance of failure.
  - **Source:** the Press holds up to 4,000 Source, from Source Jars within 4 blocks or from a Source Relay.
  - **The screen** shows the spell, its level, school and icon, the glyph it makes and whether you already know it, how the glyph can be cast, and exactly what is missing ("Insert a filled Iron's scroll", "Requires tier II catalyst materials", "Output slot is full", ...). **Inscribe Glyph** starts it, **Cancel** gives everything back, and **?** explains it.
  - Hoppers feed scrolls from the top and plates and gems from the sides, and take glyphs from the bottom. Materials in use are locked, and only a player can start a glyph.
  - Breaking the Press drops what it holds, exactly once. A glyph in progress returns its materials. Jobs survive a server restart. On a dedicated server, a job that finishes before anyone has logged in waits for Iron's spell settings to load. It then completes, or, if the server's settings no longer allow it, stops with its materials returned.
- **Imported Iron's glyphs.** A pressed glyph is a real Ars glyph. Learn it by using it, then add it to any Ars spell with forms and augments:
  - buffs need Self;
  - spells that need a creature, a block or a spot need Touch or Projectile;
  - Iron's projectiles launch from you with Self, or strike what your spell hit;
  - teleports move only you, and summons appear where the spell lands;
  - charged spells wait their cast time before the rest of your spell continues, and channels pulse until they end, each pulse paid for.
  - **Augments:** Amplify and Dampen raise or lower the effective level, within the spell's levels and at most two up. Accelerate and Decelerate change charge time or projectile speed. Extend Time and Duration Down lengthen or shorten a channel.
  - The Iron's spell keeps its own rules: cooldown (shared by every level of the spell), recasts, Eldritch learning, and the events other mods listen to.
  - Mana is charged once for the Ars part of your spell and once for each Iron's effect, in your mana mode. An effect that misses is not charged.
  - Every ordinary player spell of Iron's 3.16.3 has glyphs, 111 spells and 777 glyphs in all. Cloud of Regeneration is disabled in Iron's default config, so its glyphs stay dormant there.
- Without Iron's, or when a server turns imported glyphs off, glyphs stay in books and in what you know as **dormant** glyphs. They never turn into another glyph, and they work again when the reason goes away.
- Learning several levels of one Iron's spell counts as one glyph towards Ars's glyph mana bonus (setting `iron_glyph_mana_bonus_policy`).
- Glyph Press conversions appear in JEI with the real scrolls and glyphs. The Press and the plate have pages in the Ars Worn Notebook.
- New commands: `/ans glyph inspect`, `/ans glyph coverage` (operators) and `/ans glyph sessions`.
- New server settings: `enable_iron_glyphs`, `enable_glyph_press`, `iron_glyph_mana_bonus_policy`, `max_imported_effects_per_spell`, `max_foreign_emissions_per_cast`, `max_active_glyph_sessions_per_player`, `glyph_press_source_capacity`, `glyph_press_source_scan_interval_ticks` and `glyph_press_source_radius`.
- Data packs can tune or disable glyphs per spell and level, under `data/<namespace>/ans_iron_glyphs/`. Addon mods can add their own Iron's spells as glyphs.

### Known limits

- Pocket Dimension and Sacrifice glyphs were not tested casting successfully in automated tests: the test server has no pocket dimension, and its fake players cannot own summons. Both were tested refusing safely.
- Spells from Iron's addons have no glyphs unless the addon ships a glyph catalog entry.
- With Ars Affinity, an imported glyph adds no Affinity progress of its own, as a native Iron's spell adds none. Affinity weighs progress by a glyph's Ars mana cost, and an imported glyph's price is its Iron's spell's own cost, charged separately. The Ars glyphs in the same spell progress as usual.

## [3.3.7] - Unreleased

### Fixed

- Max mana in `iss_primary`, the default mode, no longer drops after updating from 3.3.4. A player reported their max mana falling from 740 on 3.3.4 to 350 on 3.3.5, and staying at 350 on 3.3.6; their loader and mode were not given. This build's 3.3.5 change produces that shape, and no published Forge build does.
  - Cause: 3.3.5 aligned this build with Forge and sized Iron's pool as Iron's own maximum plus the Ars gear bonus. Ars's base pool, glyph bonus and book tier, which 3.2.x to 3.3.4 counted, no longer counted.
  - Iron's max is now the larger of two amounts: Ars's own maximum, and Iron's own maximum plus the Ars gear bonus. Each Ars amount is multiplied by `conversion_rate_ars_to_iron`. Ars gear sits inside both amounts, so the larger is taken rather than the sum, and gear is not counted twice.
  - At the default rate 1.0 the result is never below 3.3.4 or 3.3.5: the Ars maximum gives the 3.3.4 value, and the gear bonus keeps the 3.3.5 value where Iron's own pool is the larger. At other rates the Ars maximum is now converted like every other Ars amount, so a 740 Ars maximum gives 370 at 0.5 and 1480 at 2.0. 3.3.4 used it unconverted at every rate.
  - With `respect_armor_bonuses` off, `iss_primary` still adds nothing. `read_curio_attribute_modifiers` and `respect_enchantments` keep what they cover out of the Ars maximum as well as the gear bonus. `hybrid`, `ars_primary`, `separate` and `disabled` are unchanged. The Forge 1.20.1 build applies the same rule.
- Existing worlds recover at the next reconciliation, within a second of login, with no config edit, re-equip or progression change. Mana already removed by the lower maximum is not refunded; it regenerates.
- Logging in no longer cuts the mana balance down to a maximum computed before the player's gear is on. Since 3.3.0 the login reconciliation clamped the pool at once, but vanilla applies equipment attribute modifiers only in the player's first tick. Every relog therefore lost the part of the balance that gear made room for: in the test fixture, a saved 700 became 490. The modifiers are still rebuilt at login, but the clamp and client sync now run at the end of the first tick. The Forge build has no login clamp.

### Added

- **A spell school for custom Ars spells.** The Spell Loom has a **School** button, separate from the cosmetic icon and background, that opens a **Spell school** picker.
  - The default is **Automatic (from glyphs)**, which keeps the previous behaviour, multi-school scaling included.
  - The picker also offers every installed Iron's school that has a spell-power attribute, addon schools included.
  - A chosen school is stored on the spell entry, as the optional `school` field of the `ars_n_spells:cross_spells` component, in both the save codec and the network codec. It is the only school used for spell-power scaling, affinity and progression; nothing accumulates from the glyph schools.
  - Effects, damage types and cooldown categories still come from the glyphs.
  - The old `nature` field stays a cosmetic background. Entries made before 3.3.7 have no school and stay Automatic.
- The cast itself carries the school, in the Ars `SpellContext` tag `ars_n_spells:mechanical_school`. Delayed effects and projectiles in flight keep the school of the cast that launched it, not the caster's later casts or held item.
  - It applies to direct scroll casts and Iron's spell-wheel casts.
  - It survives export, copying, save and reload, inventory moves, and every binding route.
- The Loom's **Apply** button changes the school of a finished carrier scroll in the target slot, in place. Nothing is rebuilt or consumed.
- New commands: `/ans school list`, `/ans school show`, and, for ops, `/ans school set <school>|auto [entry]`. `/ans export_to_irons_scroll` takes an optional school.
- `allow_spell_school_override` (server, default `true`). `false` allows only Automatic; spells that already carry a chosen school keep it stored but cast as Automatic.
- Tooltips list the school of each Ars entry, for example `School: Ice (chosen)` or `School: Automatic (from glyphs: Holy)`, and say when a chosen school is not installed or not allowed. The guide's Spell Loom entry gains a page.
- `SpellSchoolGameTests`, with the same 18 scenarios as the Forge build. They cover:
  - Loom inscription, refusal and Apply, through the real request handler, including replayed and stale requests;
  - scroll and wheel casts that train only the chosen school;
  - legacy entries, removed addon schools, and unchanged native casts;
  - measured damage for a chosen school, and Automatic multi-school scaling;
  - a delayed hit that keeps its school;
  - Inscription Table, command and ritual binding;
  - dedup, plus export, copy, save and commands;
  - a server with overrides disabled.
- Unit tests cover the choice rules, both codecs, legacy decoding, the explicit analysis and the payload.
- `ManaCapacityGameTests`, with ten scenarios on real players driven through the player tick and the level's entity tick. They cover:
  - the Ars floor at rates 0.5, 1.0 and 2.0, and the gear bonus when Iron's own pool is the larger;
  - fractional gear with Iron's multiplicative modifiers, and stable repeated reconciliation;
  - hotbar switching and removal of a held bonus;
  - Curios with `read_curio_attribute_modifiers` on and off;
  - relog, respawn, dimension change and a save/load restart that keeps the saved balance;
  - a world upgraded from 3.3.6;
  - Iron's and Ars casts, and regeneration, above the old ceiling;
  - the other four modes;
  - the client attribute sync.
- `SharedPoolCeilingIssPrimaryTest` covers the arithmetic.
- Tested: Minecraft 1.21.1, NeoForge 21.1.248, Ars Nouveau 5.13.1, and Iron's Spellbooks 1.21.1-3.16.3. Ars Nouveau's mana classes (`ManaUtil`, `ManaCap`, `ManaData`, `ManaCapEvents`, `MaxManaCalcEvent`) are byte-identical in 5.13.1, 5.13.2 and 5.13.3.

### Changed

- Binding dedup compares what a spell does: the Ars payload without its cosmetic keys (name, colour, sound, particle timeline), plus the school.
  - A cosmetic-only copy of a bound spell is now refused as a duplicate. Before, a renamed or recoloured copy bound again.
  - The same glyphs with a different school bind as a separate wheel entry.
- The Loom labels its background `Background: … (cosmetic)`, and the icon picker says backgrounds do not change the school. The Loom screen is 16 px taller to fit the School row.
- The network protocol version is now 8 (was 7), because Loom requests carry the school. Client and server must both run this build.

## [3.3.6] - 2026-10-03

### Fixed

- An Ars Nouveau spell bound into an Iron's spellbook can now be cast by right-clicking an Iron's staff. The hotkey cast worked, but the staff cast failed with "Cross-cast failed: the book carrying this spell (wheel slot N) could not be found" and the server logged "no carried spellbook holds a sidecar entry". Iron's starts a staff cast (any item with its `casting_implement` component) with the staff itself as the casting item and the staff's hand as the equipment slot, while the cast source still says the spell came from the equipped spellbook; ANS treated the staff as the only possible carrier and refused. The carrier is now read from the cast source and the slot: a spellbook cast resolves against the equipped book and nothing else, a cast from a held container (an imbued weapon, a scroll) resolves against that item, and a book without the entry is still refused rather than redirected to another book that shares the wheel slot. Verified against Iron's 1.21.1-3.16.3.
- A cast made while the Iron's pool sits above its `max_mana` ceiling is no longer refused. 3.3.4 and 3.3.5 refused it outright (`CEILING_INCONSISTENT`, "Cast stopped. Check your resources; details are in the server log."), which a player saw as every Iron's spell failing at full mana. The ceiling can sit below the pool for a few ticks after a max-mana modifier goes away, until Iron's next regeneration tick applies it. The payment now moves exactly the spell's price, keeping Iron's ceiling clamp off its own write, and that regeneration tick, not the payment, does the clamping. The first such payment per player and server run is logged with the ceiling's modifiers, so a pack author can see which bonus was missing. A refund that a full pool cannot hold is released and logged as capped instead of blocking every later cast as `INCOMPLETE_COMPENSATION`, as on Forge since 3.3.5.

### Added

- GameTests for the staff path: a bound Ars spell cast by right-clicking a staff, in creative and funded survival; the hotkey path with a staff held; two bound books sharing a wheel slot; a stale binding next to a valid book; a book that is only held; and a native Iron's spell cast from a staff, with its payment and cooldown.

## [3.3.5] - 2026-09-27

### Fixed

- Iron's spells no longer stop with "Cast stopped. Check your resources; details are in
  the server log." when Animus, or another mod, checks mana inside Iron's own mana
  payment. 3.3.4 took the price as soon as Iron's final cost event ended, before Iron's
  own mana check and write. Animus checks affordability at that point for its
  blood-magic casting. It saw the pool already debited and cancelled the cast; ANS
  refunded it and logged `Effect boundary not reached`. Any spell costing more than half
  the remaining pool failed, such as Scorch at level 9 (90 of 100 mana). ANS now takes
  the price where Iron's writes its own mana debit and replaces that write. The check
  sees the pool as Iron's would, and an Animus blood-magic top-up there pays for the
  cast. The cost event then states what ANS will take from the pool Iron's reads: the
  converted amount in `ars_primary`, the Iron's share of a dual-cost split, and 0 for
  bound Ars spells.
- A cast that another mod cancels before its effect now costs nothing and is not
  reported as a payment failure: no warning and no "Cast stopped" message. Iron's own
  follow-through runs as it would without ANS, and debug mode logs
  `stage=vetoed_before_effect`.
- The startup self-check now names each handler it needs and also covers the payment
  and cast-ticker mixins. Before, any ANS method on `AbstractSpell` passed, so a failed
  payment mixin would not have been reported.
- Channelled Iron's spells no longer stop with a payment failure when mana runs low.
  3.3.4 turned off Iron's own end-of-channel check, so a channel that ran low went on
  into a pulse the caster could not pay and stopped with "Cast stopped. Check your
  resources; details are in the server log." ANS now checks after every paid pulse, at that pulse's final price and in
  the pool that paid it. When the balance cannot cover another pulse, the channel
  finishes as Iron's native final pulse, with cooldown, scroll consumption and
  completion. Cost changes made by `SpellOnCastEvent` listeners are honoured; Iron's own
  check only ever saw the base cost.
- `ars_primary`: Iron's mana regeneration can no longer lower the Ars pool. In this mode
  Iron's regeneration reads and writes the Ars balance but capped it at Iron's mirrored
  `max_mana`, which is rounded down to a whole number and can lag the real Ars maximum.
  When the mirror was lower, that cap removed mana without any cast. It is the only such
  path found and the most likely cause of the reported dip while scrolling the hotbar,
  although the report itself (from a Forge pack) has not been reproduced. Regeneration
  may now only raise the balance.
- The shared-pool ceiling is no longer computed before an equipment change has taken
  effect. NeoForge fires the change event before vanilla swaps the item's attribute
  modifiers, so ANS now reconciles at the end of the player's tick. Delayed ceiling
  updates are merged per player, so an older maximum can no longer be applied after a
  newer one.
- A resource shortage now names the resource and the spell and says what was needed
  and what was available ("Not enough Iron's mana for <spell>: <needed> needed,
  <available> available."), instead of the generic message. Shortages are ordinary gameplay and are no longer logged as warnings;
  debug mode records one line per failed cast. Other payment faults still warn, now
  including the price. These diagnostic lines identify the player by a pseudonymous
  token instead of their UUID.

### Added

- `inscribed_ars_default_cooldown_ticks` (Cross-Cast Inscription, 0-12000 ticks, 20 ticks
  = 1 s): Iron's cooldown after an Ars spell bound into an Iron's spellbook casts
  successfully from Iron's spell wheel. It uses Iron's own cooldown system, so Iron's
  cooldown reduction, the wheel's cooldown display and saving across relogs all apply. A
  failed, refused or unpaid cast starts no cooldown. Newly generated configs use 40 ticks
  (2 s); configs from earlier versions migrate to 0, which keeps the previous behaviour
  (config schema 3). Changes take effect on the next cast after the config reloads. The
  setting is also on the in-game settings screen. Books that reuse the same proxy slot
  share its cooldown. Ordinary Ars casts, ordinary Iron's spells and Iron's spells
  inscribed into Ars items are unaffected, and the unified category cooldowns remain a
  separate check.
- Debug mode logs both mana pools, the Iron's ceiling, the selected slot and the held
  item whenever equipment reconciliation changes something (at most ten lines per second
  per player), and each regeneration write refused because it would have lowered the Ars
  pool.
- New GameTests cover channels that run out of mana in all five modes, a SWORD channel
  with a halved final cost, a delayed SWORD cast charged once at its final price,
  `ars_primary` hotbar cycling with Iron's regeneration, removal of a real maximum-mana
  bonus, the inscribed cooldown (success, failure, zero, cooldown reduction, shared
  slots, category cooldowns) and Ars Affinity interoperability.
- New GameTests reproduce the Scorch report with a GameTest-only mixin at the call
  Animus uses: an affordability check in all five modes at conversion rates 0.5, 1 and
  3, a top-up of an underfunded cast, a cancel before the effect, and a channel under
  the check. Only `runGameTestServer` sets `-Dans.gametest.castProbe=true`, which
  applies that mixin.
- `-PwithArsAffinity` adds Ars Affinity 1.1.1 (and the Ars Elemental it requires) to the
  GameTest runtime.
- `tools/pack_presets.py` accepts config schema 3 as well as 2.

### Compatibility

- Ars Affinity 1.1.1 (CurseForge file 7416588) works with ANS without any integration
  code. Tested with and without Iron's: an Ars cast, including one cast from Iron's spell
  wheel, adds Affinity progress exactly once; a native Iron's spell adds no glyph
  progress; Mana Tap restores the pool the current mana mode pays from, in all five
  modes. ANS's own school affinity stays separate from Ars Affinity's perk tree. Other
  perks, relog/death/dimension persistence and the two mods' screens were not tested.
- Animus 5.2.13 was inspected from its jar and its mixin inside Iron's mana payment was
  reproduced with a GameTest probe; Animus itself was not run. Better Spellcasting
  1.2.0, Ace's Spell Utils 1.2.7.2, Caster Curios Bonus 1.1.1 and Iron's RPG Tweaks
  2.2.3 were inspected and do not act inside that payment.
- Tested: Minecraft 1.21.1, NeoForge 21.1.248, Ars Nouveau 5.13.1.1400, Iron's
  Spellbooks 1.21.1-3.16.3, Ars Elemental 0.7.10.1, Ars Affinity 1.1.1. Commands and
  results are in `docs/3.3.5/testing.md`.

### Forge / NeoForge parity

The Forge 1.20.1 and NeoForge 1.21.1 builds now have the same features, configuration, commands, datapack tags and translations, except for integrations whose mod has no build for the other Minecraft version (Covenant of the Seven and Too Many Glyphs exist only for 1.20.1; Ars Affinity and Ars Elemancy only for 1.21.1). `docs/3.3.5/parity-review.md` lists every remaining difference and why. Fixed on this build:

- **Source Jar synergy never ran on NeoForge.** Its handler was never registered with the event bus, so standing near a Source Jar did nothing. It now regenerates the shared pool as documented (`source_jar_synergy_multiplier`).
- **`iss_primary` gave Iron's pool the whole Ars maximum.** Iron's max mana was raised to Ars's real maximum (base, book tier and all) instead of receiving the Ars gear bonus. It now adds the Ars gear bonus times `conversion_rate_ars_to_iron`, as the README describes. **Players whose Ars maximum was larger than their Iron's maximum will see a smaller Iron's pool in `iss_primary`.**
- `hybrid` with `respect_armor_bonuses = false` removed the shared-pool ceiling. It now keeps it and drops only the gear regen bonus. A lower ceiling deletes mana on the next write.
- The shared-pool ceiling no longer shrinks when `respect_enchantments` or `read_curio_attribute_modifiers` is off. Those toggles decide what is transferred, not Ars's own maximum.
- Ars gear regen mirrored onto Iron's now counts only worn equipment and curios. Ars Mana Regen potions are mirrored separately in `iss_primary` (0.5 mana/sec per level, times the conversion rate) and removed when the mode changes. Before, every Ars regen modifier was mirrored in both `iss_primary` and `hybrid`.
- The Iron's ceiling uses the same amplification-aware formula as Forge when another mod multiplies Iron's max mana.
- Iron's gear is folded into Ars's maximum and regen only on the server, and never below zero.
- Mode and config changes remove every current and legacy ANS modifier identity through the shared `FeatureCleanup` contract, which now has a NeoForge implementation. A resulting clamp of the pool is logged.
- `UnifiedCooldownManager.clearCooldowns` and `clearCooldown` also send the cleared state to the client, as on Forge. Nothing in ANS calls them; the change keeps the two APIs identical.
- Cycling an item that carries a single spell reports "1/1" instead of doing nothing.
- Translation punctuation and the uncastable-spell wording match the Forge build.

Added: the casting smoke harness (`runClient -PwithCastingClientSmoke`, optionally `-PcastingSmokeAddress`, and `runServer -PwithCastingServerSmoke`; `runServer` honours `-PgametestRunDir`). Also added are GameTests ported from Forge: mode-change cleanup, the shared-pool ledger, named Ars Elemental and Ars Zero glyph schools, proxy casts from a Curios-equipped or held book, the bind command, exported carriers and unbinding, proxy registration, and ghost scrolls. The shared `ParityBehaviourGameTests` and three unit-test classes (`SharedPoolCeilingAmplificationTest`, `SchoolResolverAddonTest`, and the portable half of `ConfigSchemaMigrationTest`) were added as well. `tools/verify_loader_parity.py` now checks both directions, including GameTest coverage, and runs from either checkout (`--forge` or `--neoforge`).

## [3.3.4] - 2026-09-14

### Fixed

- Ported Forge 3.3.4 native cast payment ownership: final cost listeners run once,
  the replaced native debit is suppressed, and effects, channel cancellation,
  scroll consumption and native/category cooldowns share the same cast lifecycle.
- Added measured debit/refund recovery, exact Ars double balances, float precision
  refusal, exception-safe validation scopes and persistent unresolved obligations.
- Restored optional Iron's payment/ticker mixin gates and bundled MixinExtras 0.5.3.
- Added the Curios attribute mirroring toggle and matched Forge's 0.5% affinity
  helper, 95% fresh-config resonance threshold, Source Jar bounds and primary-school
  default. Existing saved configuration choices remain unchanged.
- Carrier revisions now cover every native item component. The client/server
  network protocol advances to 7 so older clients cannot send incompatible revisions.
- Restored blank-scroll drops in Iron's Catacombs armory and Citadel tomes loot tables.
- Added portable translations, full casting regression fixtures, a native Curios
  toggle fixture and repeatable cross-loader config/resource/contract checks.

Covenant LP/aura/Blasphemy and Too Many Glyphs remain unavailable on 1.21.1, as
agreed for this parity pass. Native data components, attachments and loader APIs
remain in use. See `docs/3.3.4/parity-review.md` for exact validation and limits.

## [3.3.3] - 2026-09-12

### Changed

- Replaced the Spell Loom cube with the ornate workstation shared with Forge:
  carved supports, brass fittings, amethyst finials and individual weaving threads.
  Minecraft-style 16x16 textures include the completed gold diamond beneath the
  open wire mesh; the purple cloth square has been removed. The block now has a
  shaped selection/collision outline and renders neighboring blocks through its
  open frame. Item presentation uses the same model and transforms as Forge.

## [3.3.2] - 2026-09-07

### Fixed

- Iron's contextual mana bar now hides when the displayed mana is full even if
  equipment or shared-pool modifiers give the maximum a fractional value. The
  visibility check uses the same integer precision as Iron's mana packet and HUD,
  preserving held casting items and the Always/Never settings.
- Fixed the shared visibility predicate on both Forge 1.20.1 and NeoForge 1.21.1,
  so the XP bar returns when the contextual mana bar hides at the XP anchor.
- Both loaders use identical mana-visibility rules and regression cases. No
  config, network protocol, or save-format changes from 3.3.1.
- Includes the pending audit implementation and 3.3.1 transaction receipt HUD
  removal in the primary NeoForge source checkout.

### Added

- Overlay diagnostics (debug mode) now listen at lowest priority and receive cancelled
  events, logging once per layer when its Pre arrives already cancelled and once when
  its Post fires — so the log shows whether a third-party HUD (for example one drawing
  from the vanilla hotbar) was suppressed, and by what.

### Testing

- A unit test pins that the mana-bar matchers never match vanilla or third-party overlay
  ids (`minecraft:hotbar`, `minecraft:potion_icons`, `minecraft:effects`,
  `durabilityviewer:*`).

Validation: full builds, unit suites, and ISS-absent/loaded GameTests passed on
both loaders. See [the 3.3.2 verification record](docs/3.3.2-validation.md).

## [3.3.1] - 2026-09-06

### Removed — transaction receipt HUD

- Removed the transaction receipt HUD and its whole client delivery chain: `TransactionHud`,
  `ClientTransactionState`, `TransactionSyncPayload`, `TransactionSnapshotCodec`, and
  `TransactionSync`. The panel rendered every frame for the eight seconds a receipt stayed live,
  and was already suppressed while the player was null, the HUD was hidden (F1), or a screen was
  open; it is not kept around for later revival, it is gone.
- `ArsCastPayments` and `IronsCastPayments` no longer report a transaction after a cast; neither
  publishes a snapshot. `TransactionSnapshot` itself survives, because its nested `Reason` enum
  remains a record component of `NativePayment.Result` for server-side payment bookkeeping;
  `NativePayment.settle` returns that `Result`, not a `TransactionSnapshot`, and nothing in main
  source constructs a full snapshot any more.
- Removed the `transaction.ars_n_spells.*` lang keys backing the deleted HUD.
- Network protocol bumped again for this removal. A partial payload set (server and client
  disagreeing on which payloads exist) would otherwise desync silently instead of failing to
  connect, so protocol version moves from `5` to `6`; this is a breaking, player-visible change —
  a client on the previous jar cannot connect to a server on this one, and vice versa.

## [3.3.0] - Unreleased

3.3.0 updates both Forge 1.20.1 and NeoForge 1.21.1. The complete requirement and validation record is in [the audit closure ledger](docs/3.3.0-audit-status.md). Implementation and runtime verification are tracked separately; this entry does not certify unexecuted release gates.

### Custom spell icons and backgrounds

- Added 274 semantic icon IDs, original 16px and separately authored 32px art, normal/selected/disabled/high-contrast/monochrome variants, and 11 selectable icon frames/backgrounds.
- Added the icon library and Loom icon/frame picker with search, labels and keyboard focus. Stored logical icon IDs retain legacy aliases. Resource reload publishes a replacement registry and checks whether textures exist before choosing a fallback.
- Native Iron's proxy icons resolve from the selected physical carrier; ambiguous carrier selection refuses instead of silently choosing another book. The eight existing proxy registry IDs remain stable.

### Vanilla GUI overhaul

- Replaced purple panels across the Spell Loom, details, icon picker, school journal, compatibility screen and settings with light-grey container bevels, dark labels without shadows, recessed slots and native Minecraft buttons. HUD receipts now use a neutral translucent black background and white text.
- The Loom fits the minimum 320x240 scaled viewport with a 176x224 panel, a vanilla-style recipe arrow and separate output/icon slots. Concise localized status hints link to complete tooltips and details.
- Loom details wrap and scroll using the mouse wheel, scrollbar or keyboard. Settings use native focusable controls with narration and read-only gating; descriptions have full tooltips. Icon selection uses white borders and an inset state, with native hover/focus feedback.
- Forge 1.20.1 and NeoForge 1.21.1 share the presentation with explicit background-rendering adapters so NeoForge's blur stays behind the panels. See [GUI design and validation](docs/3.3.0/gui-overhaul.md).


### Casting and resource accounting

- Native cast contexts own immutable quotes. Repeated price checks do not debit resources; a successful payment occurs at the native expenditure boundary before effects. Canceled casts release uncommitted reservations.
- Quotes contain final paying units. Native spells in separate mode pay only their own pool; reusable cross-casts use normalized dual-cost shares. Directional flat rates apply across a resource boundary. Equal-percentage conversion is a separate policy using captured native maxima.
- Restored public Ars mana set/add/remove behavior while limiting native regeneration suppression to the native regeneration tick. Native pool adapters remain available when sharing is disabled.
- Native Iron's long casts and full-cost scrolls retain their initiation price and pay before effects; accepting scroll use is only initiation. Generic reusable carriers use trusted native book semantics and native effective spell levels.
- Forge LP/aura payment is associated with the initiating cast instead of an unrelated per-player queue. Missing or insufficient alternate resources follow the configured refusal, native-fallback or legacy-open policy. Full Covenant-stack runtime acceptance remains recorded separately.
- Cross-cast packets validate the current hand, carrier fingerprint, player/menu state and server-selected descriptor. Bounded rate and nonce admission refuse replay and stale swaps.

### Schools, progression, equipment and Source

- School classification uses payload roles and declared metadata, with namespaced custom-school identity. Deterministic mapping overlays expose provenance and synchronize replacement snapshots to clients.
- Unified Neo progression modifier identity and cleanup of historical IDs preserve accumulated cast counts. Live cleanup removes owned contributions before recomputing and synchronizing affected state.
- Shared mana ceilings use native attribute contributions without repeatedly amplifying owned modifiers. Curios and enchanted-equipment integration use actual attribute operations and bounded regeneration conversion.
- Resonance uses its configured threshold, linger duration and strength. Source Jar proximity caches expire when stationary and invalidate on dimension/tag/config changes; discovery cadence no longer determines mana income.

### Inscription and diagnostics

- Loom planning reads reusable sources without consuming them, refuses already-filled targets, and preserves inventory when output is occupied. Transcription converts one target unit and returns the remainder.
- Both loaders apply the same source/target insertion and output extraction policy. Unbinding removes owned proxies/metadata while retaining native spells and upgrades. Future schemas are refused without rewriting the saved item.
- Added read-only school, progression, compatibility/diagnostic and removal-report tools. See the player and pack-author guides for command syntax and limits.

### Migration and validation

- Network protocol is now 5; update clients and server together. Config schema 2 migrates prior Source income with a backup and preserves explicit payment policy. Item/component schema stamps and schema-v2 school mappings retain legacy reads and unknown identities.
- Both loader branches have blocking dependency-absent and loaded GameTest CI, isolated run directories, explicit runtime identities, and exact completion/executed/skipped log validation. Shared domain code and golden fixtures have a checked SHA-256 manifest.
- Validation includes native resolver/resource/effect tests, non-unit conversion rates, replay admission, inventory conservation, and negative completion-log fixtures. Fresh run results and remaining client, multiplayer, performance and optional-version gates are listed in the ledger.

## [3.2.5] - 2026-09-04

### Fixed: cross-mod combat stat scaling never worked and has been completely rewritten

**The bug:** Ars 'n' Spells computed the correct Iron's spell-power multiplier when a spell was cast, but waited for the resulting damage event and rejected it unless the damage-source message id contained `"magic"` or `"ars_nouveau"`. Ars Nouveau 5.x uses message ids like `"player"`, `"fire"`, and `"freeze"`, so every Ars spell damage event was rejected and scaling never applied. Players saw this as "Iron's armor bonuses do nothing for Ars spells".

**The fix:** Two new event handlers replace the old time-window guessing:
- **`ArsDamageBridge`** subscribes directly to Ars Nouveau's `SpellDamageEvent.Pre` and multiplies damage by the Iron's-derived multiplier (global + school power, affinity, resonance, capped). No staging map, no time window, no message-string guessing.
- **`IronsDamageBridge`** subscribes to Iron's `SpellDamageEvent` and adds the player's Ars `SPELL_DAMAGE_BONUS` perk as a flat value, exactly once per hit. The perk is read from the player's runtime attributes, so any source of the perk (armor, curios, potions, other mods) is picked up automatically. The `spell_power_cap` is deliberately not applied — it caps a multiplier, not a flat addition.

**Scaling formula (unchanged from the old intent):** `(globalSpellPower + (schoolSpellPower - 1.0)) × affinity × resonance`, capped by `spell_power_cap`. A four-piece Iron's school set grants `SPELL_POWER` 1.20 and matching school power 1.40, so the multiplier is `(1.20 + (1.40 - 1.0)) × affinity × resonance = 1.60 × …`.

**Multi-school support:** Spells resolving to multiple schools (dual-element addon glyphs, compound-school recipes) now respect the configured `multi_school_power_policy`:
- `primary` — only the first-resolved school scales the spell (same one affinity and progression track).
- `max` — the strongest matching elemental attribute (default; prevents all-element spells from stacking bonuses).
- `average` — the mean of all matching attributes (rewards broad investment; penalizes schools the caster has no gear for).
There is deliberately no `sum` option — adding every matching bonus would make spells stronger purely for carrying more labels.

**Documented policy split:** damage scaling uses every school the policy resolves; affinity and progression always credit only the primary school.

**Combat independence from mana mode:** Cross-mod combat scaling (both directions) remains active even when `mana_unification_mode = DISABLED` — a player who earned armor and spell stats on either side should keep them regardless of how mana is pooled.

**Diagnostics:** `/ans debug combat` (permission level 2) reports mana mode, the multi-school policy, all combat toggles, the `spell_power_cap`, the player's Ars and Iron's spell-damage attributes, and a snapshot of the last Ars and Iron's spell hit (schools resolved, all factors in the multiplier calculation). Snapshots are only recorded while `debug_mode` is enabled; attributes that cannot be read are reported as unavailable rather than zero.

**Build profile fix:** `-PwithIronsRuntimeGameTests` now boots for the first time. Iron's requires `playeranimator` as a dependency; the profile now pulls it from CurseForge (see `gradle.properties`). Previously the profile failed at mod-load, and because the GameTest server exits 0 on mod-loading failure it silently reported success. Four pre-existing GameTest failures in `CrossCastGameTests` and `RitualLifecycleGameTests` are now revealed by the profile.

### Added

- **Ars Zero (2.0.2) is now a verified optional addon.** The `-PwithArsZero` GameTest profile pulls both Ars Zero and Ars Elemental (a Zero dependency); the addon suite now runs nine tests: the three generic checks (glyph serialization, school resolution, exception-free resolution) for each addon, plus three Ars Zero-specific checks (profile completeness, Spell Staff resolver mixin inheritance, cross-cast blacklist enforcement). The optional dependency declarations are in `neoforge.mods.toml` with version ranges from `gradle.properties` (`ars_zero_version_range`, `ars_elemental_version_range`).
- **Ars Elemancy (1.18.3+) is now a verified optional addon.** The `-PwithArsElemancy` GameTest profile pulls both Ars Elemancy and Ars Elemental (an Elemancy dependency); three GameTests validate the profile and its integration. Elemancy is equipment-only — armor, bangles, and spell foci — and registers no glyphs, so the glyph-based addon suites deliberately exclude it (they fail by design on an empty glyph list). Armor and bangles grant only mana-pool perks and apply no offensive stat, so they correctly grant no Iron's spell-damage bonus. Elemancy's major spell foci apply Ars Nouveau's Spell Damage effect conditionally (e.g., while the wearer is on fire), and because that effect raises the Ars `SPELL_DAMAGE_BONUS` attribute, **the Spell Damage from foci does carry into damaging Iron's spells** through the cross-mod bridge added in this same release. The optional dependency is declared in `neoforge.mods.toml`.
- **Cross-cast glyph blacklist** (`#ars_n_spells:cross_cast_blacklist` item tag): glyphs that only work within their native caster's context and must not be exported to Iron's scrolls or cast through the cross-cast pipeline. Ars Zero's five multi-phase control glyphs (temporal context form, anchor, sustain, select, discard effects) are shipped by default; pack authors extend or replace the tag. Enforced at the Spell Loom (screen tooltip), the `/ans export` command, the Spell Transcription ritual, and all cross-cast entry points. New lang keys document the rejection reason.
- **Datapack school overrides** (`data/ars_n_spells/ans_glyph_schools/` folder): the GlyphSchoolReloadListener was added in 3.2.0, allowing addon glyphs to have their ANS school reassigned without code changes. This release ships the first built-in data file (Ars Zero overrides: Conjure Blight → eldritch, and four control-flow glyphs → generic, which steer phases rather than resolve effects). Packs add new files or replace existing ones.
- **CompatIds constants** for `ARS_ELEMENTAL`, `ARS_ZERO`, and `ARS_ELEMANCY` (Ars Elemancy is 1.21.1 only).

### Changed

- **Documentation cleanup: Covenant of the Seven.** The mod has no 1.21.1 or NeoForge release and therefore no integration on this port. Stale build.gradle comments, ModTags javadoc, and MixinSpellResolverPreCast comments that referenced the deleted `src/covenant-disabled/` directory (removed in 3.2.1) were corrected. README.md and PORT_AUDIT_1.21.1.md brought into 3.2.1 parity.

## [3.2.4] - 2026-09-02

Parity with the Forge 1.20.1 **3.2.3** and **3.2.4** lines. The ritual bugs below were present
identically on both trees; two of the 3.2.4 performance items were already fixed in this port.

### Fixed: the ritual brazier never finished an Ars 'n' Spells ritual, so four rituals did nothing

- Placing a **Spellbook Binding**, **Spell Transcription**, **Spell Uninscription** or
  **Mana Infusion** tablet on a Ritual Brazier and lighting it did nothing at all: no items
  consumed, no result, no error message, and the brazier stayed lit indefinitely. Every one of
  these rituals had been inert since 3.0.0.
- Ars Nouveau only runs a ritual's payload once the ritual marks itself finished - the brazier
  calls `onEnd()` exclusively when `RitualContext.isDone` is set, and the only thing that sets it
  is a ritual calling `setFinished()` from its own `tick()`. All four of these rituals shipped
  with an empty `tick()`, so they burned forever and never reached their payload. They now run
  for about three seconds and then complete. Ritual tablets are not returned, matching Ars's own
  rituals.
- This went unnoticed because both the documentation and the automated tests reached for
  `/ans bind_scroll_to_irons_book` instead, which was never affected. New GameTests now drive a
  real brazier through the full light-burn-complete lifecycle, and assert that every one-shot
  ritual actually finishes.

### Fixed: ritual failure messages were silently dropped if you walked away

- A ritual's chat feedback went to the nearest player within 8 blocks *at the moment it
  completed*. Since a ritual now visibly burns for a few seconds, a player who lit it and stepped
  away got no message at all - success or failure. Rituals now remember who lit them (persisted
  across chunk unloads and restarts) and report to that player wherever they are, falling back to
  proximity only for redstone-triggered rituals.
- The binding ritual's advancement used a 16-block radius while its messages used 8, so a player
  twelve blocks out silently earned the advancement while being told nothing. Both now resolve the
  same player.

### Fixed: `/ans bind_scroll_to_irons_book` ignored the binding kill switch

- Setting `allow_ars_spells_in_irons_spellbooks=false` blocked the ritual but not the command, so
  the feature stayed available to operators on servers that had switched it off. The command now
  refuses too.
- The ritual also checked that setting only *after* validating the dropped items, so on a server
  with binding disabled you were told "unexpected item(s) in range" or "drop a carrier scroll and
  a spell book" - troubleshooting advice for a ritual that was never going to run. It now says the
  feature is disabled straight away.

### Changed: Spellbook Binding documentation

- The in-game tablet description had not been updated since before 3.0.0. It pointed at Spell
  Transcription for making carrier scrolls (the Spell Loom has been the survival path since 3.0.0)
  and claimed bound spells cast with right-click and sneak-right-click (they cast from Iron's
  native spell wheel). Rewritten, and it now states the "nothing else in range" rule the ritual
  actually enforces.
- The README, mod page and testing guide now say that the ritual reads *dropped items* rather than
  your inventory, give the three-block radius, note that any other item in range aborts the run,
  and explain that you light a brazier by right-clicking it with an empty hand. They also warn that
  Ars Nouveau ships its own ritual named literally **Binding** - a different ritual that makes
  Bound Scripts for familiars and ignores scrolls - which is easy to reach for by mistake.

### Performance: server-side hot paths trimmed

- The **Mana Well** ritual scanned every entity section within its range (configurable up to
  64 blocks) on every world tick for as long as the brazier stayed lit. It now walks the level's
  player list and tests each player against the same box, so an idle well costs almost nothing.
- The potion regen bridge asked NeoForge's `ModList` whether Iron's Spellbooks was loaded on every
  call, before its own gates. That lookup streams the whole mod list. It now uses the mod's cached
  answer, and the Source Jar regen synergy handler checks side before anything else.
- The shared-pool mana ceiling early-return and the change-gating of the resonance sync were
  already present in this port and needed no change.
- Port-only: the log-throttle table is now drained alongside the other static state stores when
  the server stops, so an integrated server does not carry it into the next world.

No gameplay behaviour changes beyond the ritual fixes above. No config, packet, or save-format
changes.

## [3.2.2] - 2026-08-28

Parity with the Forge 1.20.1 **3.2.2** line. The bug below was present identically on both
trees.

### Fixed: Iron's loot chests could contain fake "Ars 'n' Spells" spell scrolls

- Exploration chests, Mystery Scroll Pouches, magic-mob drops and wandering traders could hand
  you a spell scroll named after an Ars Nouveau spell whose tooltip read as a raw translation
  key (`spell.ars_n_spells.ars_cross_1.guide` and similar). These were the mod's eight internal
  `ars_cross_*` proxy spells - the hidden slots that let an Ars spell appear in Iron's native
  spell wheel - and they are meaningless outside a spellbook that carries the matching spell.
  Using one did nothing.
- Ars 'n' Spells does not modify any loot table, and never did. Iron's Spellbooks picks a random
  spell out of its own registry, and a spell is eligible unless it opts out with `allowLooting`.
  The proxies set `allowCrafting=false`, which keeps them out of the Scroll Forge, but Iron's
  loot never looks at that flag. They now opt out of looting explicitly, so no new one can be
  generated - by loot, by a wandering trade, or when a looted ring is imbued.
- They were also the most likely thing to be rolled, not the least: the proxies declare Common
  rarity, which carries the heaviest weight in Iron's random-spell table.
- A stray scroll already in your world is repaired the first time you right-click it: it becomes
  a blank Iron's scroll instead of a permanent dud, and the cast is refused rather than charged.
  Unopened chests are unaffected - loot is rolled when a chest is first opened, so they were
  never wrong to begin with.
- The internal warning logged when a proxy fires with no spellbook behind it is now rate-limited
  per player. Clicking a dud scroll repeatedly could otherwise flood a server log.
- Added the eight missing spell-description translations, so a proxy that is still visible
  anywhere shows readable text rather than a raw key.

## [3.2.1] - 2026-08-27

Parity with the Forge 1.20.1 **3.2.1** line, plus every gap a full three-way sweep of the two
trees turned up. The 3.2.0 release brought this port to the 3.2.0 feature set; the reference
line had since moved on, and the sweep found the port had also carried some behaviour across
without the guards that made it safe.

### Fixed: a mixin conflict that could stop an entire modpack from loading

- Adjusting the mana value Iron's reads inside `AbstractSpell.canBeCastedBy` used a `@Redirect`
  aimed at one specific instruction in that method. A mod that replaces the whole method - One
  Mana Bar does - removes that instruction, and Mixin treats it as a fatal error rather than
  skipping the injection. `require = 0` does not help: the check runs before the requirement
  count is ever consulted. On the 1.20.1 line this took twelve mods down with it.
- The adjustment now uses only `HEAD` and `RETURN` injection points, which Mixin permits into a
  replaced method by design. The ARS_PRIMARY mana conversion behaves exactly as before, and now
  keeps working even when another mod rewrites that method.
- A second, independent layer covers the case where a replacing mod does not read mana the way
  Iron's does.

### Fixed: mixin failures can no longer abort mod loading for the whole pack

- Mixins targeting Iron's Spellbooks - an **optional** dependency - moved into a separate,
  non-required mixin config. A conflict there now logs a warning and skips that one mixin
  instead of aborting startup for every mod in the chain. Mixins targeting Ars Nouveau stay
  required: Ars is a hard dependency, so a failure there means the mod is genuinely broken.
- The startup self-check was asking the wrong question. It verified that ANS's own classes were
  loadable - which they always are - rather than whether the mixins had actually applied. For a
  target inherited from vanilla (`Scroll.use`) it reported OK even when the mixin never applied
  at all. It now inspects the Iron's classes themselves for merged members, names any degraded
  feature in one greppable line, and runs later in startup so it no longer forces Iron's classes
  to load early.

### Fixed: uninscription left unusable entries in the spell wheel

Uninscribing cleared the sidecar that records which of Iron's native wheel slots belong to this
mod - and cleared it *before* removing those slots. The record was the only way to find them, so
they stayed: selectable wheel entries that cast nothing. Teardown now happens in the right
order, and the result is byte-identical to an item that was never inscribed.

### Fixed: Spell Transcription destroyed stacked source scrolls

The ritual discarded the whole dropped item entity instead of consuming one. Iron's scrolls
stack to 16, so transcribing from a stack of N destroyed N-1.

### Fixed: ARS_PRIMARY could delete mana instead of spending it

Iron's clamps every mana write down to the `max_mana` attribute, and nothing was raising that
attribute in ARS_PRIMARY - so mana above Iron's own ceiling was deleted on the next write of any
kind. The same path also folded Iron's *entire* pool into Ars's maximum rather than the
gear-derived bonus, ignored `conversion_rate_iron_to_ars`, and skipped `respect_armor_bonuses`
entirely.

### Fixed: three ritual tablets used Ars Nouveau's art

Spell Transcription, Spell Uninscription and Spellbook Binding pointed at
`ars_nouveau:item/ritual_*` textures while the mod's own artwork shipped in the jar, unreferenced.

### Other fixes

- A failed mana consume no longer double-charges the cast, and the dual-cost split in SEPARATE
  mode no longer overcharges when the two configured percentages sum to more than 1.
- The ManaCap recursion guard is per-player again. A thread-global flag meant one player's
  in-flight bridge call suppressed interception for every player on that thread, so AoE and
  party-share spells bypassed the bridge entirely.
- Removed a pair of classes that leaked the previous caster's spell into the next cast: they set
  a `ThreadLocal` at method entry and cleared it at return, which does not run when the method
  exits by throwing. Nothing read the value at all in this build.
- `/ans info` reports Iron's raw mana again - the number to look at when a spell silently
  refuses to cast.

### Changed

- **Mods without a 1.21.1 NeoForge build are out, cleanly.** The Covenant of the Seven (LP /
  aura / ring / blasphemy) source is deleted rather than kept unbuilt, and its 24 config keys,
  three dangling tag keys and stale documentation go with it. The config no longer advertises a
  single knob it does not have.
- The declared Iron's Spellbooks floor is `1.21.1-3.16.3`, the version this build is actually
  tested against, rather than a range of eleven releases none of which were verified.
- Inscribed items carry a schema stamp again, so a future migration has something to branch on.

### Testing

The test suite is at parity with the 1.20.1 line: **53 unit-test classes / 281 tests** and
**8 GameTest classes / 43 required tests**, up from 26 and 3. The seven Covenant-only test
classes are out of scope with their source.

## [3.2.0] — parity with the Forge 1.20.1 3.2.0 line (2026-08-25)

Closes the gap from the 3.0.2 port. This release brings the NeoForge build up to the feature
set of Forge 1.20.1 **3.2.0**, with one documented exception (Covenant of the Seven).

### Audit — 32 defects fixed

A full stability / optimization / functionality pass over the whole mod, written up in
[`AUDIT_1.21.1.md`](AUDIT_1.21.1.md). Twenty-one of the thirty-two were regressions against
fixes the 1.20.1 line documents by ticket id: the port carried the behaviour across and
dropped the guards. Highlights, in severity order:

- **Uninscription left orphan wheel entries.** It cleared the sidecar holding the proxy pool
  ids *before* removing the native wheel slots those ids identify, so the wheel kept showing
  selectable entries that cast nothing.
- **The Spell Loom's Inscribe button covered nine inventory slots** and ate their clicks; the
  screen also lost its entire client-side validation mirror, so Inscribe was always enabled and
  the only way to learn why it would fail was to press it.
- **Every spell under 50 mana was free** at the config's 0.01 conversion-rate floor, because
  validation and charging rounded differently.
- **A failed mana consume double-charged the cast**, and the SEPARATE-mode rollback erased any
  regen that landed mid-transaction.
- **A single malformed save field silently erased every school's affinity** — NeoForge drops an
  attachment whose codec throws, without logging.
- **Ars mana-regen potions counted twice**: `MixinArsPotionEffects` mirrored an effect that Ars
  5.x already applies as a `PerkAttributes` modifier, and its `mana_boost` half targeted an
  effect Ars does not register. Deleted.
- **Four per-player maps expired their values but never their keys.** One eviction handler now
  covers logout, server stop and the periodic sweep.
- Resonance had lost every bound; every payload had lost its input validation; nine config
  reads could throw on the client render thread.

### Changed

- **Resonance gains a threshold gate.** `resonance_threshold` and `resonance_duration` have
  always been documented and never implemented. The gate is orthogonal to the bonus curve, so
  it is layered on top rather than replacing it: the bonus applies at or above the threshold,
  or within `resonance_duration` ticks of last having been. **The default threshold is 0**, so
  the gate is permanently open and resonance behaves exactly as it always has — set it to 0.95
  to opt into the burst window the config text describes.
- The affinity resync is one packet instead of one per school (protocol `"3"` → `"4"`).
- The declared Iron's Spellbooks range now starts at `1.21.1-3.16.3`, the version this build is
  actually tested against, rather than 3.15.0 — eleven releases, none of them verified. A new
  startup self-check reports any mixin target that has drifted, which `require = 0` otherwise
  hides completely.
- `read_curio_attribute_modifiers` removed: what it described is unconditional and inseparable,
  not missing. Curio mana gear already feeds the bridge via the aggregate player attribute.

### Platform

- **NeoForge 21.1.84 → 21.1.248**, ModDevGradle 2.0.78 → 2.0.144, Gradle wrapper 8.10 → 8.12.
- **Ars Nouveau 5.11.1 → 5.13.1.1400** and **Iron's Spells 3.16.0 → 1.21.1-3.16.3**, both moved
  off CurseMaven onto their upstream mavens. Ars' POM declares its own runtime graph, so dev
  runs now get a genuine Ars install (GeckoLib, Curios, Nuggets, Patchouli, JEI, TerraBlender)
  instead of a bare jar. The bump caused no API drift.
- Curios and JEI added as compile-only APIs.
- `gradle-wrapper.jar` was never committed — `.gitignore`'s blanket `*.jar` swallowed it, so a
  fresh clone had no working wrapper. Fixed, along with `run-server/` and `run-data/` not being
  ignored.

### Added

- **The mod's own creative tab** (`ars_n_spells:general`, Spell Loom icon). Items no longer
  squat in vanilla Functional Blocks or surface inside Ars Nouveau's tab. The removal from Ars'
  tab is scoped to that namespace and asks for `PARENT_TAB_ONLY`, so the creative search index
  is untouched.
- **Mana Infusion and the Mana Well are obtainable.** Both were registered as rituals with no
  tablet item and no splice into Ars' ritual-item map, so no brazier could resolve them. Both
  now have a tablet, artwork, an Enchanting Apparatus recipe, and lang entries.
- **The four-advancement Spell Loom chain** (Warp and Weft → Written in Starlight → A Foreign
  Chapter → Two Schools, One Voice).
- **Server-authoritative cross-casting.** A new `cross_cast_request` payload replaces
  client-side resolution; the server re-reads the held stack and never trusts the client's
  index. Network protocol `"2"` → `"3"`.
- **The scroll cost system.** `scroll_cost_mode=full` charges scroll casts through the unified
  pool — Iron's scrolls never deduct mana natively, so this was documented but free.
- **The hard pre-cast gate** (`MixinSpellResolverPreCast`) and the cast-validation redirect
  owner (`MixinIronsCastValidation`).
- **Datapack glyph → school overrides** under `data/<pack>/ans_glyph_schools/`.
- **JEI/EMI proxy hiding**, plus `allowCrafting=false` on the proxy spells so they stop
  appearing in Iron's Scroll Forge.
- **The GameTest suite** returns (Iron's-less profile), and the JUnit suite grows from 60 tests
  to 140.

### Fixed

- **One Ars spell drained the whole mana pool in hybrid mode.** Only the gear-derived slice of
  Ars' max was pushed into Iron's `max_mana`, and `MagicData.setMana` clamps every write down
  to that attribute — so the surplus was not capped, it was deleted on the next write. The
  ceiling is now `max(Ars max, Iron's own max)`, re-checked immediately before any deduction,
  and `IronsBridge.consumeMana` audits its own arithmetic.
- **Affinity decayed roughly 20× faster than documented.** `Math.max(1, floor(...))` stripped a
  flat point per interval; a fractional residual is now carried between intervals and persisted.
- **Hovering a Spell Loom scroll could crash the client.** The tooltip handler had no top-level
  guard and its inner guard caught only `Exception`, so a linkage `Error` from an Ars/addon
  version skew propagated out of `getTooltipLines` into the render loop.
- **The Inscription Table crashed on ANS carrier scrolls** — on the client (the reported NPE)
  and on dedicated servers, where it was a remote crash vector. Iron's dereferences
  `ISpellContainer.get` unguarded in three places; carriers now get a valid empty native
  container, and a shared guard refuses both legacy and well-formed ANS carriers on both sides.
- **A bound spell could silently become a different spell.** Ars 5.x substitutes
  `EffectBreak` for a glyph whose mod has been removed, so a stale payload still decoded, still
  passed `isValid()`, and cast something the player never built — after charging for it.
  Payloads are now checked against the glyph registry before anything is consumed, at the cast
  gate, the binding ritual, and the bind command.
- **A spellbook in the Curios slot cast nothing.** The proxy read only
  `MagicData.getPlayerCastingItem()`, which is empty for that slot, and returned silently. The
  fallback chain (casting item → equipped spellbook → main hand → offhand) is restored, with
  translated failure messages instead of silence.
- **Proxy casts were billed twice** and filed under the placeholder's Ender school. Affinity,
  cooldown, progression and the Iron's cost handler now short-circuit on ANS proxy ids.
- **The cross-cast multiplier did not apply when unification was off.** It applies in every
  mode, including `disabled`; only the currency conversion and the SEPARATE split are gated.
- **ARS_PRIMARY used a flat conversion rate**, so a 50-mana Iron's spell cost half the Ars pool.
  The rate is now pool-aware.
- **Filter glyphs decided a spell's school.** `AbstractFilter extends AbstractEffect` in Ars, so
  `Projectile → Sensitive → Ignite` was classified by *Sensitive* — wrong school, wrong cooldown
  category, wrong elemental scaling.
- **Firework was classified as fire**, and an addon glyph's declared school was invisible: the
  substring heuristic was the whole implementation. Resolution is now datapack override → Ars'
  own `spellSchools` metadata → heuristic.
- **Spellbook detection matched `"spell_book"` in the registry path** rather than testing what
  an item is. It now uses Iron's published `ISpellbook` plus the
  `ars_n_spells:irons_spell_books` tag, which shipped in the 1.20.1 F1 fix and had never been
  read by any code.
- **Source Jar detection** moved from a registry-path substring match to the
  `ars_n_spells:source_jars` tag.
- **Both mana rituals granted mana straight into Iron's `MagicData`**, so they did nothing on an
  Ars-only install and ignored the active mana mode. They route through `BridgeManager` now.
- `/ans bind_scroll_to_irons_book` reported "failed" for a full book; `BOOK_FULL` is now
  distinct and actionable.
- `AnsConfig.safeSave()` returned a boolean that was always `true` and described the queueing,
  not the save. Void, per audit D5.
- The sneak-cycle message was hardcoded English.

### Known gaps

- **Covenant of the Seven** (Cursed Ring LP, Virtue Ring aura, Blasphemy curios) has no 1.21.1
  release, so its integration cannot be compiled or tested. The 1.20.1 sources are preserved
  under `src/covenant-disabled/` with a README describing what re-enabling involves; nothing
  there is compiled or shipped. Its ~24 config keys are still declared and generated, marked
  `INERT`, so an existing server TOML round-trips unchanged.
- **Too Many Glyphs** has no 1.21.1 build, so the `-PwithTooManyGlyphs` test profile has no
  counterpart here. Ars Elemental's profile is ported.
- Items and player data written by the Forge 1.20.1 build do **not** migrate: the cross-cast
  payload is a data component here, and affinity/cooldown/progression are entity attachments.

## [3.0.2] — config screen blur hotfix (2026-07-12)

### Fixed
- **Config screen unreadable under the 1.21 menu blur.** On 1.21+ the vanilla `Screen.render()`
  applies the gaussian-blur background as its *first* step; the config screen drew its panel and
  option rows first and called `super.render()` last, so the blur (plus the menu background) was
  composited over every row — only the Done/Reset buttons, drawn after the blur inside
  `super.render()`, stayed legible. The screen now overrides `renderBackground` to paint only its
  owned near-opaque fill (no blur, no menu texture) and calls `super.render()` first, drawing the
  panel/rows/scrollbar on top. (`client/screen/ConfigScreenFactory`)

### Known issues (confirmed by the 3.0.2 pre-release review; fixes targeted for 3.0.3)
- **Cross-cast mana is over-charged.** The cross-cast cost multiplier and the SEPARATE-mode dual
  split apply only to the sufficiency check, not the amount actually deducted
  (`SpellCostCalcEvent$Post` at expend time is left unmodified) — in SEPARATE mode a cross-cast
  pays the Iron's share *plus* the full undiscounted Ars cost.
- **Canceled casts do not refund the pre-paid Iron's share** (the refund listener never receives
  canceled `SpellCastEvent`s), and the stale context can make the next cross-cast skip cost
  adjustment.
- **Spell Loom can destroy items.** The source slot accepts and *consumes* any Ars caster item —
  including a full spellbook — and a scroll already carrying a native Iron's spell is silently
  overwritten. Until 3.0.3: only feed the loom throwaway caster items and truly blank scrolls.
- **Legacy 2.6.x books:** Iron's spellbooks inscribed via the 2.6.x ritual lose the right-click
  cast path (no proxy-pool migration yet); uninscription does not remove the mirrored wheel proxy.
- Minor: `/ans bind_scroll_to_irons_book` bypasses `allow_ars_spells_in_irons_spellbooks`; hoppers
  can wedge the loom output slot; an out-of-whitelist nature key renders a missing texture in the
  wheel.

## [3.0.1] — full 3.0.x parity with 1.20.1: native spell wheel + Spell Loom (2026-07-05)

Ports the entire Forge 1.20.1 3.0.0/3.0.1 line (including its audit remediation) onto NeoForge
1.21.1, aligning version numbers so 3.0.1 means the same feature set on both game versions.
Compile targets: **Ars Nouveau 5.11.1 / Iron's Spellbooks 1.21.1-3.16.0** (the Iron's pin was
bumped from 3.15.6 to match the play instance; every API this release touches was re-verified
against the 3.16.0 jar). Build- and test-verified (60 JUnit tests, 0 failures); in-game runtime
validation per TESTING_GUIDE.

### Added — Ars spells in Iron's native spell wheel (3.0.0 feature A+B)
- **Export → bind workflow.** An Ars Nouveau spell is exported onto a real `irons_spellbooks:scroll`
  carrier (`ArsSpellExportUtil`), then bound onto a real Iron's spellbook
  (`IronsBookBindingUtil.appendArsSpellToBook`), where it appears as **its own entry in Iron's
  native spell wheel** and casts through Iron's native right-click flow.
- **Proxy-spell pool.** Eight real registered Iron's spells (`ars_n_spells:ars_cross_1..8`,
  `ArsCrossProxyRegistry` on `SpellRegistry.SPELL_REGISTRY_KEY`) drive the wheel entries. Each
  proxy has mana cost 0 (the delegated Ars cast pays the real cost exactly once), ENDER school
  (never blocked by "not learned"), instant cast, no cooldown. `IronsProxySlotWriter` grows the
  book's native container capacity so the player's real Iron's spells are never evicted.
- **Data model.** `CrossModSpell` gains additive `proxy_pool_id` / `custom_name` / `nature` /
  `icon_symbol` fields with backward-compatible codecs — components written by 2.6.1 decode
  unchanged, and entries without proxy metadata encode byte-identically to the 2.6.1 shape.
- **Wheel cosmetics.** New client mixin `MixinAbstractSpellArsIcon` (gated on Iron's presence,
  `require = 0`) substitutes the player-chosen name and a whitelisted nature/icon texture in the
  wheel. 17 icon textures ship under `textures/gui/icons/spell/`, plus
  `textures/gui/spell_icons/ars_cross_1..8.png` as Iron's un-mixed fallback path so a skipped
  mixin degrades gracefully instead of showing a missing texture.
- **Spellbook Binding ritual** (`spellbook_binding` tablet, apparatus recipe, brazier ritual):
  drop one carrier scroll + one Iron's spellbook; validates fully before mutating, consumes ONE
  scroll (stacks preserved), reports DUPLICATE/BOOK_FULL precisely. Config:
  `allow_ars_spells_in_irons_spellbooks` (default true) and
  `max_ars_cross_spells_per_irons_spellbook` (default -1 = pool-size bound).
- **Commands** `/ans export_to_irons_scroll` and `/ans bind_scroll_to_irons_book` (permission 2).
- **Tooltips.** `CrossSpellTooltipHandler` (client) shows inscribed-spell entries and cast/cycle
  hints on any inscribed item.
- Right-clicking an Iron's **spellbook** now always defers to Iron's native flow — the ANS
  sidecar right-click cast no longer hijacks spellbook clicks.

### Added — Spell Loom workstation (3.0.0 feature C)
- **First block in the mod**: craftable Spell Loom (gold + lapis + book + obsidian). Right-click
  opens a 3-slot menu (Ars source + blank Iron's scroll → carrier output) with a name field and
  nature/icon cyclers. The inscribe action is a server-authoritative payload
  (`SpellLoomExportPayload`): the server re-reads the block entity slots, validates the scroll,
  clamps the name to 40 chars, and whitelists nature/icon keys. Hoppers can interact via the
  item-handler block capability. Ships blockstate/models/textures, loot table, shaped recipe,
  and recipe-unlock advancement (all at singular 1.21 datapack paths).

### Fixed — audit ports from the 1.20.1 3.0.x line
- **ANS-CRIT-005 (world-load deadlock risk):** `RegenSynergyHandler`'s Source-Jar scan now verifies
  all covered chunks are loaded (non-loading `hasChunk` via new pure `ChunkScanUtil`) before
  reading block states, clamps Y to build height, and skips-and-retries near unloaded chunks.
  New config: `enable_source_jar_synergy` (kill switch, default true),
  `source_jar_scan_interval_ticks` (20, 1–200), `source_jar_scan_radius` (4, 1–8).
- **ANS-CRIT-002 / ANS-HIGH-030 (SEPARATE-mode mana integrity):** the Iron's share of a dual-cost
  cast is now pre-paid atomically with the sufficiency check during Ars cost-calc (previously the
  post-cast TAIL consume silently swallowed failures — a one-way Ars drain), and a failed Ars leg
  **refunds** the pre-paid Iron's share via the secondary bridge.
- **F1 (apparatus recipes uncraftable with Iron's loaded):** pedestal ingredient
  `irons_spellbooks:spell_book` is not a registered item (Iron's ships 16 tiered books). Recipes
  now use the new `#ars_n_spells:irons_spell_books` tag (entries `required: false`, so the tag
  loads Iron's-less).
- **3.0.1 config screen:** full legibility pass (owned near-opaque background so blur mods can't
  frost it, bounded panel, row stripes with hover, real button chrome with shared render/click
  geometry, description truncation + hover tooltip, scrollbar) and full read-only gating in
  multiplayer. Fixed "Reset Toggles" wrongly setting `enable_cooldown_system` to true (TOML
  default is false). Moved to `client/screen/` (audit F3).
- **Payload registration hardening:** all payloads register unconditionally (an Iron's-gated
  registration could fail channel negotiation when server/client disagree on Iron's presence);
  network protocol bumped to "2" so 2.6.1 ↔ 3.0.1 cross-connects are cleanly rejected.
- **F5:** the remaining direct `enable_mana_unification` read in `RegenSynergyHandler` now routes
  through `BridgeManager.isUnificationEnabled()`. **F6:** `/reload`-safety of the ritual-tablet
  splice documented on `RitualRegistryHandler`.

### Removed — dead configuration (ANS-MED-044 / F4 + subsystem-gone keys)
- Removed 59 config keys no code ever read: the Ars Glyph Bonuses and Iron's School Bonuses
  sections, 4 resonance caps, category-cooldown keys, `allow_discount_stacking`, the Performance
  keys (`mana_sync_interval`, `enable_caching`, `cache_duration`), `hybrid_sync_rate`,
  `allow_mana_overflow`, and — 1.21.1-only, because Blood Magic / Covenant of the Seven have no
  1.21.1 builds — the entire Cursed Ring LP, Aura, and Blasphemy sections plus
  `hide_mana_bar_with_ring` and `scroll_cost_mode` (its reader mixin was never ported; re-add
  key + mixin together if the feature returns). Kept: `virtue_ring_discount` and
  `max_total_curio_discount` (repurposed by the live curio discount system) and the resonance
  master keys (parity with 1.20.1).

### Not ported (no 1.21.1 builds of the backing mods)
- Everything LP/aura-flavored from 1.20.1 3.0.x: the pending-cost FIFO race fix (ANS-MED-042,
  lived in `ScrollLPTracker`), the LP death-net tick scoping (ANS-HIGH-028), scroll full-mode LP
  costs (ANS-MED-043), and F9/F10/F13. These target Blood Magic / Covenant of the Seven code that
  does not exist in this port.

## [2.6.1] — core feature parity with 1.20.1 (2026-06-18)

Restores four features that were stubbed or unported in the 2.5.0 NeoForge port, closing the
core parity gap with the Forge 1.20.1 build. Compile targets are unchanged (**Ars Nouveau 5.11.1 /
Iron's Spellbooks 3.15.6**, runs against 5.11.7 / 3.16.0 at runtime). **Build- and test-verified;
in-game runtime validation remains pending** (the build environment runs no Minecraft). Every new
API substitution was checked against the pinned dependency jars before writing.

### Added — in-game config screen
- **`ConfigScreenFactory` is functional again.** The Forge `ConfigScreenHandler` extension point was
  replaced with NeoForge's `IConfigScreenFactory`, registered from `ArsNSpellsClient.onClientSetup`
  (client/MOD bus, so the `Screen` never classloads on a dedicated server). Reachable from **Mods →
  Ars 'n' Spells → Config**: master toggles, a click-to-cycle Mana Mode row, and the gear/debug
  switches. Save/Reset are gated to singleplayer (the gameplay config is a SERVER config). The
  `Screen.render` / `mouseScrolled` overrides were updated to the 1.21 signatures.

### Added — Ars mana potions feed the unified pool
- **`MixinArsPotionEffects` ported.** In `iss_primary`, the Ars `mana_regen` and `mana_boost` effects
  are mirrored onto Iron's `MANA_REGEN` / `MAX_MANA` attributes, so Ars mana potions raise the pool
  you actually cast from. Targets Ars's `ManaCapEvents.playerOnTick`, whose signature changed to
  `PlayerTickEvent.Pre`; rewritten to the 1.21 attribute API (`ResourceLocation`-keyed modifiers,
  `Operation.ADD_VALUE`) and `BuiltInRegistries.MOB_EFFECT` lookup. Gated on both Ars `ManaCapEvents`
  and Iron's being present (`require = 0`).

### Added — pre-cast mana validation
- **`CastingAuthority` un-stubbed (mana-only).** Validates a cast against the mode-correct bridged
  pool and denies with an action-bar message when it can't be afforded; creative and zero-cost casts
  pass. The 1.20.1 Cursed-Ring (LP) and Virtue-Ring (aura) branches were stripped with those systems.

### Added — debug overlay diagnostics
- **`OverlayDiagnostics` rebuilt on NeoForge.** Forge's `RenderGuiOverlayEvent` tap moved to
  `RenderGuiLayerEvent.Pre`; with `debug_mode` it logs every GUI layer id once, highlighting
  mana-related layers. Opt-in (registers no per-frame work when off).

### Unchanged — already native, no port needed
- The mana-bar hiding (`ManaBarController`) and the Ars/Iron's cast resource checks
  (`MixinManaCapability` + `MixinIronsMagicDataMana` route native checks through the bridged pool)
  already covered their 1.20.1 mixin counterparts, so `MixinIronsManaBarOverlay`,
  `MixinSpellResolverPreCast`, and `MixinIronsCastValidation` were intentionally **not** ported.

### Deferred
- LP/Cursed-Ring (Sanctified Legacy + Blood Magic) and Aura/Virtue-Ring (Covenant of the Seven)
  systems — no NeoForge 1.21.1 build of those addons exists yet. GameTests are also still deferred.

## [2.5.0] — 1.21.1 compatibility & correctness (2026-06-06)

A correctness-focused compatibility release on top of the build-verified 2.0.1 core.
The bridge / cross-casting / progression / resonance / rituals stack is unchanged; this
release fixes the largest parity gaps, restores two silently-broken datapack features,
and hardens optional-mod handling. Compile targets stay pinned to the build-verified
**Ars Nouveau 5.11.1 / Iron's Spellbooks 3.15.6**; the target pack runs **AN 5.11.7 /
ISS 3.16.0** at runtime (event- and registry-based code tolerates the delta — see
*Known limitations*). **Build- and test-verified; in-game runtime validation remains
pending** (the build environment runs no Minecraft).

### Fixed — datapack paths (were build-green but runtime-broken)
- **Ritual recipes are obtainable again.** The Spell Transcription / Uninscription
  apparatus recipes shipped under the 1.20.1 plural path `data/ars_n_spells/recipes/…`,
  which Minecraft 1.21 no longer reads (it loads `recipe/`, singular — verified against
  the Ars Nouveau and Iron's jars). They never loaded, so the ritual tablets were
  uncraftable in survival. Moved to `data/ars_n_spells/recipe/apparatus/`.
- **Ritual recipes now parse.** Once relocated, the same apparatus recipes surfaced a
  second carryover — the 1.20.1 recipe schema (`output`/`item`, `reagent` as an array),
  which fails AN's current `enchanting_apparatus` codec with `No key result`. Migrated to
  the 1.21 form (`result` with `id`+`count`, `reagent` as a single object); verified
  against the live pack (AN 5.11.7) so the Transcription/Uninscription tablets craft at
  the Enchanting Apparatus. A `ResourcePresenceTest` schema check now guards the format.
- **Curio spell discount works again.** The `#ars_n_spells:curio_spell_discount` item tag
  shipped at the plural `tags/items/` path (1.20.1) instead of 1.21's `tags/item/`, so it
  never loaded and the discount was permanently inert. Moved to `tags/item/`, and the tag
  now ships a sensible default (`#irons_spellbooks:school_focus`, optional).

### Added / changed — affinity now covers every Iron's addon school
- **Dynamic, addon-aware affinity.** Affinity was keyed by a hardcoded 16-value
  `AffinityType` enum, so the ~19 addon schools in the target pack
  (`cataclysm_spellbooks:abyssal`, `iss_magicfromtheeast:spirit`, `somakespells:aqua`, …)
  earned no affinity at all — the Iron's handler dropped every school not in the enum.
  Affinity is now stored as a `Map<String,Integer>` keyed by the full school id (mirroring
  progression), so **every registered Iron's school tracks automatically**, with no
  per-mod code. New `SchoolKeys` (the single canonical-key source shared by both handlers
  and the damage-scaling site) and an Iron's-gated `SchoolIndex` registry snapshot for
  `/ans` diagnostics.
- **Fixed the mirrored Ars-side drop bug.** `aqua`/`geo`/`wind` (words the Ars glyph
  heuristic emits but the enum lacked) threw in `AffinityType.valueOf` and were silently
  lost; they now track under `ars_n_spells:*` keys.
- **Safe save migration.** `AffinityData` uses a versioned codec; a 2.0.x save (bare map
  of enum-name keys) migrates losslessly — the nine elemental tracks are renamed
  (`FIRE` → `irons_spellbooks:fire`) with counts intact and re-stamped on first save
  (idempotent). **Owner decision (default):** the seven legacy category/source buckets
  (OFFENSIVE/DEFENSIVE/UTILITY/MOVEMENT/ARCANE/PRIMAL/HYBRID) are dropped on migration —
  they were never real schools and current code never wrote them. Back up saves if you
  want to be cautious; flip to quarantine on request.
- `/ans info <player>` now lists the player's non-zero affinity tracks and (with Iron's)
  the registered school count.

### Added — Curios discount, both sides
- The tagged-curio mana discount now applies to **Iron's** casts too
  (`SpellOnCastEvent.setManaCost`), not just Ars casts. The slot scan is shared via a new
  `compat/curios/CuriosAccess`. New `max_total_curio_discount` config (default 0.50) caps
  the combined discount so stacked curios can't trivialise mana cost.

### Hardened — optional-mod & version resilience
- All mana/resolver mixin injects now carry `require = 0`, so an Ars/Iron's point-release
  method-signature change fails soft (skips the inject) instead of crashing mod load. The
  mixin plugin additionally probes the Ars target classes (`ManaCap`/`ManaData`/
  `SpellResolver`) so a class rename also fails soft. (Shadow *field* drift remains fatal —
  the eventual event-first migration is the real fix; see *Known limitations*.)
- New `compat.ModPresence` (cached multi-mod presence) + `compat.CompatIds`; `IronsCompat`
  delegates to them. Lightweight foundation; the full module framework is deferred.
- New `#ars_n_spells:magical_companions` entity-type tag (aggregates `#ars_nouveau:familiar`
  + `#irons_spellbooks:summons`, optional) as datapack scaffolding for future summon synergy.

### Tests
- `ResourcePresenceTest` asserts every shipped data/asset file exists, parses, and sits at
  the correct singular 1.21 path (regression guard for the directory-flattening bug above).
- `SchoolKeysTest` pins the Ars↔Iron's key agreement and the aqua/geo/wind fix.
- `AffinityDataMigrationTest` covers the versioned codec round-trip and the 2.0.x → 2.5.0
  legacy migration (rename, bucket drop, re-stamp, clamp).

### Known limitations
- **Compile vs runtime version delta.** Pinned to AN 5.11.1 / ISS 3.15.6; pack runs
  5.11.7 / 3.16.0. A post-2.5.0 task is to validate in-game and optionally move the compile
  classpath up. Mixin **shadow-field** drift (e.g. an AN field rename) would still crash on
  load — `require = 0` covers method drift only; migrating the mana bridge to AN/ISS events
  is the durable fix and is deferred.
- **In-game validation pending** (build env has no Minecraft): cast one spell per addon
  school → affinity increments under the correct id; load a 2.0.x save → elemental tracks
  migrate with counts intact, buckets dropped; tagged-curio cast drops cost on both Ars and
  Iron's within the clamp; client + dedicated-server boot with/without Iron's and Curios;
  ritual tablets craftable at the apparatus.
- Covenant LP / aura / virtue / blasphemy remain **N/A** (Branch B). The dead Covenant
  config keys are intentionally retained to match the canonical 2.0.1 config.

## [2.0.1] — NeoForge 1.21.1 parity (2026-06-04)

Functional-parity implementation for the NeoForge 1.21.1 port against the Forge 1.20.1 **2.0.1**
release (the port had been forked from the 1.9.0 snapshot). **Build- and test-verified; final
in-game runtime validation remains recommended/pending** (the build environment runs no Minecraft
client/server — see *Runtime validation* below). Covenant of the Seven / Sanctified Legacy features
(Cursed Ring LP, Virtue Ring aura, Blasphemy) remain out — that mod has no NeoForge 1.21.1 build
(Branch B); the native `#ars_n_spells:curio_spell_discount` item tag is the curio-discount replacement.

### Gameplay (restored port stubs)
- **Spell classification restored.** `SpellAnalysis` walks the Ars 5.x recipe via
  `Spell.unsafeList()` again, so Ars casts derive a school + cooldown category instead of every
  spell reading as `generic`. Re-enables Ars-side affinity, cross-mod progression, per-school
  spell-power scaling, and cooldown categories. `SpellScalingUtil` re-reads Iron's
  `*_SPELL_POWER` attributes (now `Holder<Attribute>`) × affinity × resonance.
- **AffinityType** regained the five Iron's-only schools (HOLY, ENDER, BLOOD, EVOCATION,
  ELDRITCH); without them Iron's-side affinity silently dropped those casts.
- **Equipment mana scaling restored.** `EquipmentIntegration` reads the aggregate Ars 5.x
  `PerkAttributes.MAX_MANA` / `MANA_REGEN_BONUS` and feeds them into Iron's `MAX_MANA` /
  `MANA_REGEN` in ISS_PRIMARY/HYBRID (`ResourceLocation`-keyed transient modifiers). A 1 Hz
  refresh also captures Ars mana potions/effects — replacing the old `MixinArsPotionEffects`
  with no double-counting.
- **Spell Transcription ritual works again.** `InscriptionInputs.readSource` detects Ars
  spells via `SpellCasterRegistry.from(stack)` and Iron's via the new gated
  `IronsInscriptionReader`, instead of treating every brazier item as a blank target.

### Cross-system regen, resonance, cross-cast
- **Source-Jar proximity regen restored.** `RegenSynergyHandler` rewritten to the 1.20.1
  behaviour: scans a 9×3×9 box for Ars `source_jar` blocks and feeds the unified pool
  (`CONVERSION_RATE_ARS_TO_IRON × SOURCE_JAR_SYNERGY_MULTIPLIER`) via `BridgeManager`, with a
  move-threshold cache + logout/dimension eviction. Fixes a mis-port that had dropped the feature
  entirely and instead double-fed Iron's own `MANA_REGEN` on top of its native regen tick.
- **Resonance now syncs to the client** on login and once per second (`ResonanceEvents`), not
  only on respawn/dimension. The server value stays authoritative for spell scaling.
- **Cross-cast validation.** New `CrossCastValidator` (+ rejection lang keys) makes
  `CrossCastingHandler` show a player-facing red message on an empty / malformed / unresolvable
  inscription instead of silently no-casting; valid cross-casts dispatch unchanged.

### State, server authority, controls
- **Capability resync on respawn + dimension change** (`CapabilityResyncHandler`): replays
  affinity / cooldown / resonance to the client and reapplies the transient progression +
  equipment attribute modifiers that a new Player entity drops.
- **Config is now SERVER-authoritative** (`<world>/serverconfig/ars_n_spells-server.toml`),
  auto-synced to clients; the bridge initialises on config load and `getCurrentMode()` reads
  live until then. `/ans mode set <mode>` switches the mode live via `BridgeManager.refreshMode()`.
- Tightened config bounds to match 2.0.1 (`conversion_rate_*` ≤ 10, `mana_sync_interval`
  default 5 / floor 2, `ritual_mana_infusion_amount` ≤ 10000).

### Cleanup & tests
- Removed dead mixins: `MixinSpellResolverPreCast` (canCast already sees bridged mana via
  `MixinManaCapability`), `MixinArsPotionEffects`, `MixinScrollItem` (LP-only), and the inert
  client `MixinIronsManaBarOverlay` (replaced by `ManaBarController` + `RegisterGuiLayersEvent`).
- Removed five dead-everywhere config fields the canonical also dropped (`progression_xp_multiplier`,
  `max_progression_level`, `affinity_bonus_multiplier`, `max_affinity_bonus`, `enable_per_cast_reagent`).
- `AnsConfig.safeSave()` is now an async daemon `ExecutorService` (ANS-HIGH-017) instead of a
  blocking `Thread.sleep` retry loop.
- New Bootstrap-free unit tests: `CrossCastValidatorTest` (×7), `ManaRegenBridgeTest` (×3).

### Runtime validation (pending — not runnable in the build environment)
Static + build/test verification is complete (`./gradlew clean build` green). The following require
an in-game session and remain **pending**, not claimed as passed: Source-Jar regen (mana rises near
a jar, not away; no double-feed); resonance HUD on login + during play; cross-cast rejection messages
+ valid dispatch; dedicated-server startup with the full Ars + Iron's + Curios stack and safely
without Iron's; equipment scaling, affinity/progression accrual, and persistence across
respawn/dimension/relog.

### Known limitations (non-gameplay; do not affect the parity claim)
- Covenant LP / aura / virtue / blasphemy remain **N/A** (Branch B — no upstream NeoForge build).
- **In-game config screen** not ported (`ConfigScreenFactory` is a no-op); config is fully usable
  via the per-world file and `/ans` commands (incl. live `/ans mode set`).
- The dead Covenant config keys (`*_lp_*`, `aura_*`, `blasphemy_*`, …) and the cooldown namespace
  param (debug-log-only on a default-off system) remain as harmless clutter; removing the Covenant
  keys would actually diverge from the canonical 2.0.1 config, which keeps them.

## [1.9.0] — NeoForge 1.21.1 port (2026-05-10, in progress)

Loader, Minecraft, and language version bump from **Forge 1.20.1 / Java 17** to **NeoForge 1.21.1 / Java 21**, against Ars Nouveau 5.11.1 and Iron's Spells 'n Spellbooks 1.21.1-3.15.6. The `mod_version` stays at 1.9.0 — this is the same release, ported, not a feature bump.

The port is staged. Phases 0, 1, 4, and 5 (round-trip test) are in this changeset. Phases 2 (mixin re-verification), 3 (22 `TODO(Phase 11)` gameplay re-attach markers), 6 (full Curios integration), and 7 (verification) are tracked work-in-progress; see [README §Known work in progress](README.md#known-work-in-progress).

### Runtime hotfix (2026-05-10) — mana unification mixins disabled pending Phase 2

First runtime test against the live `ars_nouveau-1.21.1-5.11.4.jar` aborted mod load:

```
@Shadow field livingEntity was not located in the target class
com.hollingsworth.arsnouveau.common.capability.ManaCap. No refMap loaded.
Mixin [ars_n_spells.mixins.json:ars.MixinManaCapability …] FAILED during APPLY
```

The 4.12-era field names `livingEntity` / `mana` / `maxMana` on `ManaCap` have drifted in Ars Nouveau 5.x. The mixin transformer aborts class load for `ManaCap`, which aborts Ars's `RegisterCapabilitiesEvent` handler, which aborts the whole mod load.

To make the mod load while Phase 2 verification is pending, four mixins were removed from `ars_n_spells.mixins.json`:

- `ars.MixinManaCapability` — `@Shadow livingEntity`/`mana`/`maxMana` against `ManaCap` (confirmed failing).
- `ars.MixinSpellResolverMana` — `@Shadow spellContext`/`getResolveCost()` against `SpellResolver`. Same drift-risk family.
- `ars.MixinSpellResolverContext` — `@Shadow spellContext`, `canCast(LivingEntity)` against `SpellResolver`.
- `irons.MixinIronsMagicDataMana` — `@Shadow mana`/`serverPlayer` against Iron's `MagicData`. Same risk on the Iron's side.

The disabled source files retain a `DISABLED in ars_n_spells.mixins.json pending Phase 2` doc-comment marker. The five remaining mixins (`MixinSpellResolverPreCast`, `MixinArsPotionEffects`, `MixinIronsSpellDamage`, `MixinScrollItem`, `MixinIronsManaBarOverlay`) are either empty `@Pseudo` stubs or use `require = 0` injectors, so they cannot abort load.

**Behavioural effect:** mana unification interception is inert. All five `mana_unification_mode` settings currently behave like `disabled`: each mod uses its own mana pool, with no cross-system cost routing, conversion-rate scaling, or HYBRID/SEPARATE pool sharing. Resonance, spell scaling, affinity, progression, cooldowns, cross-cast inscription, and rituals are unaffected (none of these go through the disabled mixins).

Phase 2 verification spec — decompile the deobfuscated Ars 5.11.4 and Iron's 3.15.6 jars; for each disabled mixin, confirm the actual field names + types and method signatures; either patch the `@Shadow` declarations or replace the mixin with an event-bus listener that doesn't need to shadow internals.

### Build, metadata, language

- ForgeGradle replaced with [`net.neoforged.moddev`](build.gradle) 2.0.78. Java toolchain `17` → `21`. Mixin Gradle plugin removed (moddev wires mixin natively). New named runs: `runClient`, `runServer`, `runGameTestServer`, `runData`. Parchment mappings `2024.11.17` for 1.21.1 wired in.
- `gradle.properties` pins `minecraft_version=1.21.1`, `neoforge_version=21.1.84`, Ars Nouveau Curse file `7417840` (5.11.1), Iron's Curse file `7907341` (1.21.1-3.15.6). The optional `sanctified_*` properties exist but stay blank — see Removed below.
- `META-INF/mods.toml` deleted; replaced by [`META-INF/neoforge.mods.toml`](src/main/resources/META-INF/neoforge.mods.toml). Declares NeoForge required, Minecraft `[1.21.1,1.22)`, Ars Nouveau `[5.0.0,)` required, Iron's `[1.21.1-3.0.0,)` optional.
- `pack.mcmeta` updated to `pack_format` 34 (1.21.1 data + resource pack format); legacy `forge:resource_pack_format` / `forge:data_pack_format` keys removed.
- `ars_n_spells.mixins.json` `compatibilityLevel` `JAVA_17` → `JAVA_21`. The `refmap` key is gone — `moddev` handles remapping.

### Loader / bootstrap

- [`ArsNSpells`](src/main/java/com/otectus/arsnspells/ArsNSpells.java) main class no longer uses `FMLJavaModLoadingContext.get()`/`ModLoadingContext.get()` static lookups; the constructor takes `(IEventBus modBus, ModContainer container)` and `container.registerConfig(...)` replaces the old loading-context call. `MinecraftForge.EVENT_BUS` → `NeoForge.EVENT_BUS`. The previous `AttachCapabilitiesEvent`/`RegisterCapabilitiesEvent` listeners are gone (no longer needed; see attachments below).
- Client bootstrap (`ArsNSpellsClient`, `ManaBarController`, `OverlayDiagnostics`) is currently a stub set — overlay registration moves from Forge's `RegisterGuiOverlaysEvent` to NeoForge's `RegisterGuiLayersEvent`. Pending Phase 3.
- Commands moved to `net.neoforged.neoforge.event.RegisterCommandsEvent` with no semantic change.

### Networking

- Forge `SimpleChannel` / `NetworkRegistry` / `NetworkDirection` / `DistExecutor` entirely removed. The three sync packets are replaced by record-based payloads:
  - [`AffinitySyncPayload`](src/main/java/com/otectus/arsnspells/network/AffinitySyncPayload.java)
  - [`CooldownSyncPayload`](src/main/java/com/otectus/arsnspells/network/CooldownSyncPayload.java)
  - [`ResonanceSyncPayload`](src/main/java/com/otectus/arsnspells/network/ResonanceSyncPayload.java)
- Each implements `CustomPacketPayload`, declares a static `Type<>`, a `StreamCodec`, and a `handleOnClient` whose client-only inner class is annotated `@OnlyIn(Dist.CLIENT)` for classload safety on dedicated servers.
- [`PacketHandler`](src/main/java/com/otectus/arsnspells/network/PacketHandler.java) now registers via `RegisterPayloadHandlersEvent` and sends via `PacketDistributor.sendToPlayer`. The Resonance payload is still gated by `ModList.isLoaded("irons_spellbooks")` at registration time, but every payload type lives in its own `ResourceLocation` so server / client mod-set skew no longer corrupts a shared channel.
- `ClientAffinityPacketHandler` deleted — its work moved into `AffinitySyncPayload.ClientHandler`.
- Deleted: `AffinitySyncPacket`, `CooldownSyncPacket`, `ResonanceSyncPacket`.

### Player state — attachments

- [`AttachmentTypes`](src/main/java/com/otectus/arsnspells/data/AttachmentTypes.java) registers three NeoForge attachments: `AFFINITY` (`copyOnDeath`), `PROGRESSION` (`copyOnDeath`), and `COOLDOWN` (intentionally no `copyOnDeath` — cooldowns reset on respawn). All three serialize via a Codec on the data class.
- Deleted: `ModCapabilityProvider`, the `bridge_data` capability `ResourceLocation`, and the `PlayerEvent.Clone` capability copy logic that wrapped them. The data classes themselves ([`AffinityData`](src/main/java/com/otectus/arsnspells/data/AffinityData.java), [`CooldownData`](src/main/java/com/otectus/arsnspells/data/CooldownData.java), [`ProgressionData`](src/main/java/com/otectus/arsnspells/data/ProgressionData.java)) are now plain POJOs.

### Item state — data components

- Cross-cast inscription storage moves from root NBT keys (`arsnspells:cross_spells` list, `arsnspells:cross_spell_index` int) to a single `DataComponentType<CrossModSpellList>` registered as `ars_n_spells:cross_spells` ([`ModDataComponents`](src/main/java/com/otectus/arsnspells/spell/ModDataComponents.java)).
- New record types: [`CrossModSpell`](src/main/java/com/otectus/arsnspells/spell/CrossModSpell.java) (one entry: spell id, level, type, optional Ars CompoundTag, optional Iron's cast source) and [`CrossModSpellList`](src/main/java/com/otectus/arsnspells/spell/CrossModSpellList.java) (immutable list + selected index, with `Codec` and `StreamCodec`). [`CrossModSpellComponents`](src/main/java/com/otectus/arsnspells/spell/CrossModSpellComponents.java) is the helper façade — all `getOrCreateTag` / `setTag(null)` callsites are gone.
- **Breaking persistence change.** Items inscribed under the previous Forge 1.20.1 build will not migrate automatically; their root-NBT entries are silently ignored by the new component reader. The mod is in-development; a migrator is not in scope for this port.
- Deleted: `CrossCastNbt`.

### Resource locations and registries

- Zero `new ResourceLocation(...)` callsites remain. All call paths use `ResourceLocation.fromNamespaceAndPath(...)` (two-arg) or `ResourceLocation.parse(...)` (one-arg).
- `ForgeRegistries` callsites replaced with `BuiltInRegistries` for `ITEM`, `ENCHANTMENT`, `MOB_EFFECT`, `ATTRIBUTE`, `BLOCK` lookups. `RegistryObject<Item>` → `DeferredHolder<Item, ?>` via `DeferredRegister.Items`.
- `AttributeModifier` now takes a `ResourceLocation` as its id (no more `UUID` constructor); the cross-mod progression modifier is rekeyed to `ars_n_spells:cross_mod_school_progression`.

### Mixins

- [`ars_n_spells.mixins.json`](src/main/resources/ars_n_spells.mixins.json): `MixinSanctifiedAbstractSpell` entry removed (see Removed below). Compatibility level `JAVA_21`. The 9 remaining mixins (5 Ars, 4 Iron's) carry `TODO(Phase 11)` markers for target re-verification against the actual 1.21.1 dependency jars — none have been confirmed yet.
- [`ArsNSpellsMixinPlugin`](src/main/java/com/otectus/arsnspells/mixin/ArsNSpellsMixinPlugin.java): Sanctified clause removed. The Iron's-classpath probe remains and gates the 4 Iron's-side mixins.
- Known Phase 2 hazards: `ManaCap` (6 methods), `SpellResolver.expendMana`/`canCast`, `ManaCapEvents.playerOnTick`, `MagicData.getMana/setMana/addMana`, `AbstractSpell.getSpellPower`/`canBeCastedBy`, `Scroll.use`, and `ManaBarOverlay.render` — the last one almost certainly needs a signature rewrite because Forge's `ForgeGui` parameter doesn't exist on NeoForge 1.21.1 (it's `LayeredDraw.Layer` / `GuiLayer`).

### 1.9.0 stabilization handlers, NeoForge port

The five P0 fixes and five finished-system handlers from the Forge 1.20.1 1.9.0 release were re-applied on top of the port skeleton:

- [`AffinityDecayHandler`](src/main/java/com/otectus/arsnspells/events/AffinityDecayHandler.java) — uses NeoForge `PlayerTickEvent.Post`; reads/writes affinity via `player.getData(AttachmentTypes.AFFINITY.get())`; syncs via `AffinitySyncPayload`.
- [`AffinitySyncOnLoginHandler`](src/main/java/com/otectus/arsnspells/events/AffinitySyncOnLoginHandler.java) — NeoForge `PlayerEvent.PlayerLoggedInEvent`, same attachment + payload flow.
- [`ArsSpellScalingHandler`](src/main/java/com/otectus/arsnspells/events/ArsSpellScalingHandler.java) — `LivingHurtEvent` → `LivingDamageEvent.Pre`; uses `event.getNewDamage` / `setNewDamage`.
- [`IronsAffinityHandler`](src/main/java/com/otectus/arsnspells/events/IronsAffinityHandler.java), [`IronsProgressionHandler`](src/main/java/com/otectus/arsnspells/events/IronsProgressionHandler.java) — Iron's `SpellOnCastEvent` listeners; attachment-backed.
- [`ProgressionAttributes`](src/main/java/com/otectus/arsnspells/progression/ProgressionAttributes.java) — `ForgeRegistries.ATTRIBUTES.getValue(...)` replaced with `BuiltInRegistries.ATTRIBUTE.getHolder(...)`; `AttributeModifier` constructed with `ResourceLocation` id.
- New config key: `affinity_decay_interval_ticks` (default 1200, range 20–24000) — preserved on the port.

The bootstrap registrations of these handlers (and their `ModList.isLoaded("irons_spellbooks")` gating) survive on `NeoForge.EVENT_BUS`.

### Resources

- Recipe tag namespace: `forge:logs/archwood` → `c:logs/archwood` (NeoForge common-tag namespace) in both `spell_transcription.json` and `spell_uninscription.json`.
- `spell_transcription.json` is gated with `neoforge:conditions` `mod_loaded irons_spellbooks` so an Ars-only install no longer attempts to load an Iron's-dependent tablet recipe.
- Lang file: keys for `commands.ans.info.cursed_ring`, `commands.ans.info.virtue_ring`, `message.ars_n_spells.lp.*`, `message.ars_n_spells.aura.*`, `message.ars_n_spells.ring_conflict`, and `message.ars_n_spells.lp.insufficient_need` are removed (the features are gone — see below).

### Tests

- The two Forge-era test classes (`CrossCastNbtRoundTripTest`, `InscriptionInputsPredicateTest`) were deleted on the port branch. The first is replaced by [`CrossModSpellListRoundTripTest`](src/test/java/com/otectus/arsnspells/spell/CrossModSpellListRoundTripTest.java) — 7 Bootstrap-free Codec round-trip cases against `CrossModSpellList`. The second is deferred to Phase 3, since `InscriptionInputs.readSource` is itself stubbed pending the Ars / Iron's parchment-source API re-attach.
- Unit tests run via `./gradlew test` and remain Bootstrap-free.

### Removed (Branch B — Sanctified Legacy / Covenant of the Seven absent on NeoForge 1.21.1)

The CurseForge listing for Sanctified Legacy / Covenant of the Seven shipped its most recent file (`sanctified_legacy-2.2.5.jar`, January 2026) still targeting Minecraft 1.20.1 / Forge. No NeoForge 1.21.1 distribution exists at the time of the port. Per the approved port plan (Branch B), the entire Sanctified-coupled feature footprint is **deleted** from the codebase, with a Curios integration planned to replace its curio-feature surface area in Phase 6:

- Deleted classes: `compat/SanctifiedLegacyCompat` (788 lines), `compat/ScrollLPTracker`, `events/CursedRingHandler`, `events/VirtueRingHandler`, `events/LPDeathPrevention`, `events/IronsLPHandler`, `mixin/sanctified/MixinSanctifiedAbstractSpell` (whole `mixin/sanctified/` directory removed).
- Deleted aura system: `aura/AuraCapability`, `aura/AuraCapabilityProvider`, `aura/AuraManager`, `aura/AuraTickHandler`, `aura/IAuraCapability`. Aura was only consumed by the Virtue Ring path — removing the ring removed the only sink.
- Stripped from [`MixinSpellResolverMana`](src/main/java/com/otectus/arsnspells/mixin/ars/MixinSpellResolverMana.java): Cursed Ring / Virtue Ring branches that cancelled `expendMana` when a ring was equipped.
- Stripped from [`ArsNSpellsCommands`](src/main/java/com/otectus/arsnspells/commands/ArsNSpellsCommands.java): `cursed_ring` / `virtue_ring` / `aura` info display in `/ans info`.
- Stripped from [`ArsNSpells`](src/main/java/com/otectus/arsnspells/ArsNSpells.java): `SanctifiedLegacyCompat.init()` / `isAvailable()` calls in the config-loading lifecycle.
- Stripped from lang file: LP / aura / ring-conflict / ring-status keys.
- Dead config keys (`ENABLE_LP_SYSTEM`, `LP_SOURCE_MODE`, `DEATH_ON_INSUFFICIENT_LP`, `SHOW_LP_COST_MESSAGES`, `ARS_LP_*`, `IRONS_LP_*`, `AURA_*`, `VIRTUE_RING_DISCOUNT`, `BLASPHEMY_*`, `HIDE_MANA_BAR_WITH_RING`) remain declared in `AnsConfig` until a cosmetic cleanup pass. No code reads them. They are harmless config-file clutter.

The previous v1.9.0 (Forge 1.20.1) entry below documents the pre-port behavior of these systems and is preserved for historical reference.

---

## [1.9.0] - 2026-05-10

### Bug Fixes (P0 stabilization pass)

- **AffinitySyncPacket no longer crashes dedicated servers.** Pre-1.9.0, [AffinitySyncPacket](src/main/java/com/otectus/arsnspells/network/AffinitySyncPacket.java) imported `net.minecraft.client.Minecraft` directly and was registered unconditionally on the common bus, so the very first cast on a dedicated server attempted to load `Minecraft` server-side and risked a `NoClassDefFoundError`. Client logic moved to a new [`ClientAffinityPacketHandler`](src/main/java/com/otectus/arsnspells/client/ClientAffinityPacketHandler.java) and the packet now wraps the client-side capability mutation in `DistExecutor.unsafeRunWhenOn(Dist.CLIENT, …)` — the same pattern `ResonanceSyncPacket` was already using.
- **Iron's Spellbooks is now actually optional.** [`IronsLPHandler`](src/main/java/com/otectus/arsnspells/events/IronsLPHandler.java) was an unconditional `@Mod.EventBusSubscriber` while importing `io.redspace.ironsspellbooks.api.*` at the file header — Iron's-less servers crashed at classload. The annotation is removed and the handler is now instance-registered behind the existing `ModList.get().isLoaded("irons_spellbooks")` block in [`ArsNSpells`](src/main/java/com/otectus/arsnspells/ArsNSpells.java). [`SpellScalingUtil`](src/main/java/com/otectus/arsnspells/util/SpellScalingUtil.java)'s static initializer (which referenced Iron's `AttributeRegistry.*_SPELL_POWER` slots) is converted to lazy double-checked init so the map only builds when an Iron's-aware caller actually invokes it. New [`IronsCompat`](src/main/java/com/otectus/arsnspells/compat/IronsCompat.java) exposes a cached `isLoaded()` for the cast hot-path.
- **Scroll LP handling is now a real transaction.** [`MixinScrollItem`](src/main/java/com/otectus/arsnspells/mixin/irons/MixinScrollItem.java) used to consume LP at scroll-use time, ignore the consumption return value, and silently leak the death-on-insufficient-LP path because [`LPDeathPrevention`](src/main/java/com/otectus/arsnspells/events/LPDeathPrevention.java) early-returned when the death-mode config was on. The mixin is rewritten as **validate → cast → commit**: HEAD calls `hasEnoughLP`, stages a per-player pending entry via the new [`ScrollLPTracker`](src/main/java/com/otectus/arsnspells/compat/ScrollLPTracker.java) helper, and either cancels (safe mode) or lets the scroll proceed (death mode). RETURN reads the original `use` result and either consumes LP (success), kills the player explicitly (death mode), or no-ops (cast didn't actually consume the action). LP no longer disappears for failed casts, and the death-mode path now does its own enforcement instead of relying on a subsystem that exited early.
- **Cooldown "namespacing" was a lie — now removed.** [`UnifiedCooldownManager`](src/main/java/com/otectus/arsnspells/cooldown/UnifiedCooldownManager.java) accepted a `String modNamespace` argument that suggested per-mod isolation, but the storage was always `Map<CooldownCategory, Long>` and the namespace only ever appeared in debug logs. The parameter is dropped from every public method, both callers ([`CooldownHandler`](src/main/java/com/otectus/arsnspells/events/CooldownHandler.java) and [`IronsCooldownHandler`](src/main/java/com/otectus/arsnspells/events/IronsCooldownHandler.java)) updated, and the README "Cooldowns" section now states clearly that the unified system is global per category — an Ars `OFFENSIVE` cast and an Iron's `OFFENSIVE` cast intentionally collide. NBT and packet wire formats are unchanged, so existing 1.8.9 saves load cleanly with no migration.

### Finished half-wired systems

The pre-1.9.0 README claimed cross-mod progression "and vice versa", "Ars spell potency scales with Iron's spell power attributes", and optional affinity decay. None of those were actually wired. They are now:

- **Iron's-side progression hook.** New [`IronsProgressionHandler`](src/main/java/com/otectus/arsnspells/events/IronsProgressionHandler.java) listens to Iron's `SpellOnCastEvent`, derives the school from the path component of the school's resource location, and calls into the same `ProgressionData.incrementCastCount` + `<school>_spell_power` attribute application that the Ars-side handler uses. The shared logic lives in [`ProgressionAttributes`](src/main/java/com/otectus/arsnspells/progression/ProgressionAttributes.java) so both sides use the same modifier UUID and naming.
- **Iron's-side affinity hook.** New [`IronsAffinityHandler`](src/main/java/com/otectus/arsnspells/events/IronsAffinityHandler.java) mirrors `AffinityHandler` for Iron's casts. The [`AffinityType`](src/main/java/com/otectus/arsnspells/affinity/AffinityType.java) enum gains `HOLY`, `ENDER`, `BLOOD`, `EVOCATION`, `ELDRITCH` so every Iron's stock school maps onto an entry. Adding enum values is forward and backward compatible — pre-1.9.0 NBT loads cleanly with the new entries defaulting to 0.
- **Ars spell scaling actually wired.** New [`ArsSpellScalingHandler`](src/main/java/com/otectus/arsnspells/events/ArsSpellScalingHandler.java) computes `SpellScalingUtil.getMultiplierForCaster` on each Ars `SpellCastEvent`, stages it for the casting player with a 60-tick window, and applies it on `LivingHurtEvent` for spell-flavored damage from that player. Final amount is clamped against `spell_power_cap`. Filter rejects melee/environmental damage so the bonus only flows to actual spell hits.
- **Affinity decay tick handler.** New [`AffinityDecayHandler`](src/main/java/com/otectus/arsnspells/events/AffinityDecayHandler.java) ticks each player every `affinity_decay_interval_ticks` (default 1200 = 60 s) and prorates the existing `affinity_decay_rate` from per-day to per-interval (24000 ticks per Minecraft day). Default for `enable_affinity_decay` is now `false` for new configs to avoid surprising existing players whose 1.8.9 config had it (no-op-ly) on; existing config files retain their previous setting.
- **Login affinity sync.** New [`AffinitySyncOnLoginHandler`](src/main/java/com/otectus/arsnspells/events/AffinitySyncOnLoginHandler.java) fires one `AffinitySyncPacket` per non-zero school when the player joins, so HUD and tooltips reflect persisted state immediately instead of waiting for the next cast. Progression already auto-applies attribute modifiers on login so it doesn't need a packet sweep.
- [`AffinityCalculator`](src/main/java/com/otectus/arsnspells/affinity/AffinityCalculator.java) and [`AffinityBonuses`](src/main/java/com/otectus/arsnspells/affinity/AffinityBonuses.java) — the per-level damage curve now lives in `AffinityCalculator.getDamageBonus` and is consumed by `AffinityBonuses.getAttributeMultiplier`. Same numbers as before; less duplication; no more dead code.

### Configuration

- **New: `affinity_decay_interval_ticks`** (default 1200, range 20–24000) — how often the new decay handler ticks each player.
- **Changed default: `enable_affinity_decay`** is now `false` for fresh configs (was effectively a no-op `true` in 1.8.9). Existing configs preserve whatever value the user already had.

### Internal

- **Mixin-package isolation respected.** The transactional scroll-cost state ([`ScrollLPTracker`](src/main/java/com/otectus/arsnspells/compat/ScrollLPTracker.java)) lives in the `compat` package, not as an inner class of `MixinScrollItem`. Sponge Mixin treats every class inside a mixin package — including a mixin's own inner classes — as off-limits for direct reference, because the mixin class gets merged into its target at load time and stops existing as a standalone class. The first 1.9.0 build paid for that rule with an `IllegalClassLoadError` on `MixinScrollItem$PendingScrollLP`; extracting the holder fixed it without behavior change. Worth remembering for any future mixin that needs shared state.

### Known follow-ups (deferred to 1.10.0+)

- Aura HUD does not auto-update server-side regen — still updates only on next spell cast or login. Aura sync is queued for 1.10.0.
- `SERVER` / `CLIENT` config split. All keys remain on the single `COMMON` config in 1.9.0.
- Datapack registries for spell schools, cooldown categories, progression rules, cross-cast rules.
- Cross-cast NBT re-validation at cast time (server-trust hardening).
- Capability sync on dimension change / respawn (only login is in scope this round).

### Backward compatibility

Strict. AffinityData, ProgressionData, CooldownData, AuraCapability NBT shapes unchanged. Network protocol stays at "1". Inscribed cross-cast items unaffected. No removed config keys, no renamed config keys.

---

## [1.8.9] - 2026-04-25

### New Features
- **Cross-Spell Inscription is now reachable in survival.** The Spell Transcription ritual has been functional in code since v1.8.3, but the ritual tablet that activates it had no acquisition path: Ars Nouveau iterates `RitualRegistry.getRitualMap()` during its own item `RegisterEvent` and produces a `RitualTablet` per ritual, but that loop runs before Ars 'n' Spells's common-setup registration so our ritual was never picked up. The mod now owns its tablet items: a new `ModItemsRegistry.ITEMS` (`DeferredRegister<Item>`) registers the Spell Transcription tablet (when Iron's Spellbooks is loaded) and the new Spell Uninscription tablet (always), and `RitualRegistryHandler` splices them into Ars's `ritualItemMap` at common setup so brazier and JEI lookups by `ResourceLocation` resolve.
- **Apparatus recipe gates the Spell Transcription tablet.** Datapack recipe at [data/ars_n_spells/recipes/apparatus/spell_transcription.json](src/main/resources/data/ars_n_spells/recipes/apparatus/spell_transcription.json): novice Ars spellbook reagent + Iron's spellbook + archwood log + source gem block on pedestals, 2000 source. The recipe loader silently drops the recipe when Iron's isn't installed, matching the tablet-registration gate.
- **Spell Transcription rewritten with strict disambiguation.** Validation now runs to completion before any item mutation. The new `InscriptionInputs` classifier sorts dropped items in the three-block work area into three disjoint buckets (sources, inscribed, blank-target candidates); each violation produces a lang-keyed message naming the offending items and the rule. Distinct paths for empty range, no source, multiple sources (counted and listed), no target, multiple targets (counted and listed), already-inscribed items in range ("uninscribe first"), Ars-rooted target (decision 5 defensive guard against right-click handler shadowing), and source re-parse failure.
- **Spell-to-spell direct copy is intentionally not auto-resolved** -- the user must uninscribe first. Predictable beats clever; a "smart" fallback that picked one direction would silently corrupt the wrong item.
- **New Spell Uninscription ritual.** Mirrors the transcribe flow with stricter intake (no sources or blanks in range, exactly one inscribed item). Strips both the cross-spell list and the cycle index and collapses an empty residual root tag to null, so the result is bit-identical to a fresh blank target and the same item can be re-inscribed cleanly. Iron's-independent: the tablet and ritual register without Iron's loaded so a player can still clean up legacy inscribed items after Iron's is removed. Apparatus recipe at [data/ars_n_spells/recipes/apparatus/spell_uninscription.json](src/main/resources/data/ars_n_spells/recipes/apparatus/spell_uninscription.json): blank parchment reagent + water bucket + source gem + archwood log, 500 source. Cheaper than transcribe by design -- uninscribing is a fix, not a feat.
- **Cross-cast cost multiplier.** New `cross_cast_cost_multiplier` config (default `1.25`, range `0.5`-`5.0`) charges a flat overhead on cross-cast spells. Applies symmetrically to Iron's spells cast from non-Iron's items and Ars spells cast from non-Ars items, exactly once per cast, after base cost calculation and before mana deduction. Routed through `BridgeManager` so it composes with the active mana mode and the SEPARATE-mode dual-cost split. Iron's-side: SEPARATE-mode multiplies the base before splitting; non-SEPARATE multiplies `event.getManaCost()` in the handler and clears the entry. Ars-side: a new `Entry.multiplierApplied` one-shot guard prevents double-application across multiple `SpellCostCalcEvent` fires per resolve. Direct casts (no cross-cast context entry) are never touched.
- **Theming.** Inscribe plays enchantment-glyph particles (`ParticleTypes.ENCHANT`) + the enchantment-table sound; uninscribe plays ash + smoke + a fire-extinguish sound.

### Configuration
- **New: `cross_cast_cost_multiplier`** (default `1.25`, range `0.5`-`5.0`) -- multiplier on cross-cast spell base mana cost.
- **New: `enable_per_cast_reagent`** (default `false`) -- reserved hook for a future per-cast reagent system. No-op today; documented so future work can be gated without re-shuffling config keys.

### Internal
- **`CrossCastNbt`** -- new pure helper extracted from `CrossCastingHandler`. NBT-key constants and the inscribe/clear/has-cross-spells operations live here, with no dependency on Minecraft `Bootstrap`. `CrossCastingHandler` delegates its add and clear methods to the helper; the on-disk shape is unchanged.
- **`InscriptionInputs` / `InscriptionSource` / `RitualFeedback`** -- new files in the rituals package. `InscriptionInputs.classify(...)` is the shared classifier consumed by both transcribe and uninscribe rituals; `RitualFeedback.error/success` centralizes the chat-message styling and nearest-player lookup so the two rituals stay in lockstep.
- **JUnit 5 test harness.** `testImplementation` JUnit 5.10.2 in [build.gradle](build.gradle); `useJUnitPlatform()`. Two test classes:
  - `CrossCastNbtRoundTripTest` (5 cases) -- empty-baseline round-trip, unrelated-NBT preservation, inscribe→uninscribe→inscribe identity, cycle-index strip, multi-inscription bulk clear.
  - `InscriptionInputsPredicateTest` (7 cases) -- empty tag, null tag, empty list shape, inscribed tag, unrelated root NBT, conflicting non-root NBT (must pass per spec), wrong tag type at the cross-spells key.
  - All 12 tests green under `./gradlew test`.

### Documentation
- README's "Cross-mod spell casting" section rewritten end-to-end to walk through the new survival flow: tablet crafting, strict source/target rules, cost multiplier, and the uninscribe ritual.

---

## [1.8.8] - 2026-04-24

### Bug Fixes
- **Cross-system mana regen unit mismatch fixed** -- Iron's `MANA_REGEN` is a percentage-of-pool multiplier (`max × regen × 0.01` mana/sec); Ars Nouveau regen is absolute mana/sec. Three callsites previously wrote a value from one system directly into the other without converting units, so an Ars enchantment like Mana Regen III on wizard armor compounded into hundreds of mana/sec instead of the intended single-digit boost. All cross-system regen translations now route through a new `ManaRegenBridge` that converts via the wearer's current max pool.
  - `ArsManaCalcHandler.onManaRegenCalc` (ARS_PRIMARY mode) -- Iron's gear regen attribute is now converted to mana/sec before being added to the Ars regen event.
  - `EquipmentIntegration.applyArsBonusesToIrons` (ISS_PRIMARY/HYBRID mode) -- Ars-side regen bonuses are now converted to the equivalent Iron's `MANA_REGEN` attribute delta. Max mana modifier is applied first so the regen conversion sees the post-bonus pool.
  - `MixinArsPotionEffects.arsnspells$redirectManaRegenPotions` -- Ars `mana_regen` / `mana_boost` potion effects redirected to Iron's `MANA_REGEN` now go through the bridge.

### Configuration
- **New: `cross_system_regen_conversion`** (default `EQUAL_EFFECT`) -- Conversion strategy. `EQUAL_EFFECT` preserves equivalent mana/sec on both sides at any pool size; `REFERENCE_POOL` uses a fixed pool for predictable conversions; `DISABLED` blocks cross-system regen translation entirely (Mana Regen enchantments only affect their own system).
- **New: `cross_system_regen_multiplier`** (default `1.0`) -- Global dampener for every cross-system regen translation.
- **New: `cross_system_regen_reference_pool`** (default `100.0`) -- Reference pool size for `REFERENCE_POOL` mode.

### Cleanup
- **Tightened enchantment mana detection** -- `EquipmentIntegration.getEnchantmentManaBonus` previously string-matched any enchantment whose description ID contained `"mana"` or `"source"` and granted +50 max mana per level, which silently caught unrelated enchantments (e.g. anything named `mana_steal`, `source_friendly`). Detection is now anchored to the specific Ars Nouveau enchantment IDs `ars_nouveau:mana_regen` and `ars_nouveau:mana_boost` via `ForgeRegistries`. The heuristic remains load-bearing in `ISS_PRIMARY`/`HYBRID` mode where `MixinManaCapability` suppresses Ars's native regen tick, so this is the only path that surfaces those enchantments to the Iron's pool.

---

## [1.8.6] - 2026-04-24

### Bug Fixes
- **Ring of Seven Curses / Virtues now hides the mana bar** -- While either ring is equipped, spells consume LP or Aura instead of mana, so the Iron's Spellbooks and Ars Nouveau mana bars are now hidden on the HUD. New config `hide_mana_bar_with_ring` (default `true`) gates the behavior, and the check runs independently of mana unification so it applies in every mode.
- **Cursed Ring now recognized from both namespaces** -- Detection matches `enigmaticlegacy:cursed_ring` and `covenant_of_the_seven:cursed_ring`; previously only the Enigmatic Legacy variant was honored. Virtue Ring detection uses an equivalent set for defensive future-proofing.
- **Thread-safety fix for LP/Aura pending-cost tracking** -- `CursedRingHandler`, `IronsLPHandler`, and `VirtueRingHandler` now store pending-cost state in `ConcurrentHashMap` instead of `HashMap`. Prevents rare `ConcurrentModificationException` or lost entries when spell events fire on different threads than the tick sweep.
- **Per-player state now evicted on logout** -- Added `PlayerLoggedOutEvent` handlers to all three ring/LP handlers so stale UUID entries are removed immediately instead of waiting for the 5-second TTL sweep. The Cursed handler also clears the curio-state cache on logout.
- **Defensive guards on LP accounting** -- `hasEnoughLP` and `consumeLP` now refuse non-positive costs instead of silently "succeeding" with a free cast. `consumeLP` also clamps post-cast health at 1 HP so floating-point drift cannot violate the reserved buffer.
- **Null-guard on Blood Magic Soul Network lookup** -- `getBloodMagicLP` and `consumeBloodMagicLP` now check for a null Soul Network return value and log a debug message instead of relying on a catch-all `Exception` to mask a potential NPE across Blood Magic version drift.

### Performance
- **Curio scan cached per player** -- Ring and Blasphemy detection (`isWearingCursedRing`, `isWearingVirtueRing`, `hasBothRings`, `hasAnyBlasphemy`, `hasMatchingBlasphemy`, `hasBlasphemyType`, `hasVirtueRing`) previously iterated every curio slot on every spell cast — up to 5–6 scans per Ars cast between the Cursed Ring, Virtue Ring, and Blasphemy-discount paths. A new 20-tick (~1-second) TTL `CurioState` cache in `SanctifiedLegacyCompat` collapses all checks onto a single inventory scan per player per second.
- **Pre-computed ring ResourceLocations** -- Removed per-call `new ResourceLocation(...)` allocations; ring IDs are now static final `Set<ResourceLocation>` fields built once.

### Cleanup
- **Removed dead `hasCurio` helper** -- All call sites moved to the cached state lookup; the generic helper had no remaining callers.

---

## [1.8.3] - 2026-04-14

### New Feature
- **Spell Transcription ritual is now functional** -- Previously a no-op that dropped a blank scroll. The ritual now inscribes a cross-mod spell onto a target item, exposing the previously API-only cross-casting runtime to survival play. Drop a source (filled Ars spell parchment/focus/spellbook, or an Iron's scroll) and a target item near the brazier, activate the ritual, and the target gains the `arsnspells:cross_spells` NBT tag. Right-click the target to cast the inscribed spell; sneak-right-click cycles through multiple inscriptions. Mana costs flow through `BridgeManager` and respect the active unification mode, including `SEPARATE`-mode dual-cost splitting.

### Cleanup
- **Removed dead `ProgressionSyncPacket`** -- The packet was registered on the network channel but never constructed or sent anywhere. Its packet-id slot is freed.
- **Removed deprecated `XpConverter`** -- `@Deprecated` stub that redirected to `SpellAnalysis`; had no remaining callers.

### Bug Fixes
- **`AuraCapability` now tolerates early capability attach** -- Constructor and `loadNBTData` wrap `AnsConfig.AURA_MAX_DEFAULT.get()` in try/catch, defaulting to 100 if the config spec isn't loaded yet (defensive; pre-existing crash had not been observed in practice).

### Documentation
- **Fixed `CLAUDE.md` Ars Nouveau version range drift** -- Now shows `[4.12.7, 4.13)` matching `mods.toml` instead of a misleading `4.12.7+`.

---

## [1.8.2] - 2026-04-08

### Bug Fix
- **Fixed Ars armor still not increasing mana in ARS_PRIMARY mode** -- The v1.8.1 fix only applied item-level armor bonuses to Iron's MAX_MANA attribute, but Ars 4.12.7 applies bonuses via the perk system (player attributes, not item modifiers), so the scanned bonus was often zero. Iron's mana tick then clamped Ars mana to Iron's base max (~200). Now syncs Iron's MAX_MANA to Ars's actual calculated max mana instead of scanning items, with a secondary sync on every `MaxManaCalcEvent` to catch level-ups, perk changes, and glyph learning

---

## [1.8.1] - 2026-03-29

### Bug Fix
- **Fixed Ars Nouveau armor mana bonuses not applying in ARS_PRIMARY mode** -- Iron's internal regen was clamping the shared mana pool to Iron's base max because Ars armor bonuses were cleared from `AttributeRegistry.MAX_MANA` in ARS_PRIMARY. The equipment handler now keeps Iron's max mana attribute aligned with Ars's max in all shared-pool modes (ISS_PRIMARY, HYBRID, and ARS_PRIMARY)

---

## [1.8.0] - 2026-03-27

### Upstream Compatibility Overhaul
This release brings full compatibility with **Ars Nouveau 4.12.7** and **Iron's Spellbooks 3.15.5.1**.

### Build System
- **Replaced local jar dependencies with CurseMaven** -- Clean checkouts now compile without manual jar placement; dependencies resolve automatically from CurseForge
- **Updated Iron's Spellbooks dependency** from 3.15.2 to 3.15.5.1
- **Widened Ars Nouveau version range** from exact `[4.12.7]` to `[4.12.7,4.13)` to accept compatible patch releases

### Critical Fixes
- **Fixed fundamentally wrong spell classification across the entire mod** -- All systems (cooldowns, progression, affinity, LP costing, scaling, discounts) were reading `recipe.get(0)` which returns the cast method (projectile/touch/self), not the actual effect glyph. New central `SpellAnalysis` utility correctly walks recipes, skips cast methods and augments, and identifies the first effect glyph
- **Removed two broken Ars mixins** -- `MixinArsManaHud` (targeted removed `render` method) and `MixinSpellStatsPotency` (targeted removed `getPotency` method) were silently dead against Ars 4.12.7
- **Removed `MixinArsManaRegen`** that cancelled the entire `ManaCapEvents.playerOnTick` handler -- This broke capability state maintenance and sync. Regen suppression in ISS_PRIMARY/HYBRID mode is already handled by `MixinManaCapability.addMana`
- **Fixed all three rituals doing nothing on completion** -- `onFinishing(Player)` and `onRitualFinished(Player)` were dead methods that nothing called; migrated to the current Ars 4.12.7 `onEnd()` lifecycle hook
- **Fixed ritual double-registration on config reload** -- Added guard and moved registration to `commonSetup`

### LP Death Prevention Rework
- **Replaced broad temporary magic immunity with scoped cast transactions** -- Previously, `setLPImmune` blocked ALL magic/sacrifice damage for up to 3 seconds, creating an invulnerability exploit. Now only blocks damage in the same tick as the LP cast
- **Immunity cleared immediately** instead of deferred to next tick
- **Safety timeout reduced** from 3 seconds to 1 second

### Mana Bridge Fixes
- **Fixed BridgeManager stale state** -- `getCurrentMode()` was reading config live but bridges were built once at init, creating impossible mixed states. Mode is now cached at init; changing `mana_unification_mode` requires a restart
- **Fixed RegenSynergyHandler ignoring mana mode** -- Source Jar synergy was always writing to Iron's `MagicData` regardless of mode. Now routes through `BridgeManager` to write to the correct pool
- **Consolidated overlay handling** -- Removed redundant `OverlayRegistrationHandler` and dead `OverlayManager`; `ManaBarController` is now the sole overlay controller
- **Fixed MixinScrollItem mixin warning** -- Switched from `targets` to `value` for the public `Scroll` class

### Spell Scaling Improvements
- **Added `nature` and `eldritch` schools** to `SpellScalingUtil` element map (were missing from Iron's 3.15.x)
- **Wired affinity bonuses into spell scaling** -- High affinity in a school now provides a spell power bonus (0.5% per level, up to 50%)
- **Wired resonance multiplier into spell scaling** -- `ResonanceManager` values now actually affect spell power

### Progression System Overhaul
- **Progression is now a real persistent capability** -- Per-school cast counts stored in `ProgressionData` via NBT, persisted across death and dimension changes
- **Attribute bonuses are now transient** instead of permanent -- Recalculated from stored data on login; no more permanent stat drift
- **Created working `ProgressionSyncPacket`** -- Replaces the old no-op stub that did nothing

### Affinity System Fixes
- **Added `setLevel()` with `[0,100]` clamping** -- Previously only `addLevel` existed with upper-only clamping, allowing desync to negative values
- **Switched to full-state sync** -- Client now receives the absolute level instead of a delta, preventing desync

### ManaWell Ritual Config
- **Added dedicated `mana_well_range`** (default 8) -- Previously hijacked `cooldown_category_duration` divided by 10
- **Added `mana_well_regen_rate`** (default 2.0) -- Previously hardcoded to 2.0f

### Cleanup
- **Gated StartupValidator file I/O behind debug mode** -- Write tests and lock probes only run when `debug_mode` is enabled; mod-presence and Java-version checks remain always-on
- **Deprecated `XpConverter.mapGlyphToSchool()`** -- Use `SpellAnalysis.analyze(spell).dominantSchool()` instead
- **Deprecated `SpellCategorizer.categorizeArsGlyph()`** -- Use `SpellAnalysis.analyze(spell).category()` instead
- **Removed 8 dead code files** -- MixinArsManaHud, MixinSpellStatsPotency, MixinArsManaRegen, OverlayManager, OverlayRegistrationHandler, old ProgressionSyncPacket, ArsSpellCastHandler, IronsSpellCastHandler

### New Config Options
| Option | Default | Description |
|--------|---------|-------------|
| `mana_well_range` | `8` | Radius in blocks for Mana Well ritual effect |
| `mana_well_regen_rate` | `2.0` | Mana per tick granted within Mana Well range |

---

## [1.7.0] - 2026-03-26

### Critical Fixes
- **Fixed SEPARATE mode dual-cost losing mana on partial failure** -- If Iron's consumption fails after Ars succeeds, Ars mana is now rolled back to its pre-consumption value instead of being silently lost
- **Fixed `applySilentHealthLoss` killing the player in safe mode** -- Health floor changed from 0.0 to 1.0, preventing unintended death when LP is insufficient and death penalty is disabled
- **Fixed hardcoded Blasphemy LP minimum ignoring config** -- Blasphemy-discounted LP costs now respect the `ars_lp_minimum_cost` config instead of a hardcoded 100

### High-Priority Fixes
- **Removed `Thread.sleep(100)` from mod loading thread** -- Ritual and compat initialization now deferred to `ModConfigEvent.Loading` instead of blocking the FML work queue
- **Switched pending cost TTL to game ticks** -- VirtueRingHandler and CursedRingHandler no longer use wall-clock time; costs expire after 100 game ticks (5 seconds at 20 TPS) instead of 5000ms, preventing free casts under server lag
- **Fixed double event firing** -- Removed 8 redundant explicit `.register()` calls for handlers already auto-registered via `@Mod.EventBusSubscriber`

### Bug Fixes
- **Fixed MixinManaCapability.setMana API contract violation** -- `setMana()` now returns the requested `amount` instead of Iron's internal mana value
- **Fixed ResonanceManager memory leak** -- Cache now cleans up offline players every 60 seconds and clears all entries on server stop
- **Fixed potion effect detection using fragile string matching** -- Ars potion effects are now detected by registry `ResourceLocation` instead of matching substrings in description keys
- **Fixed SLF4J format string bug** -- `{:.1f}` (Python-style) replaced with proper `String.format("%.1f", value)` in EquipmentIntegration
- **Fixed aura regen float precision drift** -- Accumulator now uses modulo instead of subtraction to prevent IEEE 754 errors over long sessions
- **Fixed cooldown namespace keys being constructed but never used** -- Removed dead `namespacedKey` variable assignments from UnifiedCooldownManager
- **Fixed AffinityData lost on death** -- Added `PlayerEvent.Clone` handler to persist affinity levels across death/respawn
- **Fixed CrossCastContext entries never cleaned up on disconnect** -- Added logout handler to clear stale entries

### Balance Changes
- **Spell scaling changed from multiplicative to additive** -- Iron's base spell power and elemental spell power bonuses are now added instead of multiplied, preventing exponential stacking. New configurable `spell_power_cap` (default 3.0) provides a hard limit
- **Blasphemy discounts now independently configurable per resource type** -- New `blasphemy_lp_discount` and `blasphemy_aura_discount` configs (default 0.85) replace the old hardcoded 85% reduction, separate from the mana discount
- **Source Jar regen synergy buffed** -- New `source_jar_synergy_multiplier` (default 5.0) makes the proximity bonus meaningful (5 mana/sec instead of 1)
- **Ritual of Mana Infusion now configurable** -- New `ritual_mana_infusion_amount` config (default 500) replaces the hardcoded value

### New Features
- **Ring conflict notification** -- Players wearing both Cursed Ring and Virtue Ring now receive a one-time action bar warning that the rings cancel each other
- **New commands:**
  - `/ans debug` -- Toggle debug mode at runtime (op 2)
  - `/ans info <player>` -- Display player's mana, aura, resonance, and ring status (op 2)
  - `/ans mode` -- Show the current mana unification mode

### UX Improvements
- **Expanded language file** from 8 to 28 translation entries
- **Replaced hardcoded formatting codes** -- LP and aura messages now use `Component.translatable()` with `ChatFormatting` constants instead of raw `\u00a7` section signs, enabling proper i18n support

### Code Quality
- **Standardized logging** -- All files now use SLF4J; removed mixed Log4j usage
- **Removed emoji from log messages** -- Replaced with text equivalents for cross-platform console compatibility
- **Removed 11 dead code files** -- AffinityTracker, CooldownManager facade, BridgeHealthCheck, ConfigCache, ModLogger, FeatureManager, 4 unused addon compat classes, and duplicate ProgressionData stub

### Performance
- **Source Jar block scan now cached by position** -- Scans only when player moves >4 blocks from last scan position; stationary players skip all 324-block scans
- **`hasAnyBlasphemy` reduced from 13 inventory scans to 1** -- Single curio slot iteration with `HashSet.contains()` lookup instead of 13 separate `hasCurio()` calls

### New Config Options
| Option | Default | Description |
|--------|---------|-------------|
| `spell_power_cap` | `3.0` | Maximum total spell power multiplier |
| `blasphemy_lp_discount` | `0.85` | LP cost discount from matching Blasphemy |
| `blasphemy_aura_discount` | `0.85` | Aura cost discount from matching Blasphemy |
| `source_jar_synergy_multiplier` | `5.0` | Source Jar proximity regen multiplier |
| `ritual_mana_infusion_amount` | `500.0` | Mana added by Ritual of Mana Infusion |
| `source_jar_cache_move_threshold` | `4.0` | Distance before re-scanning for Source Jars |

---

## [1.6.0] - 2026-03-16

### Fixed - Critical Mana Reset Bug
- **Fixed mana being permanently stuck at 1/100 with no regeneration** in ISS_PRIMARY mode
  - Root cause: ManaCap write intercepts (`setMana`, `addMana`, `removeMana`) were forwarding Ars-internal stale values (typically 0) to Iron's MagicData, overwriting Iron's actual mana every tick
  - Fix: Changed write intercepts to read-only shadow sync — ManaCap now reads Iron's current value without writing back to it; spell consumption still works via the separate `expendMana` path through `BridgeManager`
- **Fixed StackOverflowError crash in ARS_PRIMARY mode**
  - Root cause: `getCurrentMana()` mixin called `ArsNativeBridge.getMana()` which called `cap.getCurrentMana()`, re-entering the mixin in an infinite loop
  - Fix: Added `ThreadLocal` recursion guard and explicit ARS_PRIMARY early-exit (Ars is source of truth in that mode, no bridge needed)
- **Fixed mana potions and armor buffs snapping back immediately**
  - Caused by the same write redirect bug — potion/armor effects set correct mana, then the next Ars-internal `setMana(0)` overwrote it
- **Fixed "both bars empty" when disabling mana unification**
  - Root cause 1: `MixinSpellResolverPreCast` unconditionally overrode Ars's native `canCast()` even in DISABLED mode
  - Root cause 2: `MixinArsManaRegen` only checked mode (cached from startup), not `isUnificationEnabled()`
  - Fix: Added `isUnificationEnabled()` guard to both mixins; native Ars behavior now fully restored when unification is off
- **Fixed config mode changes requiring a full restart**
  - `BridgeManager.getCurrentMode()` now reads directly from config instead of returning a stale cached value
- **Fixed client-side mana display artifacts**
  - ManaCap read intercepts now only run on server side; client uses native values synced by each mod independently

### Changed
- `MixinManaCapability`: Rewrote all 6 method intercepts with proper guards and read-only semantics
- `MixinArsManaRegen`: Added `isUnificationEnabled()` check before suppressing Ars regen
- `MixinSpellResolverPreCast`: Added early return when unification disabled and no Sanctified rings active
- `BridgeManager.getCurrentMode()`: Now always reads from `AnsConfig.getManaMode()` for runtime config responsiveness

### Technical Details
- ManaCap `setMana`/`addMana`/`removeMana` no longer write to Iron's MagicData in any mode
- Spell mana consumption path is unaffected: `MixinSpellResolverMana` → `BridgeManager.consumeManaForMode()` → `IronsBridge.consumeMana()` (bypasses ManaCap entirely)
- `ThreadLocal<Boolean>` recursion guard prevents re-entrant bridge calls in all modes
- All mixin intercepts now check `player.level().isClientSide()` and skip client-side execution

---

## [1.2.0] - 2026-02-02

### Added - Covenant of the Seven Integration

#### Ring of Virtue & Blasphemy Curio Discounts
- **Ring of the Seven Virtues Support**
  - Provides 20% mana cost reduction for all Ars Nouveau spells (configurable)
  - Automatically detected when equipped in curio slot
  - Stacks multiplicatively with Blasphemy discounts (if enabled)

- **Blasphemy Curio Support (All 13 Variants)**
  - Base 15% mana discount for all Ars Nouveau spells
  - Additional 10% bonus when Blasphemy school matches spell school (25% total)
  - Supported variants:
    - Fire, Ice, Lightning, Holy, Ender, Blood, Evocation, Nature, Eldritch, Aqua, Geo, Wind, Dormant
  - School-specific matching with intelligent keyword detection
  - Configurable base discount and matching bonus

- **Discount Stacking System**
  - Multiplicative stacking: Ring of Virtue + Blasphemy = 32-40% total discount
  - Maximum discount with matching school: 40%
  - Configurable stacking behavior (can be disabled)

#### Cursed Ring LP Consumption System
- **Ars Nouveau Spell LP Costs**
  - Spells consume Life Points (LP) from Blood Magic instead of mana
  - Configurable LP formula: `LP = (Mana × Base) × Tier Multiplier`
  - Separate multipliers for Tier 1, 2, and 3 glyphs
  - Minimum LP cost enforcement
  - Spell effects apply correctly (fixed visual-only bug)
  - Blasphemy discounts apply to LP costs (85% for matching schools)

- **Iron's Spellbooks Spell LP Costs**
  - Enhanced integration with Sanctified Legacy's native LP system
  - Configurable LP formula: `LP = (Mana × Base) × (1 + Level × LevelMult) × RarityMult`
  - Separate multipliers for each rarity tier (Common through Legendary)
  - LP cost messages now displayed for Iron's spells
  - Insufficient LP messages shown consistently

- **Death Penalty System**
  - **Safe Mode** (default): Spell cancelled, 1 heart damage, player survives
  - **Death Mode**: Spell casts, player dies instantly
  - Configurable via `death_on_insufficient_lp` setting
  - Triple-layer death prevention:
    - Layer 1: Damage interception (LivingHurtEvent)
    - Layer 2: Damage application (LivingDamageEvent)
    - Layer 3: Death event cancellation (LivingDeathEvent)
  - Handles multiple death events from Blood Magic
  - Intercepts "sacrifice" damage type
  - 2-second window for death prevention

- **LP Cost Messages**
  - Shows "Consumed XXX LP" on successful casts
  - Shows "Insufficient LP - Spell Cancelled" on failures
  - Configurable via `show_lp_cost_messages` setting
  - Consistent messaging for both Ars and Iron's spells

### Added - Configuration Options

#### Curio Discount System (5 new options)
- `enable_curio_discounts` - Master toggle (default: true)
- `virtue_ring_discount` - Ring of Virtue discount percentage (default: 0.2)
- `blasphemy_discount` - Blasphemy base discount (default: 0.15)
- `blasphemy_matching_school_bonus` - Matching school bonus (default: 0.1)
- `allow_discount_stacking` - Enable discount stacking (default: true)

#### Cursed Ring LP System (2 new options)
- `death_on_insufficient_lp` - Death penalty toggle (default: false)
- `show_lp_cost_messages` - Show LP cost messages (default: true)

#### LP Calculation - Ars Nouveau (5 new options)
- `ars_lp_base_multiplier` - Base LP conversion (default: 10.0)
- `ars_lp_tier1_multiplier` - Tier 1 multiplier (default: 1.5)
- `ars_lp_tier2_multiplier` - Tier 2 multiplier (default: 2.0)
- `ars_lp_tier3_multiplier` - Tier 3 multiplier (default: 2.5)
- `ars_lp_minimum_cost` - Minimum LP cost (default: 100)

#### LP Calculation - Iron's Spellbooks (8 new options)
- `irons_lp_base_multiplier` - Base LP conversion (default: 10.0)
- `irons_lp_per_level_multiplier` - Level scaling (default: 0.1)
- `irons_lp_minimum_cost` - Minimum LP cost (default: 100)
- `irons_lp_common_multiplier` - Common rarity (default: 1.0)
- `irons_lp_uncommon_multiplier` - Uncommon rarity (default: 1.5)
- `irons_lp_rare_multiplier` - Rare rarity (default: 2.0)
- `irons_lp_epic_multiplier` - Epic rarity (default: 3.0)
- `irons_lp_legendary_multiplier` - Legendary rarity (default: 5.0)

**Total: 22 new configuration options**

### Added - New Event Handlers
- `CurioDiscountHandler` - Applies Ring of Virtue and Blasphemy mana discounts
- `CursedRingHandler` - Handles Cursed Ring LP consumption for Ars Nouveau spells
- `IronsLPHandler` - Handles LP cost messages for Iron's Spellbooks spells
- `LPDeathPrevention` - Prevents death from insufficient LP in safe mode

### Added - Compatibility Layer Enhancements
- Extended `SanctifiedLegacyCompat` with curio detection methods
- Added `hasVirtueRing()` - Detects Ring of the Seven Virtues
- Added `hasAnyBlasphemy()` - Detects any Blasphemy curio
- Added `hasBlasphemyType()` - Detects specific Blasphemy variant
- Added `getMatchingBlasphemyType()` - Maps spell schools to Blasphemy types
- Added `determineSpellSchool()` - Determines spell school from Ars glyphs
- Added `calculateIronsLPCost()` - Configurable LP formula for Iron's spells
- Improved `calculateLPCost()` - Now uses configurable multipliers
- Fixed curio detection to use CuriosUtil (Ars Nouveau API) instead of reflection
- Fixed Blood Magic API integration (correct method signatures)

### Added - Equipment Integration
- Added `CurioDiscountData` class for caching discount information
- Added `getCurioDiscounts()` method for retrieving cached discount data
- Updated `CachedEquipmentData` to include curio discount information
- Curio discount data cached for 1 second (same as other equipment bonuses)

### Changed
- Updated `ArsNSpells.java` to register new event handlers
- Enhanced logging throughout for better debugging
- Improved error messages and user feedback
- Updated configuration file structure with new sections

### Fixed
- Fixed Cursed Ring detection using CuriosUtil instead of non-existent SuperpositionHandler
- Fixed LP consumption for Ars Nouveau spells (spell effects now apply correctly)
- Fixed death prevention system to handle multiple death events
- Fixed "sacrifice" damage type interception (Blood Magic's LP death penalty)
- Fixed spell cast marker persistence across multiple death events
- Fixed insufficient LP message display for Iron's Spellbooks spells
- Increased death prevention window from 500ms to 2000ms for reliability

### Technical Changes
- Switched from mixin-based to event-based Cursed Ring handling for better compatibility
- Implemented triple-layer death prevention system
- Added spell cast marker tracking with 2-second window
- Enhanced curio detection with detailed logging
- Improved Blood Magic Soul Network integration
- Added comprehensive LP calculation system with configurable formulas

### Documentation
- Added `CURIO_DISCOUNT_IMPLEMENTATION.md` - Technical implementation details
- Added `TESTING_GUIDE.md` - Comprehensive testing procedures
- Added `LP_CALCULATION_GUIDE.txt` - LP formula configuration guide
- Added `COMPLETE_IMPLEMENTATION_SUMMARY.md` - Full feature documentation
- Updated `CF_DESCRIPTION.md` - CurseForge description with new features

---

## [1.1.2] - Previous Version

### Features
- Mana unification modes (ISS_PRIMARY, ARS_PRIMARY, HYBRID, SEPARATE, DISABLED)
- Gear perks and enchantments integration
- Spell scaling with Iron's attributes
- Resonance system for full-mana bonuses
- Unified cooldown system
- Progression and affinity tracking
- Cross-mod spell casting (experimental)

---

## Version Comparison

### v1.1.2 → v1.2.0 Summary
- **+22 configuration options** for curio discounts and LP costs
- **+4 new event handlers** for curio integration
- **+10 new methods** in SanctifiedLegacyCompat
- **+3 new classes** (CurioDiscountHandler, CursedRingHandler, IronsLPHandler, LPDeathPrevention)
- **Full Covenant of the Seven integration** with Ring of Virtue, Blasphemy, and Cursed Ring
- **Comprehensive LP calculation system** with configurable formulas
- **Death prevention system** with safe mode and death mode
- **Enhanced messaging** for better user experience

---

## Migration Guide: v1.1.2 → v1.2.0

### Configuration Changes
Your existing `ars_n_spells-common.toml` will automatically gain new sections:
- `["Curio Discount System"]`
- `["Cursed Ring LP System"]`
- `["LP Calculation - Ars Nouveau"]`
- `["LP Calculation - Iron's Spellbooks"]`
- `["LP Rarity Multipliers - Iron's Spells"]`

All new options have sensible defaults. No action required unless you want to customize.

### Behavior Changes
- **No breaking changes** - All existing features work the same
- **New features are opt-in** - Curio discounts can be disabled
- **Cursed Ring now works** - Previously non-functional, now fully implemented
- **Better messages** - Cleaner, more concise user feedback

### Recommended Settings
For balanced gameplay (default):
```toml
enable_curio_discounts = true
death_on_insufficient_lp = false
show_lp_cost_messages = true
```

For hardcore mode:
```toml
death_on_insufficient_lp = true
ars_lp_base_multiplier = 20.0
irons_lp_legendary_multiplier = 10.0
```

---

## Credits

**Mod Author:** Otectus  
**Integration Support:** Covenant of the Seven (Sanctified Legacy) by llenzzz  
**Dependencies:** Ars Nouveau, Iron's Spells 'n Spellbooks, Blood Magic, Curios API

---

## License

GNU GPLv3

---

## Links

- **CurseForge:** [Ars 'n' Spells](https://www.curseforge.com/minecraft/mc-mods/ars-n-spells)
- **Issues:** Report bugs and request features on CurseForge
- **Discord:** Join for support and updates

---

*Last Updated: April 14, 2026*
