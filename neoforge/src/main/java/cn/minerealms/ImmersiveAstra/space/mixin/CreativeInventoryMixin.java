package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.catalog.CreativeInventory;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeInventoryMixin {
    // NeoForge drops empty categories. Align pages after that filter, before the screen splits the list.
    @ModifyExpressionValue(method = "init()V", require = 0,
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/common/CreativeModeTabRegistry;getSortedCreativeModeTabs()Ljava/util/List;")),
            at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;toList()Ljava/util/List;", ordinal = 0))
    private List<CreativeModeTab> ia$groupCatalog(List<CreativeModeTab> categories) {
        return CreativeInventory.screenTabs(categories);
    }
}
