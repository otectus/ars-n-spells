package com.otectus.arsnspells.casting;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Alternating, independently validated recovery checkpoints. The original file is also a v1 import. */
final class PaymentRecoveryJournal {
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final int MAX_ROWS = 8192;

    record Snapshot(long revision, JsonArray obligations) {}
    record Read(Snapshot snapshot, boolean damagedSlot) {}

    private PaymentRecoveryJournal() {}

    static Read load(Path primary) throws IOException {
        Snapshot latest = null;
        IOException damage = null;
        for (Path file : slots(primary, true)) {
            if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS) || Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS))
                continue;
            try {
                Snapshot candidate = read(file);
                if (latest == null || latest.revision() < candidate.revision()) latest = candidate;
            } catch (IOException | RuntimeException failure) {
                damage = new IOException("Unreadable payment recovery slot " + file, failure);
            }
        }
        if (latest == null && damage != null) throw damage;
        return new Read(latest == null ? new Snapshot(0, new JsonArray()) : latest, damage != null);
    }

    private static Snapshot read(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Expected a regular file");
        byte[] bytes;
        try (var stream = Files.newInputStream(file)) {
            bytes = stream.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IOException("Recovery journal exceeds size limit");
        JsonObject root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonArray rows = root.getAsJsonArray("obligations");
        if (rows.size() > MAX_ROWS) throw new IOException("Too many recovery obligations");
        int version = root.get("version").getAsInt();
        if (version == 1) return new Snapshot(0, rows);
        if (version != 2) throw new IOException("Unsupported recovery version");
        long revision = root.get("revision").getAsLong();
        if (revision < 1 || !digest(revision, rows).equals(root.get("sha256").getAsString()))
            throw new IOException("Recovery checkpoint checksum mismatch");
        return new Snapshot(revision, rows);
    }

    static void save(Path primary, Snapshot snapshot) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("version", 2);
        root.addProperty("revision", snapshot.revision());
        root.add("obligations", snapshot.obligations());
        root.addProperty("sha256", digest(snapshot.revision(), snapshot.obligations()));
        byte[] data = root.toString().getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_BYTES || snapshot.obligations().size() > MAX_ROWS)
            throw new IOException("Payment recovery checkpoint exceeds limits");

        IOException failure = null;
        for (Path target : slots(primary, (snapshot.revision() & 1) == 0)) {
            try {
                Files.createDirectories(target.getParent());
                publish(target, data);
                return;
            } catch (IOException refused) {
                if (failure == null) failure = refused;
                else failure.addSuppressed(refused);
            }
        }
        throw failure;
    }

    private static java.util.List<Path> slots(Path primary, boolean primaryFirst) {
        Path alternate = alternate(primary);
        java.util.List<Path> paths = new java.util.ArrayList<>(3);
        paths.add(primaryFirst ? primary : alternate);
        paths.add(primaryFirst ? alternate : primary);
        if (primary.getParent().getFileName().toString().equals("data")) {
            paths.add(primary.getParent().getParent().resolve(primary.getFileName() + ".emergency"));
        }
        return paths;
    }

    private static Path alternate(Path primary) {
        return primary.resolveSibling(primary.getFileName() + ".alternate");
    }

    private static void publish(Path target, byte[] data) throws IOException {
        Path staged = Files.createTempFile(target.getParent(), ".ans-payment-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(staged, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(data);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            try (FileChannel directory = FileChannel.open(target.getParent(), StandardOpenOption.READ)) {
                directory.force(true);
            } catch (AccessDeniedException | UnsupportedOperationException unsupported) {
                // Some file systems do not expose directory handles. The record itself was forced.
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static String digest(long revision, JsonArray rows) {
        try {
            byte[] input = (revision + "\n" + rows).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
