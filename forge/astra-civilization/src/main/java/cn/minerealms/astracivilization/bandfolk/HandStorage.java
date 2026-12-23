package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStoragePath;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.pathfinder.Path;

final class HandStorage {
    private static final Component STREET_BIN = Component.translatable("container.bandfolk.street_bin");

    private HandStorage() {}

    static boolean streetBin(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel
                && STREET_BIN.equals(barrel.getCustomName());
    }

    static void nearby(ServerLevel level, HandEntity hand, int radius, Set<BlockPos> boxes) {
        var origin = hand.blockPosition();
        for (int x = SectionPos.blockToSectionCoord(origin.getX() - radius);
                x <= SectionPos.blockToSectionCoord(origin.getX() + radius); x++) {
            for (int z = SectionPos.blockToSectionCoord(origin.getZ() - radius);
                    z <= SectionPos.blockToSectionCoord(origin.getZ() + radius); z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if ((entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
                            && pos.closerToCenterThan(hand.position(), radius)) boxes.add(pos);
                });
            }
        }
    }

    static Container available(ServerLevel level, BandData.Band team, BlockPos pos) {
        return available(level, team, pos, false);
    }

    static Container forOrder(ServerLevel level, BandData.Band team, BlockPos pos) {
        return available(level, team, pos, true);
    }

    private static Container available(ServerLevel level, BandData.Band team, BlockPos pos, boolean order) {
        if (!level.hasChunkAt(pos) || restricted(level, pos)) return null;
        var partner = otherHalf(level, pos);
        if (partner != null && (!level.hasChunkAt(partner) || restricted(level, partner))) return null;
        var key = BandService.canonical(level, pos);
        if (order && team!=null && !DockPermit.valid(level,key.pos(),team)) return null;
        for (var owner : BandData.get(level).bands()) {
            if (owner != team && (key.equals(owner.strongbox) || owner.marks.containsKey(key))) return null;
            if (!owner.workOrder.isEmpty() && (owner != team || !order)) {
                if (PlanetSupply.claimed(owner,level,key.pos())) return null;
                for (String role : CrewOrders.SITES)
                    if (owner.workOrder.contains(role) && CrewOrders.samePlace(owner.workOrder.getCompound(role), level, key.pos())
                            && !(order && team!=null && DockPermit.paired(level,key.pos(),role,team,owner)))
                        return null;
            }
        }
        return BandService.container(level, key);
    }

    static boolean inReach(ServerLevel level, HandEntity hand, BlockPos pos) {
        return level.hasChunkAt(pos) && pos.closerToCenterThan(hand.position(), 2.75)
                && NpcStoragePath.canReachFrom(level, hand, pos, hand.getEyePosition());
    }

    static Path approach(ServerLevel level, HandEntity hand, BlockPos container) {
        // Construction targets are empty cells. The top corners can be reached
        // from ground two blocks below, even with both adjoining walls in place.
        if (level.hasChunkAt(container) && level.isEmptyBlock(container) && CrewOrder.assigned(level,hand)) {
            // A diagonal cell can look clear from its centre but leave the worker
            // just behind the previous machine. Prefer a face and avoid planning
            // back to the same obstructed feet over and over.
            var near = NpcStoragePath.approach(level,hand,container);
            if (near!=null && near.canReach() && !hand.blockPosition().equals(near.getTarget())) return near;
            var sites = new java.util.LinkedHashSet<BlockPos>();
            for (int dy=-2;dy<=1;dy++) for (int dx=-2;dx<=2;dx++) for (int dz=-2;dz<=2;dz++) {
                if (dx==0 && dz==0) continue;
                var feet=container.offset(dx,dy,dz);
                if (feet.equals(hand.blockPosition())) continue;
                var standing=net.minecraft.world.phys.Vec3.atBottomCenterOf(feet);
                if (!container.closerToCenterThan(standing,2.75) || !level.hasChunkAt(feet)
                        || !level.getFluidState(feet).isEmpty() || !level.getFluidState(feet.above()).isEmpty()
                        || !level.getBlockState(feet.below()).isFaceSturdy(level,feet.below(),net.minecraft.core.Direction.UP))
                    continue;
                if (level.noCollision(hand,hand.getBoundingBox().move(standing.subtract(hand.position())))
                        && NpcStoragePath.canReachFrom(level,hand,container,standing.add(0,hand.getEyeHeight(),0)))
                    sites.add(feet);
            }
            if (!sites.isEmpty()) return hand.getNavigation().createPath(sites,0);
        }
        var adjacent = NpcStoragePath.approach(level, hand, container);
        if (adjacent != null && adjacent.canReach() || !hand.jobs.delivery.active() && !CrewOrder.assigned(level, hand)) return adjacent;
        // At a recessed hatch, standing in the opening may be impossible. A clear view from
        // the outer edge still permits exactly the same reach check as the transfer itself.
        var approaches = new java.util.LinkedHashSet<BlockPos>();
        for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var feet = container.relative(direction, 2);
            if (!level.hasChunkAt(feet) || !level.getFluidState(feet).isEmpty()
                    || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP))
                continue;
            var standing = net.minecraft.world.phys.Vec3.atBottomCenterOf(feet);
            if (level.noCollision(hand, hand.getBoundingBox().move(standing.subtract(hand.position())))
                    && NpcStoragePath.canReachFrom(level, hand, container, standing.add(0, hand.getEyeHeight(), 0)))
                approaches.add(feet);
        }
        return approaches.isEmpty() ? adjacent : hand.getNavigation().createPath(approaches, 0);
    }

    static boolean locked(ServerLevel level, BlockPos pos) {
        var partner = otherHalf(level, pos);
        return hasLock(level, pos) || partner != null && hasLock(level, partner);
    }

    static boolean unlocks(ServerLevel level, BlockPos pos, HandEntity worker) {
        var partner = otherHalf(level, pos);
        return opensHalf(level, pos, worker) && (partner == null || opensHalf(level, partner, worker));
    }

    private static boolean opensHalf(ServerLevel level, BlockPos pos, HandEntity worker) {
        if (!(level.getBlockEntity(pos) instanceof BaseContainerBlockEntity inventory)) return true;
        var lock = net.minecraft.world.LockCode.fromTag(inventory.saveWithoutMetadata());
        if (lock.unlocksWith(worker.getMainHandItem()) || lock.unlocksWith(worker.getOffhandItem())) return true;
        for (Container bag : java.util.List.of(worker.getInventory(), worker.valuables, worker.provisions))
            for (int slot = 0; slot < bag.getContainerSize(); slot++)
                if (lock.unlocksWith(bag.getItem(slot))) return true;
        return false;
    }

    private static boolean hasLock(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof BaseContainerBlockEntity inventory
                && !inventory.saveWithoutMetadata().getString("Lock").isEmpty();
    }

    private static boolean restricted(ServerLevel level, BlockPos pos) {
        var entity = level.getBlockEntity(pos);
        return entity instanceof RandomizableContainerBlockEntity loot && ZombieChestOwnership.pendingLootTable(loot) != null
                || entity instanceof ChestBlockEntity chest && ZombieChestOwnership.protectedLoot(chest);
    }

    private static BlockPos otherHalf(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                ? pos.relative(ChestBlock.getConnectedDirection(state)) : null;
    }
}
