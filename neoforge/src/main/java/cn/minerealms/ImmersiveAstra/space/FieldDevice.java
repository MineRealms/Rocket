package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;

import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.station.StationService;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class FieldDevice extends BlockEntity implements cn.minerealms.ImmersiveAstra.environment.industry.PlantReceiver {
    enum Status { OFF, SIGNAL, GROUND, LINK, LEAK, EMPTY, BUFFER, STATION }
    static final int RESERVE = 100_000;
    final FieldTier tier;
    final SpaceFields.Kind kind;
    final GtFieldInput input = new GtFieldInput(this);
    int energy, percent = 100, demand;
    boolean enabled = true, useStation = true;
    Status status = Status.OFF;
    SpaceFields.Field active;
    private UUID owner;
    private SpaceFields.Field target;
    private boolean restarting;

    FieldDevice(BlockPos pos, BlockState state) {
        super(SpaceDevices.TYPE.get(), pos, state);
        var block = (SpaceDevices.DeviceBlock) state.getBlock();
        tier = block.tier;
        kind = block.kind;
    }

    void assign(UUID player) {
        if (owner == null && level instanceof ServerLevel) {
            owner = player;
            setChanged();
        }
    }

    boolean canControl(Player player) {
        if (player.isSpectator()) return false;
        if (owner != null) return owner.equals(player.getUUID());
        var station = stationAt();
        return station == null || station.owns(player.getUUID());
    }

    @Override public boolean acceptBatch(UUID operator, cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant plant, boolean commit) {
        if (tier != FieldTier.LuV || !enabled || !operator.equals(owner) || !(level instanceof ServerLevel server)
                || (kind == SpaceFields.Kind.HEAT) != (plant == cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant.COOLING)
                || energy > tier.capacity() - 524288 || linked(server) == null) return false;
        if (commit) {
            energy += 524288;
            setChanged();
        }
        return true;
    }

    private StationService stationAt() {
        return level instanceof ServerLevel server ? StationSystems.stationAt(server,worldPosition) : null;
    }

    private StationService linked(ServerLevel server) {
        if (owner == null) return null;
        for (Direction side : Direction.values()) {
            var station = StationSystems.fieldLink(server,worldPosition.relative(side),owner);
            if (station != null) return station;
        }
        return null;
    }

    void tick() {
        if (!(level instanceof ServerLevel server) || isRemoved()) return;
        if (!enabled) { stop(Status.OFF); return; }
        if (server.hasNeighborSignal(worldPosition)) { stop(Status.SIGNAL); return; }
        boolean allowed = kind == SpaceFields.Kind.HEAT ? SpaceEnvironment.supportsHeating(server)
                : SpaceEnvironment.inSpace(server) || PlanetRegistry.zeroGravity(server);
        if (!allowed) {
            stop(Status.GROUND);
            return;
        }

        boolean central = tier == FieldTier.LuV;
        var station = central || (useStation && owner != null && (energy < tier.baseEU || restarting)) ? linked(server) : null;
        if (central && station == null) { stop(Status.LINK); return; }
        if (target == null || (central && (server.getGameTime() % 10 == 0 || !target.origin().equals(station.anchor())))) {

            var cells = central ? station.sealedCells(server) : java.util.Set.<BlockPos>of();
            target = new SpaceFields.Field(central ? station.anchor() : worldPosition, tier.width, percent, cells);
            demand = tier.demand(kind == SpaceFields.Kind.HEAT, percent, target.volume());
        }
        if (central && target.cells().isEmpty()) { stop(Status.LEAK); return; }

        // Charge only the shortfall. A five-tick restart margin avoids repeated on/off updates on weak grids.
        int missing = Math.max(0, demand - energy);
        double available = useStation && station != null ? Math.max(0, station.energy() - RESERVE) : 0;
        if (energy + available < demand * (restarting ? 5 : 1)) {
            restarting = true;
            stop(Status.EMPTY);
            return;
        }
        if (missing > 0) {
            if (!station.spend(missing,RESERVE)) { stop(Status.EMPTY); return; }
            energy = 0;
            status = Status.STATION;
        } else {
            energy -= demand;
            status = Status.BUFFER;
        }
        restarting = false;
        setChanged();
        publish(target);
    }

    private void stop(Status reason) {
        status = reason;
        if (reason == Status.LINK || reason == Status.SIGNAL || reason == Status.OFF) target = null;
        publish(null);
    }

    boolean command(int button) {
        switch (button) {
            case 0 -> enabled = !enabled;
            case 1 -> useStation = !useStation;
            case 2, 3 -> {
                if (kind != SpaceFields.Kind.GRAVITY) return false;
                percent = Math.max(25, Math.min(100, percent + (button == 2 ? -25 : 25)));
            }
            default -> { return false; }
        }
        target = null;
        if (!enabled) stop(Status.OFF);
        setChanged();
        return true;
    }

    private void publish(SpaceFields.Field next) {
        if (level == null) return;
        boolean changed = !Objects.equals(active, next);
        if (changed) {
            SpaceFields.replace(level, kind, worldPosition, active, next);
            active = next;
        }
        if (level.isClientSide) return;
        var state = getBlockState();
        if (state.getValue(BlockStateProperties.LIT) != (next != null)) {
            level.setBlock(worldPosition, state.setValue(BlockStateProperties.LIT, next != null), Block.UPDATE_CLIENTS);
        } else if (changed) level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    private void detach() {
        if (level != null && active != null) SpaceFields.replace(level, kind, worldPosition, active, null);
        active = target = null;
    }
    @Override public void setRemoved() { detach(); super.setRemoved(); }
    @Override public void onChunkUnloaded() { detach(); super.onChunkUnloaded(); }

    @Override protected void saveAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag,registries);
        tag.putInt("StoredEU", energy);
        tag.putBoolean("Disabled", !enabled);
        tag.putBoolean("Restarting", restarting);
        tag.putBoolean("CableOnly", !useStation);
        tag.putInt("GravityPercent", percent);
        if (owner != null) tag.putUUID("Owner", owner);
    }

    @Override protected void loadAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag,registries);
        if (tag.contains("FieldStrength")) {
            int strength = tag.getInt("FieldStrength");

            if (level != null && level.isClientSide) publish(strength == 0 ? null : new SpaceFields.Field(
                    BlockPos.of(tag.getLong("Origin")), tier.width, strength, SpaceFields.Field.readCells(tag)));
            return;
        }
        energy = Math.max(0, Math.min(tier.capacity(), tag.getInt("StoredEU")));
        enabled = !tag.getBoolean("Disabled");
        restarting = tag.getBoolean("Restarting");
        useStation = !tag.getBoolean("CableOnly");
        int setting = tag.getInt("GravityPercent");
        percent = kind == SpaceFields.Kind.GRAVITY && setting >= 25 && setting <= 100 && setting % 25 == 0 ? setting : 100;
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        target = null;
    }

    @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("FieldStrength", active == null ? 0 : active.strength());
        if (active != null) {
            tag.putLong("Origin", active.origin().asLong());

            active.writeCells(tag);
        }
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
