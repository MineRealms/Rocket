package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Supplier;

public final class ServiceBlocks {
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    public static final Supplier<Block> STATION = Astra.BLOCKS.register("environmental_service", ServiceBlock::new);
    static final Supplier<BlockEntityType<ServiceTile>> TILE = TILES.register("environmental_service",
            () -> BlockEntityType.Builder.of(ServiceTile::new, STATION.get()).build(null));
    public static final Supplier<Item> FILTER = part("dust_filter", 64);
    public static final Supplier<Item> COOLANT = part("coolant_pack", 64);
    public static final Supplier<Item> KIT = Astra.ITEMS.register("maintenance_kit", () -> new MaintenanceKit(new Item.Properties()) {
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("immersiveastra.service.maintenance_kit"));
        }
    });
    public static final Supplier<Item> DRONE = part("service_drone", 1);
    public static final Supplier<Item> COLLECTOR = part("storm_collector", 1);
    public static final Supplier<Item> DUST = part("storm_dust", 64);

    private ServiceBlocks() {}

    public static void register(IEventBus bus) {
        TILES.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.level.ChunkEvent.Load event) -> {
                    if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level
                            && event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)
                        Industry.resumeChunk(level, chunk.getPos().toLong());
                });
        bus.addListener(ServiceTile::capabilities);
        Astra.ITEMS.register("environmental_service", () -> new BlockItem(STATION.get(), new Item.Properties()) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("immersiveastra.service.power"));
                lines.add(Component.translatable("immersiveastra.service.controls"));
                lines.add(Component.translatable("immersiveastra.service.supply"));
            }
        });
    }

    private static Supplier<Item> part(String name, int limit) {
        return Astra.ITEMS.register(name, () -> new Item(new Item.Properties().stacksTo(limit)) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("immersiveastra.service." + name));
            }
        });
    }
}
