package cn.minerealms.ImmersiveAstra.orbitalmagic.astral;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.tag.TagPrefix;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.RecipeOutput;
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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;


/** Astra owns the work station and sample IDs. The provider is queried on the server when installed. */
public final class OrbitalAstral {
    static final String OBSERVATORY_ID = "orbital_starlight_observatory";
    static final ResourceLocation COLLECTOR = ResourceLocation.parse("astralsorcery:starlight_focus_celestial_crystal");
    static final ResourceLocation STARLIGHT = ResourceLocation.parse("astralsorcery:liquid_starlight");
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    public static final DeferredHolder<Block,Block> OBSERVATORY = Astra.BLOCKS.register(OBSERVATORY_ID, OrbitalObservatoryBlock::new);
    public static final DeferredHolder<Item,? extends Item> OBSERVATORY_ITEM = Astra.ITEMS.register(OBSERVATORY_ID,
            () -> new BlockItem(OBSERVATORY.get(), new Item.Properties().rarity(Rarity.RARE)));
    public static final DeferredHolder<Item,? extends Item> SPECTRUM = Astra.ITEMS.register("orbital_spectrum",
            OrbitalSpectrumItem::new);
    static final DeferredHolder<BlockEntityType<?>,BlockEntityType<OrbitalObservation>> OBSERVATION = BLOCK_ENTITIES.register(OBSERVATORY_ID,
            () -> BlockEntityType.Builder.of(OrbitalObservation::new, OBSERVATORY.get()).build(null));

    private OrbitalAstral() {}

    public static void register(IEventBus bus) {
        BLOCK_ENTITIES.register(bus);
        if (available()) bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) ->
                event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK,
                        OBSERVATION.get(), (observation,side) -> observation.tank));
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

    public static void recipes(RecipeOutput provider) {
        if (!available()) return;
        Fluid starlight = net.minecraft.core.registries.BuiltInRegistries.FLUID.get(STARLIGHT);
        Item observatory = item("astralsorcery:prism");
        if (starlight == null || starlight == Fluids.EMPTY || observatory == null || observatory == Items.AIR) return;

        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("orbital/astral/observatory"))
                .inputItems(observatory)
                .inputItems(GTItems.SENSOR_EV.get(), 2)
                .inputItems(GTItems.EMITTER_EV.get())
                .inputItems(TagPrefix.plate, GTMaterials.Titanium, 4)
                .inputItems(Propulsion.SEAL.get(), 2)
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
                .inputItems(Propulsion.SEAL.get(), 2)
                .inputFluids(new FluidStack(starlight, 500))
                .outputItems(OBSERVATORY_ITEM.get())
                .EUt(GTValues.VA[GTValues.LuV]).duration(400).save(provider);
    }

    private static Item item(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path);
    }

    static ResourceLocation installedFocus(ServerLevel level, BlockPos position) {
        Block collector = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(COLLECTOR);
        return collector != null && level.getBlockState(position).is(collector)
                ? AstralProvider.collectorFocus(level, position) : null;
    }

    static boolean mayObserve(ServerPlayer player, ResourceLocation focus) {
        return AstralProvider.knowsFocus(player, focus);
    }

    // This class is reached only after the provider is present. Its types stay off the block registry path.
    private static final class AstralProvider {
        private static ResourceLocation collectorFocus(ServerLevel level, BlockPos position) {
            if (!(level.getBlockEntity(position) instanceof hellfirepvp.astralsorcery.common.tile.TileStarlightFocusCrystal collector))
                return null;
            return collector.getTileData().getConstellation()
                    .map(hellfirepvp.astralsorcery.common.lib.RegistriesAS.REGISTRY_CONSTELLATIONS::getKey).orElse(null);
        }

        private static boolean knowsFocus(ServerPlayer player, ResourceLocation focus) {
            if (player instanceof net.neoforged.neoforge.common.util.FakePlayer) return false;
            var progress = hellfirepvp.astralsorcery.common.research.ResearchManager.getProgress(player,
                    net.neoforged.fml.LogicalSide.SERVER);
            var constellation = hellfirepvp.astralsorcery.common.lib.RegistriesAS.REGISTRY_CONSTELLATIONS.get(focus);
            return constellation != null && progress.isValid() && progress.isAttuned()
                    && progress.getTierReached().isThisLaterOrEqual(hellfirepvp.astralsorcery.common.research.ResearchTier.RADIANCE)
                    && progress.hasDiscoveredConstellation(constellation);
        }
    }
}
