package com.otectus.arsnspells.compat.irons.glyph;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link SpellInventoryReader} on Forge 1.20.1: verifies per-spell isolation,
 * null/exception fallbacks, schema invariants for {@code tools/glyph_catalog_pack.py}, and
 * Iron's-absent classloading safety.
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
            .none(true).minLevel(1).maxLevel(1).minRarity(0)
            .school(null).castType("INSTANT").icon("irons_spellbooks:textures/gui/spell_icons/none.png");
        StubProbe firebolt = new StubProbe("io.redspace.ironsspellbooks.spells.fire.FireboltSpell", "irons_spellbooks:firebolt")
            .school("irons_spellbooks:fire").castType("INSTANT").minLevel(1).maxLevel(3).minRarity(0)
            .rarities("COMMON", "COMMON", "UNCOMMON").requiresLearning(false).enabled(true)
            .icon("irons_spellbooks:textures/gui/spell_icons/firebolt.png");
        StubProbe proxy = new StubProbe("com.otectus.arsnspells.spell.irons.ArsCrossProxySpell", "ars_n_spells:ars_cross_1")
            .ansProxy(true).school("irons_spellbooks:ender").castType("INSTANT").minLevel(1).maxLevel(1).minRarity(0)
            .rarities("COMMON").requiresLearning(false).enabled(true)
            .icon("ars_n_spells:textures/gui/spell_icons/ars_cross_1.png");

        SpellInventoryReader.Snapshot snapshot = SpellInventoryReader.readAll(List.of(firebolt, none, proxy));
        assertTrue(snapshot.warnings().isEmpty(), () -> "unexpected warnings: " + snapshot.warnings());
        assertTrue(snapshot.skipped().isEmpty(), () -> "unexpected skips: " + snapshot.skipped());
        assertEquals(List.of("ars_n_spells:ars_cross_1", "irons_spellbooks:firebolt", "irons_spellbooks:none"),
            snapshot.entries().stream().map(SpellInventoryReader.EntryData::spell).toList());

        JsonObject root = JsonParser.parseString(snapshot.toJson("1.20.1-3.15.0")).getAsJsonObject();
        assertEquals("1.20.1-3.15.0", root.get("irons_spellbooks").getAsString());
        assertFalse(root.has("warnings"));
        assertFalse(root.has("skipped"));
        assertInventoryMatchesPackSchema(root);
    }

    @Test
    void nullSchoolAndThrowingRequiresLearningFallbackSafely() {
        StubProbe baseNullSchool = new StubProbe("com.addon.NullSchoolSpell", "addon:null_school")
            .school(null)
            .requiresLearningFailure(new NullPointerException("Cannot read field requiresLearning because getSchoolType() is null"))
            .minLevel(1).maxLevel(2).rarities("COMMON", "UNCOMMON");
        StubProbe throwingSchoolWithOverride = new StubProbe("com.addon.OverrideLearnSpell", "addon:override_learn")
            .schoolFailure(new NullPointerException("school missing"))
            .requiresLearning(true)
            .minLevel(1).maxLevel(1).rarities("RARE");

        SpellInventoryReader.Snapshot snapshot = SpellInventoryReader.readAll(List.of(baseNullSchool, throwingSchoolWithOverride));
        assertTrue(snapshot.skipped().isEmpty());
        assertEquals(2, snapshot.entries().size());
        assertEquals("irons_spellbooks:evocation", snapshot.entries().get(0).school());
        assertFalse(snapshot.entries().get(0).requiresLearning());
        assertEquals("irons_spellbooks:evocation", snapshot.entries().get(1).school());
        assertTrue(snapshot.entries().get(1).requiresLearning());
        assertFalse(snapshot.warnings().isEmpty());

        JsonObject root = JsonParser.parseString(snapshot.toJson("1.20.1-3.15.4")).getAsJsonObject();
        assertTrue(root.has("warnings"));
        assertInventoryMatchesPackSchema(root);
    }

    @Test
    void throwingAndInvalidRaritiesProduceBoundedValidRarityList() {
        StubProbe badRarity = new StubProbe("com.addon.BadRaritySpell", "addon:bad_rarity")
            .school("addon:storm")
            .minLevel(1).maxLevel(5)
            .minRarityFailure(new IllegalStateException("broken min rarity"))
            .rarityOverride(1, new IllegalArgumentException("fromIndex > toIndex"))
            .rarityOverride(2, new IndexOutOfBoundsException("Index 6 out of bounds"))
            .rarityOverride(3, new ArrayIndexOutOfBoundsException(5))
            .rarityValue(4, null)
            .rarityValue(5, "MYTHIC");

        SpellInventoryReader.Snapshot snapshot = SpellInventoryReader.readAll(List.of(badRarity));
        assertTrue(snapshot.skipped().isEmpty());
        assertEquals(1, snapshot.entries().size());
        SpellInventoryReader.EntryData entry = snapshot.entries().get(0);
        assertEquals(5, entry.rarityByLevel().size());
        for (String r : entry.rarityByLevel()) {
            assertTrue(SpellInventoryReader.VALID_RARITIES.contains(r), "invalid fallback rarity: " + r);
        }
        assertInventoryMatchesPackSchema(JsonParser.parseString(snapshot.toJson("1.20.1-3.16.3")).getAsJsonObject());
    }

    @Test
    void zeroNegativeAndExtremeLevelsAndBadCastTypeAndNullIconAreHardened() {
        StubProbe zeroMax = new StubProbe("com.addon.ZeroMaxSpell", "addon:zero_max")
            .school("irons_spellbooks:ice").minLevel(1).maxLevel(0)
            .rarityOverride(1, new IllegalArgumentException("must not query level 1 when max_level <= 0"))
            .castType(null).icon(null);
        StubProbe negativeMax = new StubProbe("com.addon.NegMaxSpell", "addon:neg_max")
            .school("irons_spellbooks:ice").minLevel(1).maxLevel(-3)
            .castTypeFailure(new RuntimeException("bad cast type"))
            .iconFailure(new NullPointerException("no icon"));
        StubProbe inverted = new StubProbe("com.addon.InvertedSpell", "addon:inverted")
            .school("irons_spellbooks:fire").minLevel(4).maxLevel(2)
            .rarities("EPIC").castType("MY_CUSTOM").icon("");
        StubProbe huge = new StubProbe("com.addon.HugeSpell", "addon:huge")
            .school("irons_spellbooks:ender").minLevel(1).maxLevel(150).icon("addon:textures/gui/spell_icons/huge.png");

        SpellInventoryReader.Snapshot snapshot = SpellInventoryReader.readAll(List.of(zeroMax, negativeMax, inverted, huge));
        assertTrue(snapshot.skipped().isEmpty());
        assertEquals(4, snapshot.entries().size());

        JsonObject root = JsonParser.parseString(snapshot.toJson("1.20.1-3.16.3")).getAsJsonObject();
        assertInventoryMatchesPackSchema(root);

        for (JsonElement el : root.getAsJsonArray("spells")) {
            JsonObject o = el.getAsJsonObject();
            String id = o.get("spell").getAsString();
            if (!id.equals("addon:huge")) {
                assertFalse(o.has("icon"), "empty/null/throwing icon must be omitted: " + o);
                assertEquals("INSTANT", o.get("cast_type").getAsString());
            } else {
                assertEquals(150, o.get("max_level").getAsInt());
                assertEquals(99, o.getAsJsonArray("rarity_by_level").size());
            }
        }
    }

    @Test
    void unrecoverableAndDuplicateSpellsSkipWithoutAbortingHealthySpells() {
        StubProbe recovered = new StubProbe("com.addon.RecoveredSpell", null)
            .registryKey("addon:recovered")
            .spellResourceFailure(new NullPointerException("missing resource"))
            .school("irons_spellbooks:holy");
        StubProbe unrecoverable = new StubProbe("com.addon.UnrecoverableSpell", null)
            .registryKey(null);
        StubProbe linkageBomb = new StubProbe("com.addon.LinkageBombSpell", "addon:bomb")
            .registryKey("addon:bomb")
            .isNoneFailure(new LinkageError("missing mixin class"));
        StubProbe dupFirst = new StubProbe("com.addon.DupA", "addon:dup").registryKey("addon:dup_a").school("irons_spellbooks:fire");
        StubProbe dupSecond = new StubProbe("com.addon.DupB", "addon:dup").registryKey("addon:dup_b").school("irons_spellbooks:fire");
        StubProbe dupThird = new StubProbe("com.addon.DupC", "addon:dup").registryKey("addon:dup").school("irons_spellbooks:fire");

        SpellInventoryReader.Snapshot snapshot = SpellInventoryReader.readAll(
            List.of(unrecoverable, linkageBomb, recovered, dupFirst, dupSecond, dupThird));
        assertEquals(List.of("addon:bomb", "addon:dup", "addon:dup_b", "addon:recovered"),
            snapshot.entries().stream().map(SpellInventoryReader.EntryData::spell).toList());
        assertEquals(2, snapshot.skipped().size());
        assertTrue(snapshot.warnings().stream().anyMatch(w -> w.contains("addon:bomb")),
            () -> "expected linkage warning for addon:bomb, got " + snapshot.warnings());

        JsonObject root = JsonParser.parseString(snapshot.toJson("1.20.1-3.16.3")).getAsJsonObject();
        assertTrue(root.has("warnings"));
        assertTrue(root.has("skipped"));
        assertInventoryMatchesPackSchema(root);
    }

    @Test
    void nativeSpellsIsolateNullSchoolNullCastTypeAndUnrecoverableSpells() {
        StubProbe nullSchool = new StubProbe("com.addon.NullSchool", "addon:null_school")
            .school(null).castType(null).maxLevel(3).enabled(true);
        StubProbe recovered = new StubProbe("com.addon.Recovered", null)
            .registryKey("addon:recovered").spellResourceFailure(new RuntimeException("boom"))
            .school("addon:wind").castType("LONG").maxLevel(2).enabled(true);
        StubProbe broken = new StubProbe("com.addon.Broken", null)
            .registryKey(null);

        List<SpellInventoryReader.NativeSpellData> list = SpellInventoryReader.readNativeSpells(
            List.of(broken, nullSchool, recovered));
        assertEquals(2, list.size());
        assertEquals("addon:null_school", list.get(0).id());
        assertEquals("irons_spellbooks:none", list.get(0).school());
        assertEquals("INSTANT", list.get(0).castType());
        assertEquals("addon:recovered", list.get(1).id());
        assertEquals("addon:wind", list.get(1).school());
        assertEquals("LONG", list.get(1).castType());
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
            assertTrue(min >= 1 && min <= SpellInventoryReader.MAX_LEVEL, "invalid min for " + id + ": " + min);
            assertTrue(nativeMax >= min, "max < min for " + id);
            int high = Math.min(nativeMax, SpellInventoryReader.MAX_LEVEL);
            JsonArray rarities = spell.getAsJsonArray("rarity_by_level");
            assertTrue(rarities.size() >= high - min + 1, "short rarity_by_level for " + id);
            for (JsonElement r : rarities) {
                assertTrue(SpellInventoryReader.VALID_RARITIES.contains(r.getAsString()), "bad rarity " + r);
            }
            assertTrue(spell.get("requires_learning").isJsonPrimitive());
            assertTrue(spell.get("enabled").isJsonPrimitive());
            if (spell.has("icon")) {
                assertTrue(SpellInventoryReader.isValidNamespacedId(spell.get("icon").getAsString()),
                    "invalid icon for " + id);
            }
        }
    }

    private static final class StubProbe implements SpellInventoryReader.SpellProbe {
        private final String className;
        private final String spellResource;
        private String registryKey;
        private RuntimeException spellResourceFailure;
        private boolean none;
        private RuntimeException isNoneFailure;
        private LinkageError linkageFailure;
        private boolean ansProxy;
        private String school = "irons_spellbooks:fire";
        private RuntimeException schoolFailure;
        private String castType = "INSTANT";
        private RuntimeException castTypeFailure;
        private int minLevel = 1;
        private int maxLevel = 1;
        private int minRarity = 0;
        private RuntimeException minRarityFailure;
        private final java.util.Map<Integer, String> rarityValues = new java.util.HashMap<>();
        private final java.util.Map<Integer, RuntimeException> rarityFailures = new java.util.HashMap<>();
        private boolean requiresLearning;
        private RuntimeException requiresLearningFailure;
        private boolean enabled = true;
        private String icon = "addon:textures/gui/spell_icons/test.png";
        private RuntimeException iconFailure;

        StubProbe(String className, String spellResource) {
            this.className = className;
            this.spellResource = spellResource;
            this.registryKey = spellResource;
        }

        StubProbe registryKey(String value) { this.registryKey = value; return this; }
        StubProbe spellResourceFailure(RuntimeException ex) { this.spellResourceFailure = ex; return this; }
        StubProbe none(boolean value) { this.none = value; return this; }
        StubProbe isNoneFailure(LinkageError ex) { this.linkageFailure = ex; return this; }
        StubProbe ansProxy(boolean value) { this.ansProxy = value; return this; }
        StubProbe school(String value) { this.school = value; return this; }
        StubProbe schoolFailure(RuntimeException ex) { this.schoolFailure = ex; return this; }
        StubProbe castType(String value) { this.castType = value; return this; }
        StubProbe castTypeFailure(RuntimeException ex) { this.castTypeFailure = ex; return this; }
        StubProbe minLevel(int value) { this.minLevel = value; return this; }
        StubProbe maxLevel(int value) { this.maxLevel = value; return this; }
        StubProbe minRarity(int value) { this.minRarity = value; return this; }
        StubProbe minRarityFailure(RuntimeException ex) { this.minRarityFailure = ex; return this; }
        StubProbe rarities(String... values) {
            for (int i = 0; i < values.length; i++) rarityValues.put(minLevel + i, values[i]);
            return this;
        }
        StubProbe rarityValue(int level, String value) { rarityValues.put(level, value); return this; }
        StubProbe rarityOverride(int level, RuntimeException ex) { rarityFailures.put(level, ex); return this; }
        StubProbe requiresLearning(boolean value) { this.requiresLearning = value; return this; }
        StubProbe requiresLearningFailure(RuntimeException ex) { this.requiresLearningFailure = ex; return this; }
        StubProbe enabled(boolean value) { this.enabled = value; return this; }
        StubProbe icon(String value) { this.icon = value; return this; }
        StubProbe iconFailure(RuntimeException ex) { this.iconFailure = ex; return this; }

        @Override public String spellClassName() { return className; }
        @Override public String registryKey() { return registryKey; }
        @Override public boolean isNone() {
            if (linkageFailure != null) throw linkageFailure;
            if (isNoneFailure != null) throw isNoneFailure;
            return none;
        }
        @Override public boolean isAnsProxy() { return ansProxy; }
        @Override public String spellResource() {
            if (spellResourceFailure != null) throw spellResourceFailure;
            return spellResource;
        }
        @Override public String schoolId() {
            if (schoolFailure != null) throw schoolFailure;
            return school;
        }
        @Override public String castTypeName() {
            if (castTypeFailure != null) throw castTypeFailure;
            return castType;
        }
        @Override public int minLevel() { return minLevel; }
        @Override public int maxLevel() { return maxLevel; }
        @Override public int minRarity() {
            if (minRarityFailure != null) throw minRarityFailure;
            return minRarity;
        }
        @Override public String rarityName(int level) {
            if (rarityFailures.containsKey(level)) throw rarityFailures.get(level);
            return rarityValues.getOrDefault(level, "COMMON");
        }
        @Override public boolean requiresLearning() {
            if (requiresLearningFailure != null) throw requiresLearningFailure;
            return requiresLearning;
        }
        @Override public boolean isEnabled() { return enabled; }
        @Override public String iconResource() {
            if (iconFailure != null) throw iconFailure;
            return icon;
        }
    }
}
