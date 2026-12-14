package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Astra-owned registry IDs stay stable when an optional provider is removed from a save. */
public final class ArcaneContent {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, IA.MODID);
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(ForgeRegistries.FLUIDS, IA.MODID);
    private static final DeferredRegister<FluidType> TYPES = DeferredRegister.create(ForgeRegistries.Keys.FLUID_TYPES, IA.MODID);

    private static final Map<HvPropulsion, RegistryObject<Item>> ENGINES = new EnumMap<>(HvPropulsion.class);
    public static final RegistryObject<Item> THAUMIC_INJECTOR = part("thaumic_injector",Rarity.UNCOMMON);
    public static final RegistryObject<Item> STARLIGHT_FOCUS = part("starlight_focus",Rarity.UNCOMMON);
    public static final RegistryObject<Item> ALFHEIM_NAVIGATOR = ITEMS.register("alfheim_navigator",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)) {
                @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
                    ItemStack stack=player.getItemInHand(hand);
                    if(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)
                        return AlfheimTravel.request(serverPlayer,false)?InteractionResultHolder.consume(stack):InteractionResultHolder.fail(stack);
                    return InteractionResultHolder.success(stack);
                }
            });
    public static final RegistryObject<net.minecraft.world.entity.EntityType<AlfheimSkiff>> ALFHEIM_SKIFF =
            cn.minerealms.ImmersiveAstra.rocket.RocketRegistry.ENTITIES.register("alfheim_skiff",
                    () -> net.minecraft.world.entity.EntityType.Builder.of(AlfheimSkiff::new, net.minecraft.world.entity.MobCategory.MISC)
                            .sized(AlfheimSkiff.WIDTH, AlfheimSkiff.HEIGHT).clientTrackingRange(8).updateInterval(3).build("alfheim_skiff"));
    public static final RegistryObject<Item> ALFHEIM_SKIFF_ITEM = ITEMS.register("alfheim_skiff", AlfheimSkiff.Kit::new);
    public static final RegistryObject<Item> ALFHEIM_CHARGE = part("alfheim_charge", Rarity.RARE);

    private static final Mixture THAUMIC = new Mixture(HvPropulsion.THAUMIC_EV_V1,0xff8f62bc);
    private static final Mixture STARLIGHT = new Mixture(HvPropulsion.STARLIGHT_EV_V1,0xffa8d5ee);

    static {
        ENGINES.put(HvPropulsion.THAUMIC_EV_V1,engine("thaumic_engine_ev",Rarity.UNCOMMON));
        ENGINES.put(HvPropulsion.STARLIGHT_EV_V1,engine("starlight_engine_ev",Rarity.UNCOMMON));
        ENGINES.put(HvPropulsion.THAUMIC_IV_V1,engine("thaumic_engine_iv",Rarity.RARE));
        ENGINES.put(HvPropulsion.STARLIGHT_IV_V1,engine("starlight_engine_iv",Rarity.RARE));
    }

    private ArcaneContent() {}

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        FLUIDS.register(bus);
        TYPES.register(bus);
    }

    public static boolean enabled(HvPropulsion propulsion) {
        return switch (propulsion) {
            case CHEMICAL -> true;
            case THAUMIC_EV_V1, THAUMIC_IV_V1 -> ModList.get().isLoaded("gtceu") && ModList.get().isLoaded("thaumcraft");
            case STARLIGHT_EV_V1, STARLIGHT_IV_V1 -> ModList.get().isLoaded("gtceu") && ModList.get().isLoaded("astralsorcery");
        };
    }

    public static Item engine(HvPropulsion propulsion) { return ENGINES.get(propulsion).get(); }
    public static boolean alfheimEnabled() {
        // The bundled Pollution generator and ore rules use Botania blocks.
        return enabled(HvPropulsion.THAUMIC_IV_V1)&&enabled(HvPropulsion.STARLIGHT_IV_V1)
                &&ModList.get().isLoaded("pollution")&&ModList.get().isLoaded("botania");
    }
    public static Fluid thaumicFuel() { return THAUMIC.source.get(); }
    public static Fluid starlightFuel() { return STARLIGHT.source.get(); }

    public static List<ItemStack> displayItems() {
        List<ItemStack> items = new ArrayList<>();
        ENGINES.forEach((profile, item) -> {
            if (enabled(profile)) items.add(item.get().getDefaultInstance());
        });
        if (enabled(HvPropulsion.THAUMIC_EV_V1)) {
            items.add(THAUMIC_INJECTOR.get().getDefaultInstance());
            items.add(THAUMIC.bucket.get().getDefaultInstance());
        }
        if (enabled(HvPropulsion.STARLIGHT_EV_V1)) {
            items.add(STARLIGHT_FOCUS.get().getDefaultInstance());
            items.add(STARLIGHT.bucket.get().getDefaultInstance());
        }
        if (alfheimEnabled()) {
            items.add(ALFHEIM_NAVIGATOR.get().getDefaultInstance());
            items.add(ALFHEIM_SKIFF_ITEM.get().getDefaultInstance());
            items.add(ALFHEIM_CHARGE.get().getDefaultInstance());
        }
        return items;
    }

    private static RegistryObject<Item> part(String id,Rarity rarity) {
        return ITEMS.register(id,() -> new Item(new Item.Properties().rarity(rarity)));
    }

    private static RegistryObject<Item> engine(String id,Rarity rarity) {
        return ITEMS.register(id,() -> new Item(new Item.Properties().stacksTo(1).rarity(rarity)));
    }

    private static final class Mixture {
        private final RegistryObject<FluidType> type;
        private final RegistryObject<FlowingFluid> source, flowing;
        private final RegistryObject<LiquidBlock> block;
        private final RegistryObject<Item> bucket;

        Mixture(HvPropulsion profile,int tint) {
            String id=ResourceLocation.parse(profile.fuelId()).getPath();
            type=TYPES.register(id,() -> new FluidType(FluidType.Properties.create().density(profile.fluidDensity()).viscosity(1500)) {
                @Override public void initializeClient(Consumer<IClientFluidTypeExtensions> accept) {
                    accept.accept(new IClientFluidTypeExtensions() {
                        @Override public ResourceLocation getStillTexture() { return ResourceLocation.parse("minecraft:block/water_still"); }
                        @Override public ResourceLocation getFlowingTexture() { return ResourceLocation.parse("minecraft:block/water_flow"); }
                        @Override public int getTintColor() { return tint; }
                    });
                }
            });
            source=FLUIDS.register(id,() -> new ForgeFlowingFluid.Source(properties()));
            flowing=FLUIDS.register("flowing_"+id,() -> new ForgeFlowingFluid.Flowing(properties()));
            block=IA.BLOCKS.register(id,() -> new LiquidBlock(source,BlockBehaviour.Properties.of().noLootTable().noCollission().strength(100)));
            bucket=ITEMS.register(id+"_bucket",() -> new BucketItem(source,new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));
        }

        private ForgeFlowingFluid.Properties properties() {
            return new ForgeFlowingFluid.Properties(type,source,flowing).block(block).bucket(bucket);
        }
    }
}
