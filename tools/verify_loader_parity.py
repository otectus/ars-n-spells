#!/usr/bin/env python3
"""Compare shared contracts, config defaults/bounds, assets, recipes, translations, command
coverage and GameTest coverage between the Forge 1.20.1 and NeoForge 1.21.1 builds, in both
directions.

Every difference either fails the check or is an entry in one of the explicit exception tables
below, each with its reason: integrations whose dependency has no build for the other Minecraft
version (Covenant of the Seven and Too Many Glyphs are 1.20.1 only; Ars Affinity and Ars
Elemancy are 1.21.1 only), and loader-native storage (capabilities and NBT on Forge, data
attachments and components on NeoForge).

Since 3.4.1 the report has three parts, kept apart so intentional platform differences are
reviewed separately from source-level ones:
  behaviour    the shared behavioural fixtures (catalogs, mapping schema, effective levels,
               policies, Press terms) are byte-identical and run by both loaders' unit tests, the
               shared tool modules are identical, and both bundled catalogs publish the same
               imported-glyph identities and the same ledger. --section behaviour checks only this.
  exceptions   intentional platform differences, each counted and verified where it can be (the two
               item-id schemes must still pair one model and one name per identity).
  errors       every other difference.

Native Java behavior is verified separately by unit tests and loaded/absent GameTests.
This check deliberately does not claim that matching source inventories proves gameplay.
"""
from __future__ import annotations
import argparse
import collections
import hashlib
import json
from pathlib import Path
import re
import sys
import contract_parity

ROOT = Path(__file__).resolve().parents[1]
JAVA = Path('src/main/java/com/otectus/arsnspells')
OPTIONAL_CONFIG = {
    'ARS_LP_BASE_MULTIPLIER', 'ARS_LP_MINIMUM_COST', 'ARS_LP_TIER1_MULTIPLIER',
    'ARS_LP_TIER2_MULTIPLIER', 'ARS_LP_TIER3_MULTIPLIER', 'ARS_VIRTUE_AURA_MULTIPLIER',
    'AURA_FAILURE_MODE', 'BLASPHEMY_DISCOUNT', 'BLASPHEMY_LP_DISCOUNT',
    'BLASPHEMY_MATCHING_SCHOOL_BONUS', 'DEATH_ON_INSUFFICIENT_LP', 'ENABLE_LP_SYSTEM',
    'ENABLE_VIRTUE_AURA_SYSTEM', 'HIDE_MANA_BAR_WITH_RING', 'IRONS_LP_BASE_MULTIPLIER',
    'IRONS_LP_COMMON_MULTIPLIER', 'IRONS_LP_EPIC_MULTIPLIER', 'IRONS_LP_LEGENDARY_MULTIPLIER',
    'IRONS_LP_MINIMUM_COST', 'IRONS_LP_PER_LEVEL_MULTIPLIER', 'IRONS_LP_RARE_MULTIPLIER',
    'IRONS_LP_UNCOMMON_MULTIPLIER', 'LP_SOURCE_MODE', 'PAYMENT_OPEN_FAILURE_POLICY',
    'SHOW_LP_COST_MESSAGES',
}
OPTIONAL_LANG = ('message.ars_n_spells.lp.', 'message.ars_n_spells.aura.',
                 'message.ars_n_spells.ring_', 'message.ars_n_spells.covenant_',
                 'commands.ans.info.aura', 'commands.ans.info.cursed_ring', 'commands.ans.info.virtue_ring')
NATIVE_METADATA = {'META-INF/mods.toml', 'pack.mcmeta', 'ars_n_spells.mixins.json', 'ars_n_spells.compat.mixins.json'}
OPTIONAL_TAGS = ('data/ars_n_spells/tags/items/blasphemy', 'data/ars_n_spells/tags/items/cursed_rings.json', 'data/ars_n_spells/tags/items/virtue_rings.json')
# Forge-only translation keys outside OPTIONAL_LANG: Covenant diagnostics.
OPTIONAL_LANG_KEYS = {'commands.ans.info.ring_bypass'}
NEO_NATIVE_METADATA = {'META-INF/neoforge.mods.toml'}
PRESS_GEOMETRY = {
    'textures/item/blank_glyph_plate.png',
}
FORGE_IMPORTED_GLYPH_TEXTURES = {
    'assets/ars_n_spells/textures/item/imported_glyph/plate.png',
    'assets/ars_n_spells/textures/item/imported_glyph/rune.png',
    *(f'assets/ars_n_spells/textures/item/imported_glyph/level_{n}.png' for n in range(1, 11)),
}
NEO_DORMANT_MODELS = {
    'assets/ars_n_spells/models/item/glyph_iron_dormant/unmarked.json',
    *(f'assets/ars_n_spells/models/item/glyph_iron_dormant/level_{n}.json' for n in range(1, 11)),
}
NEO_IRON_GLYPH_TEXTURES = {
    'assets/ars_n_spells/textures/item/iron_glyph/fallback_icon.png',
    'assets/ars_n_spells/textures/item/iron_glyph/frame.png',
    'assets/ars_n_spells/textures/item/iron_glyph/frame_dormant.png',
    *(f'assets/ars_n_spells/textures/item/iron_glyph/level_{n}.png' for n in range(1, 11)),
}
BLOCKS_ATLAS = 'assets/minecraft/atlases/blocks.json'
FORGE_EXPECTED_BLOCKS_ATLAS = {
    'sources': [
        {'type': 'directory', 'source': 'gui/spell_icons', 'prefix': 'gui/spell_icons/'},
        {'type': 'filter', 'pattern': {'path': 'gui/spell_icons/.*palette.*'}},
    ]
}
NEO_EXPECTED_BLOCKS_ATLAS = {
    'sources': [
        {'type': 'ars_n_spells:iron_glyph_icons'},
    ]
}
PRESS_RECIPE = 'data/ars_n_spells/recipe/glyph_press.json'
PRESS_ADVANCEMENT = 'data/ars_n_spells/advancement/recipes/misc/glyph_press.json'
PLATE_ADVANCEMENT = 'data/ars_n_spells/advancement/recipes/misc/blank_glyph_plate.json'
PRESS_GUIDE = 'assets/ars_nouveau/patchouli_books/worn_notebook/en_us/entries/ars_n_spells/'
SHARED_GUIDES = {PRESS_GUIDE + topic + '.json' for topic in ('glyph_press', 'imported_glyphs')}

# Forge translation key -> NeoForge equivalent key (1-to-1 bijection).
TRANSLATION_ALIASES = {
    'ars_n_spells.glyph_press.help.toggle': 'ars_n_spells.glyph_press.help.tooltip',
    'ars_n_spells.glyph_press.reason.ars_export': 'ars_n_spells.glyph_press.reason.exported_ars_spell',
    'ars_n_spells.glyph_press.reason.capacity_too_small': 'ars_n_spells.glyph_press.reason.source_over_capacity',
    'ars_n_spells.glyph_press.reason.config_pending': 'ars_n_spells.glyph_press.reason.not_synced',
    'ars_n_spells.glyph_press.reason.feature_disabled': 'ars_n_spells.glyph_press.reason.glyphs_disabled',
    'ars_n_spells.glyph_press.reason.level_above_live_max': 'ars_n_spells.glyph_press.reason.level_above_server_max',
    'ars_n_spells.glyph_press.reason.no_plate': 'ars_n_spells.glyph_press.reason.insert_plate',
    'ars_n_spells.glyph_press.reason.no_scroll': 'ars_n_spells.glyph_press.reason.insert_scroll',
    'ars_n_spells.glyph_press.reason.requires_learning': 'ars_n_spells.glyph_press.reason.not_learned',
    'ars_n_spells.glyph_press.reason.unreadable': 'ars_n_spells.glyph_press.reason.malformed_scroll',
    'ars_n_spells.glyph_press.reason.unsupported_adapter': 'ars_n_spells.glyph_press.reason.unsupported_spell',
    'ars_n_spells.glyph_press.result.already_working': 'ars_n_spells.glyph_press.reason.busy',
    'ars_n_spells.glyph_press.result.request_rejected': 'ars_n_spells.glyph_press.request.rejected',
    'ars_n_spells.glyph_press.result.stale_request': 'ars_n_spells.glyph_press.request.stale',
    'ars_n_spells.glyph_press.source_gauge': 'ars_n_spells.glyph_press.source',
    'ars_n_spells.glyph_press.status.awaiting_source': 'ars_n_spells.glyph_press.status.waiting_source',
    'ars_n_spells.glyph_press.status.engraving': 'ars_n_spells.glyph_press.status.inscribing',
    'ars_n_spells.imported_glyph.name': 'ars_n_spells.glyph.name',
    'commands.ans.glyph.inspect.none_in_spell': 'ars_n_spells.diagnostics.glyph.none_in_spell',
    'commands.ans.glyph.inspect.nothing': 'ars_n_spells.diagnostics.glyph.nothing_held',
    'message.ars_n_spells.cast.touch_no_target': 'message.ars_n_spells.cast.target.none',
    'message.ars_n_spells.glyph.dormant.adapter_too_new': 'ars_n_spells.glyph.dormant.adapter_too_new',
    'message.ars_n_spells.glyph.dormant.datapack_disabled': 'ars_n_spells.glyph.dormant.disabled_by_pack',
    'message.ars_n_spells.glyph.dormant.invalid_native_bounds': 'ars_n_spells.glyph.dormant.invalid_native_bounds',
    'message.ars_n_spells.glyph.dormant.irons_absent': 'ars_n_spells.glyph.dormant.irons_absent',
    'message.ars_n_spells.glyph.dormant.learning_unreadable': 'ars_n_spells.glyph.dormant.learning_unreadable',
    'message.ars_n_spells.glyph.dormant.level_below_minimum': 'ars_n_spells.glyph.dormant.level_below_server_min',
    'message.ars_n_spells.glyph.dormant.level_unsupported': 'ars_n_spells.glyph.dormant.level_above_server_max',
    'message.ars_n_spells.glyph.dormant.not_synced': 'ars_n_spells.glyph.dormant.not_synced',
    'message.ars_n_spells.glyph.dormant.package_missing': 'ars_n_spells.glyph.dormant.package_missing',
    'message.ars_n_spells.glyph.dormant.retired': 'ars_n_spells.glyph.dormant.retired',
    'message.ars_n_spells.glyph.dormant.server_disabled': 'ars_n_spells.glyph.dormant.feature_disabled',
    'message.ars_n_spells.glyph.dormant.spell_missing': 'ars_n_spells.glyph.dormant.spell_not_registered',
    'message.ars_n_spells.glyph.dormant.unsupported': 'ars_n_spells.glyph.dormant.unsupported',
    'message.ars_n_spells.glyph.dormant.upstream_disabled': 'ars_n_spells.glyph.dormant.spell_disabled_by_irons',
    'message.ars_n_spells.glyph.refused.above_max': 'ars_n_spells.glyph.refused.above_max',
    'message.ars_n_spells.glyph.refused.above_max_now': 'ars_n_spells.glyph.refused.above_max_now',
    'message.ars_n_spells.glyph.refused.budget': 'ars_n_spells.glyph.refused.emissions',
    'message.ars_n_spells.glyph.refused.expired': 'ars_n_spells.glyph.refused.expired',
    'message.ars_n_spells.glyph.refused.failed': 'ars_n_spells.glyph.refused.failed',
    'message.ars_n_spells.glyph.refused.no_valid_target': 'ars_n_spells.glyph.refused.native_condition',
    'message.ars_n_spells.glyph.refused.other_world': 'ars_n_spells.glyph.refused.other_world',
    'message.ars_n_spells.glyph.refused.pending': 'ars_n_spells.glyph.refused.pending',
    'message.ars_n_spells.glyph.refused.sessions': 'ars_n_spells.glyph.refused.sessions',
    'message.ars_n_spells.glyph.refused.shortage': 'ars_n_spells.glyph.refused.unpaid',
    'message.ars_n_spells.glyph.refused.target_gone': 'ars_n_spells.glyph.refused.target_gone',
    'message.ars_n_spells.glyph.refused.too_many': 'ars_n_spells.glyph.validation.too_many',
    'message.ars_n_spells.glyph.refused.vetoed': 'ars_n_spells.glyph.refused.vetoed',
    'message.ars_n_spells.glyph.requires_irons_learning': 'ars_n_spells.glyph.learn.unlearned',
    'tooltip.ars_n_spells.glyph.requires_learning': 'ars_n_spells.glyph.tooltip.requires_learning',
}

