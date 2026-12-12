package cn.minerealms.ImmersiveAstra.environment.terrain;

import cn.minerealms.ImmersiveAstra.Astra;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import net.minecraft.data.recipes.RecipeOutput;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import java.util.function.Supplier;

import java.util.function.Consumer;

/** Survivor-facing terrain survey and construction equipment. */
public final class TerrainEngineering {
    public static final java.util.function.Supplier<Block> ROAD = Astra.BLOCKS.register("terrain_road",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(2.0F, 6.0F)
                    .requiresCorrectToolForDrops().speedFactor(1.2F)));
    public static final java.util.function.Supplier<Item> ROAD_ITEM = Astra.ITEMS.register("terrain_road",
            () -> new BlockItem(ROAD.get(), new Item.Properties()));
    public static final java.util.function.Supplier<Item> SURVEY = Astra.ITEMS.register("terrain_surveyor", TerrainSurveyor::new);
    public static final java.util.function.Supplier<Item> POWER_CELL = Astra.ITEMS.register("terrain_power_cell",
            () -> new Item(new Item.Properties()));
    public static final java.util.function.Supplier<Item> SOIL_MIX = Astra.ITEMS.register("terrain_soil_mix",
            () -> new Item(new Item.Properties()));

    private TerrainEngineering() { }

    public static void register(IEventBus bus) {
        NeoForge.EVENT_BUS.register(TerrainEngineering.class);
    }

    public static void display(Consumer<ItemStack> add) {
        for (var item : java.util.List.of(SURVEY, POWER_CELL, SOIL_MIX, ROAD_ITEM)) add.accept(new ItemStack(item.get()));
    }

    public static void recipes(RecipeOutput provider) {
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
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "terrain_" + name);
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

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !TerrainPlan.supported(level) || event.getEntity() == null) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multiple) {
            for (var snapshot : multiple.getReplacedBlockSnapshots()) {
                TerrainData.of(level.getServer()).trackPlacement(level, snapshot.getPos(), level.getBlockState(snapshot.getPos()));
            }
        } else {
            TerrainData.of(level.getServer()).trackPlacement(level, event.getPos(), event.getPlacedBlock());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBroken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && TerrainPlan.supported(level)) {
            TerrainData.of(level.getServer()).removePlacement(level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        TerrainData.of(event.getServer()).tick(event.getServer());
    }
}
