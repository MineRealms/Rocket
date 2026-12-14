package cn.minerealms.ImmersiveAstra.environment.settlement;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.lunar.LunarSystems;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.SoundType;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import java.util.function.Supplier;

import java.util.function.Consumer;
import java.util.function.Supplier;

public final class HabitatCivic {
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    public static final Supplier<SleepingBag> SLEEPING_BAG =
            equipment("sleeping_bag", () -> new SleepingBag(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN)
                    .strength(.3f).sound(SoundType.WOOL).noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final Supplier<StationRespawnAnchor> RESPAWN_ANCHOR =
            equipment("station_respawn_anchor", () -> new StationRespawnAnchor(facility(MapColor.COLOR_CYAN)
                    .sound(SoundType.METAL).lightLevel(state -> 5)));

    public static final java.util.function.Supplier<HabitatBerth> BERTH =
            block("berth", () -> new HabitatBerth(facility(MapColor.COLOR_BLUE).lightLevel(state -> 3)));
    public static final java.util.function.Supplier<HabitatService> SERVICE =
            block("service", () -> new HabitatService(facility(MapColor.COLOR_CYAN).lightLevel(state -> 5)));
    public static final java.util.function.Supplier<ProvisionCounter> COUNTER =
            block("counter", () -> new ProvisionCounter(facility(MapColor.TERRACOTTA_ORANGE)));
    public static final java.util.function.Supplier<Item> RATION = Astra.ITEMS.register("habitat_civic_ration",
            () -> new Item(new Item.Properties().food(new FoodProperties.Builder().nutrition(6).saturationModifier(.45f).build())));
    public static final java.util.function.Supplier<Item> CHARTER = Astra.ITEMS.register("habitat_civic_charter",
            () -> new CivicCharter(new Item.Properties().stacksTo(1)));

    static final java.util.function.Supplier<BlockEntityType<HabitatService.Tile>> SERVICE_TILE = TILES.register("habitat_civic_service",
            () -> BlockEntityType.Builder.of(HabitatService.Tile::new, SERVICE.get()).build(null));
    static final java.util.function.Supplier<BlockEntityType<ProvisionCounter.Tile>> COUNTER_TILE = TILES.register("habitat_civic_counter",
            () -> BlockEntityType.Builder.of(ProvisionCounter.Tile::new, COUNTER.get()).build(null));

    private HabitatCivic() {}

    public static void register(IEventBus bus) {
        bus.addListener(ProvisionCounter::capabilities);
        bus.addListener(HabitatService::capabilities);
        TILES.register(bus);
        NeoForge.EVENT_BUS.addListener(CivicCharter::assignResident);
        NeoForge.EVENT_BUS.addListener(HabitatCivic::guardRespawn);
        NeoForge.EVENT_BUS.addListener(SleepingBag::allowAlienSleep);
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

    public static void recipes(RecipeOutput provider) {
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
                .inputItems(LunarSystems.SUPPLY_CARTRIDGE.get())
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
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, name);
    }

    private static BlockBehaviour.Properties facility(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(3f, 5f)
                .pushReaction(PushReaction.BLOCK)
                .requiresCorrectToolForDrops();
    }

    private static <B extends Block> java.util.function.Supplier<B> block(String name, Supplier<B> factory) {
        return equipment("habitat_civic_" + name, factory);
    }

    private static <B extends Block> Supplier<B> equipment(String id, Supplier<B> factory) {
        var block = Astra.BLOCKS.register(id, factory);
        Astra.ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }
}