FORGE_ONLY_TRANSLATIONS = {
    'ars_n_spells.glyph_press.augments.none': 'Forge GlyphPressScreen renders an explicit no-augment sentence',
    'ars_n_spells.glyph_press.cast_estimate': 'Forge GlyphPressScreen displays estimated cast mana cost',
    'ars_n_spells.glyph_press.channels': 'Forge GlyphPressScreen channel duration suffix',
    'ars_n_spells.glyph_press.charges': 'Forge GlyphPressScreen charge duration suffix',
    'ars_n_spells.glyph_press.cost_summary': 'Forge JEI/screen compact catalyst + Source summary',
    'ars_n_spells.glyph_press.costs': 'Forge GlyphPressScreen held-vs-required cost paragraph',
    'ars_n_spells.glyph_press.forms': 'Forge GlyphPressScreen supported forms list',
    'ars_n_spells.glyph_press.help.1': 'Forge GlyphPressScreen 4-paragraph help panel (NeoForge uses what/learn/difference/example)',
    'ars_n_spells.glyph_press.help.2': 'Forge GlyphPressScreen 4-paragraph help panel (NeoForge uses what/learn/difference/example)',
    'ars_n_spells.glyph_press.help.3': 'Forge GlyphPressScreen 4-paragraph help panel (NeoForge uses what/learn/difference/example)',
    'ars_n_spells.glyph_press.help.4': 'Forge GlyphPressScreen 4-paragraph help panel (NeoForge uses what/learn/difference/example)',
    'ars_n_spells.glyph_press.known.short': 'Forge tier line suffix label alongside .known',
    'ars_n_spells.glyph_press.reason.proxy_spell': 'Forge distinguishes ars_cross_* proxy scrolls separately from blank/unreadable scrolls',
    'ars_n_spells.glyph_press.result.not_working': 'Forge Press action feedback when cancelling an idle Press',
    'ars_n_spells.glyph_press.result_line': 'Forge Press/JEI result summary line',
    'ars_n_spells.glyph_press.status.awaiting_config': 'Forge Press waiting-for-Iron\'s-config status string',
    'ars_n_spells.glyph_press.status.output_blocked': 'Forge Press paused output-blocked status (NeoForge reuses reason.output_full)',
    'ars_n_spells.glyph_press.status.unavailable': 'Forge Press status shown if block entity is missing',
    'ars_n_spells.glyph_press.unknown.short': 'Forge tier line suffix label alongside .unknown',
    'ars_n_spells.imported_glyph.description.aimed': 'Forge 5-adapter glyph description (aimed)',
    'ars_n_spells.imported_glyph.description.caster': 'Forge 5-adapter glyph description (caster)',
    'ars_n_spells.imported_glyph.description.movement': 'Forge 5-adapter glyph description (movement)',
    'ars_n_spells.imported_glyph.description.projectile': 'Forge 5-adapter glyph description (projectile)',
    'ars_n_spells.imported_glyph.description.summon': 'Forge 5-adapter glyph description (summon)',
    'ars_n_spells.jei.glyph_press.learn': 'Forge JEI Press tooltip line for requires_learning',
    'ars_n_spells.jei.glyph_press.level': 'Forge JEI Press tooltip line for glyph level',
    'ars_n_spells.jei.glyph_press.source': 'Forge JEI Press tooltip line for Source/duration',
    'ars_n_spells.jei.glyph_press.tier': 'Forge JEI Press tooltip line for Ars tier',
    'ars_nouveau.spell.validation.adding.ars_n_spells.imported_dormant': 'Forge Ars spell crafting validator message for dormant glyph',
    'ars_nouveau.spell.validation.adding.ars_n_spells.imported_form': 'Forge Ars spell crafting validator message for incompatible form',
    'ars_nouveau.spell.validation.adding.ars_n_spells.imported_limit': 'Forge Ars spell crafting validator message for imported glyph limit',
    'ars_nouveau.spell.validation.exists.ars_n_spells.imported_dormant': 'Forge Ars spell validator message for existing dormant glyph',
    'ars_nouveau.spell.validation.exists.ars_n_spells.imported_form': 'Forge Ars spell validator message for existing incompatible form',
    'ars_nouveau.spell.validation.exists.ars_n_spells.imported_limit': 'Forge Ars spell validator message for existing imported glyph limit',
    'commands.ans.glyph.available': 'Forge /ans glyph inspect status label',
    'commands.ans.glyph.catalog.behaviour': 'Forge-only /ans glyph catalog command output',
    'commands.ans.glyph.catalog.identity': 'Forge-only /ans glyph catalog command output',
    'commands.ans.glyph.catalog.reason': 'Forge-only /ans glyph catalog command output',
    'commands.ans.glyph.coverage.family': 'Forge /ans glyph coverage adapter-family breakdown',
    'commands.ans.glyph.coverage.level': 'Forge /ans glyph coverage [spell] per-level output',
    'commands.ans.glyph.coverage.spell': 'Forge /ans glyph coverage [spell] per-spell output',
    'commands.ans.glyph.coverage.unavailable': 'Forge /ans glyph coverage unavailable section header',
    'commands.ans.glyph.coverage.unknown': 'Forge /ans glyph coverage [spell] unknown-spell error',
    'commands.ans.glyph.inspect.glyph': 'Forge /ans glyph inspect held-glyph summary',
    'commands.ans.glyph.inspect.glyph_detail': 'Forge /ans glyph inspect adapter/school detail',
    'commands.ans.glyph.inspect.glyph_status': 'Forge /ans glyph inspect availability line',
    'commands.ans.glyph.inspect.scroll_makes': 'Forge /ans glyph inspect Iron\'s scroll Press preview',
    'commands.ans.glyph.inspect.scroll_refused': 'Forge /ans glyph inspect Iron\'s scroll Press refusal',
    'commands.ans.glyph.inspect.scroll_uncatalogued': 'Forge /ans glyph inspect uncatalogued scroll level message',
    'commands.ans.glyph.inspect.spell_entry': 'Forge /ans glyph inspect held-spell imported glyph line',
    'commands.ans.glyph.inventory.written': 'Forge /ans glyph inventory export result text',
    'commands.ans.glyph.known': 'Forge /ans glyph inspect known state',
    'commands.ans.glyph.last.none': 'Forge-only /ans glyph last command output',
    'commands.ans.glyph.mappings.header': 'Forge-only /ans glyph mappings command output',
    'commands.ans.glyph.mappings.rejected': 'Forge-only /ans glyph mappings command output',
    'commands.ans.glyph.press.none': 'Forge-only /ans glyph press <pos> missing-block error',
    'commands.ans.glyph.report.summary': 'Forge /ans glyph report summary line',
    'commands.ans.glyph.unknown': 'Forge /ans glyph inspect unknown state',
    'commands.ans.glyph.validate.summary': 'Forge /ans glyph validate summary line',
    'message.ars_n_spells.glyph.not_ready': 'Forge imported-glyph generic not-ready message',
    'message.ars_n_spells.glyph.refused.aura_not_charged': 'Forge Covenant Virtue Ring receipt failure refusal (no Covenant on 1.21.1)',
    'message.ars_n_spells.glyph.refused.aura_unsupported': 'Forge Covenant Virtue Ring ring-type refusal (no Covenant on 1.21.1)',
    'message.ars_n_spells.glyph.refused.child_busy': 'Forge single-slot native child execution lock refusal (NeoForge detaches charges)',
    'message.ars_n_spells.glyph.refused.config_pending': 'Forge runtime refusal while awaiting Iron\'s server config',
    'message.ars_n_spells.glyph.refused.cooldown': 'Forge imported-glyph Iron\'s cooldown refusal',
    'message.ars_n_spells.glyph.refused.lp_unavailable': 'Forge Blood Magic/LP unavailable refusal (no Enigmatic Legacy/Blood Magic on 1.21.1)',
    'message.ars_n_spells.glyph.refused.no_session': 'Forge non-player / missing root-cast session refusal',
    'message.ars_n_spells.glyph.refused.route_changed': 'Forge mid-cast ring/resource route change refusal',
    'message.ars_n_spells.glyph.refused.self_only': 'Forge Self-only glyph form refusal at cast time',
    'message.ars_n_spells.glyph.refused.slot_busy': 'Forge concurrent native Iron\'s cast slot busy refusal',
    'tooltip.ars_n_spells.glyph.augments': 'Forge glyph item tooltip augment hint',
    'tooltip.ars_n_spells.glyph.base_level': 'Forge glyph item tooltip base level line',
    'tooltip.ars_n_spells.glyph.cast_type.continuous': 'Forge glyph item tooltip channel timing line',
    'tooltip.ars_n_spells.glyph.cast_type.long': 'Forge glyph item tooltip charge timing line',
    'tooltip.ars_n_spells.glyph.restriction.aimed': 'Forge 5-adapter restriction tooltip (aimed)',
    'tooltip.ars_n_spells.glyph.restriction.caster': 'Forge 5-adapter restriction tooltip (caster)',
    'tooltip.ars_n_spells.glyph.restriction.movement': 'Forge 5-adapter restriction tooltip (movement)',
    'tooltip.ars_n_spells.glyph.restriction.projectile': 'Forge 5-adapter restriction tooltip (projectile)',
    'tooltip.ars_n_spells.glyph.restriction.summon': 'Forge 5-adapter restriction tooltip (summon)',
    'tooltip.ars_n_spells.glyph.school': 'Forge glyph item tooltip school line',
}

NEO_ONLY_TRANSLATIONS = {
    'ars_n_spells.diagnostics.glyph.composition_ok': 'NeoForge /ans glyph inspect held-spell valid composition message',
    'ars_n_spells.glyph.augment.glyph_accelerate': 'NeoForge timing augment tooltip on imported glyphs',
    'ars_n_spells.glyph.augment.glyph_amplify': 'NeoForge capped +2 Amplify tooltip on imported glyphs',
    'ars_n_spells.glyph.augment.glyph_dampen': 'NeoForge Dampen tooltip on imported glyphs',
    'ars_n_spells.glyph.augment.glyph_decelerate': 'NeoForge timing augment tooltip on imported glyphs',
    'ars_n_spells.glyph.augment.glyph_duration_down': 'NeoForge channel pulse reduction tooltip on imported glyphs',
    'ars_n_spells.glyph.augment.glyph_extend_time': 'NeoForge channel pulse extension tooltip on imported glyphs',
    'ars_n_spells.glyph.cancelled': 'NeoForge detached glyph session cancellation message',
    'ars_n_spells.glyph.charge_interrupted': 'NeoForge detached charge interruption feedback',
    'ars_n_spells.glyph.charging': 'NeoForge detached charge countdown status',
    'ars_n_spells.glyph.description': 'NeoForge unified imported-glyph description template across 8 adapters',
    'ars_n_spells.glyph.dormant.available': 'NeoForge explicit Available state label in dormancy formatter',
    'ars_n_spells.glyph.learn.dormant': 'NeoForge chat refusal when using a dormant glyph item',
    'ars_n_spells.glyph.refused.native': 'NeoForge Iron\'s native refusal fallback message',
    'ars_n_spells.glyph.refused.not_admitted': 'NeoForge detached-session missing-admission refusal',
    'ars_n_spells.glyph.refused.teleport_unsafe': 'NeoForge safe teleport destination refusal',
    'ars_n_spells.glyph.restriction.any': 'NeoForge 8-adapter restriction line (any)',
    'ars_n_spells.glyph.restriction.block_target': 'NeoForge 8-adapter restriction line (block)',
    'ars_n_spells.glyph.restriction.channel': 'NeoForge 8-adapter channel behavior line',
    'ars_n_spells.glyph.restriction.charged': 'NeoForge 8-adapter charged behavior line',
    'ars_n_spells.glyph.restriction.living_target': 'NeoForge 8-adapter restriction line (entity)',
    'ars_n_spells.glyph.restriction.living_target_or_self': 'NeoForge 8-adapter restriction line (entity or self)',
    'ars_n_spells.glyph.restriction.position': 'NeoForge 8-adapter restriction line (position)',
    'ars_n_spells.glyph.restriction.self_only': 'NeoForge 8-adapter restriction line (self)',
    'ars_n_spells.glyph.restriction_short.any': 'NeoForge Press compact restriction line (any)',
    'ars_n_spells.glyph.restriction_short.block_target': 'NeoForge Press compact restriction line (block)',
    'ars_n_spells.glyph.restriction_short.channel': 'NeoForge Press compact channel tag',
    'ars_n_spells.glyph.restriction_short.charged': 'NeoForge Press compact charged tag',
    'ars_n_spells.glyph.restriction_short.living_target': 'NeoForge Press compact restriction line (entity)',
    'ars_n_spells.glyph.restriction_short.living_target_or_self': 'NeoForge Press compact restriction line (entity or self)',
    'ars_n_spells.glyph.restriction_short.position': 'NeoForge Press compact restriction line (position)',
    'ars_n_spells.glyph.restriction_short.self_only': 'NeoForge Press compact restriction line (self)',
    'ars_n_spells.glyph.tooltip.dormant': 'NeoForge glyph item dormant tooltip line',
    'ars_n_spells.glyph.tooltip.spell': 'NeoForge glyph item spell+level tooltip header',
    'ars_n_spells.glyph.validation.block_target': 'NeoForge GlyphCompositionValidator block-target error',
    'ars_n_spells.glyph.validation.dormant': 'NeoForge GlyphCompositionValidator dormant-glyph error',
    'ars_n_spells.glyph.validation.living_target': 'NeoForge GlyphCompositionValidator living-target error',
    'ars_n_spells.glyph.validation.must_be_last': 'NeoForge GlyphCompositionValidator trailing-glyph error',
    'ars_n_spells.glyph.validation.self_only': 'NeoForge GlyphCompositionValidator self-only error',
    'ars_n_spells.glyph_press.cancel.changed': 'NeoForge Press cancel chat message when recipe terms changed',
    'ars_n_spells.glyph_press.cancel.inputs_changed': 'NeoForge Press cancel chat message when inputs changed',
    'ars_n_spells.glyph_press.cancel.player': 'NeoForge Press cancel feedback when player stops job',
    'ars_n_spells.glyph_press.cancel.unreadable': 'NeoForge Press load cleanup message for unreadable saved job',
    'ars_n_spells.glyph_press.catalyst.gem': 'NeoForge singular catalyst unit label',
    'ars_n_spells.glyph_press.catalyst.gems': 'NeoForge plural catalyst unit label',
    'ars_n_spells.glyph_press.catalyst.items': 'NeoForge custom tag catalyst unit label',
    'ars_n_spells.glyph_press.catalyst.source_gem': 'NeoForge default catalyst item name',
    'ars_n_spells.glyph_press.help.difference': 'NeoForge GlyphPressScreen help entry (Loom vs Press)',
    'ars_n_spells.glyph_press.help.example': 'NeoForge GlyphPressScreen help entry (includes Source Relay)',
    'ars_n_spells.glyph_press.help.learn': 'NeoForge GlyphPressScreen help entry (learning & casting)',
    'ars_n_spells.glyph_press.help.what': 'NeoForge GlyphPressScreen help entry (overview)',
    'ars_n_spells.glyph_press.hint.catalyst': 'NeoForge Press UI inline catalyst hint',
    'ars_n_spells.glyph_press.hint.plate': 'NeoForge Press UI inline plate hint',
    'ars_n_spells.glyph_press.hint.scroll': 'NeoForge Press UI inline scroll hint',
    'ars_n_spells.glyph_press.hint.source': 'NeoForge Press UI inline Source/Relay hint',
    'ars_n_spells.glyph_press.line.glyph': 'NeoForge Press UI result arrow line',
    'ars_n_spells.glyph_press.line.no_glyph': 'NeoForge Press UI unmapped scroll indicator',
    'ars_n_spells.glyph_press.line.spell': 'NeoForge Press UI spell+level+school header',
    'ars_n_spells.glyph_press.line.terms': 'NeoForge Press UI catalyst/Source/duration summary line',
    'ars_n_spells.glyph_press.line.use': 'NeoForge Press UI restriction+augments summary line',
    'ars_n_spells.glyph_press.no_augments': 'NeoForge Press UI inline no-augments suffix',
    'ars_n_spells.glyph_press.terms.tooltip': 'NeoForge Press UI full catalyst-tag + terms tooltip',
    'ars_n_spells.jei.glyph_press.learning': 'NeoForge JEI Press learning badge tooltip',
    'ars_n_spells.jei.glyph_press.terms': 'NeoForge JEI Press terms footer line',
    'message.ars_n_spells.cast.target.wrong_dimension': 'NeoForge CastTargetResolver explicit cross-dimension client-hint refusal',
}

