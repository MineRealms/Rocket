package cn.minerealms.astracivilization.bandfolk;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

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
        return level.hasChunkAt(pos) && pos.closerToCenterThan(hand.position(), 2.75)
                && canReachFrom(level, hand, pos, hand.getEyePosition());
    }

    static Path approach(ServerLevel level, HandEntity hand, BlockPos container) {
        var approaches = new LinkedHashSet<BlockPos>();
        for (var direction : Direction.Plane.HORIZONTAL) {
            var side = container.relative(direction);
            for (int height = -1; height <= 1; height++) {
                var feet = side.above(height);
                if (!level.hasChunkAt(feet) || !level.getFluidState(feet).isEmpty()
                        || level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()) continue;
                var standing = Vec3.atBottomCenterOf(feet).with(Direction.Axis.Y,
                        WalkNodeEvaluator.getFloorLevel(level, feet));
                var body = hand.getBoundingBox().move(standing.subtract(hand.position()));
                if (level.getBlockCollisions(hand, body).iterator().hasNext()) continue;
                if (canReachFrom(level, hand, container, standing.add(0, hand.getEyeHeight(), 0))) approaches.add(feet);
            }
        }
        return approaches.isEmpty() ? null : hand.getNavigation().createPath(approaches, 0);
    }

    private static boolean canReachFrom(ServerLevel level, HandEntity hand, BlockPos pos, Vec3 eyes) {
        var hit = level.clip(new ClipContext(eyes, Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, hand));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    static boolean locked(ServerLevel level, BlockPos pos) {
        var partner = otherHalf(level, pos);
        return hasLock(level, pos) || partner != null && hasLock(level, partner);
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
