package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

enum FieldSite {
    MIRRORS("lunar_mirror_array", "lunar_archive"),
    PUMP("martian_pumping_station", "martian_pump"),
    CLOISTER("lunar_occult_cloister", "cloister_tablet"),
    SEISMIC("lunar_interferometer", "seismic_recorder"),
    ICE("martian_ice_exchange", "frost_manifest"),
    VENT("martian_ventilation_works", "ventilation_governor");

    final String id;
    final String station;

    FieldSite(String id, String station) {
        this.id = id;
        this.station = station;
    }

    Component title() {
        return Component.translatable("site.immersiveastra." + id);
    }

    static FieldSite forBlock(Block block) {
        var key = ForgeRegistries.BLOCKS.getKey(block);
        if (key != null && key.getNamespace().equals(ExampleMod.MODID)) {
            for (FieldSite site : values()) if (site.station.equals(key.getPath())) return site;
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