REVIEWED_TRANSLATION_DIFFS = {
    'ars_n_spells.book.glyph_press.1': 'NeoForge patchouli text documents #c:gems/source, #c:planks/archwood, and direct Source Relays; Forge uses concrete ingredients and Source Jars',
    'ars_n_spells.book.glyph_press.2': 'NeoForge patchouli text highlights per-scroll catalyst tags; Forge documents server overrides',
    'ars_n_spells.book.imported_glyphs.2': 'NeoForge enforces min(2, liveMax - base) Amplify bonus levels; Forge allows up to liveMax - base',
    'ars_n_spells.glyph.catalog_mismatch': 'Forge passes 4 format arguments (%1$s-%4$s incl. counts); NeoForge passes 2 arguments (%s, %s)',
    'ars_n_spells.glyph_press.reason.level_not_catalogued': 'Forge passes 2 format arguments (level, registeredMax); NeoForge uses an argumentless message',
    'ars_n_spells.glyph_press.reason.no_adapter': 'Forge passes 2 format arguments (spellId, modNamespace); NeoForge uses an argumentless message',
}

SCENARIO_ALIASES = {
    'bindRoutes_produceIdenticalBookNbt': 'bindRoutes_produceIdenticalBookComponents',
    'crossCastCycle_advancesSelectedIndex': 'cycle_advancesSelectedIndexAndWraps',
    'dormancy_followsIronsPresence': 'dormancyFollowsIronsPresence',
    'ironsLoaded_bindAllocatesProxyPoolId': 'bindAllocatesTheSmallestFreePoolId',
    'ironsLoaded_breakingAWorkingPressDropsItsInputsOnce': 'ironsLoaded_press_breakingDropsInputsOnce',
    'ironsLoaded_drawsSourceFromANearbyJarOnlyWhileWorking': 'ironsLoaded_press_waitsForAndPullsSourceFromAJar',
    'ironsLoaded_explodingAWorkingPressDropsItsInputsOnce': 'ironsLoaded_press_explosionDropsInputsOnce',
    'ironsLoaded_importedSpell_paysEachPoolExactlyItsQuotedLegOnceInEveryMode': 'ironsLoaded_glyphLegsRouteThroughEveryManaMode',
    'ironsLoaded_knowledgeBonus_levelsOfOneSpellCountOnce': 'levelVariantsOfOneSpellCountOnceForTheManaBonus',
    'ironsLoaded_learning_consumesOneGlyphOnceAndKeepsKnownOnes': 'learningConsumesOnceAndOnlyWhenAvailable',
    'ironsLoaded_learning_respectsIronsOwnLearningRequirement': 'ironsLoaded_eldritchGlyph_requiresIronsLearningPerCaster',
    'ironsLoaded_nativeCastInProgress_isNeverCancelledByAnImportedGlyph': 'ironsLoaded_glyphDoesNotCancelAnUnrelatedNativeCast',
    'ironsLoaded_nested_importedGlyphInAnExportedScrollRunsOnce': 'ironsLoaded_exportedScrollCarryingAGlyph_runsOncePaysEachLegOnce',
    'ironsLoaded_performance_hundredIdlePressesDoNoWork': 'ironsLoaded_press_idleCostsNothingAndScansAreBounded',
    'ironsLoaded_persistsMidJobAndNeverReplaysACompletedOne': 'ironsLoaded_press_resumesASavedJobOnce',
    'ironsLoaded_preservesIncompatibleOutputAndPreventsSourceOverflow': 'ironsLoaded_preservesIncompatibleOutputAndOvercapacityBuffer',
    'ironsLoaded_proxies_declareUnlootable': 'ironsLoaded_proxies_areNotLootable',
    'ironsLoaded_proxyCastWithoutSidecarEntry_isNoopWithoutCrash': 'proxyCastWithoutSidecarEntry_isANoopWithoutCrash',
    'ironsLoaded_refusesEveryScrollThatIsNotOneValidSpell': 'ironsLoaded_press_refusesEveryInvalidInputUnchanged',
    'ironsLoaded_selfHeal_healsTheCasterAndStartsIronsCooldown': 'ironsLoaded_selfHeal_paysIronsLegAndStartsNativeCooldownBySpellId',
    'ironsLoaded_shortage_refusesTheWholeCastAtomically': 'ironsLoaded_glyphShortageRefusesTheWholeCastAtomically',
    'ironsLoaded_touchBreak_boundBookHotkey_breaksTheTargetedBlock': 'ironsLoaded_wheelHotkey_touchBreak_breaksTheBlock',
    'ironsLoaded_touchBreak_exportedScroll_breaksTheTargetedBlock': 'ironsLoaded_exportedScroll_touchBreak_breaksTheBlockInFront',
    'ironsLoaded_touchFirebolt_deliversItsProjectileToTheMob': 'ironsLoaded_touchFirebolt_hitsTheTouchedTarget',
    'ironsLoaded_touchHarm_boundBookStaff_harmsTheTargetedMob': 'ironsLoaded_staffRightClick_touchHarm_hurtsTheTarget',
    'ironsLoaded_touchHarm_exportedScroll_harmsTheTargetedMob': 'ironsLoaded_exportedScroll_touchHarm_hurtsTheLivingTarget',
    'ironsLoaded_touchLightningBolt_strikesTheBlockTouchHit': 'ironsLoaded_touchLightningBolt_strikesTheTouchedPoint',
    'ironsLoaded_touchMiss_boundBookHotkey_startsNoCooldown': 'ironsLoaded_wheelTouchMiss_startsNoProxyCooldown',
    'ironsLoaded_touchSlow_slowsTheMobItWasAimedAt': 'ironsLoaded_touchSlow_slowsTheTouchedEntity',
    'ironsLoaded_touchSummonVex_summonsAtTheTargetOwnedByTheCaster': 'ironsLoaded_touchSummonVex_summonsAtTheTarget',
    'ironsLoaded_training_creditsTheRootCastOnce': 'ironsLoaded_glyphTrainsOnceAndFiresEachNativeEventOnce',
    'ironsLoaded_twoViewersShareOneJobAndRequestsAreGuarded': 'ironsLoaded_press_twoViewersOneLockedJob',
    'ironsLoaded_writeLoadedSpellInventory': 'ironsLoaded_inventoryDumpAndCatalogCoverage',
    'offhandOrDeadSender_isRefused': 'deadSender_isRefused',
    'pressMenu_scrollLimitDetachedEntityAndClientSlotsMatch': 'clientMenuWithoutBlockEntityMatchesServerSlotCount',
    'projectileHarm_genericCarrier_launchesItsProjectile': 'control_projectileHarm_stillLaunchesAProjectile',
    'registration_everyCatalogGlyphIsAnArsPartWithAnItem': 'everyCatalogVariantIsARegisteredArsPartAndItem',
    'selfHeal_genericCarrier_healsTheCaster': 'control_selfHeal_stillResolvesOnTheCaster',
    'serialization_importedPartSurvivesASpellRoundTrip': 'spellCodecRoundTripKeepsTheImportedPart',
    'staleCarrierFingerprint_isRefused': 'staleFingerprint_isRefused',
    'teardown_preservesNameEnchantmentsAndThirdPartyNbt': 'teardown_preservesNameEnchantmentsAndThirdPartyData',
    'teardown_refusesFutureSchemaAndUndecodableWithoutMutation': 'teardown_andBindRefuseFutureSchemaWithoutMutation',
    'touchBreak_genericCarrier_breaksTheTargetedBlock': 'genericCarrier_touchBreak_breaksTheBlockInFront',
    'touchBreak_nativeArsBook_breaksTheTargetedBlock': 'control_nativeArsSpellbook_touchBreak_breaksTheBlock',
    'touchHarm_genericCarrier_harmsTheTargetedMob': 'genericCarrier_touchHarm_hurtsTheLivingTarget',
    'touchMiss_genericCarrier_spendsAndTrainsNothing': 'touchMiss_isRefusedWithoutCastOrPayment',
    'touchOutOfReach_genericCarrier_isAMiss': 'touchOutOfReach_doesNotBreakTheBlock',
    'touchSensitiveFreeze_genericCarrier_freezesTheWaterItWasAimedAt': 'touchSensitive_resolvesInAir_whereAPlainTouchIsRefused',
}
# Forge-only config that is not an unavailable integration: none.
NEO_ONLY_CONFIG = set()

