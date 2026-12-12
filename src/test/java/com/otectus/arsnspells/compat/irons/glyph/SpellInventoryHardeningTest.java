package com.otectus.arsnspells.compat.irons.glyph;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.catalog.SpellInventoryEntry;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link SpellInventoryReader} on NeoForge 1.21.1: verifies per-spell isolation,
 * {@code getRecastCount(max, null)} NPE protection, null/throwing {@code SchoolType}, out-of-range
 * rarities, schema invariants for {@code tools/glyph_catalog_pack.py}, and Iron's-absent safety.
 */
class SpellInventoryHardeningTest {

    @Test
    void ironsIsAbsentFromUnitTestClasspathAndReaderLoadsCleanly() {
        assertThrows(ClassNotFoundException.class,
            () -> Class.forName("io.redspace.ironsspellbooks.api.spells.AbstractSpell"));
        assertDoesNotThrow(() -> Class.forName(SpellInventoryReader.class.getName()));
        assertDoesNotThrow(() -> Class.forName(IronGlyphBridges.class.getName()));
    }

    @Test
    void healthyNoneAndProxySpellsProduceCleanJsonWithoutDiagnostics() {
        StubProbe none = new StubProbe("io.redspace.ironsspellbooks.spells.NoneSpell", "irons_spellbooks:none")
            .none(true).minLevel(1).maxLevel(1).school(null).castType("INSTANT").spellName("none");
        StubProbe firebolt = new StubProbe("io.redspace.ironsspellbooks.spells.fire.FireboltSpell", "irons_spellbooks:firebolt")
            .school("irons_spellbooks:fire").castType("INSTANT").minLevel(1).maxLevel(3)
            .rarities("COMMON", "COMMON", "UNCOMMON").manaCosts(10, 15, 20).castTimes(0, 0, 0)
            .cooldown(20).recastCount(0).requiresLearning(false).enabled(true).allowCrafting(true).allowLooting(true)
            .componentId("spell.irons_spellbooks.firebolt").translated("Firebolt").spellName("firebolt")
            .icon("irons_spellbooks:textures/gui/spell_icons/firebolt.png");
        StubProbe proxy = new StubProbe("com.otectus.arsnspells.spell.irons.ArsCrossProxySpell", "ars_n_spells:ars_cross_1")
            .school("irons_spellbooks:ender").castType("INSTANT").minLevel(1).maxLevel(1)
            .rarities("COMMON").componentId("spell.ars_n_spells.ars_cross_1").spellName("ars_cross_1")
            .icon("ars_n_spells:textures/gui/spell_icons/ars_cross_1.png");

        SpellInventoryEntry.Snapshot snapshot = SpellInventoryReader.readAll(List.of(firebolt, none, proxy));
        assertTrue(snapshot.warnings().isEmpty(), () -> "unexpected warnings: " + snapshot.warnings());
        assertTrue(snapshot.skipped().isEmpty(), () -> "unexpected skips: " + snapshot.skipped());
        assertEquals(List.of("ars_n_spells:ars_cross_1", "irons_spellbooks:firebolt", "irons_spellbooks:none"),
            snapshot.entries().stream().map(SpellInventoryEntry::spellId).toList());
        assertTrue(snapshot.entries().get(0).ansProxy());
        assertTrue(snapshot.entries().get(2).none());
        assertEquals("", snapshot.entries().get(2).icon());

        JsonObject root = serialize(snapshot);
        assertFalse(root.has("warnings"));
        assertFalse(root.has("skipped"));
        assertInventoryMatchesPackSchema(root);
    }

    @Test
    void recastCountWithNullEntityThrowsNpeAndFallsBackToZero() {
        StubProbe recastSpell = new StubProbe("com.addon.RecastNullEntitySpell", "addon:recast_boom")
            .school("irons_spellbooks:blood")
            .minLevel(1).maxLevel(3)
            .recastFailure(new NullPointerException("Cannot invoke LivingEntity.hasEffect(...) because entity is null"));

        SpellInventoryEntry.Snapshot snapshot = SpellInventoryReader.readAll(List.of(recastSpell));
        assertTrue(snapshot.skipped().isEmpty());
        assertEquals(1, snapshot.entries().size());
        assertEquals(0, snapshot.entries().get(0).recastCountAtMax());
        assertTrue(snapshot.warnings().stream().anyMatch(w -> w.contains("entity == null")),
            () -> "expected warning mentioning entity == null, got " + snapshot.warnings());
        assertInventoryMatchesPackSchema(serialize(snapshot));
    }

