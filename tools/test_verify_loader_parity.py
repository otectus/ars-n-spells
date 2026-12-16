import json
from pathlib import Path
import tempfile
import unittest
from verify_loader_parity import (
    BLOCKS_ATLAS,
    FORGE_EXPECTED_BLOCKS_ATLAS,
    FORGE_IMPORTED_GLYPH_TEXTURES,
    NEO_DORMANT_MODELS,
    NEO_EXPECTED_BLOCKS_ATLAS,
    NEO_IRON_GLYPH_TEXTURES,
    PRESS_RECIPE,
    canonical,
    check_translations,
    glyph_identity_exceptions,
    glyph_visual_scheme_exceptions,
    identities,
    ledger,
    press_resource,
    resource_path,
)


class LoaderParityNormalizationTest(unittest.TestCase):
    def test_registry_rename_preserves_nested_advancement_recipe_path(self):
        self.assertEqual('data/ars_n_spells/advancement/recipes/misc/spell_loom.json',
                         resource_path('data/ars_n_spells/advancements/recipes/misc/spell_loom.json'))

    def test_conditional_apparatus_forms_have_equal_semantics(self):
        forge = {'type': 'forge:conditional', 'recipes': [{
            'conditions': [{'type': 'forge:mod_loaded', 'modid': 'irons_spellbooks'}],
            'recipe': {'type': 'ars_nouveau:enchanting_apparatus', 'sourceCost': 1500,
                       'output': {'item': 'ars_n_spells:mana_infusion'},
                       'reagent': [{'item': 'ars_nouveau:blank_parchment'}]}}]}
        neo = {'type': 'ars_nouveau:enchanting_apparatus', 'sourceCost': 1500,
               'neoforge:conditions': [{'type': 'neoforge:mod_loaded', 'modid': 'irons_spellbooks'}],
               'result': {'id': 'ars_n_spells:mana_infusion', 'count': 1},
               'reagent': {'item': 'ars_nouveau:blank_parchment'}}
        self.assertEqual(canonical(forge), canonical(neo))
        neo['sourceCost'] = 1000
        self.assertNotEqual(canonical(forge), canonical(neo))
        neo['sourceCost'] = 1500
        neo['result']['count'] = 2
        self.assertNotEqual(canonical(forge), canonical(neo))

    def test_unknown_ids_and_existing_neoforge_ids_are_preserved(self):
        for value in ['neoforge:mod_loaded', 'neoforge:loot_table_id', 'other:forge:mod_loaded']:
            self.assertEqual(value, canonical(value))

    def test_multiple_recipe_alternatives_are_not_silently_dropped(self):
        with self.assertRaises(ValueError):
            canonical({'type': 'forge:conditional', 'recipes': [{}, {}]})

    def test_press_ingredient_exception_requires_the_reviewed_tag(self):
        def recipe(source, archwood):
            return {'type': 'minecraft:crafting_shaped', 'key': {'S': source, 'P': archwood}}

        forge = recipe({'item': 'ars_nouveau:source_gem'}, {'item': 'ars_nouveau:archwood_planks'})
        neo = recipe({'tag': 'c:gems/source'}, {'tag': 'c:planks/archwood'})
        invalid = recipe({'tag': 'other:source'}, {'tag': 'c:planks/archwood'})
        expected = press_resource(PRESS_RECIPE, forge, neo=False)
        self.assertEqual(expected, press_resource(PRESS_RECIPE, neo, neo=True))
        self.assertNotEqual(expected, press_resource(PRESS_RECIPE, invalid, neo=True))


