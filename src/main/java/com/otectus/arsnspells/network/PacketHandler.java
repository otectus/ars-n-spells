package com.otectus.arsnspells.network;

import com.otectus.arsnspells.ArsNSpells;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public class PacketHandler {
    // PROTOCOL_VERSION bumped 1 -> 2 in the aura-subsystem deletion: AuraSyncPacket
    // was removed, which shifts all subsequent packet IDs down by one slot. A client
    // running the old jar would mis-parse our packets — hard-fail at connect instead.
    // Bumped 2 -> 3 in 3.0.0: added SpellLoomExportPacket (C2S). New packet id,
    // so an old client would mis-parse the channel — hard-fail at connect.
    // Bumped 3 -> 4 in 3.3.0 (audit V18): SpellLoomExportPacket gained an action field
    // (preview / inscribe / convert) and SpellLoomResultPacket (S2C) was added to carry
    // the inscription reason code back. Both the payload shape and the id set changed, so
    // a mismatched client must be rejected at connect rather than silently misdecoding.
    // 3.3.0: school snapshots, complete namespaced affinity replacement, and carrier fingerprints.
    // Bumped 5 -> 6: TransactionSyncPacket was removed with the transaction receipt HUD,
    // which shifts JournalSnapshotPacket down one id slot — an old client would misdecode.
    // Bumped 6 -> 7: SpellLoomExportPacket gained the requested spell school and the
    // set-school action, so its payload shape changed — an old client must be refused at
    // connect rather than misdecode.
    // Bumped 7 -> 8 in 3.4.0: cross-cast requests carry the client's aim hint, and the Glyph
    // Press action/result packets and the imported-glyph handshake and mapping view were added.
    // Bumped 8 -> 9 in 3.4.1: the imported-glyph mapping view gained per-level overrides and the
    // Self restriction, and the live Iron's facts packet was added.
    // 3.4.1 review CONFIG-01: 9 -> 10 for the settings apply/sync messages appended below.
    // Audit ANS-007: 10 -> 11, SettingsSyncPacket's snapshot carries the client presentation policy.
    // Bumped 12 -> 13 in 3.5.0: GlyphPressMenu ContainerData carries jobGeneration and affinity chunks support full sync.
    // Bumped 13 -> 14 in 3.5.1 (ANS-09): GlyphPressMenu ContainerData widened to 20 entries with 32-bit progress/duration halves.
    private static final String PROTOCOL_VERSION = "14";
    public static final SimpleChannel INSTANCE = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ArsNSpells.MODID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    public static void register() {
        // ANS-HIGH-013: all S2C packets now register with PLAY_TO_CLIENT so the bus
        // rejects mis-directed client→server payloads at the channel layer (no enqueueWork,
        // no static-field writes on the server side). Previously these four packets had
        // no direction guard, giving a hostile client a free DoS amplification path.
        // All messages register unconditionally with fixed ids. ResonanceSyncPacket
        // used to register only when Iron's was loaded, which shifted every later
        // id — if the two sides ever disagreed on Iron's presence, packets
        // mis-routed. The packet touches no Iron's classes (its payload feeds our
        // own ResonanceManager), so registering it Iron's-less is harmless; the
        // server just never sends it.
        int id = 0;
        INSTANCE.registerMessage(id++, ResonanceSyncPacket.class,
            ResonanceSyncPacket::toBytes, ResonanceSyncPacket::new, ResonanceSyncPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        INSTANCE.registerMessage(id++, AffinitySyncPacket.class,
            AffinitySyncPacket::toBytes, AffinitySyncPacket::new, AffinitySyncPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        INSTANCE.registerMessage(id++, CooldownSyncPacket.class,
            CooldownSyncPacket::toBytes, CooldownSyncPacket::new, CooldownSyncPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        // AuraSyncPacket removed in the aura-subsystem deletion: Covenant of the Seven
        // owns the aura state and renders its own HUD, so we no longer need to sync.
        // CrossCastRequestPacket (C2S) shifted down one slot; PROTOCOL_VERSION was bumped
        // to force a hard-fail at connect for clients on the old jar.
        INSTANCE.registerMessage(id++, CrossCastRequestPacket.class,
            CrossCastRequestPacket::toBytes, CrossCastRequestPacket::new, CrossCastRequestPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        INSTANCE.registerMessage(id++, SpellLoomExportPacket.class,
            SpellLoomExportPacket::toBytes, SpellLoomExportPacket::new, SpellLoomExportPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        INSTANCE.registerMessage(id++, SpellLoomResultPacket.class,
            SpellLoomResultPacket::toBytes, SpellLoomResultPacket::new, SpellLoomResultPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        INSTANCE.registerMessage(id++, SchoolMappingsSyncPacket.class,
            SchoolMappingsSyncPacket::toBytes, SchoolMappingsSyncPacket::new, SchoolMappingsSyncPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        // TransactionSyncPacket removed with the transaction receipt HUD: nothing on the
        // client consumed the snapshot any more. JournalSnapshotPacket shifted down one
        // slot, so PROTOCOL_VERSION was bumped to hard-fail old clients at connect.
        INSTANCE.registerMessage(id++, JournalSnapshotPacket.class,
            JournalSnapshotPacket::toBytes, JournalSnapshotPacket::new, JournalSnapshotPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        // 3.4.0: the Glyph Press and imported glyphs.
        INSTANCE.registerMessage(id++, GlyphPressActionPacket.class,
            GlyphPressActionPacket::toBytes, GlyphPressActionPacket::new, GlyphPressActionPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        INSTANCE.registerMessage(id++, GlyphPressResultPacket.class,
            GlyphPressResultPacket::toBytes, GlyphPressResultPacket::new, GlyphPressResultPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        INSTANCE.registerMessage(id++, GlyphCatalogHandshakePacket.class,
            GlyphCatalogHandshakePacket::toBytes, GlyphCatalogHandshakePacket::new, GlyphCatalogHandshakePacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        INSTANCE.registerMessage(id++, GlyphMappingSyncPacket.class,
            GlyphMappingSyncPacket::toBytes, GlyphMappingSyncPacket::new, GlyphMappingSyncPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        // 3.4.1: the live Iron's facts the client's glyph availability is decided from.
        INSTANCE.registerMessage(id++, GlyphLiveSyncPacket.class,
            GlyphLiveSyncPacket::toBytes, GlyphLiveSyncPacket::new, GlyphLiveSyncPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        // 3.4.1 review CONFIG-01: world settings, applied on the server and synced to every client.
        INSTANCE.registerMessage(id++, SettingsApplyPacket.class,
            SettingsApplyPacket::toBytes, SettingsApplyPacket::new, SettingsApplyPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        INSTANCE.registerMessage(id++, SettingsSyncPacket.class,
            SettingsSyncPacket::toBytes, SettingsSyncPacket::new, SettingsSyncPacket::handle,
            java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    /** ANS-LOW-015: defensive null-checks for early-login / mid-disconnect edge cases. */
    public static void sendToClient(Object msg, ServerPlayer player) {
        if (player == null || player.connection == null) return;
        INSTANCE.sendTo(msg, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    public static void sendToServer(Object msg) {
        INSTANCE.sendToServer(msg);
    }
}