    @Test
    void nullSchoolBypassingRequiresLearningAndAllowLootingIsHardened() {
        StubProbe baseNullSchool = new StubProbe("com.addon.NullSchoolSpell", "addon:null_school")
            .school(null)
            .requiresLearningFailure(new NullPointerException("getSchoolType() is null"))
            .allowLootingFailure(new NullPointerException("getSchoolType() is null"))
            .minLevel(1).maxLevel(2).rarities("COMMON", "UNCOMMON");
        StubProbe overrideLearn = new StubProbe("com.addon.OverrideLearnSpell", "addon:override_learn")
            .schoolFailure(new NullPointerException("school missing"))
            .requiresLearning(true)
            .allowLooting(true)
            .minLevel(1).maxLevel(1).rarities("RARE");

        SpellInventoryEntry.Snapshot snapshot = SpellInventoryReader.readAll(List.of(baseNullSchool, overrideLearn));
        assertTrue(snapshot.skipped().isEmpty());
        assertEquals(2, snapshot.entries().size());
        assertEquals("irons_spellbooks:evocation", snapshot.entries().get(0).school());
        assertFalse(snapshot.entries().get(0).requiresLearning());
        assertFalse(snapshot.entries().get(0).allowLooting());
        assertEquals("irons_spellbooks:evocation", snapshot.entries().get(1).school());
        assertTrue(snapshot.entries().get(1).requiresLearning());
        assertTrue(snapshot.entries().get(1).allowLooting());
        assertInventoryMatchesPackSchema(serialize(snapshot));
    }

    @Test
    void throwingAndInvalidRaritiesCostsCastTimesComponentIdAndBooleansFallbackCleanly() {
        StubProbe hostile = new StubProbe("com.addon.HostileSpell", "addon:hostile_spell")
            .school("addon:storm")
            .minLevel(1).maxLevel(4)
            .rarityOverride(1, new IllegalArgumentException("fromIndex > toIndex"))
            .rarityOverride(2, new IndexOutOfBoundsException("Index 9 out of bounds"))
            .rarityValue(3, null)
            .rarityValue(4, "MYTHIC")
            .manaCostFailure(2, new ArithmeticException("/ by zero"))
            .castTimeFailure(3, new IllegalStateException("broken cast time"))
            .cooldownFailure(new RuntimeException("broken cooldown"))
            .enabledFailure(new LinkageError("broken config"))
            .allowCraftingFailure(new NullPointerException("null"))
            .componentIdFailure(new NullPointerException("null component id"))
            .spellName("hostile_storm")
            .castType(null)
            .icon(null);

        SpellInventoryEntry.Snapshot snapshot = SpellInventoryReader.readAll(List.of(hostile));
        assertTrue(snapshot.skipped().isEmpty());
        assertEquals(1, snapshot.entries().size());
        SpellInventoryEntry entry = snapshot.entries().get(0);
        assertEquals(4, entry.rarityByLevel().size());
        for (String r : entry.rarityByLevel()) {
            assertTrue(SpellInventoryReader.VALID_RARITIES.contains(r));
        }
        assertEquals(List.of(10, 0, 10, 10), entry.manaCostByLevel());
        assertEquals(List.of(0, 0, 0, 0), entry.castTimeByLevel());
        assertEquals(0, entry.cooldownTicks());
        assertFalse(entry.enabled());
        assertFalse(entry.allowCrafting());
        assertEquals("INSTANT", entry.castType());
        assertEquals("Hostile Storm", entry.displayName());
        assertEquals("", entry.icon());
        assertInventoryMatchesPackSchema(serialize(snapshot));
    }

