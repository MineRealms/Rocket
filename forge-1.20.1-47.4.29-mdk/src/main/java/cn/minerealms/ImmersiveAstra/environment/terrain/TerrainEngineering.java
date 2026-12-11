package cn.minerealms.ImmersiveAstra.environment.terrain;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Consumer;

/** Survivor-facing terrain survey and construction equipment. */
public final class TerrainEngineering {
    public static final RegistryObject<Block> ROAD = ExampleMod.BLOCKS.register("terrain_road",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(2.0F, 6.0F)
                    .requiresCorrectToolForDrops().speedFactor(1.2F)));
    public static final RegistryObject<Item> ROAD_ITEM = ExampleMod.ITEMS.register("terrain_road",
            () -> new BlockItem(ROAD.get(), new Item.Properties()));
    public static final RegistryObject<Item> SURVEY = ExampleMod.ITEMS.register("terrain_surveyor", TerrainSurveyor::new);
    public static final RegistryObject<Item> POWER_CELL = ExampleMod.ITEMS.register("terrain_power_cell",
            () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> SOIL_MIX = ExampleMod.ITEMS.register("terrain_soil_mix",
            () -> new Item(new Item.Properties()));

    private TerrainEngineering() { }

    public static void register(IEventBus bus) {
        MinecraftForge.EVENT_BUS.register(TerrainEngineering.class);
    }

    public static void display(Consumer<ItemStack> add) {
        for (var item : java.util.List.of(SURVEY, POWER_CELL, SOIL_MIX, ROAD_ITEM)) add.accept(new ItemStack(item.get()));
    }

    public static void recipes(Consumer<FinishedRecipe> provider) {
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("surveyor"))
                .inputItems(CustomTags.IV_CIRCUITS, 1).inputItems(GTItems.SENSOR_HV.asStack())
                .inputItems(Items.COMPASS).inputItems(Items.IRON_PICKAXE)
                .outputItems(SURVEY.get()).duration(320).EUt(GTValues.VA[GTValues.IV]).save(provider);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("power_cell"))
                .inputItems(Items.COPPER_INGOT, 2).inputItems(Items.REDSTONE, 4)
                .outputItems(POWER_CELL.get(), 4).duration(120).EUt(GTValues.VA[GTValues.HV]).save(provider);
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("road"))
                .inputItems(Blocks.STONE.asItem(), 4).inputItems(Blocks.GRAVEL.asItem(), 2)
                .outputItems(ROAD_ITEM.get(), 8).duration(160).EUt(GTValues.VA[GTValues.HV]).save(provider);
        GTRecipeTypes.MIXER_RECIPES.recipeBuilder(id("soil_mix"))
                .inputItems(Items.BONE_MEAL, 2).inputItems(Items.DRIED_KELP, 2).inputItems(Blocks.MUD.asItem(), 4)
                .outputItems(SOIL_MIX.get(), 8).duration(160).EUt(GTValues.VA[GTValues.EV]).save(provider);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "terrain_" + name);
    }

    @SubscribeEvent
    public static void selectFirst(PlayerInteractEvent.LeftClickBlock event) {
        if (!event.getItemStack().is(SURVEY.get()) || event.getEntity().isSpectator()) return;
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer player
                && event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START) {
            TerrainSurveyor.select(player, event.getItemStack(), event.getPos(), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.MONITOR)
    public static void onPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !TerrainPlan.supported(level) || event.getEntity() == null) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multiple) {
            for (var snapshot : multiple.getReplacedBlockSnapshots()) {
                TerrainData.of(level.getServer()).trackPlacement(level, snapshot.getPos(), snapshot.getCurrentBlock());
            }
        } else {
            TerrainData.of(level.getServer()).trackPlacement(level, event.getPos(), event.getPlacedBlock());
        }
    }

    @SubscribeEvent(priority = EventPriority.MONITOR)
    public static void onBroken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && TerrainPlan.supported(level)) {
            TerrainData.of(level.getServer()).removePlacement(level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) TerrainData.of(event.getServer()).tick(event.getServer());
    }
}
