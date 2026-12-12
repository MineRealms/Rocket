package cn.minerealms.ImmersiveAstra.orbitalmagic.thaum;

import cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic;
import cn.minerealms.ImmersiveAstra.orbitalmagic.rift.OrbitalRift;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.station.StationService;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.UUID;

final class Thermoregulator extends BlockEntity {
    private BlockPos furnace;
    private UUID stationId;
    private UUID operator;

    Thermoregulator(BlockPos pos, BlockState state) {
        super(OrbitalThaum.THERMOREGULATOR_ENTITY.get(), pos, state);
    }

    void toggle(ServerPlayer player) {
        var serverLevel = player.serverLevel();
        var current = StationSystems.stationAt(player.serverLevel(),player.blockPosition());
        if (current == null || !current.owns(player.getUUID()) || !serverLevel.mayInteract(player, worldPosition)) {
            message(player, "station");
            return;
        }
        if (furnace != null && current.id.equals(stationId)) {
            furnace = null;
            stationId = null;
            operator = null;
            update(serverLevel, false);
            message(player, "off");
            return;
        }
        var station = OrbitalMagic.station(serverLevel, worldPosition);
        if (station != current) {
            message(player, "station");
            return;
        }
        if (!OrbitalThaum.available()) {
            message(player, "unavailable");
            return;
        }
        if (!OrbitalThaum.hasResearch(player, OrbitalThaum.FURNACE_RESEARCH)) {
            message(player, "research");
            return;
        }
        if (!StationSystems.breathable(player.serverLevel(),player.blockPosition()) || !insideSeal(serverLevel, station, worldPosition)) {
            message(player, "pressure");
            return;
        }
        BlockPos target = null;
        for (Direction direction : Direction.values()) {
            var adjacent = worldPosition.relative(direction);
            if (!serverLevel.hasChunkAt(adjacent) || !ThaumcraftIntegration.isFurnace(serverLevel, adjacent)
                    || !insideSeal(serverLevel, station, adjacent) || !ThaumcraftIntegration.canBind(player, adjacent)) {
                continue;
            }
            if (target != null) {
                message(player, "furnace");
                return;
            }
            target = adjacent;
        }
        if (target == null) {
            message(player, "furnace");
            return;
        }
        furnace = target.immutable();
        stationId = station.id;
        operator = player.getUUID();
        update(serverLevel, true);
        message(player, "armed", batchCost(serverLevel, station));
    }

    StationService operatingStation(ServerLevel level, BlockPos target) {
        if (!target.equals(furnace) || stationId == null || operator == null) return null;
        var station = OrbitalMagic.station(level, worldPosition);
        if (station == null || !station.id.equals(stationId) || !station.owns(operator)
                || !insideSeal(level, station, worldPosition) || !insideSeal(level, station, target)) {
            return null;
        }
        return station;
    }

    UUID operator() {
        return operator;
    }

    long batchCost(ServerLevel level, StationService station) {
        return OrbitalRift.hasReturnedEcho(level, station.id, operator) ? 384 : OrbitalThaum.BATCH_EU;
    }

    private static boolean insideSeal(ServerLevel level, StationService station, BlockPos pos) {
        return StationSystems.breathable(level,pos);
    }

    private void update(ServerLevel level, boolean armed) {
        setChanged();
        level.setBlock(worldPosition, getBlockState().setValue(BlockStateProperties.LIT, armed), Block.UPDATE_CLIENTS);
    }

    private static void message(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("immersiveastra.orbital_thermoregulator." + key, args), true);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag,registries);
        if (furnace == null) return;
        tag.putLong("Furnace", furnace.asLong());
        tag.putUUID("Station", stationId);
        tag.putUUID("Operator", operator);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag,registries);
        furnace = null;
        stationId = null;
        operator = null;
        if (tag.contains("Furnace", Tag.TAG_LONG) && tag.hasUUID("Station") && tag.hasUUID("Operator")) {
            var target = BlockPos.of(tag.getLong("Furnace"));
            if (worldPosition.distManhattan(target) != 1) return;
            furnace = target;
            stationId = tag.getUUID("Station");
            operator = tag.getUUID("Operator");
        }
    }
}