# GameTests that exist on one loader only. Each maps to the other loader's equivalent test (or
# reason) so a new one-sided test fails the check until it is ported or classified.
FORGE_ONLY_GAMETESTS = {
    'covenantLoaded_hotfixRingPaymentOwnership': 'Covenant of the Seven has no 1.21.1 build',
    'tooManyGlyphs_everyGlyphResolvesWithoutThrowing': 'Too Many Glyphs has no 1.21.1 build',
    'tooManyGlyphs_glyphsRoundTrip': 'Too Many Glyphs has no 1.21.1 build',
    'mixedAddonRecipe_survivesSerialization': 'mixes Too Many Glyphs, which has no 1.21.1 build',
    # 3.4.7 Hazen 'n Stuff (Forge 1.1.2, equipment only)
    'hnsWateredDown_registersEquipmentButNoSpellsSchoolsOrCatalog': "Hazen 'n Stuff Watered Down Edition (1.1.2) is the Forge-only equipment build; the 1.21.1 build has spells, schools and Ars compat and is covered by the hnsLoaded_* tests",
    'hnsWateredDown_schoolArmourAndStavesRaiseOnlyTheirSchool': "Hazen 'n Stuff Watered Down Edition (1.1.2) is the Forge-only equipment build; the 1.21.1 build has spells, schools and Ars compat and is covered by the hnsLoaded_* tests",
    'hnsWateredDown_armourIronsManaCountsOnceInTheSharedPool': "Hazen 'n Stuff Watered Down Edition (1.1.2) is the Forge-only equipment build; the 1.21.1 build has spells, schools and Ars compat and is covered by the hnsLoaded_* tests",
    'hnsWateredDown_fireArmourScalesAnImportedFireGlyph': "Hazen 'n Stuff Watered Down Edition (1.1.2) is the Forge-only equipment build; the 1.21.1 build has spells, schools and Ars compat and is covered by the hnsLoaded_* tests",
    'snapshotRemovesMissingAndDisabledSchools': 'Forge capability; NeoForge covers it in the AffinitySnapshotTest unit test',
    'ironsLoaded_tenCostReadsChangeNoBalance': 'tests the Forge-only quoteArsCostForEvent helper; arsNative_successAndLateVetoHaveExactPoolDeltas covers the live path on both',
    'ironsLoaded_undecodableContainer_isPreservedNotOverwritten': 'Forge NBT container preservation (ANS-02); components cannot hold a raw corrupt NBT container',
    'ironsLoaded_delayedHitIsScaledByItsOwnCasterSchool': 'NeoForge: ironsLoaded_interleavedSchools_doNotContaminateEachOther (also run on Forge)',
    'ironsLoaded_unclassifiedDamageIsNeverScaled': 'NeoForge: ironsLoaded_environmentalDamage_isNeverTouched (also run on Forge)',
    'ironsLoaded_nativeScroll_isAllowedThroughGuard': 'NeoForge: plainItem_isAllowedThroughTheInscriptionGuard',
    'ironsLoaded_nativeScroll_isNotAGhost': 'NeoForge: ironsLoaded_plainItems_areNotProxyOnlyStacks',
    'ironsLoaded_realBookWithBoundEntry_isNotAGhost': 'NeoForge: ironsLoaded_aBoundBook_isNotAProxyOnlyStack',
    'ironsLoaded_unbind_removesNativeProxySlotAndSidecar': 'NeoForge: bindThenUnbind_leavesNoTrace',
    'ironsLoaded_exportBindCoexist_roundTrip': 'Forge NBT: sidecar beside the ISB_Spells container; NeoForge keeps them in separate components (bindRoutes_produceIdenticalBookComponents)',
    'ironsLoaded_legacyContainerlessCarrier_isRejectedNotCrashed': 'pre-3.0 Forge NBT carriers; no such item ever existed on NeoForge',
    'ironsLoaded_reconciler_repairsLegacyCarrierContainer': 'pre-3.0 Forge NBT carriers; no such item ever existed on NeoForge',
    'scaffoldIsWired': 'Forge GameTest harness smoke check; the NeoForge harness is proven by every other test',
    # 3.4.1
    'ironsLoaded_payment_discountSettlesExactlyButCannotRescueAdmission': 'NeoForge: ironsLoaded_nativeCostHookAppliesToTheGlyphLegOnce (the cast-event price is the one charged)',
    'ironsLoaded_press_customCatalystTagIsAdmittedByClickShiftAndHoppers': 'a Forge defect (its catalyst slot admitted only the default tag); the NeoForge slot already filters on every configured tag, and the shared fixture custom_catalyst_tag_joins_the_union covers the union on both',
    'ironsLoaded_press_unrelatedReloadRevalidatesOnceAndKeepsTheJob': 'Forge revalidates a running job once per behaviour generation; NeoForge re-checks the terms when the job completes (ironsLoaded_press_recipeChangeCancelsTheJob)',
    'ironsLoaded_press_restoredJobWaitsForIronsConfigurationThenCompletes': 'NeoForge: ironsLoaded_press_waitsForIronsConfigInsteadOfCancelling',
    'ironsLoaded_press_refillThenCancelReturnsTheReservationInFull': 'NeoForge: ironsLoaded_press_cancelReturnsEverything',
    'ironsLoaded_sessions_instantCastsReturnToBaselineAtOnce': "Forge's session indexes (owner, carriers, delays); NeoForge's token sessions: ironsLoaded_expiredSession_closesAndReturnsItsHold",
    # 3.4.1 review (2026-11-09)
    'covenantLoaded_route_cursedRingChargedGlyphPaysLpOnce': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_cursedRingImportedGlyphPaysLpLikeANativeCast': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_cursedRingInsufficientLpRefusesAndTakesNothing': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_nativeFallbackPaysManaWhenLpIsShort': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_virtueRingImportedGlyphPaysCovenantAuraNotMana': 'Covenant of the Seven has no 1.21.1 build',
    'ironsLoaded_charged_chargedTailStartsItsOwnChild': "Forge runs a charged glyph as a child in Iron's own cast slot, so a charged tail waits for that slot; NeoForge's detached charges have no shared slot (ironsLoaded_followingArsEffectRunsOnceAfterTheCharge)",
    'ironsLoaded_charged_lastInRecipeReturnsToBaselineImmediately': "a Forge defect (review CAST-02: a completed last child skipped its session close); NeoForge's sessions close with their continuation (the ironsLoaded_lifetime_* tests check the session baseline)",
    'ironsLoaded_charged_laterNativeCastOfTheSameSpellIsNotTheChild': "Forge's child shares Iron's cast slot with the player's native casts; NeoForge's detached slot never touches it (ironsLoaded_glyphDoesNotCancelAnUnrelatedNativeCast)",
    'ironsLoaded_charged_queuedTailNeverRunsAfterDeath': 'a Forge defect (review CAST-02: a queued resume could not be cancelled); NeoForge resumes through an Ars delay that re-authorizes before it runs (ironsLoaded_policy_chargeAboveALoweredMaximumRefusesAtCompletion, ironsLoaded_policy_deadEntityTargetRefusesAtCompletion, ironsLoaded_cancel_logoutAfterAPaidPulseKeepsTheCooldown)',
    'ironsLoaded_charged_queuedTailNeverRunsAfterDimensionChange': 'a Forge defect (review CAST-02: a queued resume could not be cancelled); NeoForge resumes through an Ars delay that re-authorizes before it runs (ironsLoaded_policy_chargeAboveALoweredMaximumRefusesAtCompletion, ironsLoaded_policy_deadEntityTargetRefusesAtCompletion, ironsLoaded_cancel_logoutAfterAPaidPulseKeepsTheCooldown)',
    'ironsLoaded_charged_queuedTailNeverRunsAfterLogout': 'a Forge defect (review CAST-02: a queued resume could not be cancelled); NeoForge resumes through an Ars delay that re-authorizes before it runs (ironsLoaded_policy_chargeAboveALoweredMaximumRefusesAtCompletion, ironsLoaded_policy_deadEntityTargetRefusesAtCompletion, ironsLoaded_cancel_logoutAfterAPaidPulseKeepsTheCooldown)',
    'ironsLoaded_charged_queuedTailNeverRunsWhenGlyphsAreDisabled': 'a Forge defect (review CAST-02: a queued resume could not be cancelled); NeoForge resumes through an Ars delay that re-authorizes before it runs (ironsLoaded_policy_chargeAboveALoweredMaximumRefusesAtCompletion, ironsLoaded_policy_deadEntityTargetRefusesAtCompletion, ironsLoaded_cancel_logoutAfterAPaidPulseKeepsTheCooldown)',
    'ironsLoaded_charged_queuedTailNeverRunsWhenTheTargetIsRemoved': 'a Forge defect (review CAST-02: a queued resume could not be cancelled); NeoForge resumes through an Ars delay that re-authorizes before it runs (ironsLoaded_policy_chargeAboveALoweredMaximumRefusesAtCompletion, ironsLoaded_policy_deadEntityTargetRefusesAtCompletion, ironsLoaded_cancel_logoutAfterAPaidPulseKeepsTheCooldown)',
    'ironsLoaded_charged_tailResumesAfterCompletion': 'NeoForge: ironsLoaded_followingArsEffectRunsOnceAfterTheCharge',
    'ironsLoaded_extract_nativeSpellsAreStillExtractedNatively': "Forge's table mixin replaces the native result only for an ANS entry; NeoForge's extraction guard is checked by plainItem_isAllowedThroughTheInscriptionGuard",
    'ironsLoaded_lifetime_creativeMagmaBombIsFreeForItsWholeLife': 'NeoForge: ironsLoaded_lifetime_creativeMagmaBombIsFree',
    'ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInArsPrimary': 'NeoForge: ironsLoaded_lifetime_magmaBombIsBilledOnceInArsPrimary',
    'ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInDisabled': 'NeoForge: ironsLoaded_lifetime_magmaBombIsBilledOnceInDisabled',
    'ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInHybrid': 'NeoForge: ironsLoaded_lifetime_magmaBombIsBilledOnceInHybrid',
    'ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInIssPrimary': 'NeoForge: ironsLoaded_lifetime_magmaBombIsBilledOnceInIssPrimary',
    'ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInSeparate': 'NeoForge: ironsLoaded_lifetime_magmaBombIsBilledOnceInSeparate',
    'ironsLoaded_policy_chargedReleaseAboveALoweredMaximumRefuses': 'NeoForge: ironsLoaded_policy_chargeAboveALoweredMaximumRefusesAtCompletion',
    'ironsLoaded_policy_deadTargetRefusesTheDelayedEffect': 'NeoForge: ironsLoaded_policy_deadEntityTargetRefusesAtCompletion',
    'ironsLoaded_policy_disablingGlyphsStopsACharge': 'NeoForge: ironsLoaded_cancel_disablingGlyphsAfterAPaidPulseKeepsTheCooldown',
    'ironsLoaded_settings_modeChangeMidChargeNeitherDoubleBillsNorLosesTheHold': 'NeoForge: ironsLoaded_settings_modeChangeMidChargeKeepsTheAdmittedPrice',
    # 2026-11-18 audit remediation
    'covenantLoaded_route_delayedVirtueGlyphKeptRingPaysAura': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_delayedVirtueGlyphRefusedAfterRingRemoved': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_delayedVirtueGlyphRefusedAfterAuraDisabled': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_delayedVirtueGlyphRefusedAfterCursedRingAdded': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_virtueEquippedAfterManaAdmissionIsRefusedNotFree': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_projectileVirtueGlyphRefusedAfterRingRemoved': 'Covenant of the Seven has no 1.21.1 build',
    'covenantLoaded_route_chargedVirtueGlyphRefusedWhenRingRemovedBeforeRelease': 'Covenant of the Seven has no 1.21.1 build',
    # 3.4.5 addon integrations (Forge-only dependency)
    'iasLoaded_survivalScrollPressLearnAndCastEffects': 'Illage and Spellage has no 1.21.1 build',
    # 3.4.0-3.5.0 Forge-side coverage aligned with NeoForge equivalents
    'exportedOrGenericBlockCast_reportsWhatItDid': 'Forge-specific Touch block-overload trace diagnostic check alongside resolverReturnHook_coversBothBlockOverloads',
    'ironsLoaded_augmentMatrix_levelAugmentsWithinRangeOnly': 'NeoForge covers level augments in ironsLoaded_amplifyAndDampenChangeTheEffectiveLevel (Forge allows liveMax - base; NeoForge caps +2)',
    'ironsLoaded_behaviourReloadInvalidatesOnlyAffectedJobs': 'NeoForge covers Press behaviour reload invalidation in ironsLoaded_press_recipeChangeCancelsTheJob',
    'ironsLoaded_bookExample_fireboltI_consumesExactlyItsCost': 'NeoForge covers exact Firebolt Press terms consumption in ironsLoaded_press_convertsTheExactSpellAndLevel',
    'ironsLoaded_cancelledCharge_refundsItsLegOnceAndDropsTheContinuation': 'Forge native-slot charge cancellation (NeoForge detached charge equivalent: ironsLoaded_chargeInterruptedByDamage_releasesItsReservation)',
    'ironsLoaded_casterOnlyGlyph_withTouch_isRefused': 'NeoForge covers form restriction refusal in compositionRefusesAFormThatCannotReachTheTarget',
    'ironsLoaded_catalogCoversEveryLoadedSpellAtEveryLevel': 'NeoForge covers full registry catalog coverage in ironsLoaded_inventoryDumpAndCatalogCoverage + BundledCatalogsTest',
    'ironsLoaded_enforcesIronsLearningAndUpstreamDisables': 'NeoForge covers Press learning/upstream gating in ironsLoaded_eldritchGlyph_requiresIronsLearningPerCaster + ironsLoaded_press_disablingCancelsSafely',
    'ironsLoaded_everyFamilyAtItsMinimumAndMaximumLevel': 'Forge 5-adapter min/max level cast sweep (NeoForge tests 8-adapter cast sweep across ImportedGlyphGameTests)',
    'ironsLoaded_hoppersStageInputsAndTakeOnlyTheGlyph': 'NeoForge covers Press hopper automation + shift-click slot rules in ironsLoaded_press_shiftClickMergeReplansTheOpenMenu + PressSlotBehaviorTest',
    'ironsLoaded_levelIsPreserved_atTierII': 'NeoForge covers tier/level preservation across Press conversions in ironsLoaded_press_convertsTheExactSpellAndLevel',
    'ironsLoaded_longFireball_holdsTheRecipeUntilItsNativeCastCompletes': 'Forge native-slot charged tail continuation (NeoForge detached continuation: ironsLoaded_followingArsEffectRunsOnceAfterTheCharge)',
    'ironsLoaded_menuCannotTouchLockedInputs': 'Forge explicit locked-slot menu interaction guard alongside ironsLoaded_twoViewersShareOneJobAndRequestsAreGuarded',
    'ironsLoaded_projectileChainLightning_strikesTheMobTheProjectileHit': 'NeoForge covers projectile imported-glyph targeting across ironsLoaded_touchFirebolt_hitsTheTouchedTarget & projectile tests',
    'ironsLoaded_projectileTeleport_sendsTheCasterWhereTheProjectileLanded': 'NeoForge covers teleport targeting in ironsLoaded_touchTeleport_movesOnlyTheCaster',
    'ironsLoaded_selfFirebolt_launchesAlongTheCastersAim': 'NeoForge covers aimed projectile launch & Self cast in ironsLoaded_touchFirebolt_hitsTheTouchedTarget + ironsLoaded_selfHeal_healsTheCaster',
    'ironsLoaded_sharedBook_unlearnedPlayerIsRefusedAndLearnsNothing': 'NeoForge covers per-caster learning enforcement in ironsLoaded_eldritchGlyph_requiresIronsLearningPerCaster',
    'ironsLoaded_survival_importedLegIsChargedOnce': 'NeoForge covers survival single-leg charge in ironsLoaded_exportedScrollCarryingAGlyph_runsOncePaysEachLegOnce + payment unit tests',
    'ironsLoaded_touchChainLightning_strikesTheMobItWasAimedAt': 'NeoForge covers aimed mob targeting in ironsLoaded_touchFirebolt_hitsTheTouchedTarget & ironsLoaded_touchSlow_slowsTheTouchedEntity',
    'ironsLoaded_touchRayOfSiphoning_channelsIntoTheMobThenResumes': 'NeoForge covers channeled continuation in ironsLoaded_selfConeOfCold_channelsAndPaysPerPulse',
    'press_storesAndReloadsItsContentsInEveryProfile': 'NeoForge covers Press absent/loaded persistence in ironsAbsent_pressAndGlyphsStayRegisteredAndDormant + ironsLoaded_press_resumesASavedJobOnce',
    'resolverReturnHook_coversBothBlockOverloads': 'Forge Touch overloads on BlockHitResult vs UseOnContext (NeoForge uses ArsCastDispatcher on UseOnContext)',
    'staleOrForgedHint_isNeverAuthority': 'NeoForge covers forged block/entity claims separately in forgedBlockClaim_cannotBreakAnUnseenBlock & forgedEntityClaim_cannotHitAnUnreachableEntity',
    'touchHit_genericCarrier_paysAndTrainsOnce': 'NeoForge covers paid/trained Touch cast via genericCarrier_touchHarm_hurtsTheLivingTarget & payment tests',
    'touchMiss_nativeArsBook_trainsNothing': 'NeoForge covers native book miss/refusal cleanly via control_nativeArsSpellbook_touchBreak_breaksTheBlock & touchMiss_isRefusedWithoutCastOrPayment',
    'vanillaUsePacketAfterRequest_doesNotCastAgain': 'NeoForge covers double-cast packet overlap in eventOverlap_blockClick_castsExactlyOnce_andSuppressesTheCarrierUseOn & eventOverlap_entityClick_castsExactlyOnce',
    'arsCurioSpellbook_actionPacketCastRoutesPaymentProgressionAndCasterTool': 'Forge 1.20.1 runtime verification against arscuriospellbook-1.1.0.jar CurioSpellbookActionPacket (no NeoForge 1.21.1 local jar in CI)',
}
NEO_ONLY_GAMETESTS = {
    'arsElemancy_everyGlyphResolvesWithoutThrowing': 'Ars Elemancy has no 1.20.1 build',
    'arsElemancy_profileIsComplete': 'Ars Elemancy has no 1.20.1 build',
    'arsElemancy_registersItems': 'Ars Elemancy has no 1.20.1 build',
    'affinityLoaded_manaTapRestoresTheRoutedPoolInEveryMode': 'Ars Affinity has no 1.20.1 build',
    # 3.4.5 addon integrations (NeoForge-only dependencies)
    'chronomancyLoaded_stasisToClockHandCombo': 'Chronomancy (1726665) has no 1.20.1 build',
    'chronomancyLoaded_overlappingFieldsProduceParadoxAndCleanse': 'Chronomancy (1726665) has no 1.20.1 build',
    'chronomancyLoaded_chronoDoubleReplaysCastWithoutFakePlayer': 'Chronomancy (1726665) has no 1.20.1 build',
    'chronomancyLoaded_worldStopRiftHeartFreezeAndCleanup': 'Chronomancy (1726665) has no 1.20.1 build',
    'dteLoaded_schoolsSilenceAcrossAllEntryPointsAndRestrictedRituals': 'Discerning The Eldritch has no 1.20.1 build',
    'dteLoaded_esotericEdgeReadsHeldWeaponAndExorcismPreservesInsanityRule': 'Discerning The Eldritch has no 1.20.1 build',
    # 3.4.7 Hazen 'n Stuff (NeoForge 1.4.0.14)
    'hnsLoaded_catalogCoversEveryRegisteredSpellAndLevel': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    'hnsLoaded_addonSchoolsResolveWithTheirOwnAttributes': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    'hnsLoaded_schoolArmourRaisesOnlyItsSchool': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    'hnsLoaded_armourArsManaCountsOnceInTheSharedPool': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    'hnsLoaded_radianceGlyphScalesWithRadiancePowerAndTrainsItsAffinity': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    'hnsLoaded_survivalScrollPressLearnCastAndUpstreamLearning': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    'hnsLoaded_aHazenSpellbookBindsAndCastsAnArsSpell': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    'hnsLoaded_amplifyAndDampenMoveAHazenGlyphAlongItsLevels': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    'hnsLoaded_heldWeaponLevelBonusFollowsIronsOwnLevelRule': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    'hnsRemoved_retainedIdentitiesStayRegisteredDormantAndDecodable': "Hazen 'n Stuff has no spells or schools on 1.20.1 (Watered Down Edition 1.1.2 registers equipment only)",
    # 3.4.1
    'ironsLoaded_channel_pulsesUseTheirEventLevel': "NeoForge's own pulse loop posts each pulse's cast event; a Forge channel pulses as Iron's native invocations in its own cast slot (ironsLoaded_lifetime_fireBreathPaysEachPulseAndNothingAfter)",
    'ironsLoaded_recast_isAdmittedWithoutItsOriginalPrice': 'a NeoForge defect; Forge admission has treated a held native recast as free since 3.4.0 (GlyphAdmission)',
    'affinityLoaded_nativeArsCastProgressesAffinity': 'Ars Affinity has no 1.20.1 build',
    'affinityLoaded_nativeIronsSpellAddsNoGlyphProgress': 'Ars Affinity has no 1.20.1 build',
    'affinityLoaded_proxyArsCastProgressesExactlyOnce': 'Ars Affinity has no 1.20.1 build',
    'affinityAndIronsLoaded_importedGlyphAddsNoAffinityProgressOfItsOwn': 'Ars Affinity has no 1.20.1 build',
    'plainItem_isAllowedThroughTheInscriptionGuard': 'Forge: ironsLoaded_nativeScroll_isAllowedThroughGuard',
    'ironsLoaded_plainItems_areNotProxyOnlyStacks': 'Forge: ironsLoaded_nativeScroll_isNotAGhost',
    'ironsLoaded_aBoundBook_isNotAProxyOnlyStack': 'Forge: ironsLoaded_realBookWithBoundEntry_isNotAGhost',
    'bindThenUnbind_leavesNoTrace': 'Forge: ironsLoaded_unbind_removesNativeProxySlotAndSidecar',
    # 3.4.1 review (2026-11-09)
    'ironsLoaded_budget_burstFanOutAdmitsOnePendingChargeInCreative': "a NeoForge defect (review CAST-05: pending charges took no emission permit); Forge runs one child per player in Iron's slot (child_busy)",
    'ironsLoaded_budget_burstFanOutAdmitsOnePendingChargeInSurvival': "a NeoForge defect (review CAST-05: pending charges took no emission permit); Forge runs one child per player in Iron's slot (child_busy)",
    'ironsLoaded_cancel_disablingGlyphsAfterAPaidPulseKeepsTheCooldown': "Forge: ironsLoaded_policy_disablingGlyphsStopsACharge; a cancelled Forge channel takes its cooldown from Iron's own cancellation",
    'ironsLoaded_cancel_logoutAfterAPaidPulseKeepsTheCooldown': "a NeoForge defect (review CAST-04: cancelling a channel suppressed its cooldown); a Forge channel is cancelled by Iron's own cast slot, which applies it (ironsLoaded_charged_queuedTailNeverRunsAfterLogout)",
    'ironsLoaded_failure_afterTheEffectBeganStaysPaidWithItsCooldown': "a NeoForge defect (review CAST-04: a post-effect exception was an unpaid refusal); Forge's one post-effect handler is exercised by ironsLoaded_failure_aLinkageErrorAfterTheEffectBeganIsContained",
    'ironsLoaded_failure_beforePaymentIsAnUnpaidRefusal': "the NeoForge half of review CAST-04's execution stages; Forge refuses before payment inside IronsGlyphInvoker.runInstant (ironsLoaded_shortage_refusesTheWholeCastAtomically, ironsLoaded_casterOnlyGlyph_withTouch_isRefused)",
    'ironsLoaded_failure_laterChannelPulseKeepsThePaidPulseAndTheCooldown': "NeoForge's own pulse loop; Forge's channel pulses are Iron's own native invocations (ironsLoaded_lifetime_fireBreathPaysEachPulseAndNothingAfter)",
    'ironsLoaded_lifetime_creativeMagmaBombIsFree': 'Forge: ironsLoaded_lifetime_creativeMagmaBombIsFreeForItsWholeLife',
    'ironsLoaded_lifetime_magmaBombIsBilledOnceInArsPrimary': 'Forge: ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInArsPrimary',
    'ironsLoaded_lifetime_magmaBombIsBilledOnceInDisabled': 'Forge: ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInDisabled',
    'ironsLoaded_lifetime_magmaBombIsBilledOnceInHybrid': 'Forge: ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInHybrid',
    'ironsLoaded_lifetime_magmaBombIsBilledOnceInIssPrimary': 'Forge: ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInIssPrimary',
    'ironsLoaded_lifetime_magmaBombIsBilledOnceInSeparate': 'Forge: ironsLoaded_lifetime_magmaBombSelfIsBilledOnceInSeparate',
    'ironsLoaded_policy_chargeAboveALoweredMaximumRefusesAtCompletion': 'Forge: ironsLoaded_policy_chargedReleaseAboveALoweredMaximumRefuses',
    'ironsLoaded_policy_deadEntityTargetRefusesAtCompletion': 'Forge: ironsLoaded_policy_deadTargetRefusesTheDelayedEffect',
    'ironsLoaded_policy_positionGlyphOutlivesTheEntityItHit': "NeoForge's position target kind; Forge's adapters have no separate place target",
    'ironsLoaded_settings_modeChangeMidChargeKeepsTheAdmittedPrice': 'Forge: ironsLoaded_settings_modeChangeMidChargeNeitherDoubleBillsNorLosesTheHold',
    # 3.4.0-3.5.0 NeoForge-specific scenarios mapped cleanly
    'compositionRefusesAFormThatCannotReachTheTarget': 'Forge covers form validation refusal in ironsLoaded_casterOnlyGlyph_withTouch_isRefused',
    'eventOverlap_blockClick_castsExactlyOnce_andSuppressesTheCarrierUseOn': 'NeoForge dual block-click suppression (Forge counterpart: vanillaUsePacketAfterRequest_doesNotCastAgain)',
    'eventOverlap_entityClick_castsExactlyOnce': 'NeoForge entity-click suppression (Forge counterpart: vanillaUsePacketAfterRequest_doesNotCastAgain)',
    'forgedBlockClaim_cannotBreakAnUnseenBlock': 'NeoForge CastTargetHint reconstruction check (Forge counterpart: staleOrForgedHint_isNeverAuthority)',
    'forgedEntityClaim_cannotHitAnUnreachableEntity': 'NeoForge CastTargetHint entity reach check (Forge counterpart: staleOrForgedHint_isNeverAuthority)',
    'freshIdSpam_isBoundedByTheBurst': 'NeoForge Touch request rate-limiter burst check (Forge shares PacketRequestRateLimiter unit-tested in Contract)',
    'genericCarrier_touchBreak_withoutHint_usesTheServerPick': 'NeoForge hintless Touch fallback check (Forge ArsCastDispatcher always resolves server pick directly)',
    'handMismatch_isRefused': 'NeoForge held-hand packet validation check (Forge counterpart: offhandOrDeadSender_isRefused)',
    'ironsAbsent_pressAndGlyphsStayRegisteredAndDormant': 'NeoForge absent-profile Press/glyph check (Forge covers in press_storesAndReloadsItsContentsInEveryProfile + dormancy_followsIronsPresence)',
    'ironsLoaded_accelerateAndDecelerateChangeTheChargeTime': 'NeoForge-only timing augment support on imported glyphs',
    'ironsLoaded_accelerateSpeedsAnImportedProjectile': 'NeoForge-only timing augment support on imported glyphs',
    'ironsLoaded_amplifyAndDampenChangeTheEffectiveLevel': 'NeoForge +2-capped Amplify + Dampen test (Forge counterpart: ironsLoaded_augmentMatrix_levelAugmentsWithinRangeOnly)',
    'ironsLoaded_bookTierGatesImportedGlyphs': 'NeoForge book-tier admission test (covered by GlyphAvailability & unit tests on Forge)',
    'ironsLoaded_boundBookWheelCarryingAGlyph_keepsTheParentCastIntact': 'NeoForge detached session isolation beside native wheel casts (Forge: ironsLoaded_nativeCastInProgress_isNeverCancelledByAnImportedGlyph)',
    'ironsLoaded_channelStopsOnTheLastAffordablePulse': 'NeoForge detached channel budget stop (Forge covers channel exhaustion in NativeCastPaymentGameTests)',
    'ironsLoaded_chargeInterruptedByDamage_releasesItsReservation': 'NeoForge detached charge cancel (Forge counterpart: ironsLoaded_cancelledCharge_refundsItsLegOnceAndDropsTheContinuation)',
    'ironsLoaded_curiosBook_touchBreak_breaksTheBlock': 'NeoForge Curios-equipped book Touch break (Forge covers Curios wheel casting in CrossCastGameTests)',
    'ironsLoaded_disablingGlyphsMakesThemDormantAndReenablingRestores': 'NeoForge runtime toggle test (Forge covers in Glyph341GameTests / dormancy_followsIronsPresence)',
    'ironsLoaded_expiredSession_closesAndReturnsItsHold': 'NeoForge token-session expiry check (Forge counterpart: ironsLoaded_sessions_instantCastsReturnToBaselineAtOnce)',
    'ironsLoaded_extendTimeAndDurationDownChangeTheChannel': 'NeoForge-only channel timing augment support',
    'ironsLoaded_followingArsEffectRunsOnceAfterTheCharge': 'NeoForge detached continuation (Forge counterpart: ironsLoaded_charged_tailResumesAfterCompletion)',
    'ironsLoaded_glyphBoundsRefuseWithoutCharging': 'NeoForge admission bounds check (covered by Forge Glyph341GameTests + admission tests)',
    'ironsLoaded_glyphDamageEqualsTheNativeCast': 'NeoForge damage parity check (Forge shares SpellPowerScaling contract + scaling tests)',
    'ironsLoaded_glyphIgnoresScrollFreeModeAndFollowsIronsCreativeRule': 'NeoForge scroll_cost_mode independence check (covered on Forge via GlyphAdmission / CrossCastPaymentTest)',
    'ironsLoaded_glyphLegsUseEqualPercentWithAsymmetricMaxima': 'NeoForge EQUAL_PERCENT asymmetric maxima check (shared StandardQuotePolicy on both; Forge unit-tested)',
    'ironsLoaded_nativeCostHookAppliesToTheGlyphLegOnce': 'Forge: ironsLoaded_payment_discountSettlesExactlyButCannotRescueAdmission',
    'ironsLoaded_nativePreCastVeto_refusesTheGlyphAndReleasesItsHold': 'NeoForge PreCast veto release check (Forge covers PreCast veto in PaymentLifecycle tests)',
    'ironsLoaded_nonPlayerCaster_isRefusedBeforeEffects': 'NeoForge fake-mob caster block (Forge covers fake-player guard in GlyphRuntime / CastPolicyGameTests)',
    'ironsLoaded_press_cancelReturnsEverything': 'Forge: ironsLoaded_press_refillThenCancelReturnsTheReservationInFull',
    'ironsLoaded_press_convertsTheExactSpellAndLevel': 'Forge counterpart: ironsLoaded_levelIsPreserved_atTierII + ironsLoaded_bookExample_fireboltI_consumesExactlyItsCost',
    'ironsLoaded_press_disablingCancelsSafely': 'Forge counterpart: ironsLoaded_enforcesIronsLearningAndUpstreamDisables',
    'ironsLoaded_press_recipeChangeCancelsTheJob': 'Forge: ironsLoaded_press_unrelatedReloadRevalidatesOnceAndKeepsTheJob',
    'ironsLoaded_press_replayedAndStaleRequestsDoNothing': 'NeoForge Press generation/replay guard (Forge covers via GlyphPressGameTests + B2 tests)',
    'ironsLoaded_press_shiftClickMergeReplansTheOpenMenu': 'NeoForge Press shift-click replan test (Forge counterpart: ironsLoaded_hoppersStageInputsAndTakeOnlyTheGlyph)',
    'ironsLoaded_press_waitsForIronsConfigInsteadOfCancelling': 'Forge: ironsLoaded_press_restoredJobWaitsForIronsConfigurationThenCompletes',
    'ironsLoaded_projectileImportedEffect_keepsItsSessionAfterItemSwitch': 'NeoForge item-switch session continuity check (detached sessions)',
    'ironsLoaded_projectileMiss_releasesTheGlyphHoldButKeepsTheArsLeg': 'NeoForge projectile miss refund check (Forge covers missed projectiles in ImportedGlyphGameTests)',
    'ironsLoaded_projectileSplit_paysEveryExecution': 'NeoForge Split emission billing test (Forge covers multi-emission billing in ImportedGlyphGameTests / unit tests)',
    'ironsLoaded_selfConeOfCold_channelsAndPaysPerPulse': 'NeoForge detached Cone of Cold channel test (Forge counterpart: ironsLoaded_touchRayOfSiphoning_channelsIntoTheMobThenResumes)',
    'ironsLoaded_selfHeal_healsTheCaster': 'NeoForge Self Heal check paired with Forge ironsLoaded_selfHeal_healsTheCasterAndStartsIronsCooldown',
    'ironsLoaded_touchTeleport_movesOnlyTheCaster': 'NeoForge Touch teleport check (Forge counterpart: ironsLoaded_projectileTeleport_sendsTheCasterWhereTheProjectileLanded)',
    'ironsLoaded_touchTouchDig_breaksTheTouchedBlock': 'NeoForge Touch Dig break check (Forge shares ironsLoaded_touchDigKeepsNativeBreakPermissionAndOwner)',
    'ironsLoaded_turretCaster_isRefusedBeforeEffects': 'NeoForge turret FakePlayer block check (Forge covers non-player caster block)',
    'ironsLoaded_unsupportedAugmentIsRefusedBeforeCost': 'NeoForge unsupported timing augment check',
    'legendaryLoaded_annihilationPressLearnAndCast': 'NeoForge live GameTest for Legendary Spellbooks (Forge covers legendary_spellbooks catalog in BundledCatalogsTest)',
    'legendaryLoaded_catalogVerdictAndSchoolsMatch': 'NeoForge live GameTest for Legendary Spellbooks (Forge covers legendary_spellbooks catalog in BundledCatalogsTest)',
    'offhandCarrier_neverSendsASecondCast': 'NeoForge offhand packet guard (Forge counterpart: offhandOrDeadSender_isRefused)',
    'press_sourceCapabilityReceivesButNeverProvides': 'NeoForge IBlockCapabilityProvider SOURCE_CAPABILITY on GlyphPressBlockEntity (Ars 1.20.1 relays bind only AbstractSourceMachine)',
    'touchObstructedEntity_isNotHurt': 'NeoForge CastTargetResolver line-of-sight wall obstruction guard (Forge uses Ars SpellUtil.rayTrace)',
    'unloadedTargetClaim_isNotTouched': 'NeoForge CastTargetResolver chunk-loaded guard for client claim reconstruction',
    'wrongDimensionClaim_isRefused': 'NeoForge CastTargetResolver cross-dimension CastTargetHint refusal',
}


