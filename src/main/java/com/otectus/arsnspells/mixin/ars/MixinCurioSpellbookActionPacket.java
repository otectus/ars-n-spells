package com.otectus.arsnspells.mixin.ars;

import com.hollingsworth.arsnouveau.api.spell.ISpellCaster;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.otectus.arsnspells.compat.curios.CurioSpellbookCastScope;
import com.otectus.arsnspells.compat.curios.CuriosAccess;
import com.otectus.arsnspells.equipment.EquipmentIntegration;
import com.otectus.arsnspells.events.EquipmentHandler;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Ensures Ars Curio Spellbook's server-side quick-cast reconciles immediate shared-pool tier /
 * max-mana contributions (after {@code refreshArsBookProgress}) and scopes the worn Curios book so
 * {@code SpellResolver} restores {@code SpellContext.casterTool}.
 */
@Pseudo
@Mixin(targets = "com.codex.arscuriospellbook.network.CurioSpellbookActionPacket", remap = false)
public abstract class MixinCurioSpellbookActionPacket {
    @WrapOperation(
        method = "apply(Lnet/minecraft/server/level/ServerPlayer;)V",
        at = @At(
            value = "INVOKE",
            target = "Lcom/hollingsworth/arsnouveau/api/spell/ISpellCaster;castSpell(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/network/chat/Component;Lcom/hollingsworth/arsnouveau/api/spell/Spell;)Lnet/minecraft/world/InteractionResultHolder;"
        ),
        require = 0
    )
    private InteractionResultHolder<ItemStack> ans$wrapCurioSpellbookCast(
            ISpellCaster caster,
            Level level,
            LivingEntity shooter,
            InteractionHand hand,
            Component invalidMessage,
            Spell spell,
            Operation<InteractionResultHolder<ItemStack>> original) {
        if (!(shooter instanceof ServerPlayer player)) {
            return original.call(caster, level, shooter, hand, invalidMessage, spell);
        }
        EquipmentIntegration.clearCache(player);
        EquipmentHandler.recomputeContributions(player);
        ItemStack curioBook = CuriosAccess.findEquippedArsSpellBook(player)
            .map(CuriosAccess.EquippedSlot::stack)
            .orElse(ItemStack.EMPTY);
        boolean pushed = CurioSpellbookCastScope.push(player.getUUID(), curioBook);
        try {
            return original.call(caster, level, shooter, hand, invalidMessage, spell);
        } finally {
            if (pushed) {
                CurioSpellbookCastScope.pop(player.getUUID());
            }
        }
    }
}
