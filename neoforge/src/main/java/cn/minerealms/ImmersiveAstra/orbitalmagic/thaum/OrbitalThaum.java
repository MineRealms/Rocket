package cn.minerealms.ImmersiveAstra.orbitalmagic.thaum;

import cn.minerealms.ImmersiveAstra.Astra;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;


import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;

/** Keeps the Astra block available to saved worlds independently of the optional provider. */
public final class OrbitalThaum {
    static final String ID = "orbital_thermoregulator";
    static final String FURNACE_RESEARCH = "ADVALCHEMYFURNACE";
    static final long BATCH_EU = 512;
    public static final DeferredHolder<Block,Block> THERMOREGULATOR = Astra.BLOCKS.register(ID, ThermoregulatorBlock::new);
    static final DeferredHolder<Item,? extends Item> THERMOREGULATOR_ITEM = Astra.ITEMS.register(ID,
            () -> new BlockItem(THERMOREGULATOR.get(), new Item.Properties()));
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    static final DeferredHolder<BlockEntityType<?>,BlockEntityType<Thermoregulator>> THERMOREGULATOR_ENTITY = BLOCK_ENTITIES.register(ID,
            () -> BlockEntityType.Builder.of(Thermoregulator::new, THERMOREGULATOR.get()).build(null));

    private OrbitalThaum() {}

    public static void register(IEventBus bus) {
        BLOCK_ENTITIES.register(bus);
        bus.addListener(OrbitalThaum::setup);
    }

    private static void setup(FMLCommonSetupEvent event) {
        if (available()) ThaumcraftIntegration.install();
    }

    static boolean available() {
        return ModList.get().isLoaded("thaumcraft");
    }

    public static boolean hasResearch(ServerPlayer player, String key) {
        return available() && ThaumcraftIntegration.hasResearch(player, key);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        if (available() && ModList.get().isLoaded("gtceu")) output.accept(THERMOREGULATOR_ITEM.get());
    }

    public static void recipes(RecipeOutput provider) {
        if (!available() || !ModList.get().isLoaded("gtceu")) return;
        var construct = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumcraft:advanced_alchemical_construct"));
        if (construct == null || construct == Items.AIR) return;
        GTRecipeTypes.ASSEMBLER_RECIPES
                .recipeBuilder(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "orbital_magic/" + ID))
                .inputItems(construct, 2)
                .inputItems(GTItems.SENSOR_EV.get())
                .inputItems(GTItems.ELECTRIC_PUMP_EV.get())
                .inputItems(plate, GTMaterials.Titanium, 4)
                .outputItems(THERMOREGULATOR_ITEM.get()).EUt(GTValues.VA[GTValues.EV]).duration(400).save(provider);
    }
}
