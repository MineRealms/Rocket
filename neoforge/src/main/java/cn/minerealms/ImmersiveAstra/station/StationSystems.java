package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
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
import net.minecraft.world.item.CreativeModeTabs;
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
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.EventHooks;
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
import static com.gregtechceu.gtceu.api.tag.TagPrefix.ring;

/** S-0 pressure cell, deployment and docking. Stations occupy disjoint 32-metre cells. */
public final class StationSystems {
    private static final String ID = "immersiveastra";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredBlock<Block> HULL = panel("s0_casing", 0, false);
    static final DeferredBlock<Block> DECK = panel("s0_floor", 0, false);
    static final DeferredBlock<Block> WINDOW = panel("s0_window", 0, true);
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
    static final DeferredBlock<Block> LOCK = panel("s0_pressure_bulkhead", 9, false);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> CASING_ITEM = ITEMS.registerSimpleBlockItem(HULL);
    public static final DeferredItem<net.minecraft.world.item.BlockItem> BULKHEAD_ITEM = ITEMS.registerSimpleBlockItem(LOCK);
    static final DeferredItem<Item> FRAME = ITEMS.registerSimpleItem("s0_station_frame");
    public static final DeferredItem<Item> CORE = ITEMS.register("station_core", Core::new);
    private static final int[][] LANDINGS = {{0,0}, {1,0}, {-1,0}, {0,1}, {0,-1}, {1,1}, {-1,1}, {1,-1}, {-1,-1}};

    private StationSystems() {}

