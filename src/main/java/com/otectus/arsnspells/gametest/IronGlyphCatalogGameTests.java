package com.otectus.arsnspells.gametest;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.glyph.IronGlyphBridges;
import com.otectus.arsnspells.glyph.catalog.SpellInventoryEntry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The shipped imported-glyph catalog against the Iron's registry actually loaded, and end-to-end
 * verification of {@code /ans glyph inventory export}.
 *
 * <p>With {@code -PglyphCatalogDump=<file>} the inventory is also written out, which is how the
 * committed catalog is regenerated ({@code tools/generate_iron_glyph_catalog.py}).
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class IronGlyphCatalogGameTests {

    private IronGlyphCatalogGameTests() {
    }

    @GameTest(template = "platform", batch = "ans_glyph_catalog")
    public static void ironsLoaded_inventoryDumpAndCatalogCoverage(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        List<SpellInventoryEntry> inventory = IronGlyphBridges.get().inventory();
        helper.assertTrue(!inventory.isEmpty(), "the loaded Iron's registry must not be empty");
        String dump = System.getProperty("ans.glyphCatalogDump", "");
        if (!dump.isBlank()) {
            JsonObject root = new JsonObject();
            root.addProperty("mod_id", IronsCompat.MODID);
            root.addProperty("mod_version", ModList.get().getModContainerById(IronsCompat.MODID)
                .map(c -> c.getModInfo().getVersion().toString()).orElse("?"));
            JsonArray spells = new JsonArray();
            inventory.forEach(e -> spells.add(e.toJson()));
            root.add("spells", spells);
            try {
                Files.writeString(Path.of(dump), new GsonBuilder().setPrettyPrinting().create().toJson(root),
                    StandardCharsets.UTF_8);
            } catch (Exception e) {
                helper.fail("could not write the inventory dump to " + dump + ": " + e);
                return;
            }
        }
        helper.succeed();
    }

    @GameTest(template = "platform", batch = "ans_glyph_catalog")
    public static void ironsLoaded_glyphInventoryExport_writesValidInventoryJson(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        MinecraftServer server = helper.getLevel().getServer();
        Path file = server.getServerDirectory().resolve("ars_n_spells/reports/glyph-inventory.json");
        CommandSourceStack source = server.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        try {
            Files.deleteIfExists(file);
            int dispatched = server.getCommands().getDispatcher().execute("ans glyph inventory export", source);
            helper.assertTrue(dispatched == 1, "dispatcher.execute must return 1, got " + dispatched);
            helper.assertTrue(Files.isRegularFile(file), "expected exported inventory at " + file);

            Files.deleteIfExists(file);
            boolean[] callbackSuccess = {false};
            int[] callbackResult = {0};
            server.getCommands().performPrefixedCommand(
                source.withCallback((success, result) -> {
                    callbackSuccess[0] = success;
                    callbackResult[0] = result;
                }),
                "/ans glyph inventory export");
            helper.assertTrue(callbackSuccess[0] && callbackResult[0] == 1,
                "performPrefixedCommand must succeed with 1, got success=" + callbackSuccess[0] + " result=" + callbackResult[0]);
            helper.assertTrue(Files.isRegularFile(file), "expected exported inventory after prefixed command at " + file);

            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            helper.assertTrue(root.has("spells") && root.get("spells").isJsonArray(), "root must contain a spells array");
            if (root.has("warnings")) {
                for (JsonElement warning : root.getAsJsonArray("warnings")) {
                    String text = warning.getAsString();
                    helper.assertTrue(!text.contains("irons_spellbooks:"),
                        "stock Iron's registry should not emit warnings: " + text);
                }
            }
            if (root.has("skipped")) {
                for (JsonElement skipEntry : root.getAsJsonArray("skipped")) {
                    String id = skipEntry.getAsJsonObject().has("spell")
                        ? skipEntry.getAsJsonObject().get("spell").getAsString()
                        : skipEntry.toString();
                    helper.assertTrue(!id.startsWith("irons_spellbooks:"),
                        "stock Iron's registry should not skip spells: " + skipEntry);
                }
            }

            Set<String> seen = new HashSet<>();
            int realSpells = 0;
            for (JsonElement element : root.getAsJsonArray("spells")) {
                JsonObject spell = element.getAsJsonObject();
                if ((spell.has("none") && spell.get("none").getAsBoolean())
                    || (spell.has("ans_proxy") && spell.get("ans_proxy").getAsBoolean())) {
                    continue;
                }
                realSpells++;
                String id = spell.get("spell").getAsString();
                helper.assertTrue(seen.add(id), "duplicate spell in export: " + id);
                String school = spell.get("school").getAsString();
                helper.assertTrue(school.contains(":") && !school.isEmpty(), "invalid school for " + id + ": " + school);
                int min = spell.get("min_level").getAsInt();
                int max = spell.get("max_level").getAsInt();
                helper.assertTrue(min >= 1 && max >= min, "invalid level range for " + id + ": " + min + ".." + max);
                helper.assertTrue(spell.getAsJsonArray("rarity").size() >= Math.min(max, 99) - min + 1,
                    "short rarity list for " + id);
            }
            helper.assertTrue(realSpells > 0, "expected native spells in exported inventory");
            helper.assertTrue(seen.contains("irons_spellbooks:firebolt"), "missing irons_spellbooks:firebolt");
            helper.assertTrue(seen.contains("irons_spellbooks:heal"), "missing irons_spellbooks:heal");
        } catch (Exception failure) {
            helper.fail("glyph inventory export command failed: " + failure);
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "platform")
    public static void ironAbsent_glyphInventoryExport_refusesWithoutThrowing(GameTestHelper helper) {
        if (IronsCompat.isLoaded()) {
            helper.succeed();
            return;
        }
        MinecraftServer server = helper.getLevel().getServer();
        Path file = server.getServerDirectory().resolve("ars_n_spells/reports/glyph-inventory.json");
        CommandSourceStack source = server.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        try {
            Files.deleteIfExists(file);
            int dispatched = server.getCommands().getDispatcher().execute("ans glyph inventory export", source);
            helper.assertTrue(dispatched == 0, "expected 0 when Iron's is absent, got " + dispatched);
            boolean[] callbackSuccess = {false};
            int[] callbackResult = {-1};
            server.getCommands().performPrefixedCommand(
                source.withCallback((success, result) -> {
                    callbackSuccess[0] = success;
                    callbackResult[0] = result;
                }),
                "/ans glyph inventory export");
            helper.assertTrue(callbackSuccess[0] && callbackResult[0] == 0,
                "expected clean refusal (0) when Iron's is absent, got success=" + callbackSuccess[0] + " result=" + callbackResult[0]);
            helper.assertTrue(!Files.exists(file), "absent export must not write " + file);

            int reportResult = server.getCommands().getDispatcher().execute("ans glyph report", source);
            helper.assertTrue(reportResult > 0, "expected /ans glyph report to succeed when Iron's is absent, got " + reportResult);
        } catch (Exception failure) {
            helper.fail("Iron-absent /ans glyph commands must not throw: " + failure);
            return;
        }
        helper.succeed();
    }
}
