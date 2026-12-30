package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.catalog.CreativeInventory;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraftforge.common.CreativeModeTabRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Leave alternate inventory screens and other mods' registry queries alone.
@Mixin(value = CreativeModeInventoryScreen.class, priority = 900, remap = false)
abstract class CreativeInventoryMixin {
    @Redirect(method = {"init()V", "m_7856_()V"}, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/common/CreativeModeTabRegistry;getSortedCreativeModeTabs()Ljava/util/List;"))
    private List<CreativeModeTab> ia$groupCatalog() {
        return CreativeInventory.screenTabs(CreativeModeTabRegistry.getSortedCreativeModeTabs());
    }
}