class GlyphIdentityParityTest(unittest.TestCase):
    def write(self, path: Path, data) -> Path:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(data if isinstance(data, str) else json.dumps(data), encoding='utf-8')
        return path

    def test_a_catalog_publishes_every_level_up_to_its_registered_maximum(self):
        with tempfile.TemporaryDirectory() as tmp:
            catalog = self.write(Path(tmp) / 'c.json', {'schema_version': 2, 'spells': [
                {'spell': 'a:bolt', 'levels': {'min': 1, 'default_max': 2, 'registered_max': 3}, 'school': 'a:fire',
                 'cast_type': 'INSTANT', 'adapter': 'ars_n_spells:projectile', 'status': 'retired'}]})
            ids, facts, adapters = identities(catalog)
            self.assertEqual({f'ars_n_spells:iron/a/bolt/level_{n}' for n in (1, 2, 3)}, ids)
            self.assertEqual('retired', facts['a:bolt']['status'])
            self.assertEqual('ars_n_spells:projectile', adapters['a:bolt'])
            self.assertEqual(['x:y'], ledger(self.write(Path(tmp) / 'l.txt', '# comment\n\nx:y\n')))

    def test_each_item_id_scheme_must_pair_one_model_and_one_name_per_identity(self):
        with tempfile.TemporaryDirectory() as tmp:
            forge, neo = Path(tmp) / 'forge', Path(tmp) / 'neo'
            ids = {'ars_n_spells:iron/a/bolt/level_1', 'ars_n_spells:iron/a/bolt/level_2'}
            for level in (1, 2):
                self.write(forge / f'src/main/resources/assets/ars_n_spells/models/item/iron/a/bolt/level_{level}.json', {})
                self.write(neo / f'src/main/resources/assets/ars_n_spells/models/item/glyph_iron/a/bolt/level_{level}.json', {})
            lang = neo / 'src/main/resources/assets/ars_n_spells/lang/en_us.json'
            self.write(lang, {f'ars_n_spells.glyph_name.iron/a/bolt/level_{n}': 'Bolt' for n in (1, 2)})
            exceptions, errors = glyph_identity_exceptions(forge, neo, ids)
            self.assertEqual([], errors)
            self.assertEqual(3, len(exceptions))
            (forge / 'src/main/resources/assets/ars_n_spells/models/item/iron/a/bolt/level_2.json').unlink()
            self.write(lang, {'ars_n_spells.glyph_name.iron/a/bolt/level_1': 'Bolt'})
            exceptions, errors = glyph_identity_exceptions(forge, neo, ids)
            self.assertEqual(2, len(errors), errors)
            self.assertIn('1 missing', errors[0])

    def test_visual_scheme_and_block_atlas_checks_catch_missing_or_drifted_assets(self):
        with tempfile.TemporaryDirectory() as tmp:
            forge, neo = Path(tmp) / 'forge', Path(tmp) / 'neo'
            for rel in FORGE_IMPORTED_GLYPH_TEXTURES:
                self.write(forge / 'src/main/resources' / rel, 'png')
            for rel in NEO_DORMANT_MODELS | NEO_IRON_GLYPH_TEXTURES:
                self.write(neo / 'src/main/resources' / rel, '{}')
            self.write(forge / 'src/main/resources' / BLOCKS_ATLAS, FORGE_EXPECTED_BLOCKS_ATLAS)
            self.write(neo / 'src/main/resources' / BLOCKS_ATLAS, NEO_EXPECTED_BLOCKS_ATLAS)
            exceptions, errors = glyph_visual_scheme_exceptions(forge, neo)
            self.assertEqual([], errors, errors)
            self.assertEqual(4, len(exceptions))

            # Missing one level texture on Forge must fail closed.
            (forge / 'src/main/resources/assets/ars_n_spells/textures/item/imported_glyph/level_7.png').unlink()
            # Drifting blocks.json on NeoForge must fail closed.
            self.write(neo / 'src/main/resources' / BLOCKS_ATLAS, {'sources': []})
            _, bad_errors = glyph_visual_scheme_exceptions(forge, neo)
            self.assertEqual(2, len(bad_errors), bad_errors)

    def test_translation_parity_catches_unclassified_and_differing_keys(self):
        fl = {'shared.ok': 'Yes', 'shared.diff': 'A', 'f.only': 'F'}
        nl = {'shared.ok': 'Yes', 'shared.diff': 'B', 'n.only': 'N'}
        _, errors = check_translations(fl, nl)
        self.assertIn('Missing translation: f.only', errors)
        self.assertIn('NeoForge-only translation: n.only', errors)
        self.assertIn('Translation text differs: shared.diff', errors)


if __name__ == '__main__':
    unittest.main()