RESOURCES = Path('src/main/resources')
FIXTURES = Path('src/test/resources/ans_shared_fixtures')
# Each shared fixture family and the unit-test class that runs it on each loader.
FIXTURE_RUNNERS = {'mappings': 'SharedMappingFixturesTest', 'catalogs': 'SharedCatalogFixturesTest', 'levels': 'SharedLevelFixturesTest',
                   'browser': 'BrowserModelTest'}
# Tool modules both checkouts ship unchanged.
SHARED_TOOLS = ('build_catalog_packages.py', 'contract_parity.py', 'glyph_catalog_pack.py', 'smoke_production.py',
                'test_addon_adapter.py', 'test_glyph_catalog_pack.py',
                'test_pack_presets.py', 'test_validate_glyph_mappings.py', 'test_verify_gametest_log.py',
                'test_verify_loader_parity.py', 'validate_glyph_mappings.py', 'verify_gametest_log.py', 'verify_icons.py',
                'verify_loader_parity.py', 'verify_release_artifact.py')
LEDGER = 'ars_n_spells/glyph_identity_ledger.txt'
# The bundled imported-glyph catalog of each loader (compared by the identities they publish).
CATALOGS = ('ars_n_spells/iron_glyph_catalog.json', 'ans_glyph_catalog/irons_spellbooks.json')
# Each loader's imported-glyph item ids (3.4.1 A: preserved, never renamed for parity).
GLYPH_MODELS = ('assets/ars_n_spells/models/item/iron/', 'assets/ars_n_spells/models/item/glyph_iron/')
GLYPH_NAME_KEY = 'ars_n_spells.glyph_name.'


