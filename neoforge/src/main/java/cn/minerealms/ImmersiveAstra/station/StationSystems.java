package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import com.gregtechceu.gtceu.api.capability.GTCapability;
import cn.minerealms.ImmersiveAstra.station.lighting.StationLighting;
import cn.minerealms.ImmersiveAstra.station.StationAccess.Role;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.foil;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.ring;

/** S-0 pressure cell, deployment and docking. The grid alignment is retained for older S-0 designs. */
public final class StationSystems {
    private static final String ID = "immersiveastra";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredBlock<Block> HULL = panel("s0_casing", 0, false);
    static final DeferredBlock<Block> SOLAR_BASE = panel("s0_solar_base", 0, false);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> SOLAR_BASE_ITEM = ITEMS.registerSimpleBlockItem(SOLAR_BASE);
    static final DeferredBlock<Block> RIB = panel("s0_rib", 0, false);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> RIB_ITEM = ITEMS.registerSimpleBlockItem(RIB);
    static final DeferredBlock<Block> THERMAL = panel("s0_thermal", 0, false);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> THERMAL_ITEM = ITEMS.registerSimpleBlockItem(THERMAL);
    static final DeferredBlock<Block> SHIELD = panel("s0_shield", 0, false);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> SHIELD_ITEM = ITEMS.registerSimpleBlockItem(SHIELD);
    public static final DeferredItem<Item> BLANKET = ITEMS.registerSimpleItem("s0_mli_blanket");
    public static final DeferredItem<Item> STRING = ITEMS.registerSimpleItem("hv_pv_string");

