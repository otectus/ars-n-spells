package com.otectus.arsnspells.menu;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundContainerSetDataPacket;
import net.minecraft.world.inventory.SimpleContainerData;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-09 regression tests: Forge GlyphPressMenu progress and duration counters round-trip across
 * vanilla's signed 16-bit {@link ClientboundContainerSetDataPacket} wire format without wrap or
 * sign-extension bugs, including 32,767 / 32,768 / 65,535 / 65,536 (low half zero) / 72,000.
 */
class GlyphPressMenuWideCountersTest {

    @Test
    void layoutRetainsIndices0To17AndAppendsProgressDurationHighHalves() {
        assertEquals(0, GlyphPressMenu.D_PROGRESS);
        assertEquals(1, GlyphPressMenu.D_DURATION);
        assertEquals(16, GlyphPressMenu.D_JOB_GEN_LO);
        assertEquals(17, GlyphPressMenu.D_JOB_GEN_HI);
        assertEquals(18, GlyphPressMenu.D_PROGRESS_HI);
        assertEquals(19, GlyphPressMenu.D_DURATION_HI);
        assertEquals(20, GlyphPressMenu.D_COUNT);
    }

    @Test
    void actualContainerSetDataPacketsRoundTripLongDurationsAndProgress() {
        int[] samples = {0, 1, 100, 32_767, 32_768, 40_000, 65_535, 65_536, 65_537, 72_000};
        SimpleContainerData clientData = new SimpleContainerData(GlyphPressMenu.D_COUNT);

        for (int duration : samples) {
            for (int progress : samples) {
                if (progress > duration) continue;
                sendHalf(clientData, GlyphPressMenu.D_PROGRESS, GlyphPressMenu.low(progress));
                sendHalf(clientData, GlyphPressMenu.D_PROGRESS_HI, GlyphPressMenu.high(progress));
                sendHalf(clientData, GlyphPressMenu.D_DURATION, GlyphPressMenu.low(duration));
                sendHalf(clientData, GlyphPressMenu.D_DURATION_HI, GlyphPressMenu.high(duration));

                int decodedProgress = GlyphPressMenu.joinHalves(
                    clientData.get(GlyphPressMenu.D_PROGRESS),
                    clientData.get(GlyphPressMenu.D_PROGRESS_HI));
                int decodedDuration = GlyphPressMenu.joinHalves(
                    clientData.get(GlyphPressMenu.D_DURATION),
                    clientData.get(GlyphPressMenu.D_DURATION_HI));

                assertEquals(progress, decodedProgress, "progress wire round-trip failed for " + progress);
                assertEquals(duration, decodedDuration, "duration wire round-trip failed for " + duration);
            }
        }
    }

    private static void sendHalf(SimpleContainerData clientData, int id, int value) {
        ClientboundContainerSetDataPacket outbound = new ClientboundContainerSetDataPacket(1, id, value);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            outbound.write(buf);
            ClientboundContainerSetDataPacket inbound = new ClientboundContainerSetDataPacket(buf);
            assertEquals(id, inbound.getId());
            clientData.set(inbound.getId(), inbound.getValue());
        } finally {
            buf.release();
        }
    }
}
