package cn.minerealms.ImmersiveAstra.orbitalmagic.thaum;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;

/** Keeps the Astra block available to saved worlds independently of the optional provider. */
public final class OrbitalThaum {
    static final String ID = "orbital_thermoregulator";
    static final String FURNACE_RESEARCH = "ADVALCHEMYFURNACE";
    static final long BATCH_EU = 512;
    public static final RegistryObject<Block> THERMOREGULATOR = ExampleMod.BLOCKS.register(ID, ThermoregulatorBlock::new);
    static final RegistryObject<Item> THERMOREGULATOR_ITEM = ExampleMod.ITEMS.register(ID,
            () -> new BlockItem(THERMOREGULATOR.get(), new Item.Properties()));
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    static final RegistryObject<BlockEntityType<Thermoregulator>> THERMOREGULATOR_ENTITY = BLOCK_ENTITIES.register(ID,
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

    public static void recipes(Consumer<FinishedRecipe> provider) {
        if (!available() || !ModList.get().isLoaded("gtceu")) return;
        var construct = ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("thaumcraft:advanced_alchemical_construct"));
        if (construct == null || construct == Items.AIR) return;
        GTRecipeTypes.ASSEMBLER_RECIPES
                .recipeBuilder(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "orbital_magic/" + ID))
                .inputItems(construct, 2)
                .inputItems(GTItems.SENSOR_IV.get())
                .inputItems(GTItems.ELECTRIC_PUMP_IV.get())
                .inputItems(plate, GTMaterials.TungstenSteel, 4)
                .outputItems(THERMOREGULATOR_ITEM.get()).EUt(GTValues.VA[GTValues.IV]).duration(400).save(provider);
    }
}
