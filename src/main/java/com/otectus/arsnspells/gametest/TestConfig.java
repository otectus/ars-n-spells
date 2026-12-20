package com.otectus.arsnspells.gametest;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.otectus.arsnspells.config.AnsConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.fml.config.ModConfig;

import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/** GameTest settings use in-memory copies. Forge retains ownership of its watched files. */
@Mod.EventBusSubscriber(modid = "ars_n_spells")
final class TestConfig {
    private static final Set<String> TEST_MODS = Set.of("ars_n_spells", "irons_spellbooks", "ars_nouveau");
    private static ModConfig ansFile;
    private static CommentedConfig ansMemory;

    private TestConfig() {}

    static <T> void set(ForgeConfigSpec.ConfigValue<T> value, T wanted) {
        if (!Objects.equals(value.get(), wanted)) value.set(wanted);
        AnsConfig.refreshResolvedPolicies();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void isolate(ServerStartedEvent event) {
        if (!Boolean.getBoolean("ans.gametest.castProbe")) return;
        for (var configs : ConfigTracker.INSTANCE.configSets().values()) {
            for (ModConfig config : configs) {
                ForgeConfigSpec spec = AnsConfig.unwrapSpec(config.getSpec());
                if (!TEST_MODS.contains(config.getModId()) || config.getConfigData() == null
                        || spec == null) continue;
                CommentedConfig memory = CommentedConfig.copy(config.getConfigData());
                spec.setConfig(memory);
                if (com.otectus.arsnspells.config.AnsClientConfig.isServerSpec(config)) {
                    ansFile = config;
                    ansMemory = memory;
                }
            }
        }
    }

    /** The one persistence scenario exercises Forge's actual attached file. */
    static <T> T withPersistedSettings(Supplier<T> action) {
        if (ansFile == null || ansMemory == null) throw new IllegalStateException("GameTest config was not isolated");
        ForgeConfigSpec spec = AnsConfig.unwrapSpec(ansFile.getSpec());
        if (spec == null) throw new IllegalStateException("GameTest config spec could not be unwrapped");
        spec.setConfig(ansFile.getConfigData());
        try {
            return action.get();
        } finally {
            spec.setConfig(ansMemory);
            AnsConfig.refreshResolvedPolicies();
        }
    }
}
