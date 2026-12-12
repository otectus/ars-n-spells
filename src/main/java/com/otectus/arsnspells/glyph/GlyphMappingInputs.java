package com.otectus.arsnspells.glyph;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class GlyphMappingInputs {
    public static final int MAX_FILES = 2048;
    public static final int MAX_FILE_BYTES = 256 * 1024;
    public static final int MAX_TOTAL_BYTES = 8 * 1024 * 1024;
    private static final int MAX_DEPTH = 32;
    private static final int MAX_TOKENS = 65_536;

    public record File(ResourceLocation path, String pack, int rank, JsonElement json) {}
    public record Read(List<File> files, List<String> errors) {}

    private GlyphMappingInputs() {}

    public static Read read(ResourceManager manager, String directory) {
        var resources = manager.listResources(directory, id -> id.getPath().endsWith(".json"));
        if (resources.size() > MAX_FILES)
            return new Read(List.of(), List.of("Too many " + directory + " files (maximum " + MAX_FILES + ")"));

        Map<String, Integer> ranks = new HashMap<>();
        manager.listPacks().forEach(pack -> ranks.putIfAbsent(pack.packId(), ranks.size()));
        List<File> files = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        int remaining = MAX_TOTAL_BYTES;
        for (var entry : resources.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            var resource = entry.getValue();
            String pack = resource.sourcePackId();
            try (var stream = resource.open()) {
                byte[] bytes = stream.readNBytes(Math.min(remaining, MAX_FILE_BYTES) + 1);
                if (bytes.length > remaining)
                    return new Read(List.of(), List.of(directory + " files exceed the combined byte budget of " + MAX_TOTAL_BYTES));
                remaining -= bytes.length;
                if (bytes.length > MAX_FILE_BYTES) throw new IOException("file exceeds " + MAX_FILE_BYTES + " bytes");
                String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                files.add(new File(entry.getKey(), pack, ranks.getOrDefault(pack, -1), parse(text)));
            } catch (IOException | RuntimeException failure) {
                errors.add(entry.getKey() + " [" + pack + "]: " + failure.getMessage());
            }
        }
        return new Read(List.copyOf(files), List.copyOf(errors));
    }

    static JsonElement parse(String text) throws IOException {
        try (var reader = new JsonReader(new StringReader(text))) {
            JsonElement root = value(reader, 0, new int[] {MAX_TOKENS});
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("trailing JSON content");
            return root;
        }
    }

    private static JsonElement value(JsonReader reader, int depth, int[] tokens) throws IOException {
        if (depth > MAX_DEPTH || --tokens[0] < 0) throw new IOException("JSON exceeds nesting or token budget");
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    if (object.has(name)) throw new IOException("duplicate JSON key " + name);
                    object.add(name, value(reader, depth + 1, tokens));
                }
                reader.endObject();
                yield object;
            }
            case BEGIN_ARRAY -> {
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) array.add(value(reader, depth + 1, tokens));
                reader.endArray();
                yield array;
            }
            case NUMBER -> {
                String number = reader.nextString();
                if (number.length() > 128) throw new IOException("JSON number exceeds length budget");
                yield new JsonPrimitive(new BigDecimal(number));
            }
            case STRING -> new JsonPrimitive(reader.nextString());
            case BOOLEAN -> new JsonPrimitive(reader.nextBoolean());
            case NULL -> {
                reader.nextNull();
                yield JsonNull.INSTANCE;
            }
            default -> throw new IOException("expected a JSON value");
        };
    }
}
