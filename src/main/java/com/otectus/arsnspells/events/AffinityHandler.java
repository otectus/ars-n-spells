package com.otectus.arsnspells.events;

import com.otectus.arsnspells.affinity.SchoolKeys;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.data.AffinityData;
import com.otectus.arsnspells.data.AttachmentTypes;
import com.otectus.arsnspells.network.AffinitySyncPayload;
import com.otectus.arsnspells.network.PacketHandler;
import com.otectus.arsnspells.util.SpellAnalysis;
import net.minecraft.server.level.ServerPlayer;

/**
 * Ars-side affinity accrual, credited once per resolved root cast at the resolver's
 * expenditure boundary ({@code MixinSpellResolverMana}) rather than on {@code SpellCastEvent}.
 * {@link SpellAnalysis#deriveSchool} reduces the spell's first effect glyph to a heuristic
 * school word, which {@link SchoolKeys#fromArsSchool} maps to the canonical school id so an
 * Ars fireball accrues the same {@code irons_spellbooks:fire} track an Iron's fireball does.
 *
 * <p>Iron's-independent: safe when Iron's Spellbooks is absent.
 */
public class AffinityHandler {
    public static void credit(ServerPlayer player, com.hollingsworth.arsnouveau.api.spell.Spell spell,
                              com.hollingsworth.arsnouveau.api.spell.SpellContext context) {
        if (!AnsConfig.ENABLE_AFFINITY_SYSTEM.get()) {
            return;
        }
        // The cast's own context decides: an explicit school stamped by the cross-cast
        // replaces the glyph school, and a native cast carries none.
        String key = SpellAnalysis.analyze(spell, context).schoolKey();
        if (!com.otectus.arsnspells.util.SchoolKeys.GENERIC.equals(key)) {
            AffinityData data = player.getData(AttachmentTypes.AFFINITY.get());
            data.addLevel(key, 1);
            PacketHandler.sendToClient(new AffinitySyncPayload(key, data.getLevel(key)), player);
        }
    }
}
