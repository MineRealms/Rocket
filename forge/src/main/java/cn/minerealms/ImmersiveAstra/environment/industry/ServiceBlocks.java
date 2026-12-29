package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.function.Supplier;

public final class ServiceBlocks {
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, IA.MODID);
    public static final Supplier<Block> STATION = IA.BLOCKS.register("environmental_service", ServiceBlock::new);
    static final Supplier<BlockEntityType<ServiceTile>> TILE = TILES.register("environmental_service",
            () -> BlockEntityType.Builder.of(ServiceTile::new, STATION.get()).build(null));
    public static final Supplier<Item> FILTER = part("dust_filter", 64);
    public static final Supplier<Item> COOLANT = part("coolant_pack", 64);
    public static final Supplier<Item> KIT = IA.ITEMS.register("maintenance_kit", () -> new MaintenanceKit(new Item.Properties()) {
        @Override public void appendHoverText(ItemStack stack, Level context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("immersiveastra.service.maintenance_kit"));
        }
    });
    public static final Supplier<Item> DRONE = part("service_drone", 1);
    public static final Supplier<Item> COLLECTOR = part("storm_collector", 1);
    public static final Supplier<Item> DUST = part("storm_dust", 64);

    private ServiceBlocks() {}

    public static void register(IEventBus bus) {
        TILES.register(bus);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.level.ChunkEvent.Load event) -> {
                    if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level
                            && event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)
                        Industry.resumeChunk(level, chunk.getPos().toLong());
                });
        IA.ITEMS.register("environmental_service", () -> new BlockItem(STATION.get(), new Item.Properties()) {
            @Override public void appendHoverText(ItemStack stack, Level context, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("immersiveastra.service.power"));
                lines.add(Component.translatable("immersiveastra.service.controls"));
                lines.add(Component.translatable("immersiveastra.service.supply"));
            }
        });
    }

    private static Supplier<Item> part(String name, int limit) {
        return IA.ITEMS.register(name, () -> new Item(new Item.Properties().stacksTo(limit)) {
            @Override public void appendHoverText(ItemStack stack, Level context, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("immersiveastra.service." + name));
            }
        });
    }
}
