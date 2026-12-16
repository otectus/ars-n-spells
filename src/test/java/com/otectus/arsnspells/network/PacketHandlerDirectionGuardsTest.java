package com.otectus.arsnspells.network;

import com.otectus.arsnspells.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * ANS-HIGH-013 - every payload must be registered with an explicit direction, so the bus
 * rejects a mis-directed payload from a hostile or buggy peer rather than running a
 * server-side handler on data a client sent.
 *
 * <p><b>Port divergence.</b> The 1.20.1 line passed
 * {@code Optional.of(NetworkDirection.PLAY_TO_CLIENT)} to a {@code SimpleChannel}
 * registration. NeoForge's {@code PayloadRegistrar} encodes the same guard in the method
 * name - {@code playToClient} / {@code playToServer} - and has no undirected overload that
 * would still compile, so the shape of the assertion changes while the invariant does not.
 */
class PacketHandlerDirectionGuardsTest {

    private static String source() throws IOException {
        return Files.readString(
            TestPaths.of("src/main/java/com/otectus/arsnspells/network/PacketHandler.java"));
    }

    /** Payloads that must only ever travel server to client. */
    private static final List<String> S2C = List.of(
        "AffinitySyncPayload", "AffinityBulkSyncPayload", "CooldownSyncPayload",
        "JournalSnapshotPayload", "ResonanceSyncPayload", "SchoolMappingsSyncPayload", "SpellLoomResultPayload");

    /** Payloads that must only ever travel client to server. */
    private static final List<String> C2S = List.of(
        "SpellLoomExportPayload", "CrossCastRequestPayload", "GlyphPressActionPayload", "SettingsApplyPayload");

    @Test
    void everyPayloadIsRegisteredInExactlyOneDirection() throws IOException {
        String src = source();
        List<String> wrong = new ArrayList<>();

        for (String payload : S2C) {
            if (!src.contains("playToClient(" + payload + ".TYPE")) {
                wrong.add(payload + " must register with playToClient");
            }
            if (src.contains("playToServer(" + payload + ".TYPE")) {
                wrong.add(payload + " must NOT accept a client-to-server send");
            }
        }
        for (String payload : C2S) {
            if (!src.contains("playToServer(" + payload + ".TYPE")) {
                wrong.add(payload + " must register with playToServer");
            }
            if (src.contains("playToClient(" + payload + ".TYPE")) {
                wrong.add(payload + " must NOT accept a server-to-client send");
            }
        }

        assertTrue(wrong.isEmpty(), "payload direction guards are wrong (ANS-HIGH-013): " + wrong);
    }

    @Test
    void everyRegisteredPayloadIsAccountedForByThisTest() throws IOException {
        String src = source();
        Map<String, String> registered = new HashMap<>();
        Matcher m = Pattern.compile("(playToClient|playToServer|playBidirectional)\\(\\s*(\\w+)\\.TYPE").matcher(src);
        while (m.find()) {
            String payload = m.group(2);
            assertNull(registered.put(payload, m.group(1)), payload + " registered more than once");
            assertEquals(C2S.contains(payload) ? "playToServer" : "playToClient", m.group(1),
                payload + " accepts client input without being an approved command");
        }
        assertTrue(registered.keySet().containsAll(S2C), "Every required snapshot must be registered");
        assertTrue(registered.keySet().containsAll(C2S), "Every approved command must be registered");
        assertEquals(src.split("reg\\.play", -1).length - 1, registered.size(),
            "Every registration shape must be covered");
    }

    @Test
    void protocolVersionIsDeclared() throws IOException {
        // A payload set change without a protocol bump lets a mismatched client connect and
        // then desync; the version is what makes negotiation refuse it up front.
        String src = source();
        assertTrue(src.contains("PROTOCOL_VERSION = \"15\""),
            "PacketHandler must bump PROTOCOL_VERSION to 15 when 3.5.0 payload/sync contracts change");
    }
}
