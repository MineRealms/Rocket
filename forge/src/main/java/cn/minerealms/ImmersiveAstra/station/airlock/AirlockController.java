package cn.minerealms.ImmersiveAstra.station.airlock;

import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class AirlockController extends BlockEntity {
    private static final int EQUALIZATION_TICKS = 40;
    private static final Set<AirlockController> ACTIVE = new HashSet<>();

    private int width;
    private int height;
    private int depth;
    private UUID owner;
    private BlockPos master;
    private Side open = Side.NONE;
    private Side requested = Side.NONE;
    private long equalizesAt;
    private boolean pressurized;

    private enum Side { NONE, INNER, OUTER }

    AirlockController(BlockPos pos, BlockState state) {
        super(AirlockBlocks.CONTROL_ENTITY.get(), pos, state);
    }

    @Override
    public void onLoad() {
        if (level instanceof ServerLevel) ACTIVE.add(this);
    }

    @Override
    public void setRemoved() {
        ACTIVE.remove(this);
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        ACTIVE.remove(this);
        super.onChunkUnloaded();
    }

    public static Boolean chamberProtection(ServerLevel level, Entity entity) {
        for (var lock : ACTIVE) {
            if (lock.level != level || lock.master != null || lock.depth == 0) continue;
            var frame = lock.frame();
            Vec3 eyes = entity.getEyePosition();
            if (frame.volume(1, lock.depth - 1).contains(eyes)) {
                return lock.pressurized && lock.intact() && PressureSeal.chamberLeak(level, frame, lock.depth) == null;
            }
        }
        return null;
    }

    static boolean containedByOuterGate(Level level, BlockPos pos, Direction inwards) {
        for (var lock : ACTIVE) {
            if (lock.level != level || lock.depth == 0 || lock.master != null || lock.open != Side.INNER) continue;
            var frame = lock.frame();
            if (inwards != frame.outward().getOpposite() || !frame.volume(0, 0).contains(Vec3.atCenterOf(pos))) continue;
            var outer = frame.outer(lock.depth);
            return lock.intact(outer) && outer.allPanels(panel -> !level.getBlockState(panel).getValue(AirlockBlocks.OPEN))
                    && PressureSeal.chamberLeak(level, frame, lock.depth) == null;
        }
        return false;
    }

    static boolean useGate(ServerPlayer player, BlockPos pos, boolean perimeter) {
        if (player.isSpectator()) return false;
        for (var lock : ACTIVE) {
            if (lock.level != player.serverLevel() || lock.master != null || lock.width == 0
                    || lock.isRemoved() || !lock.level.hasChunkAt(lock.worldPosition)) continue;
            var frame = lock.frame();
            if (frame.containsGateBlock(pos, perimeter)) {
                lock.operate(player, Side.INNER, player.isShiftKeyDown());
                return true;
            }
            if (lock.depth > 0 && frame.outer(lock.depth).containsGateBlock(pos, perimeter)) {
                lock.operate(player, Side.OUTER, player.isShiftKeyDown());
                return true;
            }
        }
        return false;
    }

    void use(ServerPlayer player, boolean inspect) {
        if (player.isSpectator() || !(level instanceof ServerLevel server)) return;
        if (master != null) {
            if (level.hasChunkAt(master) && level.getBlockEntity(master) instanceof AirlockController control) {
                control.operate(player, Side.OUTER, inspect);
            } else {
                message(player, "offline");
            }
            return;
        }
        if (width == 0) {
            if (!canConfigure(server, player)) {
                message(player, "denied");
            } else if (!form(player)) {
                message(player, "invalid_frame");
            }
            return;
        }
        operate(player, Side.INNER, inspect);
    }

    private boolean canConfigure(ServerLevel server, ServerPlayer player) {
        if (!server.dimension().equals(StationService.host(server.getServer()))) return true;
        var station = StationData.get(server.getServer()).at(worldPosition.getX(), worldPosition.getZ());
        return station == null || station.owns(player.getUUID());
    }

    private boolean canOperate(ServerPlayer player) {
        if (player.getUUID().equals(owner)) return true;
        var station = StationService.current(player);
        return station != null && station.owns(owner) && station.accessible(player.getUUID());
    }

    private AirlockFrame frame() {
        return new AirlockFrame(worldPosition, getBlockState().getValue(AirlockBlocks.FACING), width, height);
    }

    private boolean form(ServerPlayer player) {
        Direction direction = getBlockState().getValue(AirlockBlocks.FACING);
        var inner = AirlockFrame.find(level, worldPosition, direction);
        if (inner == null || !clearForFormation(inner)) return false;
        for (int distance = AirlockFrame.MIN_DEPTH; distance <= AirlockFrame.MAX_DEPTH; distance++) {
            var outer = inner.outer(distance);
            if (!level.hasChunkAt(outer.origin()) || !(level.getBlockEntity(outer.origin()) instanceof AirlockController slave)) continue;
            if (slave.width != 0 || slave.master != null || !outer.complete(level) || !clearForFormation(outer)
                    || PressureSeal.chamberLeak(level, inner, distance) != null) return false;
            slave.master = worldPosition.immutable();
            slave.setChanged();
            depth = distance;
            buildPanels(outer);
            break;
        }
        width = inner.width();
        height = inner.height();
        owner = player.getUUID();
        buildPanels(inner);
        setChanged();
        message(player, depth > 0 ? "paired" : "formed", width, height);
        return true;
    }

    boolean commission(ServerPlayer player) {
        return width > 0 ? depth > 0 && player.getUUID().equals(owner) && intact() : form(player) && depth > 0;
    }

    public boolean isDockingPort(UUID stationOwner) {
        return master == null && depth > 0 && stationOwner.equals(owner) && intact()
                && PressureSeal.chamberLeak(level, frame(), depth) == null;
    }

    public boolean isolatesOuterVacuum() { return open != Side.OUTER && requested != Side.OUTER; }

    public boolean secureForDeparture() {
        if (!seal()) return false;
        requested = Side.NONE;
        setChanged();
        return true;
    }

    private boolean clearForFormation(AirlockFrame frame) {
        return frame.allPanels(pos -> level.getBlockState(pos).isAir()) && unoccupied(frame);
    }

    private void buildPanels(AirlockFrame frame) {
        for (int v = 1; v <= frame.height(); v++) {
            for (int u = 1; u <= frame.width(); u++) {
                var detail = u == 1 || u == frame.width() ? AirlockBlocks.Detail.GASKET
                        : u == (frame.width() + 1) / 2 || u == frame.width() / 2 + 1 ? AirlockBlocks.Detail.SEAM
                        : v == 1 || v == frame.height() ? AirlockBlocks.Detail.STRIPE : AirlockBlocks.Detail.PANEL;
                level.setBlock(frame.cell(u, v, 0), AirlockBlocks.PANEL.get().defaultBlockState()
                        .setValue(AirlockBlocks.FACING, frame.outward()).setValue(AirlockBlocks.DETAIL, detail), Block.UPDATE_ALL);
            }
        }
    }

    private boolean intact() {
        return width > 0 && intact(frame()) && (depth == 0 || intact(frame().outer(depth)));
    }

    private boolean intact(AirlockFrame frame) {
        return frame.complete(level) && frame.allPanels(pos -> level.getBlockState(pos).is(AirlockBlocks.PANEL.get()));
    }

    private boolean unoccupied(AirlockFrame gate) {
        return level.getEntitiesOfClass(Entity.class, gate.volume(0, 0), entity ->
                !entity.isSpectator() && (entity instanceof net.minecraft.world.entity.LivingEntity || entity.isPickable())).isEmpty();
    }

    private void setGate(AirlockFrame frame, boolean opened) {
        frame.allPanels(pos -> {
            var state = level.getBlockState(pos);
            if (state.is(AirlockBlocks.PANEL.get()) && state.getValue(AirlockBlocks.OPEN) != opened) {
                level.setBlock(pos, state.setValue(AirlockBlocks.OPEN, opened), Block.UPDATE_ALL);
            }
            return true;
        });
    }

    private void operate(ServerPlayer player, Side side, boolean inspect) {
        if (!canOperate(player)) {
            message(player, "denied");
            return;
        }
        if (!intact()) {
            message(player, "incomplete");
            return;
        }
        var inner = frame();
        if (depth == 0) {
            if (inspect) {
                message(player, "single");
            } else if (open == Side.NONE || unoccupied(inner)) {
                open = open == Side.NONE ? Side.INNER : Side.NONE;
                setGate(inner, open != Side.NONE);
                sound();
                setChanged();
            } else {
                message(player, "occupied");
            }
            return;
        }
        var leak = PressureSeal.chamberLeak(level, inner, depth);
        if (leak != null) {
            message(player, "leak", leak.toShortString());
            return;
        }
        if (inspect) {
            if (side == Side.INNER && player.getMainHandItem().is(com.gregtechceu.gtceu.common.data.GTItems.TOOL_DATA_STICK.get())
                    && openDockedCargo(player)) return;
            message(player, "report", open.name(), pressurized ? 101 : 0);
            return;
        }
        var station = StationService.current(player);
        if (side == Side.OUTER && station != null && !station.stacked() && !station.isElevator()
                && StationPorts.dockingAirlock(player.serverLevel(), station) == this
                && !cn.minerealms.ImmersiveAstra.station.StationTemplate.hatchClosed(player.serverLevel(), station)) {
            message(player, "interlock");
            return;
        }
        var previous = open;
        if (!seal()) {
            message(player, "occupied");
            return;
        }
        if (previous == side || requested == side) {
            requested = Side.NONE;
        } else {
            requested = side;
            equalizesAt = level.getGameTime() + EQUALIZATION_TICKS;
            message(player, "equalizing");
        }
        setChanged();
    }

    private boolean openDockedCargo(ServerPlayer player) {
        var station = StationService.current(player);
        if (station == null || StationPorts.dockingAirlock(player.serverLevel(), station) != this) return false;
        for (var ship : station.docked) {
            if (player.serverLevel().getEntity(ship) instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity rocket
                    && rocket.openFreightHold(player, true)) return true;
        }
        return false;
    }

    public boolean seal() {
        if (open == Side.NONE) return true;
        var gate = open == Side.INNER ? frame() : frame().outer(depth);
        if (!unoccupied(gate)) return false;
        setGate(gate, false);
        open = Side.NONE;
        sound();
        setChanged();
        return true;
    }

    static void tick(Level level, BlockPos pos, BlockState state, AirlockController control) {
        if (control.master != null || control.depth == 0 || control.requested == Side.NONE) return;
        if (level.getGameTime() < control.equalizesAt) return;
        var frame = control.frame();
        if (control.intact() && PressureSeal.chamberLeak(level, frame, control.depth) == null) {
            control.open = control.requested;
            control.pressurized = control.open == Side.INNER && control.hasSupply((ServerLevel) level, frame);
            control.setGate(control.open == Side.INNER ? frame : frame.outer(control.depth), true);
            control.sound();
        }
        control.requested = Side.NONE;
        control.setChanged();
    }

    private boolean hasSupply(ServerLevel server, AirlockFrame frame) {
        if (server.dimension().equals(Level.OVERWORLD)) return true;
        var station = StationData.get(server.getServer()).at(worldPosition.getX(), worldPosition.getZ());
        if (station == null || station.status != StationData.Status.READY) return false;
        if (!station.isElevator()) {
            return station.energy > 0 && station.oxygen > 0 && station.absorber > 0
                    && StationPressure.habitable(server, station, Vec3.atCenterOf(station.anchor().offset(2, 2, 2)));
        }
        return station.energy > 0 && station.oxygen > 0 && station.absorber > 0
                && StationPressure.habitable(server, station, Vec3.atCenterOf(frame.cell(1, 1, -1)));
    }

    private void sound() {
        level.playSound(null, worldPosition, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, .8f, .65f);
    }

    void disassemble() {
        if (!(level instanceof ServerLevel)) return;
        if (master != null) {
            if (level.hasChunkAt(master) && level.getBlockEntity(master) instanceof AirlockController core) core.disassemble();
            return;
        }
        if (width == 0) return;
        var inner = frame();
        removePanels(inner);
        if (depth != 0) {
            var outer = inner.outer(depth);
            if (level.hasChunkAt(outer.origin()) && level.getBlockEntity(outer.origin()) instanceof AirlockController slave
                    && worldPosition.equals(slave.master)) {
                removePanels(outer);
                slave.master = null;
                slave.setChanged();
            }
        }
        width = height = depth = 0;
        requested = open = Side.NONE;
        pressurized = false;
        setChanged();
    }

    private void removePanels(AirlockFrame gate) {
        gate.allPanels(pos -> {
            if (level.hasChunkAt(pos) && level.getBlockState(pos).is(AirlockBlocks.PANEL.get())) {
                level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            return true;
        });
    }

    private static void message(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("immersiveastra.airlock." + key, args), true);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (master != null) tag.putLong("Master", master.asLong());
        if (width == 0) return;
        tag.putInt("Width", width);
        tag.putInt("Height", height);
        tag.putInt("Depth", depth);
        tag.putUUID("Owner", owner);
        tag.putInt("Open", open.ordinal());
        tag.putBoolean("Pressurized", pressurized);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        master = tag.contains("Master", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("Master")) : null;
        int w = tag.getInt("Width"), h = tag.getInt("Height");
        if (!AirlockFrame.validSize(w) || !AirlockFrame.validSize(h) || !tag.hasUUID("Owner")) return;
        int gap = tag.getInt("Depth");
        width = w;
        height = h;
        depth = gap >= AirlockFrame.MIN_DEPTH && gap <= AirlockFrame.MAX_DEPTH ? gap : 0;
        owner = tag.getUUID("Owner");
        open = Side.values()[Math.max(0, Math.min(Side.values().length - 1, tag.getInt("Open")))];
        pressurized = tag.getBoolean("Pressurized");
    }
}
