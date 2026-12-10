package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** GTM 7.5.3's dynamic input overload accepts the item form of a building block. */
@Pseudo
@Mixin(targets = "net.mordgren.gtca.data.recipe.permachine.SpaceInfrastructureRecipes", remap = false)
abstract class GtcaFoundationRecipeMixin {
    @ModifyArg(method = "casings(Ljava/util/function/Consumer;)V", at = @At(value = "INVOKE", target =
            "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;inputItems(Ljava/lang/Object;I)"
                    + "Lcom/gregtechceu/gtceu/data/recipe/builder/GTRecipeBuilder;"), index = 0, require = 0)
    private static Object immersiveastra$useBlockItem(Object input) {
        return input instanceof Block block ? block.asItem() : input;
    }
}
