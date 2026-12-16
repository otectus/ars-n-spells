package com.otectus.arsnspells.mixin.gametest;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * GameTest-only workaround for Ars Curio Spellbook 1.1.0 on dedicated servers, where
 * {@code CurioBookSyncPacket#lambda$handle$0()} directly references client-only
 * {@code Minecraft}/{@code Screen}/{@code CurioSpellBookScreen} inside the packet class and
 * trips {@code RuntimeDistCleaner} during {@code ModNetwork.register()}. Never applied in normal
 * gameplay: gated on {@code -Dans.gametest.castProbe=true} in {@code ArsNSpellsMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.codex.arscuriospellbook.network.CurioBookSyncPacket", remap = false)
public abstract class MixinCurioBookSyncPacketDevDist {
    /**
     * @author ars_n_spells
     * @reason Dedicated-server GameTest harness cannot load client-only Screen inside CurioBookSyncPacket.
     */
    @Overwrite(remap = false)
    private void lambda$handle$0() {
    }
}
