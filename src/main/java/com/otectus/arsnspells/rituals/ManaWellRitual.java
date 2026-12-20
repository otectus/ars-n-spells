package com.otectus.arsnspells.rituals;

import com.hollingsworth.arsnouveau.api.ritual.AbstractRitual;
import com.otectus.arsnspells.bridge.BridgeManager;
import com.otectus.arsnspells.config.AnsConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * ANS-HIGH-002: routes the mana grant through {@link BridgeManager}. See
 * {@link ManaInfusionRitual} for the full rationale.
 */
public class ManaWellRitual extends AbstractRitual {
    /** Registry path shared by the ritual id, its tablet item, and its assets. */
    public static final String REGISTRY_PATH = "mana_well";

    @Override
    protected void tick() {
        if (this.getWorld() == null || this.getWorld().isClientSide()) {
            return;
        }
        int range = AnsConfig.MANA_WELL_RANGE.get();
        AABB area = new AABB(this.getPos()).inflate(range);
        float regenRate = AnsConfig.MANA_WELL_REGEN_RATE.get().floatValue();

        applyWellRegen(
            this.getWorld().players(),
            area,
            regenRate,
            com.otectus.arsnspells.compat.ChronomancyCompat::isManaRegenFrozen,
            (player, rate) -> BridgeManager.getBridge().addMana(player, rate)
        );
    }

    /**
     * ANS-17: periodic Mana Well regeneration participates in mana-regen stasis (Chronomancy
     * freeze) while leaving unfrozen recipients and one-shot Mana Infusion unaffected.
     */
    static <P> void applyWellRegen(Iterable<? extends P> players,
                                   java.util.function.Predicate<P> inRange,
                                   float regenRate,
                                   java.util.function.Predicate<P> isFrozen,
                                   java.util.function.BiConsumer<P, Float> credit) {
        if (players == null || !Float.isFinite(regenRate) || regenRate <= 0.0f) {
            return;
        }
        for (P player : players) {
            if (player == null || !inRange.test(player)) {
                continue;
            }
            if (isFrozen != null && isFrozen.test(player)) {
                continue;
            }
            credit.accept(player, regenRate);
        }
    }

    static void applyWellRegen(Iterable<? extends Player> players,
                               AABB area,
                               float regenRate,
                               java.util.function.Predicate<Player> isFrozen,
                               java.util.function.BiConsumer<Player, Float> credit) {
        applyWellRegen(players, p -> area != null && area.intersects(p.getBoundingBox()), regenRate, isFrozen, credit);
    }

    @Override
    public void onEnd() {}

    @Override
    public ResourceLocation getRegistryName() {
        return ResourceLocation.fromNamespaceAndPath("ars_n_spells", REGISTRY_PATH);
    }
}