    @Test
    void zeroNegativeAndExtremeLevelsAndUnrecoverableSpellsAreHandledSafely() {
        StubProbe zeroMax = new StubProbe("com.addon.ZeroMax", "addon:zero_max")
            .school("irons_spellbooks:ice").minLevel(1).maxLevel(0)
            .rarityOverride(1, new IllegalArgumentException("must not query level 1 when max_level <= 0"))
            .manaCostFailure(1, new IllegalArgumentException("must not query manaCost when max_level <= 0"));
        StubProbe huge = new StubProbe("com.addon.Huge", "addon:huge")
            .school("irons_spellbooks:ender").minLevel(1).maxLevel(150);
        StubProbe unrecoverable = new StubProbe("com.addon.Unrecoverable", null).registryKey(null);
        StubProbe linkageBomb = new StubProbe("com.addon.Bomb", "addon:bomb")
            .registryKey("addon:bomb").isNoneFailure(new LinkageError("classload failure"));
        StubProbe recovered = new StubProbe("com.addon.Recovered", null)
            .registryKey("addon:recovered")
            .spellIdFailure(new NullPointerException("missing id"))
            .school("irons_spellbooks:holy");

        SpellInventoryEntry.Snapshot snapshot = SpellInventoryReader.readAll(
            List.of(unrecoverable, linkageBomb, zeroMax, huge, recovered));
        assertEquals(List.of("addon:bomb", "addon:huge", "addon:recovered", "addon:zero_max"),
            snapshot.entries().stream().map(SpellInventoryEntry::spellId).toList());
        assertEquals(1, snapshot.skipped().size());
        assertEquals(99, snapshot.entries().get(1).maxLevel());
        assertEquals(99, snapshot.entries().get(1).rarityByLevel().size());
        assertEquals(1, snapshot.entries().get(3).minLevel());
        assertEquals(1, snapshot.entries().get(3).maxLevel());
        assertEquals(List.of("COMMON"), snapshot.entries().get(3).rarityByLevel());
        assertTrue(snapshot.warnings().stream().anyMatch(w -> w.contains("addon:bomb")),
            () -> "expected linkage warning for addon:bomb, got " + snapshot.warnings());
        assertInventoryMatchesPackSchema(serialize(snapshot));
    }

    private static JsonObject serialize(SpellInventoryEntry.Snapshot snapshot) {
        JsonArray spells = new JsonArray();
        snapshot.entries().forEach(e -> spells.add(e.toJson()));
        JsonObject root = new JsonObject();
        root.addProperty("mod_id", "irons_spellbooks");
        root.addProperty("mod_version", "1.21.1-3.16.3");
        root.add("spells", spells);
        if (!snapshot.warnings().isEmpty()) {
            JsonArray w = new JsonArray();
            snapshot.warnings().forEach(w::add);
            root.add("warnings", w);
        }
        if (!snapshot.skipped().isEmpty()) {
            JsonArray s = new JsonArray();
            snapshot.skipped().forEach(s::add);
            root.add("skipped", s);
        }
        return JsonParser.parseString(root.toString()).getAsJsonObject();
    }

