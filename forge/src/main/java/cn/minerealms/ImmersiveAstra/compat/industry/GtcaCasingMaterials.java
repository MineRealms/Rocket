package cn.minerealms.ImmersiveAstra.compat.industry;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.data.chemical.material.event.PostMaterialEvent;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

import static com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags.GENERATE_FRAME;
import static com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags.GENERATE_GEAR;
import static com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags.GENERATE_ROTOR;

/** Enables the material forms consumed by GTCA's purification casing recipes. */
public final class GtcaCasingMaterials {
    private GtcaCasingMaterials() {}

    public static void init(IEventBus bus) {
        if (ModList.get().isLoaded("gtca")) bus.addListener(GtcaCasingMaterials::addCasingForms);
    }

    private static void addCasingForms(PostMaterialEvent event) {
        var materials = GTCEuAPI.materialManager;
        var hastelloyN = materials.getMaterial("gtca:hastelloy_n");
        if (hastelloyN != null) hastelloyN.addFlags(GENERATE_FRAME, GENERATE_ROTOR);

        var hastelloyC276 = materials.getMaterial("gtca:hastealloy_276");
        if (hastelloyC276 != null) hastelloyC276.addFlags(GENERATE_GEAR);
        GTMaterials.HastelloyX.addFlags(GENERATE_ROTOR);
    }
}
