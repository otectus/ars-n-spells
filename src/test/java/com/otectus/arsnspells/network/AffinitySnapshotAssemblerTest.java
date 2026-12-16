package com.otectus.arsnspells.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AffinitySnapshotAssemblerTest {

    private static Map<String, Integer> buildSchools(int count) {
        Map<String, Integer> schools = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            schools.put(String.format("addon:school_%04d", i), (i % 99) + 1);
        }
        return schools;
    }

    @Test
    void chunkedPacketsTransferCompleteSnapshotsAtAllBoundarySizes() {
        int[] counts = {0, 255, 256, 257, 1023, 1024, 1025};
        int snapshotId = 1;
        AffinitySnapshotAssembler assembler = new AffinitySnapshotAssembler();

        for (int count : counts) {
            Map<String, Integer> expected = buildSchools(count);
            List<AffinitySyncPacket> packets = AffinitySyncPacket.snapshotPackets(snapshotId++, expected);
            int expectedParts = Math.max(1, (count + AffinitySnapshotAssembler.CHUNK_SIZE - 1) / AffinitySnapshotAssembler.CHUNK_SIZE);
            assertEquals(expectedParts, packets.size(), "count=" + count);

            Optional<Map<String, Integer>> assembled = Optional.empty();
            for (int i = 0; i < packets.size(); i++) {
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                packets.get(i).toBytes(buf);
                AffinitySyncPacket decoded = new AffinitySyncPacket(buf);
                Optional<Map<String, Integer>> stage = assembler.accept(
                    decoded.snapshotId(), decoded.partIndex(), decoded.totalParts(), decoded.levels());
                if (i + 1 < packets.size()) {
                    assertTrue(stage.isEmpty(), "partial chunk must never publish before final part for count=" + count);
                } else {
                    assembled = stage;
                }
            }
            assertEquals(expected, assembled.orElseThrow(), "complete map must match for count=" + count);
        }
    }

    @Test
    void zeroLevelEntriesAndIdLengthBoundsMatchLoomLimits() {
        for (int len : new int[] {127, 128, 129, 256}) {
            String id = "a:" + "b".repeat(len - 2);
            assertEquals(len, id.length());
            AffinitySyncPacket incremental = new AffinitySyncPacket(id, 42);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            incremental.toBytes(buf);
            AffinitySyncPacket decoded = new AffinitySyncPacket(buf);
            assertEquals(42, decoded.levels().get(id));
        }

        String tooLong = "a:" + "b".repeat(257 - 2);
        assertThrows(IllegalArgumentException.class, () -> new AffinitySyncPacket(tooLong, 5));

        Map<String, Integer> withZeroAndTooLong = new LinkedHashMap<>();
        withZeroAndTooLong.put("addon:active", 15);
        withZeroAndTooLong.put("addon:zeroed", 0);
        withZeroAndTooLong.put(tooLong, 10);
        List<AffinitySyncPacket> packets = AffinitySyncPacket.snapshotPackets(9, withZeroAndTooLong);
        assertEquals(1, packets.size());
        assertEquals(Map.of("addon:active", 15), packets.get(0).levels());
    }

    @Test
    void outOfOrderAndSupersededSnapshotsNeverPublishPartialState() {
        AffinitySnapshotAssembler assembler = new AffinitySnapshotAssembler();
        List<AffinitySnapshotAssembler.Part> first = AffinitySnapshotAssembler.split(10, buildSchools(257));
        assertEquals(2, first.size());

        // Receive part 1 out of order; still incomplete.
        assertTrue(assembler.accept(10, first.get(1).partIndex(), first.get(1).totalParts(), first.get(1).entries()).isEmpty());
        // New snapshot id arrives before part 0 of old snapshot -> old partial is dropped cleanly.
        List<AffinitySnapshotAssembler.Part> second = AffinitySnapshotAssembler.split(11, buildSchools(257));
        assertTrue(assembler.accept(11, second.get(1).partIndex(), second.get(1).totalParts(), second.get(1).entries()).isEmpty());
        assertTrue(assembler.accept(10, first.get(0).partIndex(), first.get(0).totalParts(), first.get(0).entries()).isEmpty());

        // Deliver complete fresh snapshot after reset.
        assembler.reset();
        assertTrue(assembler.accept(12, second.get(1).partIndex(), second.get(1).totalParts(), second.get(1).entries()).isEmpty());
        Map<String, Integer> merged = assembler.accept(
            12, second.get(0).partIndex(), second.get(0).totalParts(), second.get(0).entries()).orElseThrow();
        assertEquals(buildSchools(257), merged);

        assertThrows(IllegalArgumentException.class,
            () -> AffinitySnapshotAssembler.split(99, buildSchools(AffinitySnapshotAssembler.CHUNK_SIZE * AffinitySnapshotAssembler.MAX_PARTS + 1)));
    }
}
