package com.otectus.arsnspells.glyph;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/** World-ledger export, consumable as a startup catalog on this loader. */
public final class PortableGlyphCatalog {
    public static final String PREFIX = "world-identities-";

    private PortableGlyphCatalog() {}

    static String manifest(Map<String, int[]> ranges, String adapter) {
        JsonObject root = new JsonObject();
        root.addProperty("schema_version", 2);
        root.addProperty("catalog", "ars_n_spells:portable_world_identities");
        root.addProperty("catalog_version", "1");
        JsonArray spells = new JsonArray();
        new TreeMap<>(ranges).forEach((id, range) -> {
            JsonObject spell = new JsonObject();
            spell.addProperty("spell", id);
            spell.addProperty("name", id);
            spell.addProperty("school", "irons_spellbooks:evocation");
            spell.addProperty("cast_type", "INSTANT");
            spell.addProperty("adapter", adapter);
            spell.addProperty("target", "self");
            spell.addProperty("adapter_version", 0);
            spell.addProperty("status", "retired");
            spell.addProperty("enabled_by_default", false);
            JsonObject levels = new JsonObject();
            levels.addProperty("min", range[0]);
            levels.addProperty("default_max", range[0]);
            levels.addProperty("registered_max", range[1]);
            spell.add("levels", levels);
            JsonArray rarity = new JsonArray();
            rarity.add("COMMON");
            spell.add("rarity", rarity);
            JsonArray tier = new JsonArray();
            tier.add(1);
            spell.add("tier", tier);
            spells.add(spell);
        });
        root.add("spells", spells);
        return new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n";
    }

    static Path export(Path directory, String manifest) throws IOException {
        Files.createDirectories(directory);
        Path target = directory.resolve(PREFIX + digest(manifest) + ".json");
        if (!Files.isRegularFile(target) || !manifest.equals(Files.readString(target, StandardCharsets.UTF_8)))
            publish(target, manifest);
        return target;
    }

    public static void verifyFileName(Path path, String contents) throws IOException {
        String name = path.getFileName().toString();
        if (name.startsWith(PREFIX) && !name.equals(PREFIX + digest(contents) + ".json"))
            throw new IOException("Portable identity bundle checksum mismatch");
    }

    public static void publish(Path target, String contents) throws IOException {
        Path staged = Files.createTempFile(target.getParent(), ".ans-catalog-", ".tmp");
        try {
            try (FileChannel file = FileChannel.open(staged, StandardOpenOption.WRITE)) {
                ByteBuffer bytes = StandardCharsets.UTF_8.encode(contents);
                while (bytes.hasRemaining()) file.write(bytes);
                file.force(true);
            }
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            try (FileChannel dir = FileChannel.open(target.getParent(), StandardOpenOption.READ)) {
                dir.force(true);
            } catch (java.nio.file.AccessDeniedException | UnsupportedOperationException unsupported) {
                // Some file systems expose no directory handle. The contents were forced.
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static String digest(String contents) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contents.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
