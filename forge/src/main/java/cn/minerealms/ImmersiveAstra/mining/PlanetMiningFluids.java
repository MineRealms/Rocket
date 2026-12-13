package cn.minerealms.ImmersiveAstra.mining;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Consumer;

public final class PlanetMiningFluids {
    private static final String UNKNOWN_LIQUID = "barnard_c_unknown_liquid";
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(ForgeRegistries.FLUIDS, IA.MODID);
    private static final DeferredRegister<FluidType> TYPES = DeferredRegister.create(ForgeRegistries.Keys.FLUID_TYPES, IA.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, IA.MODID);

    private static final RegistryObject<FluidType> TYPE = TYPES.register(UNKNOWN_LIQUID, () -> new FluidType(
            FluidType.Properties.create().descriptionId("fluid_type.immersiveastra." + UNKNOWN_LIQUID)
                    .density(1300).viscosity(1700).temperature(260)) {
        @Override public void initializeClient(Consumer<IClientFluidTypeExtensions> accept) {
            accept.accept(new IClientFluidTypeExtensions() {
                @Override public ResourceLocation getStillTexture() { return ResourceLocation.parse("minecraft:block/water_still"); }
                @Override public ResourceLocation getFlowingTexture() { return ResourceLocation.parse("minecraft:block/water_flow"); }
                @Override public int getTintColor() { return 0xff4a9b93; }
            });
        }
    });
    private static final RegistryObject<FlowingFluid> SOURCE = FLUIDS.register(UNKNOWN_LIQUID,
            () -> new ForgeFlowingFluid.Source(properties()));
    private static final RegistryObject<FlowingFluid> FLOWING = FLUIDS.register("flowing_" + UNKNOWN_LIQUID,
            () -> new ForgeFlowingFluid.Flowing(properties()));
    private static final RegistryObject<LiquidBlock> BLOCK = IA.BLOCKS.register(UNKNOWN_LIQUID,
            () -> new LiquidBlock(SOURCE, BlockBehaviour.Properties.of().noLootTable().noCollission().liquid().strength(100)));
    private static final RegistryObject<Item> BUCKET = ITEMS.register(UNKNOWN_LIQUID + "_bucket",
            () -> new BucketItem(SOURCE, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));

    private PlanetMiningFluids() {}

    public static void init(IEventBus bus) {
        TYPES.register(bus);
        FLUIDS.register(bus);
        ITEMS.register(bus);
    }

    public static FluidStack unknownLiquid(int amount) {
        return new FluidStack(SOURCE.get(), amount);
    }

    private static ForgeFlowingFluid.Properties properties() {
        return new ForgeFlowingFluid.Properties(TYPE, SOURCE, FLOWING).block(BLOCK).bucket(BUCKET);
    }
}
