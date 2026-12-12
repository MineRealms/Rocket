package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraftforge.registries.ForgeRegistries;

enum FieldSite {
    MIRRORS("lunar_mirror_array", "lunar_archive"),
    PUMP("martian_pumping_station", "martian_pump"),
    CLOISTER("lunar_occult_cloister", "cloister_tablet"),
    SEISMIC("lunar_interferometer", "seismic_recorder"),
    ICE("martian_ice_exchange", "frost_manifest"),
    VENT("martian_ventilation_works", "ventilation_governor"),
    SCRIPTORIUM("lunar_shadow_scriptorium", CLOISTER),
    FOUNDRY("lunar_beacon_foundry", MIRRORS),
    HABITAT("martian_courtyard_habitat", VENT),
    CELLAR("martian_root_cellar", ICE),
    HARMONICS("lunar_resonance_hall", "lunar_sounding_table"),
    CITY("lunar_ancient_city", "lunar_city_atlas"),
    XENOBOTANY("lunar_alien_laboratory", "lunar_xenobotany_bench");

    static final BooleanProperty ANNEX = BooleanProperty.create("annex");

    final String id;
    final String station;

    final FieldSite instrument;

    FieldSite(String id, FieldSite instrument) {
        this.id = id;
        this.station = instrument.station;
        this.instrument = instrument;
    }

    FieldSite(String id, String station) {
        this.id = id;
        this.station = station;
        this.instrument = this;
    }

    Component title() {
        return Component.translatable("site.immersiveastra." + id);
    }

    static FieldSite forStation(BlockState state) {
        var key = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        boolean annex = state.getOptionalValue(ANNEX).orElse(false);
        if (key != null && key.getNamespace().equals(ExampleMod.MODID)) {
            for (FieldSite site : values()) {
                if (site.station.equals(key.getPath()) && annex == (site.instrument != site)) return site;
            }
        }
        return null;
    }

    static FieldSite forStructure(ResourceLocation key) {
        if (key != null && key.getNamespace().equals(ExampleMod.MODID)) {
            for (FieldSite site : values()) if (site.id.equals(key.getPath())) return site;
        }
        return null;
    }
}
