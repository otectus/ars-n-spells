package com.otectus.arsnspells.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.otectus.arsnspells.compat.IronsCompat;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * Writes the loaded Iron's spell inventory to {@code <run dir>/ans-iron-spell-inventory.json}
 * and verifies {@code /ans glyph inventory export} end-to-end through the command dispatcher.
 */
@GameTestHolder("ars_n_spells")
@PrefixGameTestTemplate(false)
public final class GlyphCatalogInventoryGameTests {
    @GameTest(template = "platform")
    public static void ironsLoaded_writeLoadedSpellInventory(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        try {
            String json = com.otectus.arsnspells.compat.irons.glyph.IronsSpellInventory.toJson();
            Files.writeString(Path.of("ans-iron-spell-inventory.json"), json, StandardCharsets.UTF_8);
        } catch (Exception failure) {
            helper.fail("could not write the Iron's spell inventory: " + failure);
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "platform", batch = "ans_glyph_catalog")
    public static void ironsLoaded_glyphInventoryExport_writesValidInventoryJson(GameTestHelper helper) {
        if (OptionalModGate.skipIfAbsent(helper, IronsCompat.MODID)) return;
        MinecraftServer server = helper.getLevel().getServer();
        Path file = server.getServerDirectory().toPath().resolve("ars_n_spells/reports/glyph-inventory.json");
        CommandSourceStack source = server.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        try {
            Files.deleteIfExists(file);
            int dispatched = server.getCommands().getDispatcher().execute("ans glyph inventory export", source);
            helper.assertTrue(dispatched == 1, "dispatcher.execute must return 1, got " + dispatched);
            helper.assertTrue(Files.isRegularFile(file), "expected exported inventory at " + file);

            Files.deleteIfExists(file);
            int prefixed = server.getCommands().performPrefixedCommand(source, "/ans glyph inventory export");
            helper.assertTrue(prefixed == 1, "performPrefixedCommand must return 1, got " + prefixed);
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
                helper.assertTrue(spell.getAsJsonArray("rarity_by_level").size() >= Math.min(max, 99) - min + 1,
                    "short rarity_by_level for " + id);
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
        Path file = server.getServerDirectory().toPath().resolve("ars_n_spells/reports/glyph-inventory.json");
        CommandSourceStack source = server.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        try {
            Files.deleteIfExists(file);
            int dispatched = server.getCommands().getDispatcher().execute("ans glyph inventory export", source);
            helper.assertTrue(dispatched == 0, "expected 0 when Iron's is absent, got " + dispatched);
            int prefixed = server.getCommands().performPrefixedCommand(source, "/ans glyph inventory export");
            helper.assertTrue(prefixed == 0, "expected 0 from prefixed command when Iron's is absent, got " + prefixed);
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