    private static DeferredBlock<Block> panel(String name, int light, boolean glass) {
        // Detached casing and bulkhead parts can be used in industrial recipes.
        if (name.equals("s0_casing") || name.equals("s0_pressure_bulkhead"))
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
        BLOCKS.register(bus);
        StationModules.init(bus);
        StationEngineering.init(bus);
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
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) -> {
            var level = event.getServer().getLevel(SpaceRuntime.SPACE);
            if (level != null && level.getGameTime() % 20 == 0) StationIndex.get(level).tick(level);
        });
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.display(event);
                event.accept(CASING_ITEM.get());
                event.accept(BULKHEAD_ITEM.get());
                event.accept(FRAME.get());
                event.accept(CORE.get());
            }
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
        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/s0_casing"),
                GTRecipeTypes.ASSEMBLER_RECIPES)
                .inputItems(plate, GTMaterials.Steel, 4).inputItems(plate, GTMaterials.Aluminium, 2)
                .inputItems(Propulsion.SEAL.get(), 2).outputItems(CASING_ITEM.get(), 4)
                .EUt(GTValues.VA[GTValues.HV]).duration(200).save(output);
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
        GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(ID, "station/station_core"),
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
            result.add(new Tile(x, -1, z, x == 0 && z == 0 ? FIELD : DECK));
            result.add(new Tile(x, 3, z, Math.abs(x) == 1 && Math.abs(z) <= 2 ? LAMP : HULL));
            if (Math.abs(x) != 3 && Math.abs(z) != 3) continue;
            for (int y = 0; y <= 2; y++) {
                boolean window = y == 1 && (Math.abs(x) <= 1 || Math.abs(z) <= 1);
                result.add(new Tile(x, y, z, x == -3 && z == 0 && y <= 1 ? LOCK : window ? WINDOW : HULL));
            }
        }
        for (int x = -4; x >= -10; x--) for (int z = -1; z <= 1; z++)
            result.add(new Tile(x, -1, z, x == -10 && z != 0 ? LAMP : DECK));
        return List.copyOf(result);
    }

    static boolean intact(ServerLevel level, BlockPos center) {
        if (!level.hasChunkAt(center)) return false;
        for (Tile tile : SHELL) {
            if (tile.x < -3) continue;
            var pos = tile.at(center);
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(tile.block.get())) return false;
        }
        return true;
    }

    public static boolean airlockAccess(ServerPlayer player, BlockPos pos, UUID configuredBy) {
        var owner = owner(player.serverLevel(),pos);
        if (player.hasPermissions(2)) return true;
        if (owner == null) return configuredBy == null || configuredBy.equals(player.getUUID());
        return authorized(player,owner) || configuredBy != null &&
                StationIndex.get(player.serverLevel()).service(owner).visit(player.getUUID());
    }

    public static boolean supplied(ServerLevel level, BlockPos pos) {
        if (!SpaceRuntime.inSpace(level)) return false;
        var owner = owner(level,pos);
        if (owner == null) return false;
        var s = StationIndex.get(level).service(owner);
        return s.online && s.oxygen > 0 && (room(level,s.center,pos) || StationWing.room(s,pos)
                || StationWing.fixed(s,pos) || SHELL.stream().anyMatch(tile -> tile.at(s.center).equals(pos)));
    }

    public static boolean breathable(ServerLevel level, BlockPos pos) {
        var chamber = cn.minerealms.ImmersiveAstra.station.airlock.AirlockController.chamberProtection(level,pos);
        if (chamber != null) return chamber;
        if (!SpaceRuntime.inSpace(level)) return false;
        var wing = StationWing.find(level,pos);
        if (wing != null) return StationWing.breathable(level,wing,pos);
        var center = cell(pos);
        if (!level.hasChunkAt(center.below()) || !room(level, center, pos)) return false;
        var service = StationIndex.get(level).local(center);
        return service != null && service.online && service.oxygen > 0 && intact(level, center)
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
        if (!heavy) return station.berth();
        level.getChunkAt(HeavyCargoBerth.collar(station));
        return HeavyCargoBerth.ready(level, station) ? HeavyCargoBerth.shipPosition(station) : null;
    }

    public static java.util.List<StationService> all(net.minecraft.server.MinecraftServer server) {
        var space = server.getLevel(SpaceRuntime.SPACE);
        return space == null ? java.util.List.of() : StationIndex.get(space).all();
    }

    public static StationService byId(net.minecraft.server.MinecraftServer server, UUID id) {
        var level = server.getLevel(SpaceRuntime.SPACE);
        return level == null || id == null ? null : StationIndex.get(level).byId(id);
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

    public static cn.minerealms.ImmersiveAstra.core.celestial.CelestialView viewAt(ServerLevel level, BlockPos pos) {
        var station = stationAt(level,pos);
        return station == null ? null : StationService.view(station);
    }

    public static String bodyAt(ServerLevel level, BlockPos pos) {
        var station = stationAt(level,pos);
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

    public static Vec3 arrival(ServerPlayer pilot, ServerLevel level) {
        var center = station(pilot, level);
        if (center == null) return null;
        for (int[] offset : LANDINGS) {
            Vec3 point = safe(pilot, level, center.offset(offset[0], 0, offset[1]));
            if (point != null) return point;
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
            ServerLevel level = player.serverLevel();
            if (!SpaceRuntime.inSpace(level) || !player.mayBuild() || player.isSpectator()
                    || !player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                    .getBoolean("immersiveastra:orbital")) return deny(player, stack, "orbit");
            var index = StationIndex.get(level);
            if (index.owned(player.getUUID()) != null) return deny(player, stack, "duplicate");

            // Use the next free local cell. The berth faces west, away from the pressure room.
            BlockPos start = cell(player.blockPosition().east(13));
            int y = Math.clamp(start.getY(), 80, 1968);
            for (int shift : new int[]{0, 32, -32}) {
                BlockPos center = new BlockPos(start.getX(), y, start.getZ() + shift);
                if (!deploy(level, player, index, center)) continue;
                if (!player.hasInfiniteMaterials()) stack.shrink(1);
                if (!player.isPassenger()) {
                    Vec3 point = arrival(player, level);
                    if (point != null) move(player, point);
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

    private static boolean deploy(ServerLevel level, ServerPlayer pilot, StationIndex index, BlockPos center) {
        if (index.at(center) != null || !level.getWorldBorder().isWithinBounds(bounds(center))) return false;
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
            if (EventHooks.onMultiBlockPlace(pilot, snapshots, Direction.UP) || !intact(level, center)) return false;
            placed = index.claim(pilot.getUUID(), center);
            return placed;
        } finally {
            if (!placed) {
                for (int i = snapshots.size() - 1; i >= 0; i--) snapshots.get(i).restore(Block.UPDATE_CLIENTS);
            }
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

    private static boolean authorized(Entity entity, UUID owner) {
        return owner == null || entity instanceof ServerPlayer player
                && (owner.equals(player.getUUID()) || player.hasPermissions(2)
                || StationIndex.get(player.serverLevel()).service(owner).granted(player.getUUID(), Role.ENGINEER));
    }

    private static void breakBlock(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        UUID owner = owner(level, event.getPos());
        if (owner != null && (!authorized(event.getPlayer(), owner)
                || StationModules.fixed(StationIndex.get(level).service(owner), event.getPos())
                || StationWing.fixed(StationIndex.get(level).service(owner),event.getPos())
                || SHELL.stream().anyMatch(tile -> tile.at(cell(event.getPos())).equals(event.getPos()))))
            event.setCanceled(true);
    }

    private static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !SpaceRuntime.inSpace(level)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var snapshot : multi.getReplacedBlockSnapshots()) {
                if (!authorized(event.getEntity(), owner(level, snapshot.getPos()))) {
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (!authorized(event.getEntity(), owner(level, event.getPos()))) event.setCanceled(true);
    }

    private static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && SpaceRuntime.inSpace(level))
            event.getAffectedBlocks().removeIf(pos -> owner(level, pos) != null);
    }

    private static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !SpaceRuntime.inSpace(player.level())) return;
        var level = player.serverLevel();
        var pos = event.getPos();
        UUID owner = owner(level, pos);
        if (owner == null) return;
        var service = StationIndex.get(level).service(owner);
        var block = level.getBlockState(pos);
        var id = player.getUUID();
        boolean access = authorized(player, owner);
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
                var s = StationIndex.get(server).service(owner);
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
        var service = StationIndex.get(level).service(owner);
        if (!StationModules.fixed(service, pos) && !StationWing.fixed(service,pos) && SHELL.stream().noneMatch(tile -> tile.at(service.center).equals(pos)))
            return false;
        return service.online && service.energy >= 640 + eu && service.draw(eu);
    }

    public static boolean mayAdjust(ServerPlayer player, BlockPos pos, UUID fixtureOwner) {
        UUID owner = owner(player.serverLevel(), pos);
        if (owner == null) return fixtureOwner == null || fixtureOwner.equals(player.getUUID()) || player.hasPermissions(2);
        return authorized(player, owner) || StationIndex.get(player.serverLevel()).service(owner).dock(player.getUUID());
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
