package cn.minerealms.ImmersiveAstra.orbitalmagic.astral;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.HvContent;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Consumer;

/** Astra owns the work station and sample IDs. The provider is queried on the server when installed. */
public final class OrbitalAstral {
    static final String OBSERVATORY_ID = "orbital_starlight_observatory";
    static final ResourceLocation COLLECTOR = ResourceLocation.parse("astralsorcery:celestial_collector_crystal");
    static final ResourceLocation STARLIGHT = ResourceLocation.parse("astralsorcery:liquid_starlight");
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    public static final RegistryObject<Block> OBSERVATORY = ExampleMod.BLOCKS.register(OBSERVATORY_ID, OrbitalObservatoryBlock::new);
    public static final RegistryObject<Item> OBSERVATORY_ITEM = ExampleMod.ITEMS.register(OBSERVATORY_ID,
            () -> new BlockItem(OBSERVATORY.get(), new Item.Properties().rarity(Rarity.RARE)));
    public static final RegistryObject<Item> SPECTRUM = ExampleMod.ITEMS.register("orbital_spectrum",
            OrbitalSpectrumItem::new);
    static final RegistryObject<BlockEntityType<OrbitalObservation>> OBSERVATION = BLOCK_ENTITIES.register(OBSERVATORY_ID,
            () -> BlockEntityType.Builder.of(OrbitalObservation::new, OBSERVATORY.get()).build(null));

    private OrbitalAstral() {}

    public static void register(IEventBus bus) {
        BLOCK_ENTITIES.register(bus);
    }

    public static boolean available() {
        return ModList.get().isLoaded("astralsorcery") && ModList.get().isLoaded("gtceu");
    }

    public static void displayItems(CreativeModeTab.Output output) {
        if (available()) {
            output.accept(OBSERVATORY_ITEM.get());
            output.accept(SPECTRUM.get());
        }
    }

    public static void recipes(Consumer<FinishedRecipe> provider) {
        if (!available()) return;
        Fluid starlight = ForgeRegistries.FLUIDS.getValue(STARLIGHT);
        Item observatory = item("astralsorcery:observatory");
        if (starlight == null || starlight == Fluids.EMPTY || observatory == null || observatory == Items.AIR) return;

        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("orbital/astral/observatory"))
                .inputItems(observatory)
                .inputItems(GTItems.SENSOR_EV.get(), 2)
                .inputItems(GTItems.EMITTER_EV.get())
                .inputItems(TagPrefix.plate, GTMaterials.Titanium, 4)
                .inputItems(HvContent.SEAL.get(), 2)
                .inputFluids(new FluidStack(starlight, 1000))
                .outputItems(OBSERVATORY_ITEM.get())
                .EUt(GTValues.VA[GTValues.EV]).duration(600).save(provider);
        if (!ModList.get().isLoaded("pollution")) return;

        Item lens = item("pollution:astral_lens_advanced");
        Item wafer = item("pollution:attuned_crystal_wafer");
        if (lens == null || lens == Items.AIR || wafer == null || wafer == Items.AIR) return;
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id("orbital/astral/observatory_pollution"))
                .scannerResearch(new net.minecraft.world.item.ItemStack(lens))
                .inputItems(lens)
                .inputItems(wafer, 2)
                .inputItems(GTItems.SENSOR_IV.get())
                .inputItems(TagPrefix.plate, GTMaterials.TungstenSteel, 4)
                .inputItems(HvContent.SEAL.get(), 2)
                .inputFluids(new FluidStack(starlight, 500))
                .outputItems(OBSERVATORY_ITEM.get())
                .EUt(GTValues.VA[GTValues.LuV]).duration(400).save(provider);
    }

    private static Item item(String id) {
        return ForgeRegistries.ITEMS.getValue(ResourceLocation.parse(id));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, path);
    }

    static ResourceLocation installedFocus(ServerLevel level, BlockPos position) {
        Block collector = ForgeRegistries.BLOCKS.getValue(COLLECTOR);
        return collector != null && level.getBlockState(position).is(collector)
                ? AstralProvider.collectorFocus(level, position) : null;
    }

    static boolean mayObserve(ServerPlayer player, ResourceLocation focus) {
        return AstralProvider.knowsFocus(player, focus);
    }

    // This class is reached only after the provider is present. Its types stay off the block registry path.
    private static final class AstralProvider {
        private static ResourceLocation collectorFocus(ServerLevel level, BlockPos position) {
            if (!(level.getBlockEntity(position) instanceof hellfirepvp.astralsorcery.common.tile.TileCollectorCrystal collector)
                    || !collector.isPlayerMade() || collector.getAttunedConstellation() == null) return null;
            return collector.getAttunedConstellation().getRegistryName();
        }

        private static boolean knowsFocus(ServerPlayer player, ResourceLocation focus) {
            if (player instanceof net.minecraftforge.common.util.FakePlayer) return false;
            var progress = hellfirepvp.astralsorcery.common.data.research.ResearchHelper.getProgressServer(player);
            return progress.isValid() && progress.isAttuned()
                    && progress.getTierReached().isThisLaterOrEqual(
                            hellfirepvp.astralsorcery.common.data.research.ProgressionTier.TRAIT_CRAFT)
                    && progress.hasConstellationDiscovered(focus);
        }
    }
}