    static final DeferredBlock<Block> DECK = panel("s0_floor", 0, false);
    public static final DeferredBlock<Block> WINDOW = BLOCKS.register("s0_window", () -> new StationWindow(
            BlockBehaviour.Properties.of().strength(5,3600000).sound(SoundType.GLASS).noOcclusion()
                    .pushReaction(PushReaction.BLOCK).isViewBlocking((s,l,p)->false).isSuffocating((s,l,p)->false)));
    static final DeferredBlock<Block> LAMP = panel("s0_light_panel", 15, false);
    static final DeferredBlock<Block> FIELD = BLOCKS.register("gravity_adjustment_module", FieldBlock::new);
    private static final class FieldBlock extends Block {
        FieldBlock() {
            super(BlockBehaviour.Properties.of().strength(5, 3600000).pushReaction(PushReaction.BLOCK)
                    .sound(SoundType.METAL).lightLevel(s -> s.getValue(BlockStateProperties.POWERED) ? 6 : 0));
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.POWERED, true));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.POWERED);
        }
    }
    public static final DeferredBlock<Block> LOCK = BLOCKS.register("s0_pressure_bulkhead", StationBulkhead::new);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> CASING_ITEM = ITEMS.registerSimpleBlockItem(HULL);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> BULKHEAD_ITEM = ITEMS.registerSimpleBlockItem(LOCK);
    static final DeferredItem<Item> FRAME = ITEMS.registerSimpleItem("s0_station_frame");
    public static final DeferredItem<Item> CORE = ITEMS.register(StationMaterials.CORE, Core::new);
    private static final int[][] LANDINGS = {{0,0}, {1,0}, {-1,0}, {0,1}, {0,-1}, {1,1}, {-1,1}, {1,-1}, {-1,-1}};

    private StationSystems() {}

    private static DeferredBlock<Block> panel(String name, int light, boolean glass) {
        // Detached casing and bulkhead parts can be used in industrial recipes.
        if (name.equals("s0_casing") || name.equals("s0_solar_base") || name.equals("s0_pressure_bulkhead"))
            return BLOCKS.registerSimpleBlock(name, BlockBehaviour.Properties.of().strength(5, 3600000)
                    .sound(SoundType.METAL).pushReaction(PushReaction.BLOCK).lightLevel(s -> light));
        var props = BlockBehaviour.Properties.of().strength(light == 0 ? 5 : -1, 3600000).pushReaction(PushReaction.BLOCK)
                .sound(glass ? SoundType.GLASS : SoundType.METAL).lightLevel(s -> light);
        if (light != 0) props.noLootTable();
        if (glass) props.noOcclusion().isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false);
        return BLOCKS.registerSimpleBlock(name, props);
    }

    public static void init(IEventBus bus) {
        bus.addListener(StationMachines::register);
        ITEMS.register(bus);
        cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.register(bus);
        cn.minerealms.ImmersiveAstra.station.interior.StationInteriors.register(bus);
        cn.minerealms.ImmersiveAstra.station.interior.HabitatFurnitureRegistration.register(bus);
        cn.minerealms.ImmersiveAstra.board.Boards.register(bus);
        BLOCKS.register(bus);
        StationModules.init(bus);
        StationEngineering.init(bus);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.ChunkEvent.Load e)->{
            if(e.getLevel() instanceof ServerLevel level && e.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk c)
                StationWindow.loaded(level,c);
        });
        NeoForge.EVENT_BUS.addListener(StationGravity::tick);
        cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.register(bus);
        bus.addListener((RegisterCapabilitiesEvent event) -> {
            event.registerBlock(GTCapability.CAPABILITY_ENERGY_CONTAINER,
                    (l,p,s,b,d) -> service(l,p), FIELD.get(), StationModules.MACHINE.get(), StationEngineering.COUPLER.get());
            event.registerBlock(Capabilities.EnergyStorage.BLOCK, (l,p,s,b,d) -> {
                var station = service(l,p);
                return station == null ? null : station.fe;
            }, FIELD.get(), StationModules.MACHINE.get(), StationEngineering.COUPLER.get());
            event.registerBlock(Capabilities.FluidHandler.BLOCK,
                    (l,p,s,b,d) -> service(l,p), FIELD.get(), StationModules.MACHINE.get(), StationEngineering.COUPLER.get());
        });
        NeoForge.EVENT_BUS.addListener(StationAccess::register);
        StationGuard.register();
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) -> {
            var level = event.getServer().getLevel(SpaceRuntime.host());
            if (level != null && level.getGameTime() % 20 == 0) StationIndex.get(level).tick(level);
        });
        SpaceRuntime.setGravityField(entity -> {
            Level level = entity.level();
            if (!SpaceRuntime.inSpace(level)) return false;
            BlockPos pos = entity.blockPosition(), center = cell(pos);
            if (!level.hasChunkAt(center.below()) || !room(level, center, pos)) return StationGravity.inAnnex(entity) || StationWing.gravity(level,pos);
            var state = level.getBlockState(center.below());
            return state.is(FIELD.get()) && state.getValue(BlockStateProperties.POWERED);
        });
        NeoForge.EVENT_BUS.addListener(StationSystems::breakBlock);
        NeoForge.EVENT_BUS.addListener(StationSystems::placeBlock);
        NeoForge.EVENT_BUS.addListener(StationSystems::useBlock);
        NeoForge.EVENT_BUS.addListener(StationSystems::explosion);
    }

    public static void addRecipes(RecipeOutput output) {
        StationModules.addRecipes(output);
        StationEngineering.recipes(output);
        StationLighting.addRecipes(output);
        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/mli_blanket"), GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(foil, GTMaterials.Aluminium, 8)
                .inputItems(plate, GTMaterials.Polyethylene, 2)
                .inputItems(plate, GTMaterials.Polytetrafluoroethylene)
                .outputItems(StationSystems.BLANKET.get(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(160).save(output);

        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/s0_casing"), GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(plate, GTMaterials.Steel, 2)
                .inputItems(StationSystems.BLANKET.get(), 2)
                .inputItems(Propulsion.SEAL.get(), 2)
                .outputItems(StationSystems.CASING_ITEM.get(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(220).save(output);

        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/s0_rib"), GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(plate, GTMaterials.StainlessSteel, 2)
                .inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(StationSystems.BLANKET.get(), 2)
                .inputItems(Propulsion.SEAL.get(), 2)
                .outputItems(StationSystems.RIB_ITEM.get(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(260).save(output);

        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/s0_solar_base"), GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(
                        ResourceLocation.fromNamespaceAndPath(ID,"hv_photovoltaic_panel")).orElseThrow(), 8)
                .inputItems(StationSystems.RIB_ITEM.get())
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get())
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .outputItems(StationSystems.SOLAR_BASE_ITEM.get())
                .EUt(GTValues.VA[GTValues.HV]).duration(320).save(output);

        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/s0_thermal"), GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(StationSystems.CASING_ITEM.get(), 4)
                .inputItems(StationSystems.BLANKET.get(), 2)
                .inputItems(foil, GTMaterials.Aluminium, 4)
                .outputItems(StationSystems.THERMAL_ITEM.get(), 4)
                .EUt(GTValues.VA[GTValues.HV]).duration(120).save(output);

        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/s0_shield"), GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(StationSystems.CASING_ITEM.get(), 4)
                .inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(plate, GTMaterials.Polyethylene)
                .inputItems(plate, GTMaterials.StainlessSteel)
                .outputItems(StationSystems.SHIELD_ITEM.get(), 4)
                .EUt(GTValues.VA[GTValues.HV]).duration(160).save(output);

        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/s0_pressure_bulkhead"),
                GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(CASING_ITEM.get(), 2).inputItems(plate, GTMaterials.Rubber, 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_HV.get()).inputItems(Propulsion.SEAL.get(), 2)
                .outputItems(BULKHEAD_ITEM.get(), 2).EUt(GTValues.VA[GTValues.HV]).duration(300).save(output);
        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/s0_station_frame"),
                GTRecipeTypes.ASSEMBLER_RECIPES).circuitMeta(23)
                .inputItems(plate, GTMaterials.Steel, 4).inputItems(plate, GTMaterials.Aluminium, 4)
                .inputItems(Propulsion.SEAL.get(), 2).inputItems(ring, GTMaterials.Steel, 2)
                .outputItems(FRAME.get(), 4).EUt(GTValues.VA[GTValues.HV]).duration(450).save(output);
        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/" + StationMaterials.CORE),
                GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(FRAME.get(), 4).inputItems(CrewSystems.LIFE_SUPPORT.get())
                .inputItems(Propulsion.DOCKING_COLLAR.get()).inputItems(Propulsion.PV_CELL.get(), 4)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get(), 2)
                .outputItems(CORE.get()).EUt(GTValues.VA[GTValues.HV]).duration(900).save(output);
    }

    static BlockPos cell(BlockPos p) {
        return new BlockPos((p.getX() & ~31) + 16, (p.getY() & ~31) + 16, (p.getZ() & ~31) + 16);
    }

    static boolean interior(BlockPos center, BlockPos pos) {
        return Math.abs(center.getX() - pos.getX()) < 3 && Math.abs(center.getZ() - pos.getZ()) < 3
                && pos.getY() >= center.getY() && pos.getY() < center.getY() + 3;
    }

    private record Tile(int x, int y, int z, DeferredBlock<Block> block) {
        BlockPos at(BlockPos center) { return center.offset(x, y, z); }
    }

    private static final List<Tile> SHELL = layout();
    private static List<Tile> layout() {
        List<Tile> result = new ArrayList<>();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            result.add(new Tile(x, -1, z, x == 0 && z == 0 ? FIELD : HULL));
            result.add(new Tile(x, 3, z, Math.abs(x) == 1 && Math.abs(z) <= 2 ? LAMP : HULL));
            if (Math.abs(x) != 3 && Math.abs(z) != 3) continue;
            for (int y = 0; y <= 2; y++) {
                boolean window = y == 1 && (Math.abs(x) <= 1 || Math.abs(z) <= 1);
                result.add(new Tile(x, y, z, x == -3 && z == 0 && y <= 1 ? LOCK : window ? WINDOW : HULL));
            }
        }
        for (int x = -4; x >= -10; x--) for (int z = -1; z <= 1; z++)
            result.add(new Tile(x, -1, z, x == -10 && z != 0 ? LAMP : HULL));
        return List.copyOf(result);
    }

    public static boolean intact(ServerLevel level, BlockPos center) {
        if (!level.hasChunkAt(center)) return false;
        for (Tile tile : SHELL) {
            if (tile.x < -3) continue;
            var pos = tile.at(center);
            if (!level.hasChunkAt(pos) || !StationSkin.matches(level.getBlockState(pos),tile.block.get())) return false;
        }
        return true;
    }

    public static boolean airlockAccess(ServerPlayer player, BlockPos pos, UUID configuredBy) {
        var owner = claimAt(player.serverLevel(),pos);
        if (player.hasPermissions(2)) return true;
        if (owner == null) return configuredBy == null || configuredBy.equals(player.getUUID());
        return authorized(player,owner) || configuredBy != null &&
                owner.visit(player.getUUID());
    }

    public static boolean supplied(ServerLevel level, BlockPos pos) {
        if (!SpaceRuntime.inSpace(level)) return false;
        var owner = owner(level,pos);
        if (owner == null) return false;
        var s = stationAt(level,pos);
        return s != null && !s.sealed && s.online && s.oxygen > 0 && (room(level,s.center,pos) || StationWing.room(s,pos)
                || StationWing.fixed(s,pos) || SHELL.stream().anyMatch(tile -> tile.at(s.center).equals(pos)));
    }

    public static boolean breathable(ServerLevel level, BlockPos pos) {
        if (cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.breathable(level,pos)) return true;
        var chamber = cn.minerealms.ImmersiveAstra.station.airlock.AirlockController.chamberProtection(level,pos);
        if (chamber != null) return chamber;
        if (!SpaceRuntime.inSpace(level)) return false;
        var wing = StationWing.find(level,pos);
        if (wing != null) return !wing.sealed && StationWing.breathable(level,wing,pos);
        var center = cell(pos);
        if (!level.hasChunkAt(center.below()) || !room(level, center, pos)) return false;
        var service = StationIndex.get(level).local(center);
        return service != null && !service.sealed && service.online && service.oxygen > 0 && intact(level, center)
                && (interior(center, pos) || StationModules.sealed(level, service, pos));
    }

    public static StationService fieldLink(ServerLevel level, BlockPos pos, UUID owner) {
        if (!level.hasChunkAt(pos)) return null;
        var station = stationAt(level,pos);
        if (station == null || !station.owns(owner) || !station.online) return null;
        return StationWing.fixed(station,pos) || StationModules.fixed(station,pos)
                || SHELL.stream().anyMatch(tile -> tile.at(station.center).equals(pos)) ? station : null;
    }

    public static Vec3 cargoBerth(ServerLevel level, UUID id, UUID actor, boolean heavy) {
        var station = byId(level.getServer(), id);
        if (station == null || !station.canAccessCargo(actor) || !station.orbiting("earth")
                || !SpaceRuntime.inSpace(level)) return null;
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1})
            level.getChunkAt(station.anchor().offset(x, 0, z));
        if (!intact(level, station.anchor()) || !station.ready()) return null;
        if (!heavy) return StationPassengerPorts.position(station, StationBerths.Port.F1);
        level.getChunkAt(HeavyCargoBerth.collar(station));
        return HeavyCargoBerth.ready(level, station) ? HeavyCargoBerth.shipPosition(station) : null;
    }

    public static boolean protectedFromFreeFall(ServerLevel level, Entity entity) {
        return StationGuard.protectedSite(level, entity);
    }

    public static boolean hasStoredStations(ServerLevel level) { return !StationIndex.get(level).all().isEmpty(); }

    public static java.util.List<StationService> all(net.minecraft.server.MinecraftServer server) {
        var space = server.getLevel(SpaceRuntime.host());
        return space == null ? java.util.List.of() : StationIndex.get(space).all();
    }

    public static StationService byId(net.minecraft.server.MinecraftServer server, UUID id) {
        var level = server.getLevel(SpaceRuntime.host());
        return level == null || id == null ? null : StationIndex.get(level).byId(id);
    }

    public static boolean retiredAt(ServerLevel level, UUID id, String body) {
        if (!level.dimension().equals(SpaceRuntime.host())) return false;
        var index = StationIndex.get(level);
        var core = index.retiredCore(id, body);
        if (core == null || !level.isInWorldBounds(core)) return false;
        // Reusing the allocation does not revive the previous station. If a
        // chunk rollback left an unclaimed controller, require reconciliation.
        return index.local(core.above()) != null || !level.hasChunkAt(core) || level.isEmptyBlock(core);
    }

    public static StationService byAnchor(ServerLevel level, BlockPos pos) {
        return pos == null || !SpaceRuntime.inSpace(level) ? null : StationIndex.get(level).local(pos);
    }

    public static Vec3 safeSiteExit(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return safe(player,level,pos);
    }

    public static boolean mayFlowAcross(ServerLevel level, BlockPos from, BlockPos to) {
        return StationGuard.mayFlow(level,from,to);
    }

    public static StationService stationAt(ServerLevel level, BlockPos pos) {
        if (!SpaceRuntime.inSpace(level)) return null;
        var index = StationIndex.get(level);
        var wing = index.wing(pos);
        if (wing != null) return wing;
        var station = index.local(cell(pos));
        if (station != null && (bounds(station.center).inflate(2).contains(Vec3.atCenterOf(pos))
                || StationModules.claimed(station,pos))) return station;
        return null;
    }

    public static boolean permitsRespawnBinding(ServerLevel level, BlockPos pos, UUID player) {
        var station = stationAt(level, pos);
        return station != null && station.visit(player) && (StationWing.ready(level, station, StationModule.EV_WORKSHOP)
                || station.ready() && StationModules.operational(level, station, StationModules.Bay.UPGRADE));
    }

    public static boolean prepareRespawnStation(ServerLevel level, BlockPos pos) {
        var station = stationAt(level, pos);
        if (station == null) return false;
        if (StationWing.has(station, StationModule.EV_WORKSHOP)) {
            BlockPos workshop = StationModule.EV_WORKSHOP.position(StationWing.anchor(station), StationLayout.PHASED);
            if (!level.getBlockState(workshop).is(StationMachines.machines.get(StationModule.EV_WORKSHOP).getBlock())) return false;
            StationWing.loadRoomForRespawn(level, station, pos);
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                StationWing.loadRoomForRespawn(level, station, pos.relative(direction));
            }
            return true;
        }
        var upgrade = StationModules.Bay.UPGRADE;
        if (!upgrade.active(station)) return false;
        // The compact station's hull and EV upgrade can straddle a chunk boundary.
        loadRespawnHull(level, station.center);
        loadRespawnHull(level, upgrade.center(station));
        var room = StationModules.at(station, pos);
        if (room != null && room != upgrade) loadRespawnHull(level, room.center(station));
        return StationModules.operational(level, station, upgrade);
    }

    private static void loadRespawnHull(ServerLevel level, BlockPos center) {
        for (int x : new int[]{-3, 3}) for (int z : new int[]{-3, 3}) level.getChunkAt(center.offset(x, 0, z));
    }

    static StationService sceneStation(ServerLevel level, BlockPos pos) {
        if (!SpaceRuntime.inSpace(level)) return null;
        var physicalSite = StationIndex.get(level).protectedSite(pos.getX(), pos.getZ());
        return physicalSite == null ? stationAt(level,pos) : physicalSite;
    }

    public record Scene(String body, cn.minerealms.ImmersiveAstra.core.celestial.CelestialView view) {}

    public static Scene writeScene(ServerPlayer player, net.minecraft.nbt.CompoundTag packet) {
        var station = StationGuard.sceneStation(player);
        if (station == null) return null;
        packet.putUUID("Current", station.id);
        packet.putString("CurrentBody", station.orbit.body);
        if (station.deck >= 0) {
            StationTrimSnapshot.write(packet, StationWing.anchor(station), StationLayout.PHASED, station.deck,
                    station.openPassages, true, false, module -> StationWing.has(station, module)
                            && StationMachines.at(player.serverLevel(), station, module) != null, station.annexes);
        }
        if (station.region) {
            packet.putInt("CurrentX", station.center.getX());
            packet.putInt("CurrentZ", station.center.getZ());
        }
        return new Scene(station.orbit.body, StationService.view(station));
    }

    public static cn.minerealms.ImmersiveAstra.core.celestial.CelestialView viewAt(ServerLevel level, BlockPos pos) {
        var station = sceneStation(level,pos);
        return station == null ? null : StationService.view(station);
    }

    public static String bodyAt(ServerLevel level, BlockPos pos) {
        var station = sceneStation(level,pos);
        return station == null ? "earth" : station.orbit.body;
    }

    public static boolean orbiting(ServerLevel level, BlockPos pos, String body) {
        var station = stationAt(level,pos);
        return station != null && !station.orbit.moving() && station.orbit.body.equals(body);
    }

    public static BlockPos station(ServerPlayer pilot, ServerLevel level) {
        if (!SpaceRuntime.inSpace(level) || !pilot.isAlive()) return null;
        var center = StationIndex.get(level).destination(pilot.getUUID());
        if (center == null || !level.getWorldBorder().isWithinBounds(bounds(center))) return null;
        // The room and berth fit inside the four chunks bordering the cell centre.
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) level.getChunkAt(center.offset(x, 0, z));
        return intact(level, center) ? center : null;
    }

    public static BlockPos ownedStation(ServerPlayer player, ServerLevel space) {
        return StationIndex.get(space).owned(player.getUUID());
    }

    // A cross-region jump can outrun vanilla player tickets. Keep all four corners of
    // the pressure cell and its industrial spine ticking until player tracking catches up.
    private static final net.minecraft.server.level.TicketType<UUID> ARRIVAL =
            net.minecraft.server.level.TicketType.create("astra_station_arrival", UUID::compareTo, 200);

    static void keepArrival(ServerLevel level, BlockPos center, ServerPlayer player) {
        level.getChunkSource().addRegionTicket(ARRIVAL, new net.minecraft.world.level.ChunkPos(center), 4, player.getUUID());
    }

    public static Vec3 arrival(ServerPlayer pilot, ServerLevel level) {
        var center = station(pilot, level);
        if (center == null) return null;
        for (int[] offset : LANDINGS) {
            Vec3 point = safe(pilot, level, center.offset(offset[0], 0, offset[1]));
            if (point != null) {
                keepArrival(level, center, pilot);
                return point;
            }
        }
        return null;
    }

    public static Vec3 berth(ServerPlayer pilot, ServerLevel level) {
        var center = station(pilot, level);
        if (center == null) return null;
        var station = StationIndex.get(level).local(center);
        for (int offset : new int[]{0,2,-2}) {
            if (offset != 0 && (!station.online || !station.berthGuide)) return null;
            Vec3 point = Vec3.atBottomCenterOf(center.west(13).south(offset));
            AABB box = new AABB(point.x - 1, point.y, point.z - 1, point.x + 1, point.y + 5, point.z + 1);
            if (level.noCollision(pilot.getVehicle(), box) && !level.containsAnyLiquid(box)) return point;
        }
        return null;
    }

    static Vec3 safe(ServerPlayer player, ServerLevel level, BlockPos feet) {
        if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) return null;
        Vec3 point = Vec3.atBottomCenterOf(feet);
        AABB box = new AABB(point.x - .31, point.y, point.z - .31, point.x + .31, point.y + 1.85, point.z + .31);
        return level.noCollision(player, box) && !level.containsAnyLiquid(box) ? point : null;
    }

    private static AABB bounds(BlockPos center) {
        return new AABB(Vec3.atLowerCornerOf(center.offset(-15, -1, -3)), Vec3.atLowerCornerOf(center.offset(4, 4, 4)));
    }

    private static final class Core extends Item {
        Core() { super(new Properties().stacksTo(1).rarity(Rarity.RARE)); }

        @Override public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
            var stack = user.getItemInHand(hand);
            if (!(user instanceof ServerPlayer player)) return InteractionResultHolder.success(stack);
            var origin = player.serverLevel();
            boolean onHost = SpaceRuntime.inSpace(origin);
            var binding = cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService.serverCatalog().binding(origin.dimension());
            String body = onHost ? bodyAt(origin,player.blockPosition())
                    : cn.minerealms.ImmersiveAstra.core.station.StationBodies.of(binding);
            if (!player.mayBuild() || player.isSpectator() || body == null
                    || (!onHost && (binding.surface() || !binding.environment().orbitLike()))
                    || (onHost && !player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                    .getBoolean("immersiveastra:orbital"))) return deny(player, stack, "orbit");
            var level = player.server.getLevel(SpaceRuntime.host());
            if (level == null) return deny(player, stack, "orbit");
            var index = StationIndex.get(level);
            if (index.count(player.getUUID()) >= StationIndex.LIMIT) return deny(player, stack, "duplicate");

            // Survival deployment uses the current ship. A dismounted C-20 pilot can
            // reboard a parked vehicle here; never move the pilot alone across regions.
            if (onHost) {
                FlightRocket craft = player.getVehicle() instanceof FlightRocket r ? r : null;
                if (!player.isPassenger()) {
                    var ships = level.getEntitiesOfClass(FlightRocket.class,player.getBoundingBox().inflate(16),
                            r -> player.getUUID().equals(r.owner()) && r.isCrewed() && r.isPickable());
                    if (!ships.isEmpty()) craft = ships.getFirst();
                }
                if (craft == null ? !player.hasInfiniteMaterials() || player.isPassenger()
                        : craft.docked() || !craft.isPickable() || !craft.isCrewed() || craft.isRemoved()
                        || !player.getUUID().equals(craft.owner()) || craft.landed()
                        || !player.isPassenger() && (craft.isVehicle() || !player.startRiding(craft,true)))
                    return deny(player,stack,"need_ship");
            }

            for (int attempt=0; attempt<3; attempt++) {
                BlockPos center = index.allocate(level);
                if (center == null) break;
                if (!deploy(level, player, index, center, body)) continue;
                if (!player.hasInfiniteMaterials()) stack.shrink(1);
                if (onHost && !player.isPassenger()) {
                    Vec3 point = arrival(player, level);
                    if (point != null) {
                        allowSiteTransition(player);
                        move(player, point);
                    }
                }
                player.displayClientMessage(Component.translatable("astra.station.deployed",
                        center.getX(), center.getY(), center.getZ()), false);
                return InteractionResultHolder.consume(stack);
            }
            return deny(player, stack, "blocked");
        }

        private static InteractionResultHolder<ItemStack> deny(ServerPlayer player, ItemStack stack, String key) {
            player.displayClientMessage(Component.translatable("astra.station." + key), true);
            return InteractionResultHolder.fail(stack);
        }
    }

    private static boolean deploy(ServerLevel level, ServerPlayer pilot, StationIndex index, BlockPos center, String body) {
        if (!cn.minerealms.ImmersiveAstra.core.station.StationBodies.valid(body)
                || index.local(center) != null || !level.getWorldBorder().isWithinBounds(bounds(center))) return false;
        var ship = pilot.getRootVehicle();
        var build = bounds(center);
        var berth = new AABB(Vec3.atLowerCornerOf(center.offset(-14, 0, -1)), Vec3.atLowerCornerOf(center.offset(-11, 5, 2)));
        if (!level.getEntities((Entity) null, build.minmax(berth),
                e -> e.getRootVehicle() != ship || e.getBoundingBox().intersects(build)
                        && !berth.contains(e.position())).isEmpty()) return false;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-15, -1, -3), center.offset(3, 4, 3))) {
            if (!level.getBlockState(pos).isAir() || !level.mayInteract(pilot, pos)) return false;
        }
        var snapshots = new ArrayList<BlockSnapshot>(SHELL.size());
        boolean placed = false;
        try {
            for (Tile tile : SHELL) {
                var pos = tile.at(center);
                snapshots.add(BlockSnapshot.create(level.dimension(), level, pos));
                if (!level.setBlock(pos, tile.block.get().defaultBlockState(), Block.UPDATE_CLIENTS)) return false;
            }
            if (StationGuard.placePlan(level,pilot,snapshots) || !intact(level, center)) return false;
            placed = index.claim(pilot.getUUID(), center, body);
            return placed;
        } finally {
            if (!placed) {
                for (int i = snapshots.size() - 1; i >= 0; i--) snapshots.get(i).restore(Block.UPDATE_CLIENTS);
            }
        }
    }

    /** A closed S-0 shell contains no arbitrary block entities. Never move or delete player blocks. */
    static boolean dismantle(ServerLevel level, ServerPlayer actor, StationService s, boolean relocate) {
        if (!s.sealed || !s.owns(actor.getUUID()) || s.deck >= 0 || s.modules != 0 || s.installed != 0
                || !s.annexes.isEmpty() || s.berthGuide) return false;
        var dest = relocate ? s.index.allocate(level) : null;
        if (relocate && dest == null) return false;
        var old = new java.util.HashMap<BlockPos,Block>();
        for (Tile tile : SHELL) old.put(tile.at(s.center),tile.block.get());
        for (BlockPos delta : BlockPos.betweenClosed(-15,-1,-3,3,4,3)) {
            var p = s.center.offset(delta);
            var state = level.getBlockState(p);
            if (!level.mayInteract(actor,p) || level.getBlockEntity(p) != null
                    || (old.containsKey(p) ? !state.is(old.get(p)) : !state.isAir())) return false;
            if (relocate) {
                var target = dest.offset(delta);
                if (!level.mayInteract(actor,target) || !level.isEmptyBlock(target)) return false;
            }
        }
        if (!level.getEntities((Entity)null,bounds(s.center)).isEmpty()
                || relocate && !level.getEntities((Entity)null,bounds(dest)).isEmpty()) return false;
        var snapshots = new ArrayList<BlockSnapshot>();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        boolean done = false;
        try {
            if (relocate) {
                for (Tile tile : SHELL) {
                    var target = tile.at(dest);
                    snapshots.add(BlockSnapshot.create(level.dimension(),level,target));
                    if (!level.setBlock(target,level.getBlockState(tile.at(s.center)),flags)) return false;
                }
                if (StationGuard.placePlan(level,actor,snapshots) || !intact(level,dest)) return false;
            }
            for (var source : old.keySet()) {
                snapshots.add(BlockSnapshot.create(level.dimension(),level,source));
                if (!level.setBlock(source,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),flags)) return false;
            }
            if (relocate) s.index.move(s,dest);
            else s.index.retire(s);
            done = true;
            return true;
        } finally {
            if (!done) for (var snapshot : snapshots.reversed()) snapshot.restore(flags);
        }
    }

    static UUID owner(ServerLevel level, BlockPos pos) {
        if (!SpaceRuntime.inSpace(level)) return null;
        BlockPos center = cell(pos);
        var service = StationIndex.get(level).local(center);
        if (service != null && (bounds(center).contains(Vec3.atCenterOf(pos)) || StationModules.claimed(service, pos)))
            return service.owner;
        var wing = StationWing.find(level,pos);
        return wing == null ? null : wing.owner;
    }

    public static StationService claimAt(ServerLevel level, BlockPos pos) {
        if (!SpaceRuntime.inSpace(level)) return null;
        var site = StationIndex.get(level).protectedSite(pos.getX(),pos.getZ());
        return site != null ? site : owner(level,pos) == null ? null : stationAt(level,pos);
    }

    public static boolean validElevatorSite(ServerLevel level, BlockPos pos) {
        return SpaceRuntime.inSpace(level) && StationIndex.fits(level,pos) && StationIndex.get(level).hasClearance(pos);
    }

    /** Same-dimension travel calls this only after verifying the intended destination. */
    public static void allowSiteTransition(ServerPlayer player) {
        StationGuard.allowTransition(player);
    }

    public static void evacuatePassenger(ServerPlayer player) {
        StationGuard.evacuatePassenger(player);
    }

    public static boolean boardAccess(ServerPlayer player, BlockPos pos, boolean write) {
        var site = claimAt(player.serverLevel(),pos);
        return authorized(player,site) || (!write && site.visit(player.getUUID()));
    }

    private static boolean authorized(Entity entity, StationService owner) {
        return owner == null || entity instanceof ServerPlayer player
                && (player.hasPermissions(2) || owner.granted(player.getUUID(), Role.ENGINEER));
    }

    private static void breakBlock(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var owner = claimAt(level,event.getPos());
        if (owner != null && (!authorized(event.getPlayer(), owner)
                || StationPassengerPorts.busyHardware(level,owner,event.getPos())
                || StationModules.fixed(owner, event.getPos())
                || StationWing.fixed(owner,event.getPos())
                || SHELL.stream().anyMatch(tile -> tile.at(owner.center).equals(event.getPos()))))
            event.setCanceled(true);
    }

    private static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !SpaceRuntime.inSpace(level)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var snapshot : multi.getReplacedBlockSnapshots()) {
                if (!authorized(event.getEntity(), claimAt(level, snapshot.getPos()))) {
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (!authorized(event.getEntity(), claimAt(level, event.getPos()))) event.setCanceled(true);
    }

    private static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && SpaceRuntime.inSpace(level))
            event.getAffectedBlocks().removeIf(pos -> claimAt(level, pos) != null);
    }

    private static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !SpaceRuntime.inSpace(player.level())) return;
        var level = player.serverLevel();
        var pos = event.getPos();
        var service = claimAt(level,pos);
        if (service == null) return;
        var block = level.getBlockState(pos);
        var id = player.getUUID();
        boolean access = authorized(player,service);
        if (block.getBlock() instanceof cn.minerealms.ImmersiveAstra.board.Panel
                && event.getItemStack().isEmpty() && service.visit(id)) return;
        boolean airlock = block.is(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.CONTROLLER.get())
                || block.is(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.PANEL.get())
                || block.is(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.FRAME.get())
                || StationWing.portal(service,pos) || block.is(LOCK.get()) || StationModules.isDoor(block) || block.is(FIELD.get());
        boolean cargo = level.getBlockEntity(pos) instanceof net.minecraft.world.Container;
        if (!access && !(airlock && service.visit(id)) && !(cargo && service.granted(id, Role.CARGO))
                && !(event.getItemStack().is(StationLighting.DIMMER.get()) && service.dock(id))) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            player.displayClientMessage(Component.translatable("astra.station.private"), true);
            return;
        }
        if (event.getItemStack().is(StationLighting.DIMMER.get())) return;
        if (event.getHand() == InteractionHand.MAIN_HAND && !player.isPassenger() && !player.isSpectator()) {
            if (StationWing.use(level,player,service,pos,access) || StationModules.use(level, player, service, pos, block, access)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
                return;
            }
            if (block.is(FIELD.get()) && player.getMainHandItem().isEmpty() && !player.isShiftKeyDown()) {
                service.status(player);
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
                return;
            }
        }
        if (!block.is(LOCK.get()) || !(pos.equals(service.center.west(3)) || pos.equals(service.center.west(3).above()))
                || event.getHand() != InteractionHand.MAIN_HAND
                || player.isPassenger() || player.isSpectator()) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        var center = cell(pos);
        var target = safe(player, level, center.west(interior(center, player.blockPosition()) ? 5 : 2));
        if (target != null && intact(level, center)) move(player, target);
        else player.displayClientMessage(Component.translatable("astra.station.blocked"), true);
    }

    private static StationService service(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server) || !SpaceRuntime.inSpace(level)) return null;
        if (level.getBlockState(pos).is(StationEngineering.COUPLER.get())) {
            for (Direction dir : Direction.values()) {
                var panel = pos.relative(dir);
                var owner = owner(server,panel);
                if (owner == null) continue;
                var s = stationAt(server,panel);
                if (StationWing.fixed(s,panel) || StationModules.fixed(s,panel)
                        || SHELL.stream().anyMatch(tile -> tile.at(s.center).equals(panel))) return s.attach(server);
            }
            return null;
        }
        var station = StationIndex.get(server).local(cell(pos));
        return station != null && (station.center.below().equals(pos) || StationModules.workshop(station, pos))
                ? station.attach(server) : null;
    }

    static void syncField(ServerLevel level, BlockPos center, boolean online) {
        var pos = center.below();
        var state = level.getBlockState(pos);
        if (state.is(FIELD.get()) && state.getValue(BlockStateProperties.POWERED) != online)
            level.setBlock(pos, state.setValue(BlockStateProperties.POWERED, online), Block.UPDATE_CLIENTS);
    }

    public static boolean supplyLight(ServerLevel level, BlockPos pos, int eu) {
        UUID owner = owner(level, pos);
        if (owner == null) return false;
        var service = stationAt(level,pos);
        if (!StationModules.fixed(service, pos) && !StationWing.fixed(service,pos) && SHELL.stream().noneMatch(tile -> tile.at(service.center).equals(pos)))
            return false;
        return service.online && service.energy >= 640 + eu && service.draw(eu);
    }

    public static boolean mayAdjust(ServerPlayer player, BlockPos pos, UUID fixtureOwner) {
        var owner = claimAt(player.serverLevel(),pos);
        if (owner == null) return fixtureOwner == null || fixtureOwner.equals(player.getUUID()) || player.hasPermissions(2);
        return authorized(player, owner) || owner.dock(player.getUUID());
    }

    static boolean room(Level level, BlockPos center, BlockPos pos) {
        return interior(center, pos) || StationModules.inRoom(level, center, pos);
    }

    static void move(ServerPlayer player, Vec3 point) {
        player.teleportTo(point.x, point.y, point.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.fallDistance = 0;
    }
}