def identities(catalog: Path) -> tuple:
    """The part ids a catalog publishes, its identity-relevant facts per spell, and its adapters."""
    root = json.loads(catalog.read_text(encoding='utf-8'))
    ids, facts, adapters = set(), {}, {}
    for spell in root['spells']:
        levels = spell['levels']
        namespace, path = spell['spell'].split(':', 1)
        for level in range(levels.get('min', 1), levels['registered_max'] + 1):
            ids.add(f'ars_n_spells:iron/{namespace}/{path}/level_{level}')
        facts[spell['spell']] = {'status': spell.get('status', 'supported'), 'levels': levels, 'school': spell['school'],
                                 'cast_type': spell['cast_type'], 'adapter_version': spell.get('adapter_version', 1)}
        adapters[spell['spell']] = spell['adapter']
    return ids, facts, adapters


def ledger(path: Path) -> list:
    return [line.strip() for line in path.read_text(encoding='utf-8').splitlines() if line.strip() and not line.startswith('#')]


def tree(root: Path) -> dict:
    return {p.relative_to(root).as_posix(): p.read_bytes() for p in sorted(root.rglob('*')) if p.is_file()} if root.is_dir() else {}


def behaviour(forge: Path, neo: Path) -> dict:
    """Shared behaviour that must agree exactly; see the module comment."""
    errors = []
    # The loader-specific editor adapters share one localization vocabulary with resource packs.
    browser_labels = []
    for checkout in (forge, neo):
        locale = json.loads((checkout / 'src/main/resources/assets/ars_n_spells/lang/en_us.json').read_text(encoding='utf-8'))
        browser_labels.append({key: value for key, value in locale.items() if key.startswith('ars_n_spells.browser.')})
    if not browser_labels[0] or browser_labels[0] != browser_labels[1]:
        errors.append('The shared glyph browser labels differ between loaders')
    fa, na = tree(forge / FIXTURES), tree(neo / FIXTURES)
    for name in sorted(fa.keys() | na.keys()):
        if name not in na: errors.append('Shared fixture missing on NeoForge: ' + name)
        elif name not in fa: errors.append('Shared fixture missing on Forge: ' + name)
        elif fa[name] != na[name]: errors.append('Shared fixture differs: ' + name)
    cases = 0
    for family, runner in FIXTURE_RUNNERS.items():
        index = forge / FIXTURES / family / 'index.json'
        if not index.is_file():
            errors.append(f'Shared fixture family {family} has no index'); continue
        names = json.loads(index.read_text(encoding='utf-8'))['cases']
        listed = {f'{family}/{case}.json' for case in names} | {f'{family}/index.json'}
        for name in sorted(listed - fa.keys()): errors.append('Shared fixture listed but missing: ' + name)
        for name in sorted(n for n in fa if n.startswith(family + '/') and n not in listed):
            errors.append('Shared fixture not in its index: ' + name)
        cases += len(names)
        for root, loader in ((forge, 'Forge'), (neo, 'NeoForge')):
            if not any(f'/ans_shared_fixtures/{family}/' in source.read_text(encoding='utf-8')
                       for source in (root / 'src/test/java').rglob(runner + '.java')):
                errors.append(f'{loader} has no {runner} running ans_shared_fixtures/{family}')
    for name in SHARED_TOOLS:
        a, b = forge / 'tools' / name, neo / 'tools' / name
        if not a.is_file() or not b.is_file(): errors.append('Shared tool missing: ' + name)
        elif a.read_bytes() != b.read_bytes(): errors.append('Shared tool differs: ' + name)
    fi, ff, fadapters = identities(forge / RESOURCES / CATALOGS[0])
    ni, nf, nadapters = identities(neo / RESOURCES / CATALOGS[1])
    if fi != ni:
        errors.append(f'Catalog identities differ: {len(fi - ni)} Forge-only, {len(ni - fi)} NeoForge-only, first {sorted(fi ^ ni)[0]}')
    for spell in sorted(ff.keys() & nf.keys()):
        if ff[spell] != nf[spell]: errors.append(f'Catalog facts differ for {spell}: {ff[spell]} / {nf[spell]}')
    fl, nl = ledger(forge / RESOURCES / LEDGER), ledger(neo / RESOURCES / LEDGER)
    if fl != nl: errors.append('Identity ledgers differ')
    for root, ids, loader in ((forge, fi, 'Forge'), (neo, ni, 'NeoForge')):
        lost = sorted(set(ledger(root / RESOURCES / LEDGER)) - ids)
        if lost: errors.append(f'{loader} catalog lost {len(lost)} published identities, first {lost[0]}')
    adapter_pairs = collections.Counter((fadapters[s], nadapters[s]) for s in fadapters.keys() & nadapters.keys())
    return {'browser_labels': len(browser_labels[0]), 'shared_fixture_cases': cases, 'shared_fixture_files': len(fa), 'shared_tools': len(SHARED_TOOLS),
            'catalog_identities': len(fi), 'ledger_identities': len(fl), 'identities': fi,
            'adapter_pairs': adapter_pairs, 'errors': errors}


