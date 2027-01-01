package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import cn.minerealms.ImmersiveAstra.equipment.GtEvaSuitPower;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

public final class LunarSystems {
    public static final String MODID = Astra.MOD_ID;
    public static final ResourceKey<Level> MOON = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("gcyr:luna"));
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);
    public static final DeferredHolder<EntityType<?>, EntityType<LunarCraftEntity>> CRAFT =
            TYPES.register("lunar_lander", () -> EntityType.Builder.of(LunarCraftEntity::new, MobCategory.MISC)
                    .sized(4.5f, 7).clientTrackingRange(32).updateInterval(1).fireImmune().build("immersiveastra:lunar_lander"));
    public static final DeferredHolder<EntityType<?>, EntityType<LunarDescentStage>> STAGE =
            TYPES.register("lunar_descent_stage", () -> EntityType.Builder.of(LunarDescentStage::new, MobCategory.MISC)
                    .sized(5.8f, 4).clientTrackingRange(16).updateInterval(20).fireImmune().build("immersiveastra:lunar_descent_stage"));

    public static final DeferredItem<Item> TRANSFER_STAGE = ITEMS.registerSimpleItem("lunar_transfer_stage");
    public static final DeferredItem<Item> LANDER = ITEMS.registerSimpleItem("lunar_lander");
    public static final DeferredItem<Item> EVA_KIT = ITEMS.register("hv_eva_kit", EvaSuitItem::new);
    public static final DeferredItem<Item> COLD_EVA_SUIT = ITEMS.register("cold_eva_suit", EvaSuitItem::new);
    public static final DeferredItem<Item> HEAT_EVA_SUIT = ITEMS.register("heat_eva_suit", EvaSuitItem::new);
    public static final DeferredItem<Item> SUPPLY_CARTRIDGE = ITEMS.registerSimpleItem("eva_life_support_cartridge");
    public static final DeferredItem<Item> ICE_SAMPLE = ITEMS.registerSimpleItem("lunar_ice_sample");
    public static final DeferredItem<Item> ILMENITE_CONCENTRATE = ITEMS.registerSimpleItem("lunar_ilmenite_concentrate");
    public static final DeferredItem<Item> SUPPORT_KIT = ITEMS.registerSimpleItem("lunar_support_kit");
    public static final DeferredItem<Item> LUNAR_DATA = ITEMS.registerSimpleItem("lunar_data", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> ANALYSIS_CELL = ITEMS.registerSimpleItem("lunar_analysis_cell");
    public static final DeferredItem<Item> LUNAR_SAMPLE = ITEMS.register("lunar_sample", () -> new MissionItem(false));
    public static final DeferredItem<Item> FUELED = ITEMS.register("lunar_lander_fueled", () -> new MissionItem(true));

    private LunarSystems() {}

    public static void init(IEventBus bus) {
        SurveyTools.init(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        EvaRefillRecipe.register(bus);
        EvaThermalRefitRecipe.register(bus);
        if (ModList.get().isLoaded("gtceu")) bus.addListener(GtEvaSuitPower::register);
        NeoForge.EVENT_BUS.addListener(LunarEVA::tick);
        NeoForge.EVENT_BUS.addListener(LunarEVA::surface);
        NeoForge.EVENT_BUS.addListener(LunarSystems::commands);
        NeoForge.EVENT_BUS.addListener((EntityMountEvent event) -> {
            if (event.isDismounting() && event.getEntityMounting() instanceof ServerPlayer pilot
                    && event.getEntityBeingMounted() instanceof LunarCraftEntity craft && craft.locked(pilot)) {
                event.setCanceled(true);
                tell(pilot, "locked");
            }
        });
    }

    public static void addRecipes(RecipeOutput output) {
        SurveyTools.addRecipes(output);
        if (ModList.get().isLoaded("gcyr")) LunarRecipes.register(output);
    }

    static boolean tell(ServerPlayer pilot, String message) {
        pilot.displayClientMessage(Component.translatable("astra.lunar." + message), true);
        return false;
    }

    private static void commands(RegisterCommandsEvent event) {
        if (!ModList.get().isLoaded("gcyr")) return;
        var branch = Commands.literal("lunar");
        branch.then(Commands.literal("deploy").executes(ctx -> {
            var pilot = ctx.getSource().getPlayerOrException();
            if (!pilot.isAlive() || pilot.isPassenger() || pilot.isSpectator() || !CrewSystems.qualified(pilot)) return 0;
            var level = pilot.serverLevel();
            var station = StationSystems.claimAt(level, pilot.blockPosition());
            var selected = StationSystems.station(pilot, level);
            if (station == null || !station.dock(pilot.getUUID()) || !station.anchor().equals(selected)) return 0;
            var lander = cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.available(level, station.id,
                    cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier.Hull.LANDER);
            if (lander == null || !deploy(pilot)) return 0;
            cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.deployLander(level, lander.id());
            return 1;
        }));
        for (String key : List.of("exit", "board", "return", "sample", "status", "cargo")) {
            branch.then(Commands.literal(key).executes(ctx -> {
                var pilot = ctx.getSource().getPlayerOrException();
                if (pilot.isSpectator() || !pilot.isAlive()) return 0;
                if (pilot.getVehicle() instanceof LunarCraftEntity craft) return craft.command(pilot, key) ? 1 : 0;
                for (var craft : pilot.serverLevel().getEntitiesOfClass(LunarCraftEntity.class,
                        pilot.getBoundingBox().inflate(12), c -> pilot.getUUID().equals(c.owner()))) {
                    if (craft.command(pilot, key)) return 1;
                }
                tell(pilot, "missing");
                return 0;
            }));
        }
        IaCommands.mount(event.getDispatcher(), branch);
    }

    private static final class MissionItem extends Item {
        private final boolean launch;

        MissionItem(boolean launch) {
            super(new Properties().stacksTo(1));
            this.launch = launch;
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(launch ? "astra.lunar.launch" : "astra.lunar.analysis"));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
            var stack = user.getItemInHand(hand);
            if (!(user instanceof ServerPlayer pilot)) return InteractionResultHolder.success(stack);
            if (!pilot.isAlive() || pilot.isPassenger() || pilot.isSpectator() || !CrewSystems.qualified(pilot))
                return InteractionResultHolder.fail(stack);
            if (launch) {
                if (!deploy(pilot)) return InteractionResultHolder.fail(stack);
                stack.shrink(1);
                return InteractionResultHolder.consume(stack);
            }
            var ledger = LunarResearchData.get(pilot.server);
            if (world.dimension() != Level.OVERWORLD || !ledger.validSample(stack, pilot.getUUID())) {
                tell(pilot, "invalid");
                return InteractionResultHolder.fail(stack);
            }
            for (var cell : pilot.getInventory().items) {
                if (!cell.is(ANALYSIS_CELL.get())) continue;
                var result = ledger.analyze(stack, pilot.getUUID());
                if (result.isEmpty()) return InteractionResultHolder.fail(stack);
                cell.shrink(1);
                tell(pilot, "analyzed");
                return InteractionResultHolder.consume(result);
            }
            tell(pilot, "need_cell");
            return InteractionResultHolder.fail(stack);
        }
    }

    public static boolean active(ServerLevel space, net.minecraft.core.BlockPos stationCenter) {
        return SpaceRuntime.inSpace(space) && LunarResearchData.get(space.getServer()).active(stationCenter);
    }

    private static boolean deploy(ServerPlayer pilot) {
        ServerLevel level = pilot.serverLevel();
        if (!SpaceRuntime.inSpace(level) || !StationSystems.breathable(level, pilot.blockPosition())
                || pilot.server.getLevel(MOON) == null) return tell(pilot, "station");
        var center = StationSystems.station(pilot, level);
        if (center == null || !StationSystems.orbiting(level, center, "moon")) return tell(pilot, "moon_orbit");
        var station = StationSystems.byAnchor(level, center);
        if (station == null) return tell(pilot, "station");
        var source = pilot.getVehicle();
        if (source != null && (!(source instanceof cn.minerealms.ImmersiveAstra.hv.FlightRocket carrier)
                || !carrier.docked() || !pilot.getUUID().equals(carrier.owner())
                || !station.id.equals(carrier.stationId()) || !carrier.habitableCabin())) return false;
        var home = StationSystems.arrival(pilot, level);
        if (home == null || pilot.distanceToSqr(home) > 64) return tell(pilot, "station");
        if (!LunarEVA.equipped(pilot)) return tell(pilot, "suit");
        var spawn = cn.minerealms.ImmersiveAstra.station.StationLunarPort.berth(center);
        if (source == null) source = CrewSeats.carrier(level, station.id, pilot.getUUID(), spawn);
        var box = new AABB(spawn.add(-5, -5, -5), spawn.add(5, 6, 5));
        if (!level.getWorldBorder().isWithinBounds(box) || !level.noCollision(box)
                || !level.getEntities(pilot, box).isEmpty()) return tell(pilot, "blocked");
        if (!cn.minerealms.ImmersiveAstra.station.StationLunarPort.install(pilot,center)) return tell(pilot, "blocked");
        var craft = CRAFT.get().create(level);
        if (craft == null) return false;
        craft.initialize(pilot, spawn, station.id);
        if (!level.addFreshEntity(craft)) return false;
        if (!pilot.startRiding(craft, true)) {
            craft.discard();
            return false;
        }
        if (source != null) CrewSeats.follow(source, craft, pilot.getUUID());
        LunarResearchData.get(pilot.server).depart(craft.getUUID(), center);
        tell(pilot, "departed");
        return true;
    }
}
