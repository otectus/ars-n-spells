package com.otectus.arsnspells.network;

import com.otectus.arsnspells.ArsNSpells;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * NeoForge 1.21.1 payload handler â€” replaces the Forge SimpleChannel rig
 * from 1.20.1. Registration runs on the mod bus
 * ({@link RegisterPayloadHandlersEvent}); broadcast helpers wrap
 * {@link PacketDistributor}.
 *
 * <p>All payloads register unconditionally: registering a payload on only one
 * side (e.g. Iron's-gated) makes channel negotiation fail whenever server and
 * client disagree on Iron's presence. The handlers themselves no-op safely
 * when the relevant integration is absent.
 */
public final class PacketHandler {
    /**
     * Bumped on protocol-breaking changes. Server and client must match exactly:
     * a mismatch fails channel negotiation and refuses the connection, which is the
     * intended behaviour â€” a partial payload set would desync silently instead.
     *
     * <p>History: "2" = 3.0.x line (loom payload added).
     * "4" = affinity_bulk_sync added, replacing the one-packet-per-school burst
     *       the full resyncs sent on login / respawn / dimension change.
     * "3" = 3.2.0 parity pass â€” cross_cast_request added, restoring the
     * server-authoritative cast path from the 1.20.1 build.
     * "6" = transaction_sync removed along with the transaction receipt HUD.
     */
    // 7: carrier revisions cover all native item components, matching Forge's full-NBT check.
    // 8: spell_loom_export carries the requested spell school and the set-school action, and the
    //    cross_spells component's stream codec gained the entry's school; an old client would
    //    misdecode both, so it must be refused at negotiation.
    // 9: 3.4.0. cross_cast_request carries the client's aim and claimed target (CastTargetHint),
    //    and the imported-glyph catalog/behaviour payloads and the Glyph Press payloads were added.
    //    An 8 client would misdecode the request, so negotiation must refuse it.
    // 10: 3.4.1. The glyph behaviour payload carries each spell's live facts (maximum, school,
    //    learning) after the variants; a 9 client would misread them, so it is refused instead.
    // 3.4.1 review CONFIG-01: 10 -> 11 for the settings apply/sync payloads.
    // 12: 3.4.2 (audit ANS-007). The settings snapshot carries the client presentation policy.
    // 13: 3.4.2. Imported spell facts also carry the authoritative live minimum for browser explanations.
    // 15: 3.5.0. GlyphPressMenu ContainerData carries jobGeneration; affinity bulk sync supports chunked snapshots.
    public static final String PROTOCOL_VERSION = "15";

    private PacketHandler() {}

    public static void onRegisterPayloadHandlers(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar reg = event.registrar(PROTOCOL_VERSION);
        reg.playToClient(SchoolMappingsSyncPayload.TYPE, SchoolMappingsSyncPayload.STREAM_CODEC, SchoolMappingsSyncPayload::handleOnClient);
        reg.playToClient(SpellLoomResultPayload.TYPE, SpellLoomResultPayload.STREAM_CODEC, SpellLoomResultPayload::handleOnClient);
        reg.playToClient(AffinitySyncPayload.TYPE, AffinitySyncPayload.STREAM_CODEC,
            AffinitySyncPayload::handleOnClient);
        reg.playToClient(AffinityBulkSyncPayload.TYPE, AffinityBulkSyncPayload.STREAM_CODEC,
            AffinityBulkSyncPayload::handleOnClient);
        reg.playToClient(CooldownSyncPayload.TYPE, CooldownSyncPayload.STREAM_CODEC,
            CooldownSyncPayload::handleOnClient);
        reg.playToClient(ResonanceSyncPayload.TYPE, ResonanceSyncPayload.STREAM_CODEC,
            ResonanceSyncPayload::handleOnClient);
        reg.playToServer(SpellLoomExportPayload.TYPE, SpellLoomExportPayload.STREAM_CODEC,
            SpellLoomExportPayload::handleOnServer);
        reg.playToServer(CrossCastRequestPayload.TYPE, CrossCastRequestPayload.STREAM_CODEC,
            CrossCastRequestPayload::handleOnServer);

        reg.playToClient(JournalSnapshotPayload.TYPE, JournalSnapshotPayload.STREAM_CODEC, JournalSnapshotPayload::handleOnClient);
        // 3.4.0: imported Iron's glyphs and the Glyph Press.
        reg.playToClient(ImportedGlyphSyncPayload.TYPE, ImportedGlyphSyncPayload.STREAM_CODEC, ImportedGlyphSyncPayload::handleOnClient);
        // 3.4.0: the Glyph Press's two buttons and their outcome.
        reg.playToServer(GlyphPressActionPayload.TYPE, GlyphPressActionPayload.STREAM_CODEC, GlyphPressActionPayload::handleOnServer);
        reg.playToClient(GlyphPressResultPayload.TYPE, GlyphPressResultPayload.STREAM_CODEC, GlyphPressResultPayload::handleOnClient);
        // 3.4.1 review CONFIG-01: world settings, applied on the server and synced to every client.
        reg.playToServer(SettingsApplyPayload.TYPE, SettingsApplyPayload.STREAM_CODEC, SettingsApplyPayload::handleOnServer);
        reg.playToClient(SettingsSyncPayload.TYPE, SettingsSyncPayload.STREAM_CODEC, SettingsSyncPayload::handleOnClient);

        ArsNSpells.LOGGER.info("Registered payload handlers (protocol={})", PROTOCOL_VERSION);
    }

    public static <T extends CustomPacketPayload> void sendToClient(T payload, ServerPlayer player) {
        if (player == null || player.connection == null) return;
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static <T extends CustomPacketPayload> void sendToServer(T payload) {
        PacketDistributor.sendToServer(payload);
    }
}
