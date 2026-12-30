package cn.minerealms.astracivilization.bandfolk;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class HandStorage {
    private HandStorage() {}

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
        if (!level.hasChunkAt(pos) || restricted(level, pos)) return null;
        var partner = otherHalf(level, pos);
        if (partner != null && (!level.hasChunkAt(partner) || restricted(level, partner))) return null;
        var key = BandService.canonical(level, pos);
        for (var owner : BandData.get(level).bands()) {
            if (owner != team && (key.equals(owner.strongbox) || owner.marks.containsKey(key))) return null;
        }
        return BandService.container(level, key);
    }

    static boolean inReach(ServerLevel level, HandEntity hand, BlockPos pos) {
        if (!pos.closerToCenterThan(hand.position(), 2.75) || !level.hasChunkAt(pos)) return false;
        boolean visible = visibleFrom(level, hand, pos, hand.getEyePosition());
        if (visible) cn.minerealms.astracivilization.storage.NpcDiagnosis.arrived(hand,pos);
        return visible;
    }

    private static boolean visibleFrom(ServerLevel level, HandEntity hand, BlockPos pos, Vec3 eyes) {
        var hit = level.clip(new ClipContext(eyes, Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, hand));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    // A machine part can be above the floor, including on the side of a
    // controller. Reaching a point near its nominal front may still leave
    // the port out of reach. Only consider loaded, visible working positions.
    static net.minecraft.world.level.pathfinder.Path workPath(ServerLevel level, HandEntity hand, BlockPos port) {
        var goals = new java.util.LinkedHashSet<BlockPos>();
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            for (int d = 1; d <= 2; d++) {
                var column = port.relative(side, d);
                if (!level.hasChunkAt(column) || d == 2 && !level.hasChunkAt(port.relative(side))) continue;
                for (int y = -2; y <= 1; y++) {
                    var feet = column.above(y);
                    var center = Vec3.atBottomCenterOf(feet);
                    if (!port.closerToCenterThan(center, 2.75) || !hand.isWithinRestriction(feet)
                            || !level.getBlockState(feet.below()).isFaceSturdy(level,feet.below(),net.minecraft.core.Direction.UP)
                            || !level.noCollision(hand,hand.getBoundingBox().move(center.subtract(hand.position())))
                            || !visibleFrom(level,hand,port,center.add(0,hand.getEyeHeight(),0))) continue;
                    goals.add(feet);
                }
            }
        }
        if (goals.isEmpty()) return null;
        var path = hand.getNavigation().createPath(goals, 0);
        return path != null && path.canReach() ? path :
                cn.minerealms.astracivilization.storage.NpcWayfinder.approach(hand, goals);
    }

    static boolean locked(ServerLevel level, BlockPos pos) {
        var partner = otherHalf(level, pos);
        return hasLock(level, pos) || partner != null && hasLock(level, partner);
    }

    static boolean unlocks(ServerLevel level, BlockPos pos, HandEntity worker) {
        var partner=otherHalf(level,pos);
        return opensHalf(level,pos,worker) && (partner==null || opensHalf(level,partner,worker));
    }

    private static boolean opensHalf(ServerLevel level, BlockPos pos, HandEntity worker) {
        if (!(level.getBlockEntity(pos) instanceof BaseContainerBlockEntity inventory)) return true;
        var lock=net.minecraft.world.LockCode.fromTag(inventory.saveWithoutMetadata(level.registryAccess()));
        if(lock.unlocksWith(worker.getMainHandItem()) || lock.unlocksWith(worker.getOffhandItem())) return true;
        for(Container bag:java.util.List.of(worker.getInventory(),worker.valuables,worker.provisions))
            for(int slot=0;slot<bag.getContainerSize();slot++) if(lock.unlocksWith(bag.getItem(slot))) return true;
        return false;
    }

    private static boolean hasLock(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof BaseContainerBlockEntity inventory
                && !inventory.saveWithoutMetadata(level.registryAccess()).getString("Lock").isEmpty();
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
