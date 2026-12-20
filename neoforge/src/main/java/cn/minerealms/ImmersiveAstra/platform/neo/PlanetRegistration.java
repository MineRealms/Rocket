package cn.minerealms.ImmersiveAstra.platform.neo;

import cn.minerealms.ImmersiveAstra.gcyr.worldgen.LunarCraterFeature;
import cn.minerealms.ImmersiveAstra.planetary.PlanetContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PlanetRegistration {
    private PlanetRegistration() {}

    public static void register(IEventBus bus) {
        DeferredRegister<Block> blocks = DeferredRegister.create(Registries.BLOCK, "immersiveastra");
        DeferredRegister<Item> items = DeferredRegister.create(Registries.ITEM, "immersiveastra");
        PlanetContent.register(blocks::register, items::register, Workstation::new, TransparentBlock::new);
        blocks.register(bus);
        items.register(bus);
        DeferredRegister<Feature<?>> features = DeferredRegister.create(Registries.FEATURE, "immersiveastra");
        features.register("lunar_craters", LunarCraterFeature::new);
        features.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> {
                    if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer player &&
                            cn.minerealms.ImmersiveAstra.planetary.shared.FieldStation.use(player,e.getPos(),e.getHand())) {
                        e.setCanceled(true);
                        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                    }
                });
    }

    private static final class Workstation extends PlanetContent.Workstation {
        private static final com.mojang.serialization.MapCodec<Workstation> CODEC = simpleCodec(Workstation::new);

        @Override
        public com.mojang.serialization.MapCodec<Workstation> codec() {
            return CODEC;
        }

        private Workstation(Properties properties) {
            super(properties);
        }
    }
}