def glyph_identity_exceptions(forge: Path, neo: Path, ids: set) -> tuple:
    """Pair each loader's imported-glyph models and names with the catalog identities: (exceptions, errors)."""
    expected = {i[len('ars_n_spells:iron/'):] for i in ids}
    errors, exceptions = [], []
    for root, prefix, loader in ((forge, GLYPH_MODELS[0], 'Forge'), (neo, GLYPH_MODELS[1], 'NeoForge')):
        models = {p.relative_to(root / RESOURCES / prefix).as_posix()[:-len('.json')]
                  for p in (root / RESOURCES / prefix).rglob('*.json')}
        if models != expected:
            errors.append(f'{loader} imported-glyph models do not pair with the identities: {len(models - expected)} extra, '
                          f'{len(expected - models)} missing')
        else:
            exceptions.append(f'Imported-glyph item models ({loader}, {prefix}): {len(models)}, one per identity')
    names = {k[len(GLYPH_NAME_KEY) + len('iron/'):] for k in json.loads(
        (neo / RESOURCES / 'assets/ars_n_spells/lang/en_us.json').read_text(encoding='utf-8')) if k.startswith(GLYPH_NAME_KEY)}
    if names != expected:
        errors.append(f'NeoForge glyph name keys do not pair with the identities: {len(names - expected)} extra, {len(expected - names)} missing')
    else:
        exceptions.append(f'Imported-glyph names: NeoForge names its {len(names)} glyph items through lang keys, Forge from the catalog')
    return exceptions, errors


def glyph_visual_scheme_exceptions(forge: Path, neo: Path) -> tuple[list[str], list[str]]:
    """Verify both glyph rendering pipelines and block atlas definitions explicitly."""
    errors, exceptions = [], []

    def check_asset_set(root: Path, rel_dir: str, expected_paths: set[str], label: str) -> None:
        base = root / RESOURCES / rel_dir
        actual = {p.relative_to(root / RESOURCES).as_posix() for p in base.rglob('*') if p.is_file()} if base.is_dir() else set()
        if actual != expected_paths:
            errors.append(
                f'{label} assets drifted: {len(expected_paths - actual)} missing ({sorted(expected_paths - actual)[:3]}), '
                f'{len(actual - expected_paths)} extra ({sorted(actual - expected_paths)[:3]})'
            )
        else:
            exceptions.append(f'{label}: verified {len(actual)} exact files')

    check_asset_set(forge, 'assets/ars_n_spells/textures/item/imported_glyph', FORGE_IMPORTED_GLYPH_TEXTURES,
                    'Forge imported_glyph item geometry textures')
    check_asset_set(neo, 'assets/ars_n_spells/models/item/glyph_iron_dormant', NEO_DORMANT_MODELS,
                    'NeoForge dormant glyph models')
    check_asset_set(neo, 'assets/ars_n_spells/textures/item/iron_glyph', NEO_IRON_GLYPH_TEXTURES,
                    'NeoForge dynamic iron_glyph frame/level textures')

    for root, expected_json, loader in (
        (forge, FORGE_EXPECTED_BLOCKS_ATLAS, 'Forge'),
        (neo, NEO_EXPECTED_BLOCKS_ATLAS, 'NeoForge'),
    ):
        atlas = root / RESOURCES / BLOCKS_ATLAS
        if not atlas.is_file():
            errors.append(f'{loader} missing atlas definition: {BLOCKS_ATLAS}')
        else:
            try:
                parsed = json.loads(atlas.read_text(encoding='utf-8'))
            except ValueError as err:
                errors.append(f'{loader} unreadable {BLOCKS_ATLAS}: {err}')
                continue
            if parsed != expected_json:
                errors.append(f'{loader} {BLOCKS_ATLAS} semantics drifted from verified sprite pipeline')
    if not any(BLOCKS_ATLAS in e for e in errors):
        exceptions.append(
            f'{BLOCKS_ATLAS}: Forge uses directory+filter stitching; NeoForge uses custom ars_n_spells:iron_glyph_icons SpriteSource'
        )
    return exceptions, errors


def check_translations(fl: dict, nl: dict) -> tuple[list[str], list[str]]:
    """Verify translation parity across loaders with explicit 1-to-1 alias, divergence, and one-sided checks."""
    errors, exceptions = [], []
    if len(set(TRANSLATION_ALIASES.values())) != len(TRANSLATION_ALIASES):
        errors.append('TRANSLATION_ALIASES must be a 1-to-1 bijection (duplicate NeoForge target)')
    for fk, nk in sorted(TRANSLATION_ALIASES.items()):
        if fk not in fl or nk not in nl or fk in nl or nk in fl:
            errors.append(f'Stale or invalid TRANSLATION_ALIASES entry: {fk} <-> {nk}')
        else:
            exceptions.append(f'Translation alias: {fk} <-> {nk}')
    for key, reason in sorted(REVIEWED_TRANSLATION_DIFFS.items()):
        if key not in fl or key not in nl or fl[key] == nl[key]:
            errors.append(f'Stale REVIEWED_TRANSLATION_DIFFS entry: {key}')
        else:
            exceptions.append(f'Reviewed translation diff {key}: {reason}')
    for key, reason in sorted(FORGE_ONLY_TRANSLATIONS.items()):
        if key not in fl or key in nl:
            errors.append(f'Stale FORGE_ONLY_TRANSLATIONS entry: {key}')
        else:
            exceptions.append(f'Forge-only translation {key}: {reason}')
    for key, reason in sorted(NEO_ONLY_TRANSLATIONS.items()):
        if key not in nl or key in fl:
            errors.append(f'Stale NEO_ONLY_TRANSLATIONS entry: {key}')
        else:
            exceptions.append(f'NeoForge-only translation {key}: {reason}')

    aliased_forge = set(TRANSLATION_ALIASES)
    aliased_neo = set(TRANSLATION_ALIASES.values())
    for key in sorted(fl):
        if key in nl or key.startswith((*OPTIONAL_LANG, GLYPH_NAME_KEY)) or key in OPTIONAL_LANG_KEYS:
            continue
        if key not in aliased_forge and key not in FORGE_ONLY_TRANSLATIONS:
            errors.append('Missing translation: ' + key)
    for key in sorted(nl):
        if key.startswith(GLYPH_NAME_KEY):
            continue
        if key not in fl:
            if key not in aliased_neo and key not in NEO_ONLY_TRANSLATIONS:
                errors.append('NeoForge-only translation: ' + key)
        elif fl[key] != nl[key] and key not in REVIEWED_TRANSLATION_DIFFS:
            errors.append('Translation text differs: ' + key)
    for key in sorted(fl):
        if key not in nl and (key.startswith(OPTIONAL_LANG) or key in OPTIONAL_LANG_KEYS):
            exceptions.append('Unavailable integration translation: ' + key)
    return exceptions, errors


def configs(root: Path) -> dict:
    source = (root / JAVA / 'config/AnsConfig.java').read_text()
    result = {}
    pattern = r'(\w+)\s*=\s*BUILDER[\s\S]*?\.(define(?:InRange|ListAllowEmpty|List)?)\(\s*"([^"\n]+)"\s*,'
    for match in re.finditer(pattern, source):
        pos = start = match.end()
        depth, quoted, escaped, args = 1, False, False, []
        while pos < len(source) and depth:
            ch = source[pos]
            if quoted:
                if escaped: escaped = False
                elif ch == '\\': escaped = True
                elif ch == '"': quoted = False
            elif ch == '"': quoted = True
            elif ch in '([{': depth += 1
            elif ch in ')]}':
                depth -= 1
                if not depth: args.append(source[start:pos].strip())
            elif ch == ',' and depth == 1:
                args.append(source[start:pos].strip()); start = pos + 1
            pos += 1
        section = []
        for token in re.finditer(r'BUILDER\.(push|pop)\((?:"([^"\n]+)")?\)', source[:match.start()]):
            if token[1] == 'push': section.append(token[2])
            elif section: section.pop()
        # NeoForge adds input validators to several String values; defaults and bounds agree.
        count = 3 if match[2] == 'defineInRange' else 1
        result[match[1]] = {'key': '.'.join(section + [match[3]]), 'values': [re.sub(r'\s+', '', x) for x in args[:count]]}
    if not result: raise ValueError('No configuration declarations found')
    return result


def resource_path(name: str) -> str:
    parts = name.split('/')
    if len(parts) >= 3 and parts[0] == 'data':
        parts[2] = {'advancements': 'advancement', 'recipes': 'recipe', 'loot_tables': 'loot_table'}.get(parts[2], parts[2])
        if parts[1] == 'forge': parts[1] = 'neoforge'
        if len(parts) >= 4 and parts[2] == 'tags':
            parts[3] = {'items': 'item', 'blocks': 'block'}.get(parts[3], parts[3])
    return '/'.join(parts)


def canonical(value):
    if isinstance(value, str):
        return {'forge:logs/archwood': 'c:logs/archwood', 'forge:mod_loaded': 'neoforge:mod_loaded', 'forge:loot_table_id': 'neoforge:loot_table_id'}.get(value, value)
    if isinstance(value, list): return [canonical(x) for x in value]
    if not isinstance(value, dict): return value
    if value.get('type') == 'forge:conditional':
        if len(value['recipes']) != 1: raise ValueError('Unexpected conditional recipe alternatives')
        row = value['recipes'][0]
        value = dict(row['recipe'], **{'neoforge:conditions': row['conditions']})
    result = {}
    for key, item in value.items():
        if key == 'output': key = 'result'
        if key == 'reagent' and isinstance(item, list) and len(item) == 1: item = item[0]
        if key in ('result', 'icon') and isinstance(item, dict):
            item = dict(item)
            if 'item' in item: item['id'] = item.pop('item')
            if key == 'result': item.setdefault('count', 1)
        result[key] = canonical(item)
    return result


def press_resource(name, value, *, neo):
    """Normalize reviewed recipe data and guide references while checking explicit input differences."""
    if name in SHARED_GUIDES:
        if neo:
            return json.loads(json.dumps(value).replace('"ars_n_spells:glyph_iron/', '"ars_n_spells:iron/'))
        return value
    if name in {PRESS_RECIPE, PRESS_ADVANCEMENT} and not neo and 'conditions' in value:
        value['neoforge:conditions'] = value.pop('conditions')
    if value.get('type') in {'minecraft:crafting_shaped', 'minecraft:crafting_shapeless'}:
        value.setdefault('category', 'misc')
    if name == PRESS_RECIPE:
        inputs = value.get('key', {})
        expected = ({'S': {'tag': 'c:gems/source'}, 'P': {'tag': 'c:planks/archwood'}} if neo else
                    {'S': {'item': 'ars_nouveau:source_gem'}, 'P': {'item': 'ars_nouveau:archwood_planks'}})
        for symbol, ingredient in expected.items():
            if inputs.get(symbol) == ingredient:
                inputs[symbol] = {'loader_press_input': symbol}
    if name == PRESS_ADVANCEMENT:
        criterion = value.get('criteria', {}).get('has_source_gem', {}).get('conditions', {})
        expected = [{'items': '#c:gems/source' if neo else ['ars_nouveau:source_gem']}]
        if criterion.get('items') == expected:
            criterion['items'] = [{'loader_press_input': 'S'}]
    if name == PLATE_ADVANCEMENT and neo and 'has_amethyst' in value['criteria']:
        value['criteria']['has_amethyst_shard'] = value['criteria'].pop('has_amethyst')
        value['requirements'] = [
            ['has_amethyst_shard' if criterion == 'has_amethyst' else criterion for criterion in group]
            for group in value['requirements']
        ]
    if name == 'assets/ars_n_spells/models/block/glyph_press_working.json' and neo:
        for element in value.get('elements', []):
            if 'neoforge_data' in element:
                element['forge_data'] = element.pop('neoforge_data')
    return value


