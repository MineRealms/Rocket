package cn.minerealms.ImmersiveAstra.mining;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class PlanetMiningFluids {
    private static final String UNKNOWN_LIQUID = "barnard_c_unknown_liquid";
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, Astra.MOD_ID);
    private static final DeferredRegister<FluidType> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, Astra.MOD_ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Astra.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Astra.MOD_ID);

    private static final DeferredHolder<FluidType, FluidType> TYPE = TYPES.register(UNKNOWN_LIQUID, () -> new FluidType(
            FluidType.Properties.create().descriptionId("fluid_type.immersiveastra." + UNKNOWN_LIQUID)
                    .density(1300).viscosity(1700).temperature(260)));
    private static final DeferredHolder<Fluid, FlowingFluid> SOURCE = FLUIDS.register(UNKNOWN_LIQUID,
            () -> new BaseFlowingFluid.Source(properties()));
    private static final DeferredHolder<Fluid, FlowingFluid> FLOWING = FLUIDS.register("flowing_" + UNKNOWN_LIQUID,
            () -> new BaseFlowingFluid.Flowing(properties()));
    private static final DeferredHolder<Block, LiquidBlock> BLOCK = BLOCKS.register(UNKNOWN_LIQUID,
            () -> new LiquidBlock(SOURCE.get(), BlockBehaviour.Properties.of().noLootTable().noCollission().liquid().strength(100)));
    private static final DeferredItem<BucketItem> BUCKET = ITEMS.register(UNKNOWN_LIQUID + "_bucket",
            () -> new BucketItem(SOURCE.get(), new net.minecraft.world.item.Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));

    private PlanetMiningFluids() {}

    public static void init(IEventBus bus) {
        TYPES.register(bus);
        FLUIDS.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        if (FMLEnvironment.dist == Dist.CLIENT) Client.init(bus);
    }

    public static FluidStack unknownLiquid(int amount) {
        return new FluidStack(SOURCE.get(), amount);
    }

    private static BaseFlowingFluid.Properties properties() {
        return new BaseFlowingFluid.Properties(TYPE, SOURCE, FLOWING).block(BLOCK).bucket(BUCKET);
    }

    private static final class Client implements IClientFluidTypeExtensions {
        private static void init(IEventBus bus) { bus.addListener(Client::register); }
        private static void register(RegisterClientExtensionsEvent event) { event.registerFluidType(new Client(), TYPE.get()); }
        @Override public ResourceLocation getStillTexture() { return ResourceLocation.withDefaultNamespace("block/water_still"); }
        @Override public ResourceLocation getFlowingTexture() { return ResourceLocation.withDefaultNamespace("block/water_flow"); }
        @Override public int getTintColor() { return 0xff4a9b93; }
    }
}
