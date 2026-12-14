package cn.minerealms.ImmersiveAstra.environment.settlement;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraftforge.event.entity.player.PlayerSetSpawnEvent;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Consumer;
import java.util.function.Supplier;

public final class HabitatCivic {
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, IA.MODID);
    public static final RegistryObject<SleepingBag> SLEEPING_BAG =
            equipment("sleeping_bag", () -> new SleepingBag(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN)
                    .strength(.3f).sound(SoundType.WOOL).noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final RegistryObject<StationRespawnAnchor> RESPAWN_ANCHOR =
            equipment("station_respawn_anchor", () -> new StationRespawnAnchor(facility(MapColor.COLOR_CYAN)
                    .sound(SoundType.METAL).lightLevel(state -> 5)));

    public static final RegistryObject<HabitatBerth> BERTH =
            block("berth", () -> new HabitatBerth(facility(MapColor.COLOR_BLUE).lightLevel(state -> 3)));
    public static final RegistryObject<HabitatService> SERVICE =
            block("service", () -> new HabitatService(facility(MapColor.COLOR_CYAN).lightLevel(state -> 5)));
    public static final RegistryObject<ProvisionCounter> COUNTER =
            block("counter", () -> new ProvisionCounter(facility(MapColor.TERRACOTTA_ORANGE)));
    public static final RegistryObject<Item> RATION = IA.ITEMS.register("habitat_civic_ration",
            () -> new Item(new Item.Properties().food(new FoodProperties.Builder().nutrition(6).saturationMod(.45f).build())));
    public static final RegistryObject<Item> CHARTER = IA.ITEMS.register("habitat_civic_charter",
            () -> new CivicCharter(new Item.Properties().stacksTo(1)));

    static final RegistryObject<BlockEntityType<HabitatService.Tile>> SERVICE_TILE = TILES.register("habitat_civic_service",
            () -> BlockEntityType.Builder.of(HabitatService.Tile::new, SERVICE.get()).build(null));
    static final RegistryObject<BlockEntityType<ProvisionCounter.Tile>> COUNTER_TILE = TILES.register("habitat_civic_counter",
            () -> BlockEntityType.Builder.of(ProvisionCounter.Tile::new, COUNTER.get()).build(null));

    private HabitatCivic() {}

    public static void register(IEventBus bus) {
        TILES.register(bus);
        MinecraftForge.EVENT_BUS.addListener(CivicCharter::assignResident);
        MinecraftForge.EVENT_BUS.addListener(HabitatCivic::guardRespawn);
    }

    public static void display(CreativeModeTab.Output output) {
        output.accept(BERTH.get());
        output.accept(SLEEPING_BAG.get());
        output.accept(RESPAWN_ANCHOR.get());
        output.accept(SERVICE.get());
        output.accept(COUNTER.get());
        output.accept(CHARTER.get());
        output.accept(RATION.get());
    }

    public static void recipes(Consumer<FinishedRecipe> provider) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        int hv = GTValues.HV;
        int ev = GTValues.EV;
        assembler.recipeBuilder(id("habitat_civic_berth"))
                .inputItems(GTMachines.HULL[hv].asStack())
                .inputItems(CustomTags.HV_CIRCUITS, 1)
                .inputItems(Items.WHITE_WOOL, 4)
                .outputItems(BERTH.get().asItem()).EUt(GTValues.VA[hv]).duration(180).save(provider);
        assembler.recipeBuilder(id("habitat_civic_service"))
                .inputItems(GTMachines.HULL[hv].asStack())
                .inputItems(CustomTags.HV_CIRCUITS, 1)
                .inputItems(GTItems.ELECTRIC_PUMP_HV.asStack())
                .inputItems(LunarContent.SUPPLY_CARTRIDGE.get())
                .outputItems(SERVICE.get().asItem()).EUt(GTValues.VA[hv]).duration(200).save(provider);
        assembler.recipeBuilder(id("station_respawn_anchor"))
                .inputItems(GTMachines.HULL[ev].asStack())
                .inputItems(CustomTags.EV_CIRCUITS, 2)
                .inputItems(GTItems.FIELD_GENERATOR_EV.asStack())
                .inputItems(Items.ENDER_PEARL, 2)
                .outputItems(RESPAWN_ANCHOR.get().asItem()).EUt(GTValues.VA[ev]).duration(360).save(provider);
        assembler.recipeBuilder(id("habitat_civic_counter"))
                .inputItems(GTMachines.HULL[ev].asStack())
                .inputItems(CustomTags.EV_CIRCUITS, 1)
                .inputItems(Items.SMOKER)
                .outputItems(COUNTER.get().asItem()).EUt(GTValues.VA[ev]).duration(220).save(provider);
    }

    static boolean offworld(Level level) {
        String namespace = level.dimension().location().getNamespace();
        return "gcyr".equals(namespace) || "immersiveastra".equals(namespace);
    }

    private static void guardRespawn(PlayerSetSpawnEvent event) {
        if (event.isForced() || event.getNewSpawn() == null || !(event.getEntity() instanceof ServerPlayer player)) return;
        ServerLevel target = player.getServer().getLevel(event.getSpawnLevel());
        if (target == null) return;
        Block block = target.getBlockState(event.getNewSpawn()).getBlock();
        if (block instanceof SleepingBag || offworld(target) && (block instanceof BedBlock || block instanceof HabitatBerth)) {
            event.setCanceled(true);
        }
    }

    static boolean livable(ServerLevel level, BlockPos pos) {
        var environment = Habitats.sample(level, pos);
        return environment.breathable() && environment.temperate();
    }

    static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(IA.MODID, name);
    }

    private static BlockBehaviour.Properties facility(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(3f, 5f)
                .pushReaction(PushReaction.BLOCK)
                .requiresCorrectToolForDrops();
    }

    private static <B extends Block> RegistryObject<B> block(String name, Supplier<B> factory) {
        return equipment("habitat_civic_" + name, factory);
    }

    private static <B extends Block> RegistryObject<B> equipment(String id, Supplier<B> factory) {
        var block = IA.BLOCKS.register(id, factory);
        IA.ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }
}
