package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.IMaterialProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** GTCA can register titanium ore before GCYR adds its default property. */
@Pseudo
@Mixin(targets = "argent_matter.gcyr.common.data.material.GCYRMaterials", remap = false)
abstract class GcyrOrePropertyMixin {
    @Redirect(method = "modifyMaterials()V", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/api/data/chemical/material/Material;setProperty("
                    + "Lcom/gregtechceu/gtceu/api/data/chemical/material/properties/PropertyKey;"
                    + "Lcom/gregtechceu/gtceu/api/data/chemical/material/properties/IMaterialProperty;)V"), require = 0)
    private static <T extends IMaterialProperty> void immersiveastra$preserveExistingOre(
            Material material, PropertyKey<T> key, T property) {
        if (key != PropertyKey.ORE || !material.hasProperty(key)) material.setProperty(key, property);
    }
}
