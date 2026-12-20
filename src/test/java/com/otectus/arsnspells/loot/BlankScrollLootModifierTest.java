package com.otectus.arsnspells.loot;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.otectus.arsnspells.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * ANS-19 regression tests on NeoForge: blank_scroll_irons.json includes both crypt_loot and
 * dead_king_vault exactly once under the single 0.06 chance modifier, without duplicates, and
 * the Java roll gate respects deterministic RNG and absent-Iron's isolation.
 */
class BlankScrollLootModifierTest {

    @Test
    void ironsLootModifierContainsBothCatacombsTablesOnceWithSingleChance() throws IOException {
        String raw = Files.readString(TestPaths.of(
            "src/main/resources/data/ars_n_spells/loot_modifiers/blank_scroll_irons.json"));
        JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
        assertEquals("ars_n_spells:blank_scroll", root.get("type").getAsString());
        assertEquals(0.06f, root.get("chance").getAsFloat(), 1e-6f);
        assertEquals(1, root.get("count").getAsInt());

        JsonArray conditions = root.getAsJsonArray("conditions");
        assertEquals(1, conditions.size(), "Must retain a single any_of condition");
        JsonObject anyOf = conditions.get(0).getAsJsonObject();
        assertEquals("minecraft:any_of", anyOf.get("condition").getAsString());

        Map<String, Integer> counts = new HashMap<>();
        for (JsonElement elem : anyOf.getAsJsonArray("terms")) {
            JsonObject term = elem.getAsJsonObject();
            assertEquals("neoforge:loot_table_id", term.get("condition").getAsString());
            String id = term.get("loot_table_id").getAsString();
            counts.merge(id, 1, Integer::sum);
        }

        assertEquals(1, counts.getOrDefault("irons_spellbooks:chests/catacombs/crypt_loot", 0),
            "crypt_loot must appear exactly once");
        assertEquals(1, counts.getOrDefault("irons_spellbooks:chests/catacombs/dead_king_vault", 0),
            "dead_king_vault must appear exactly once");
        assertFalse(counts.containsKey("minecraft:chests/simple_dungeon"),
            "Non-matching vanilla chest must not be in Iron's modifier");
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            assertEquals(1, entry.getValue(), "Duplicate loot table entry: " + entry.getKey());
        }
        assertEquals(27, counts.size());
    }

    @Test
    void deterministicRollHonorsChanceAndSkipsRngWhenIronsAbsent() {
        assertTrue(BlankScrollLootModifier.shouldInject(true, 0.06f, () -> 0.0f));
        assertTrue(BlankScrollLootModifier.shouldInject(true, 0.06f, () -> 0.0599f));
        assertFalse(BlankScrollLootModifier.shouldInject(true, 0.06f, () -> 0.06f));
        assertFalse(BlankScrollLootModifier.shouldInject(true, 0.06f, () -> 0.50f));
        assertFalse(BlankScrollLootModifier.shouldInject(false, 0.06f, () -> {
            fail("RNG must never be consumed when Iron's Spellbooks is absent");
            return 0.0f;
        }));
    }
}