    private static void assertInventoryMatchesPackSchema(JsonObject root) {
        assertTrue(root.has("spells") && root.get("spells").isJsonArray());
        Set<String> seen = new HashSet<>();
        for (JsonElement element : root.getAsJsonArray("spells")) {
            JsonObject spell = element.getAsJsonObject();
            if ((spell.has("none") && spell.get("none").getAsBoolean())
                || (spell.has("ans_proxy") && spell.get("ans_proxy").getAsBoolean())) {
                continue;
            }
            String id = spell.get("spell").getAsString();
            assertTrue(SpellInventoryReader.isValidNamespacedId(id), "invalid spell id: " + id);
            assertTrue(seen.add(id), "duplicate spell: " + id);
            String school = spell.get("school").getAsString();
            assertTrue(SpellInventoryReader.isValidNamespacedId(school), "invalid school for " + id + ": " + school);
            assertTrue(SpellInventoryReader.VALID_CAST_TYPES.contains(spell.get("cast_type").getAsString()));
            int min = spell.get("min_level").getAsInt();
            int nativeMax = spell.get("max_level").getAsInt();
            assertTrue(min >= 1 && min <= SpellInventoryReader.MAX_LEVEL);
            assertTrue(nativeMax >= min);
            int high = Math.min(nativeMax, SpellInventoryReader.MAX_LEVEL);
            JsonArray rarities = spell.getAsJsonArray("rarity");
            assertTrue(rarities.size() >= high - min + 1);
            for (JsonElement r : rarities) {
                assertTrue(SpellInventoryReader.VALID_RARITIES.contains(r.getAsString()));
            }
            assertTrue(spell.get("requires_learning").isJsonPrimitive());
            assertTrue(spell.get("enabled").isJsonPrimitive());
            assertFalse(spell.get("name").getAsString().isEmpty());
            if (spell.has("icon")) {
                assertTrue(SpellInventoryReader.isValidNamespacedId(spell.get("icon").getAsString()));
            }
        }
    }

    private static final class StubProbe implements SpellInventoryReader.SpellProbe {
        private final String className;
        private final String spellId;
        private String registryKey;
        private RuntimeException spellIdFailure;
        private boolean none;
        private LinkageError linkageFailure;
        private String school = "irons_spellbooks:fire";
        private RuntimeException schoolFailure;
        private String castType = "INSTANT";
        private int minLevel = 1;
        private int maxLevel = 1;
        private final Map<Integer, String> rarityValues = new HashMap<>();
        private final Map<Integer, RuntimeException> rarityFailures = new HashMap<>();
        private final Map<Integer, Integer> manaCostValues = new HashMap<>();
        private final Map<Integer, RuntimeException> manaCostFailures = new HashMap<>();
        private final Map<Integer, Integer> castTimeValues = new HashMap<>();
        private final Map<Integer, RuntimeException> castTimeFailures = new HashMap<>();
        private int cooldown;
        private RuntimeException cooldownFailure;
        private int recastCount;
        private RuntimeException recastFailure;
        private boolean requiresLearning;
        private RuntimeException requiresLearningFailure;
        private boolean enabled = true;
        private LinkageError enabledFailure;
        private boolean allowCrafting = true;
        private RuntimeException allowCraftingFailure;
        private boolean allowLooting = true;
        private RuntimeException allowLootingFailure;
        private String componentId;
        private RuntimeException componentIdFailure;
        private String translated;
        private String spellName = "test_spell";
        private String icon = "addon:textures/gui/spell_icons/test.png";

        StubProbe(String className, String spellId) {
            this.className = className;
            this.spellId = spellId;
            this.registryKey = spellId;
        }

