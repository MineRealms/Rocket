package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.lunar.DockingPose;
import cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
import cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class StationLunarPort {
    private static final Direction.Axis AXIS = Direction.Axis.X;
    static final BlockPos OUTER = new BlockPos(-2, 1, -2);
    private static final BlockPos INNER = new BlockPos(1, 1, -2);
    private static final BlockPos MODEL = OUTER.below();
    static final StationTopology.Gate OUTER_GATE = new StationTopology.Gate(AXIS, List.of(OUTER, OUTER.above()), null, false);
    static final StationTopology.Gate INNER_GATE = new StationTopology.Gate(AXIS, List.of(INNER, INNER.above()), null, true);
    static final List<BlockPos> VOLUME = List.of(OUTER.east(), OUTER.east().above(), OUTER.east(2), OUTER.east(2).above());
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, IA.MODID);
    public static final net.minecraftforge.registries.RegistryObject<BlockEntityType<CollarEntity>> COLLAR =
            ENTITIES.register("station_lunar_collar", () -> BlockEntityType.Builder.of(CollarEntity::new,
                    StationBlocks.LUNAR_COLLAR.get()).build(null));

    private StationLunarPort() {}
    public static void register(IEventBus bus) { ENTITIES.register(bus); }

    public static final class CollarBlock extends BaseEntityBlock {
        public CollarBlock() { super(Properties.of().strength(4, 10).requiresCorrectToolForDrops()); }
        @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CollarEntity(pos, state); }
    }

    public static final class CollarEntity extends BlockEntity {
        public CollarEntity(BlockPos pos, BlockState state) { super(COLLAR.get(), pos, state); }
        @Override public net.minecraft.world.phys.AABB getRenderBoundingBox() {
            return new net.minecraft.world.phys.AABB(getBlockPos()).inflate(3);
        }
    }

    public static DockingPose pose(StationData.Station station) {
        return new DockingPose(Vec3.atLowerCornerOf(station.anchor().offset(MODEL)).add(-.22, 2, .5),
                new Vec3(-1, 0, 0), new Vec3(0, 1, 0));
    }

    public static boolean install(ServerLevel level, StationData.Station station) {
        if (!station.stacked() || station.isElevator()) return false;
        if (station.lunarCollar) return intact(level, station);
        for (var local : VOLUME) {
            var pos = station.anchor().offset(local);
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).isAir()) return false;
        }
        for (var cell : Blueprint.CELLS.entrySet()) {
            var pos = station.anchor().offset(cell.getKey());
            if (!level.hasChunkAt(pos) || level.getBlockEntity(pos) != null) return false;
            var actual = level.getBlockState(pos);
            if (replaces(cell.getKey()) ? !StationSkin.rib(actual) : !actual.isAir()) return false;
        }
        for (var cell : Blueprint.CELLS.entrySet()) level.setBlockAndUpdate(station.anchor().offset(cell.getKey()), cell.getValue());
        station.lunarCollar = true;
        StationData.get(level.getServer()).setDirty();
        StationPressure.invalidate(level, station);
        return true;
    }

    private static final class Blueprint {
        static final Map<BlockPos, BlockState> CELLS = create();
        private static Map<BlockPos, BlockState> create() {
            var cells = new LinkedHashMap<BlockPos, BlockState>();
            var frame = StationBlocks.RIB.get().defaultBlockState();
            for (int x = -2; x <= 0; x++) for (int y = 0; y <= 3; y++) for (int z = -3; z <= -1; z++) {
                if (y != 1 && y != 2 || z != -2) cells.put(new BlockPos(x, y, z), frame);
            }
            cells.put(MODEL, StationBlocks.LUNAR_COLLAR.get().defaultBlockState());
            for (var cell : OUTER_GATE.panels()) cells.put(cell, StationBulkhead.panel(AXIS));
            for (var cell : INNER_GATE.panels()) cells.put(cell, StationBulkhead.panel(AXIS));
            return Map.copyOf(cells);
        }
    }

    static Map<BlockPos,BlockState> maintenanceCells() { return Blueprint.CELLS; }

    static boolean loaded(ServerLevel level, StationData.Station station) {
        var origin=station.anchor();
        for (var offset:Blueprint.CELLS.keySet()) if (!level.hasChunkAt(origin.offset(offset))) return false;
        return true;
    }

    static boolean intact(ServerLevel level, StationData.Station station) {
        for (var entry : Blueprint.CELLS.entrySet()) {
            var pos = station.anchor().offset(entry.getKey());
            if (!level.hasChunkAt(pos)) return false;
            var actual = level.getBlockState(pos);
            if (!StationSkin.matches(actual, entry.getValue().getBlock()) || actual.is(StationBlocks.BULKHEAD.get())
                    && actual.getValue(BlockStateProperties.AXIS) != AXIS) return false;
        }
        return true;
    }

    public static boolean ready(ServerLevel level, StationData.Station station) {
        return level.dimension().equals(StationService.host(level.getServer())) && station.lunarCollar
                && station.status == StationData.Status.READY && intact(level, station);
    }

    static boolean replaces(BlockPos local) { return INNER_GATE.panels().contains(local); }

    static boolean sealedByLander(ServerLevel level, StationData.Station station) {
        return ready(level, station) && station.lander != null
                && level.getEntity(station.lander) instanceof LunarCraftEntity lander && lander.sealsStationPort(station);
    }

    public static boolean cycle(ServerLevel level, StationData.Station station, boolean open) {
        if (!level.dimension().equals(StationService.host(level.getServer())) || !station.lunarCollar) return false;
        if (!open && OUTER_GATE.panels().stream().allMatch(cell -> StationBulkhead.seals(level.getBlockState(station.anchor().offset(cell)), AXIS))) return true;
        if (!StationTopology.cycle(level, station, OUTER_GATE, open)) return false;
        StationPressure.invalidate(level, station);
        return true;
    }

    public static Vec3 transfer(ServerLevel level, StationData.Station station, Player actor) {
        if (actor.level() != level || !ready(level, station) || station.travel != StationData.Travel.IDLE || station.oxygen <= 0
                || station.energy <= 0 || station.absorber <= 0 || !station.accessible(actor.getUUID())) return null;
        var feet = Vec3.atBottomCenterOf(station.anchor().offset(OUTER.east()));
        return StationPressure.habitable(level, station, feet.add(0, 1.6, 0))
                && CapsuleSafety.clearExit(level, actor, feet, true) ? feet : null;
    }
}
