package cn.minerealms.ImmersiveAstra.propulsion;

import cn.minerealms.ImmersiveAstra.hv.FlightKitItem;
import cn.minerealms.ImmersiveAstra.hv.HvPropulsion;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Keep registry keys stable across optional-mod removal. Gate crafting, display and launch separately. */
public final class Propulsion {
    private static final String ID = "immersiveastra";
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, ID);
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, ID);
    private static final DeferredRegister<FluidType> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, ID);

    public static final DeferredItem<Item> SEAL = part("hv_seal", Rarity.COMMON);
    public static final DeferredItem<Item> TANK_PANEL = part("hv_tank_panel", Rarity.COMMON);
    public static final DeferredItem<Item> THAUMIC_INJECTOR = part("thaumic_injector", Rarity.UNCOMMON);
    public static final DeferredItem<Item> STARLIGHT_FOCUS = part("starlight_focus", Rarity.UNCOMMON);
    public static final DeferredItem<Item> THAUMIC_EV = single("thaumic_engine_ev", Rarity.UNCOMMON);
    public static final DeferredItem<Item> STARLIGHT_EV = single("starlight_engine_ev", Rarity.UNCOMMON);
    public static final DeferredItem<Item> THAUMIC_IV = single("thaumic_engine_iv", Rarity.RARE);
    public static final DeferredItem<Item> STARLIGHT_IV = single("starlight_engine_iv", Rarity.RARE);
    static final Mixture THAUMIC = new Mixture("thaumic_propellant", 1850);
    static final Mixture STARLIGHT = new Mixture("starlight_propellant", 1930);

    public static final DeferredItem<Item> P01_ENGINE = part("hv_p01_engine", Rarity.COMMON);
    public static final DeferredItem<Item> P01_TANK = part("hv_p01_tank", Rarity.COMMON);
    public static final DeferredItem<Item> P01_AVIONICS = part("hv_p01_avionics", Rarity.COMMON);
    public static final DeferredItem<Item> P01_RECOVERY = part("hv_p01_recovery", Rarity.COMMON);
    public static final DeferredItem<Item> P01_KIT = single("hv_p01_kit", Rarity.COMMON);
    public static final DeferredItem<Item> L10_STAGE1 = part("hv_l10_stage1", Rarity.COMMON);
    public static final DeferredItem<Item> L10_STAGE2 = part("hv_l10_stage2", Rarity.COMMON);
    public static final DeferredItem<Item> L10_PAYLOAD = part("hv_l10_payload", Rarity.COMMON);
    public static final DeferredItem<Item> L10_KIT = single("hv_l10_kit", Rarity.COMMON);
    public static final DeferredItem<Item> GROUND_ARTICLE = part("hv_ground_article", Rarity.COMMON);
    public static final DeferredItem<Item> GROUND_CERTIFICATE = single("hv_ground_certificate", Rarity.COMMON);
    public static final DeferredItem<Item> FLIGHT_DATA = single("hv_flight_data", Rarity.COMMON);
    public static final DeferredItem<Item> GUIDANCE_DATA = single("hv_guidance_data", Rarity.COMMON);
    public static final DeferredItem<Item> ORBITAL_DATA = single("hv_orbital_data", Rarity.COMMON);
    public static final DeferredItem<Item> PV_CELL = part("hv_pv_cell", Rarity.COMMON);

    private static final DeferredItem<FlightKitItem> P01_FUELED = ITEMS.register(
            "hv_p01_fueled", () -> new FlightKitItem(HvVehicle.P01, HvPropulsion.CHEMICAL));
    public static final DeferredItem<Item> DOCKING_COLLAR = single("docking_collar", Rarity.COMMON);
    public static final DeferredItem<Item> THERMAL_SHIELD = single("hv_thermal_shield", Rarity.COMMON);
    public static final DeferredItem<Item> C20_STAGE1 = single("c20_stage1", Rarity.COMMON);
    public static final DeferredItem<Item> C20_STAGE2 = single("c20_stage2", Rarity.COMMON);
    public static final DeferredItem<Item> C20_ESCAPE = single("c20_escape", Rarity.COMMON);
    public static final DeferredItem<Item> C20_CAPSULE = single("c20_capsule", Rarity.COMMON);
    public static final DeferredItem<Item> C20_SERVICE = single("c20_service", Rarity.COMMON);
    public static final DeferredItem<Item> C20_KIT = single("c20_kit", Rarity.COMMON);
    public static final DeferredItem<Item> H40_STAGE1 = single("h40_stage1", Rarity.RARE);
    public static final DeferredItem<Item> H40_STAGE2 = single("h40_stage2", Rarity.RARE);
    public static final DeferredItem<Item> H40_CAPSULE = single("h40_capsule", Rarity.RARE);
    public static final DeferredItem<Item> H40_RECOVERED = single("h40_recovered_capsule", Rarity.RARE);
    public static final DeferredItem<Item> H40_KIT = single("h40_kit", Rarity.RARE);
    private static final DeferredItem<FlightKitItem> H40_FUELED = ITEMS.register(
            "h40_fueled", () -> new FlightKitItem(HvVehicle.H40, HvPropulsion.CHEMICAL));
    private static final DeferredItem<FlightKitItem> C20_FUELED = ITEMS.register(
            "c20_fueled", () -> new FlightKitItem(HvVehicle.C20, HvPropulsion.CHEMICAL));
    private static final DeferredItem<FlightKitItem> L10_FUELED = ITEMS.register(
            "hv_l10_fueled", () -> new FlightKitItem(HvVehicle.L10, HvPropulsion.CHEMICAL));
    private static final DeferredItem<FlightKitItem> L10_THAUMIC_EV_FUELED = ITEMS.register(
            "hv_l10_thaumic_ev_fueled", () -> new FlightKitItem(HvVehicle.L10, HvPropulsion.THAUMIC_EV_V1));
    private static final DeferredItem<FlightKitItem> L10_STARLIGHT_EV_FUELED = ITEMS.register(
            "hv_l10_starlight_ev_fueled", () -> new FlightKitItem(HvVehicle.L10, HvPropulsion.STARLIGHT_EV_V1));
    private static final DeferredItem<FlightKitItem> L10_THAUMIC_IV_FUELED = ITEMS.register(
            "hv_l10_thaumic_iv_fueled", () -> new FlightKitItem(HvVehicle.L10, HvPropulsion.THAUMIC_IV_V1));
    private static final DeferredItem<FlightKitItem> L10_STARLIGHT_IV_FUELED = ITEMS.register(
            "hv_l10_starlight_iv_fueled", () -> new FlightKitItem(HvVehicle.L10, HvPropulsion.STARLIGHT_IV_V1));

    public static FlightKitItem flightKit(HvVehicle vehicle, HvPropulsion profile) {
        if (vehicle == HvVehicle.P01 && profile == HvPropulsion.CHEMICAL) return P01_FUELED.get();
        if (vehicle == HvVehicle.H40 && profile == HvPropulsion.CHEMICAL) return H40_FUELED.get();
        if (vehicle == HvVehicle.C20 && profile == HvPropulsion.CHEMICAL) return C20_FUELED.get();
        if (vehicle != HvVehicle.L10) throw new IllegalArgumentException("Unsupported flight kit " + vehicle + "/" + profile);
        return switch (profile) {
            case CHEMICAL -> L10_FUELED.get();
            case THAUMIC_EV_V1 -> L10_THAUMIC_EV_FUELED.get();
            case STARLIGHT_EV_V1 -> L10_STARLIGHT_EV_FUELED.get();
            case THAUMIC_IV_V1 -> L10_THAUMIC_IV_FUELED.get();
            case STARLIGHT_IV_V1 -> L10_STARLIGHT_IV_FUELED.get();
        };
    }

    private Propulsion() {}

    private static DeferredItem<Item> part(String name, Rarity rarity) {
        return ITEMS.registerSimpleItem(name, new Item.Properties().rarity(rarity));
    }

    private static DeferredItem<Item> single(String name, Rarity rarity) {
        return ITEMS.registerSimpleItem(name, new Item.Properties().stacksTo(1).rarity(rarity));
    }

    public static void init(IEventBus bus) {
        TYPES.register(bus);
        FLUIDS.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener(Propulsion::creative);
        if (FMLEnvironment.dist == Dist.CLIENT) PropulsionClient.init(bus);
    }

    public static boolean enabled(boolean thaumic) {
        return ModList.get().isLoaded("gtceu") && ModList.get().isLoaded(thaumic ? "thaumcraft" : "astralsorcery");
    }

    public static boolean alfheimEnabled() {
        return enabled(true) && enabled(false) && ModList.get().isLoaded("pollution") && ModList.get().isLoaded("botania");
    }

    public static Fluid thaumicFuel() { return THAUMIC.source.get(); }
    public static Fluid starlightFuel() { return STARLIGHT.source.get(); }

    public static void addRecipes(RecipeOutput output) {
        if (ModList.get().isLoaded("gtceu")) {
            PropulsionRecipes.register(output);
            OrbitalDriveRecipes.register(output);
            FlightRecipes.register(output);
        }
    }

    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (!event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) return;
        if (ModList.get().isLoaded("gtceu")) {
            event.accept(P01_ENGINE.get());
            event.accept(P01_TANK.get());
            event.accept(P01_AVIONICS.get());
            event.accept(P01_RECOVERY.get());
            event.accept(P01_KIT.get());
            event.accept(L10_STAGE1.get());
            event.accept(L10_STAGE2.get());
            event.accept(L10_PAYLOAD.get());
            event.accept(L10_KIT.get());
            event.accept(GROUND_ARTICLE.get());
            event.accept(GROUND_CERTIFICATE.get());
            event.accept(FLIGHT_DATA.get());
            event.accept(GUIDANCE_DATA.get());
            event.accept(ORBITAL_DATA.get());
            event.accept(PV_CELL.get());
            event.accept(P01_FUELED.get());
            event.accept(DOCKING_COLLAR.get());
            event.accept(THERMAL_SHIELD.get());
            event.accept(C20_STAGE1.get());
            event.accept(C20_STAGE2.get());
            event.accept(C20_ESCAPE.get());
            event.accept(C20_CAPSULE.get());
            event.accept(C20_SERVICE.get());
            event.accept(C20_KIT.get());
            event.accept(L10_FUELED.get());
            event.accept(C20_FUELED.get());
        event.accept(H40_STAGE1.get());
        event.accept(H40_STAGE2.get());
        event.accept(H40_CAPSULE.get());
        event.accept(H40_RECOVERED.get());
        event.accept(H40_KIT.get());
        event.accept(H40_FUELED.get());
            event.accept(SEAL.get());
            event.accept(TANK_PANEL.get());
        }
        if (enabled(true)) {
            event.accept(THAUMIC_INJECTOR.get());
            event.accept(THAUMIC_EV.get());
            event.accept(THAUMIC_IV.get());
            event.accept(L10_THAUMIC_EV_FUELED.get());
            event.accept(L10_THAUMIC_IV_FUELED.get());
            event.accept(THAUMIC.bucket.get());
        }
        if (enabled(false)) {
            event.accept(STARLIGHT_FOCUS.get());
            event.accept(STARLIGHT_EV.get());
            event.accept(STARLIGHT_IV.get());
            event.accept(L10_STARLIGHT_EV_FUELED.get());
            event.accept(L10_STARLIGHT_IV_FUELED.get());
            event.accept(STARLIGHT.bucket.get());
        }
    }

    static final class Mixture {
        final DeferredHolder<FluidType, FluidType> type;
        final DeferredHolder<Fluid, FlowingFluid> source;
        final DeferredHolder<Fluid, FlowingFluid> flowing;
        final DeferredHolder<Block, LiquidBlock> block;
        final DeferredItem<BucketItem> bucket;

        Mixture(String id, int density) {
            type = TYPES.register(id, () -> new FluidType(FluidType.Properties.create()
                    .descriptionId("fluid_type.immersiveastra." + id).density(density).viscosity(1500)));
            source = FLUIDS.register(id, () -> new BaseFlowingFluid.Source(properties()));
            flowing = FLUIDS.register("flowing_" + id, () -> new BaseFlowingFluid.Flowing(properties()));
            block = BLOCKS.register(id, () -> new LiquidBlock(source.get(),
                    BlockBehaviour.Properties.of().noLootTable().noCollission().liquid().strength(100)));
            bucket = ITEMS.register(id + "_bucket", () -> new BucketItem(source.get(),
                    new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));
        }

        private BaseFlowingFluid.Properties properties() {
            return new BaseFlowingFluid.Properties(type, source, flowing).block(block).bucket(bucket);
        }
    }
}