        StubProbe registryKey(String value) { this.registryKey = value; return this; }
        StubProbe spellIdFailure(RuntimeException ex) { this.spellIdFailure = ex; return this; }
        StubProbe none(boolean value) { this.none = value; return this; }
        StubProbe isNoneFailure(LinkageError ex) { this.linkageFailure = ex; return this; }
        StubProbe school(String value) { this.school = value; return this; }
        StubProbe schoolFailure(RuntimeException ex) { this.schoolFailure = ex; return this; }
        StubProbe castType(String value) { this.castType = value; return this; }
        StubProbe minLevel(int value) { this.minLevel = value; return this; }
        StubProbe maxLevel(int value) { this.maxLevel = value; return this; }
        StubProbe rarities(String... values) {
            for (int i = 0; i < values.length; i++) rarityValues.put(minLevel + i, values[i]);
            return this;
        }
        StubProbe rarityValue(int level, String value) { rarityValues.put(level, value); return this; }
        StubProbe rarityOverride(int level, RuntimeException ex) { rarityFailures.put(level, ex); return this; }
        StubProbe manaCosts(int... values) {
            for (int i = 0; i < values.length; i++) manaCostValues.put(minLevel + i, values[i]);
            return this;
        }
        StubProbe manaCostFailure(int level, RuntimeException ex) { manaCostFailures.put(level, ex); return this; }
        StubProbe castTimes(int... values) {
            for (int i = 0; i < values.length; i++) castTimeValues.put(minLevel + i, values[i]);
            return this;
        }
        StubProbe castTimeFailure(int level, RuntimeException ex) { castTimeFailures.put(level, ex); return this; }
        StubProbe cooldown(int value) { this.cooldown = value; return this; }
        StubProbe cooldownFailure(RuntimeException ex) { this.cooldownFailure = ex; return this; }
        StubProbe recastCount(int value) { this.recastCount = value; return this; }
        StubProbe recastFailure(RuntimeException ex) { this.recastFailure = ex; return this; }
        StubProbe requiresLearning(boolean value) { this.requiresLearning = value; return this; }
        StubProbe requiresLearningFailure(RuntimeException ex) { this.requiresLearningFailure = ex; return this; }
        StubProbe enabled(boolean value) { this.enabled = value; return this; }
        StubProbe enabledFailure(LinkageError ex) { this.enabledFailure = ex; return this; }
        StubProbe allowCrafting(boolean value) { this.allowCrafting = value; return this; }
        StubProbe allowCraftingFailure(RuntimeException ex) { this.allowCraftingFailure = ex; return this; }
        StubProbe allowLooting(boolean value) { this.allowLooting = value; return this; }
        StubProbe allowLootingFailure(RuntimeException ex) { this.allowLootingFailure = ex; return this; }
        StubProbe componentId(String value) { this.componentId = value; return this; }
        StubProbe componentIdFailure(RuntimeException ex) { this.componentIdFailure = ex; return this; }
        StubProbe translated(String value) { this.translated = value; return this; }
        StubProbe spellName(String value) { this.spellName = value; return this; }
        StubProbe icon(String value) { this.icon = value; return this; }

        @Override public String spellClassName() { return className; }
        @Override public String registryKey() { return registryKey; }
        @Override public boolean isNone() {
            if (linkageFailure != null) throw linkageFailure;
            return none;
        }
        @Override public String spellId() {
            if (spellIdFailure != null) throw spellIdFailure;
            return spellId;
        }
        @Override public String schoolId() {
            if (schoolFailure != null) throw schoolFailure;
            return school;
        }
        @Override public String castTypeName() { return castType; }
        @Override public int minLevel() { return minLevel; }
        @Override public int maxLevel() { return maxLevel; }
        @Override public String rarityName(int level) {
            if (rarityFailures.containsKey(level)) throw rarityFailures.get(level);
            return rarityValues.getOrDefault(level, "COMMON");
        }
        @Override public int manaCost(int level) {
            if (manaCostFailures.containsKey(level)) throw manaCostFailures.get(level);
            return manaCostValues.getOrDefault(level, 10);
        }
        @Override public int castTime(int level) {
            if (castTimeFailures.containsKey(level)) throw castTimeFailures.get(level);
            return castTimeValues.getOrDefault(level, 0);
        }
        @Override public int spellCooldown() {
            if (cooldownFailure != null) throw cooldownFailure;
            return cooldown;
        }
        @Override public int recastCountAtMax(int maxLevel) {
            if (recastFailure != null) throw recastFailure;
            return recastCount;
        }
        @Override public boolean requiresLearning() {
            if (requiresLearningFailure != null) throw requiresLearningFailure;
            return requiresLearning;
        }
        @Override public boolean isEnabled() {
            if (enabledFailure != null) throw enabledFailure;
            return enabled;
        }
        @Override public boolean allowCrafting() {
            if (allowCraftingFailure != null) throw allowCraftingFailure;
            return allowCrafting;
        }
        @Override public boolean allowLooting() {
            if (allowLootingFailure != null) throw allowLootingFailure;
            return allowLooting;
        }
        @Override public String componentId() {
            if (componentIdFailure != null) throw componentIdFailure;
            return componentId;
        }
        @Override public String translate(String cid) { return translated != null ? translated : cid; }
        @Override public String spellName() { return spellName; }
        @Override public String iconResource() { return icon; }
    }
}
