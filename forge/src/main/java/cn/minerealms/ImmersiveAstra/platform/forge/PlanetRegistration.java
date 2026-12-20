package cn.minerealms.ImmersiveAstra.platform.forge;

import cn.minerealms.ImmersiveAstra.gcyr.worldgen.LunarCraterFeature;
import cn.minerealms.ImmersiveAstra.planetary.PlanetContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;

public final class PlanetRegistration {
    private PlanetRegistration() {}

    public static void register(IEventBus bus) {
        DeferredRegister<Block> blocks = DeferredRegister.create(Registries.BLOCK, "immersiveastra");
        DeferredRegister<Item> items = DeferredRegister.create(Registries.ITEM, "immersiveastra");
        PlanetContent.register(blocks::register, items::register, Workstation::new, GlassBlock::new);
        blocks.register(bus);
        items.register(bus);
        DeferredRegister<Feature<?>> features = DeferredRegister.create(Registries.FEATURE, "immersiveastra");
        features.register("lunar_craters", LunarCraterFeature::new);
        features.register(bus);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> {
                    if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer player &&
                            cn.minerealms.ImmersiveAstra.planetary.shared.FieldStation.use(player,e.getPos(),e.getHand())) {
                        e.setCanceled(true);
                        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                    }
                });
    }

    private static final class Workstation extends PlanetContent.Workstation {
        private Workstation(Properties properties) {
            super(properties);
        }
    }
}