def native_press_geometry(name):
    prefix = 'assets/ars_n_spells/'
    return name.startswith(prefix) and name[len(prefix):] in PRESS_GEOMETRY


def gametests(root: Path) -> set:
    names = set()
    for source in (root / JAVA / 'gametest').glob('*.java'):
        names.update(re.findall(r'@GameTest[^\n]*\n(?:\s*@[^\n]*\n)*\s*public\s+static\s+void\s+(\w+)',
                                source.read_text()))
    return names


def audit(forge: Path, neo: Path) -> dict:
    errors, exceptions = [], []
    shared = behaviour(forge, neo)
    identity_exceptions, identity_errors = glyph_identity_exceptions(forge, neo, shared['identities'])
    exceptions.extend(identity_exceptions)
    errors.extend(identity_errors)
    visual_exceptions, visual_errors = glyph_visual_scheme_exceptions(forge, neo)
    exceptions.extend(visual_exceptions)
    errors.extend(visual_errors)
    exceptions.append(f'Imported-glyph catalogs ({CATALOGS[0]}, {CATALOGS[1]}): compared by the {shared["catalog_identities"]} identities they publish')
    for (forge_adapter, neo_adapter), count in sorted(shared['adapter_pairs'].items()):
        if forge_adapter != neo_adapter:
            exceptions.append(f'Loader-native imported-glyph adapter: {count} spell(s) {forge_adapter} on Forge, {neo_adapter} on NeoForge')
    a, b = contract_parity.inventory(forge), contract_parity.inventory(neo)
    for name in sorted(a.keys() | b.keys()):
        if a.get(name) != b.get(name): errors.append('Contract mismatch: ' + name)
    fc, nc = configs(forge), configs(neo)
    for field, declaration in fc.items():
        if field in OPTIONAL_CONFIG:
            exceptions.append('Unavailable integration config: ' + field)
        elif field in {'CONFIG_SCHEMA_VERSION', 'CONVERSION_POLICY'}:
            if nc.get(field, {}).get('values') != declaration['values']: errors.append('Config default/bounds mismatch: ' + field)
            exceptions.append('Preserved existing NeoForge config category: ' + field)
        elif nc.get(field) != declaration: errors.append('Config mismatch: ' + field + ' ' + str((declaration, nc.get(field))))
    verified_visual_assets = FORGE_IMPORTED_GLYPH_TEXTURES | NEO_DORMANT_MODELS | NEO_IRON_GLYPH_TEXTURES | {BLOCKS_ATLAS}
    resources = 0
    for source in sorted((forge / 'src/main/resources').rglob('*')):
        if not source.is_file(): continue
        name = source.relative_to(forge / 'src/main/resources').as_posix()
        if name.startswith(GLYPH_MODELS[0]) or name == CATALOGS[0] or name in verified_visual_assets: continue
        if name in NATIVE_METADATA or name.startswith(OPTIONAL_TAGS):
            exceptions.append('Native metadata or unavailable integration: ' + name); continue
        if native_press_geometry(name):
            exceptions.append('Loader-native Press appearance: ' + name); continue
        target = neo / 'src/main/resources' / resource_path(name)
        if not target.is_file(): errors.append('Missing resource: ' + name); continue
        if name.endswith('/lang/en_us.json'):
            pass
        elif name.endswith('.json'):
            fv, nv = canonical(json.loads(source.read_text())), canonical(json.loads(target.read_text()))
            matched_path = resource_path(name)
            fv, nv = press_resource(matched_path, fv, neo=False), press_resource(matched_path, nv, neo=True)
            if matched_path in {PRESS_RECIPE, PRESS_ADVANCEMENT}:
                exceptions.append('NeoForge Press uses common ingredient tags: ' + matched_path)
            if name.endswith('blank_scroll_irons.json'):
                from collections import Counter
                def tables(value): return next(c for c in value['conditions'] if c['condition'] == 'minecraft:any_of')['terms']
                ft, nt = tables(fv), tables(nv)
                f_counts = Counter(t['loot_table_id'] for t in ft)
                n_counts = Counter(t['loot_table_id'] for t in nt)
                if f_counts != n_counts:
                    errors.append(f'Iron\'s chest loot table mismatch: forge-only={sorted(f_counts - n_counts)}, neo-only={sorted(n_counts - f_counts)}')
                for loader_label, counts in (('forge', f_counts), ('neoforge', n_counts)):
                    dups = sorted(k for k, v in counts.items() if v != 1)
                    if dups:
                        errors.append(f'Duplicate Iron\'s chest loot table entries on {loader_label}: {dups}')
                for required_id in ('irons_spellbooks:chests/catacombs/crypt_loot',
                                    'irons_spellbooks:chests/catacombs/dead_king_vault'):
                    if f_counts.get(required_id) != 1 or n_counts.get(required_id) != 1:
                        errors.append(f'Missing required cross-version Iron\'s chest loot table: {required_id}')
                ft.clear(); nt.clear()
            if fv != nv: errors.append('Resource semantics mismatch: ' + name)
        elif source.read_bytes() != target.read_bytes(): errors.append('Asset mismatch: ' + name)
        resources += 1
    for name in ('ArsNSpellsCommands.java', 'AuditDiagnosticsCommands.java'):
        def literals(root):
            text = (root / JAVA / 'commands' / name).read_text()
            return set(re.findall(r'(?:Commands\.)?literal\("([a-z_]+)"\)', text))
        missing = literals(forge) - literals(neo) - {'aura'}
        if missing: errors.append('Missing command literals: ' + ', '.join(sorted(missing)))
    # ---- NeoForge -> Forge direction ----
    for field in sorted(nc.keys() - fc.keys() - NEO_ONLY_CONFIG):
        errors.append('NeoForge-only config field: ' + field)
    forge_resources = {resource_path(p.relative_to(forge / 'src/main/resources').as_posix())
                       for p in (forge / 'src/main/resources').rglob('*') if p.is_file()}
    for target in sorted((neo / 'src/main/resources').rglob('*')):
        if not target.is_file(): continue
        name = target.relative_to(neo / 'src/main/resources').as_posix()
        if name in NEO_NATIVE_METADATA:
            exceptions.append('Native metadata: ' + name); continue
        if native_press_geometry(name):
            if name not in forge_resources:
                exceptions.append('Loader-native Press appearance: ' + name)
            continue
        if name in {'ars_n_spells.mixins.json.orig', 'ars_n_spells.compat.mixins.json.orig'}:
            exceptions.append('Excluded from release archives: ' + name); continue
        if name.startswith(GLYPH_MODELS[1]) or name == CATALOGS[1] or name in verified_visual_assets: continue
        if name not in forge_resources: errors.append('NeoForge-only resource: ' + name)
    fl = json.loads((forge / 'src/main/resources/assets/ars_n_spells/lang/en_us.json').read_text(encoding='utf-8'))
    nl = json.loads((neo / 'src/main/resources/assets/ars_n_spells/lang/en_us.json').read_text(encoding='utf-8'))
    lang_exceptions, lang_errors = check_translations(fl, nl)
    exceptions.extend(lang_exceptions)
    errors.extend(lang_errors)
    for name in ('ArsNSpellsCommands.java', 'AuditDiagnosticsCommands.java'):
        text = lambda root: (root / JAVA / 'commands' / name).read_text()
        extra = (set(re.findall(r'(?:Commands\.)?literal\("([a-z_]+)"\)', text(neo)))
                 - set(re.findall(r'(?:Commands\.)?literal\("([a-z_]+)"\)', text(forge))))
        if extra: errors.append('NeoForge-only command literals: ' + ', '.join(sorted(extra)))
    ft, nt = gametests(forge), gametests(neo)
    if len(set(SCENARIO_ALIASES.values())) != len(SCENARIO_ALIASES):
        errors.append('SCENARIO_ALIASES must be a 1-to-1 bijection (duplicate NeoForge target)')
    for fk, nk in sorted(SCENARIO_ALIASES.items()):
        if fk not in (ft - nt) or nk not in (nt - ft):
            errors.append(f'Stale SCENARIO_ALIASES entry: {fk} <-> {nk}')
    equivalent = 0
    for name in sorted(ft - nt):
        if SCENARIO_ALIASES.get(name) in nt - ft:
            exceptions.append('Equivalent scenario: ' + name + ' <-> ' + SCENARIO_ALIASES[name])
            equivalent += 1
        elif name in FORGE_ONLY_GAMETESTS: exceptions.append('Forge-only GameTest ' + name + ': ' + FORGE_ONLY_GAMETESTS[name])
        else: errors.append('Forge-only GameTest: ' + name)
    for name in sorted(nt - ft):
        if name in {alias for original, alias in SCENARIO_ALIASES.items() if original in ft - nt}: continue
        if name in NEO_ONLY_GAMETESTS: exceptions.append('NeoForge-only GameTest ' + name + ': ' + NEO_ONLY_GAMETESTS[name])
        else: errors.append('NeoForge-only GameTest: ' + name)
    for table, present in ((FORGE_ONLY_GAMETESTS, ft - nt), (NEO_ONLY_GAMETESTS, nt - ft)):
        for stale in sorted(table.keys() - present):
            errors.append('Stale GameTest exception (now on both loaders or gone): ' + stale)
    versions = []
    for root in (forge, neo):
        versions.append(re.search(r'^mod_version=(.*)$', (root / 'gradle.properties').read_text(), re.M)[1])
    if versions[0] != versions[1]: errors.append('Mod version mismatch')
    return {'mod_version': versions[1], 'shared_contract_files': len(a), 'shared_config_fields': len(fc.keys() - OPTIONAL_CONFIG),
            'resources_compared': resources, 'neo_extensions': sorted(nc.keys() - fc.keys()),
            'shared_gametests': len(ft & nt) + equivalent,
            'behaviour': summary(shared), 'exceptions': exceptions, 'errors': errors}


def summary(shared: dict) -> dict:
    return {k: v for k, v in shared.items() if k not in ('identities', 'adapter_pairs')}


def is_neoforge(root: Path) -> bool:
    return (root / 'src/main/resources/META-INF/neoforge.mods.toml').is_file()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    other = parser.add_mutually_exclusive_group(required=True)
    other.add_argument('--forge', type=Path, help='the Forge 1.20.1 checkout (run from the NeoForge one)')
    other.add_argument('--neoforge', type=Path, help='the NeoForge 1.21.1 checkout (run from the Forge one)')
    parser.add_argument('--report', type=Path)
    parser.add_argument('--section', choices=('all', 'behaviour'), default='all',
                        help='behaviour: only the shared behavioural fixtures, tools, catalog identities and ledger')
    args = parser.parse_args()
    # The same file ships in both checkouts; ROOT is whichever one it is run from.
    if args.forge is not None:
        forge, neo = args.forge.resolve(), ROOT
    else:
        forge, neo = ROOT, args.neoforge.resolve()
    if is_neoforge(forge) or not is_neoforge(neo):
        parser.error('expected one Forge checkout and one NeoForge checkout')
    if args.section == 'behaviour':
        report = summary(behaviour(forge, neo))
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            args.report.write_text(json.dumps(report, indent=2) + '\n')
        if report['errors']:
            print('\n'.join(report['errors']), file=sys.stderr); return 1
        print(f"PASS (behaviour): {report['shared_fixture_cases']} shared fixture cases in {report['shared_fixture_files']} identical files, "
              f"{report['shared_tools']} identical tool modules, {report['browser_labels']} browser labels, {report['catalog_identities']} catalog identities and "
              f"{report['ledger_identities']} ledger ids agree")
        return 0
    report = audit(forge, neo)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + '\n')
    behaviour_errors = report['behaviour']['errors']
    report['errors'] = behaviour_errors + report['errors']
    if args.report:
        args.report.write_text(json.dumps(report, indent=2) + '\n')
    if report['errors']:
        print('\n'.join(report['errors']), file=sys.stderr)
        print(f"FAIL: shared behaviour {'PASS' if not behaviour_errors else f'{len(behaviour_errors)} error(s)'}; "
              f"{len(report['exceptions'])} reviewed platform exceptions; {len(report['errors']) - len(behaviour_errors)} "
              "source-level differences", file=sys.stderr)
        return 1
    print(f"PASS: {report['shared_contract_files']} contract files, {report['shared_config_fields']} config fields, {report['resources_compared']} resources, {report['shared_gametests']} shared GameTests, both directions; native gameplay requires separate verification")
    return 0

if __name__ == '__main__': raise SystemExit(main())
