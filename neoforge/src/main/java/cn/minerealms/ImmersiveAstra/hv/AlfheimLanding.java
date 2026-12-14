package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Check a standing player and all five support points without requesting any more chunks. */
final class AlfheimLanding {
    private static final double EPSILON = 1.0e-5;
    private static final double MAX_DROP = 1.5;

    private AlfheimLanding() {}

    static boolean safe(ServerLevel level, ServerPlayer player, Vec3 feet) {
        var standing = player.getDimensions(Pose.STANDING);
        double width = Math.max(standing.width(), player.getBbWidth());
        double height = Math.max(standing.height(), player.getBbHeight());
        if (!(width > 0 && width <= 1.5 && height > 0 && height <= 2.8)) return false;
        AABB body = new AABB(feet.x - width / 2, feet.y, feet.z - width / 2,
                feet.x + width / 2, feet.y + height, feet.z + width / 2);
        AABB area = body.expandTowards(0, -MAX_DROP, 0).inflate(EPSILON);
        var border = level.getWorldBorder();
        if (area.minY < level.getMinBuildHeight() || area.maxY > level.getMaxBuildHeight()
                || area.minX < Math.max(-29_999_984, border.getMinX()) || area.maxX > Math.min(29_999_984, border.getMaxX())
                || area.minZ < Math.max(-29_999_984, border.getMinZ()) || area.maxZ > Math.min(29_999_984, border.getMaxZ())) return false;
        for (int x = Mth.floor(area.minX - 1) >> 4; x <= Mth.floor(area.maxX + 1) >> 4; x++) {
            for (int z = Mth.floor(area.minZ - 1) >> 4; z <= Mth.floor(area.maxZ + 1) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        if (!level.noCollision(player, body) || !level.getEntities(player, body, entity -> entity.isAlive()
                && !entity.isSpectator() && entity.isPickable()).isEmpty()) return false;
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(area.minX), Mth.floor(area.minY), Mth.floor(area.minZ),
                Mth.floor(area.maxX), Mth.floor(area.maxY), Mth.floor(area.maxZ))) {
            if (hazard(level.getBlockState(pos))) return false;
        }
        double inset = width * 0.3;
        return supported(level, player, feet.x, feet.z, feet.y)
                && supported(level, player, feet.x - inset, feet.z - inset, feet.y)
                && supported(level, player, feet.x - inset, feet.z + inset, feet.y)
                && supported(level, player, feet.x + inset, feet.z - inset, feet.y)
                && supported(level, player, feet.x + inset, feet.z + inset, feet.y);
    }


    static boolean safeSkiff(ServerLevel level, ServerPlayer player, Vec3 feet) {
        if (!safe(level, player, feet)) return false;
        double radius = AlfheimSkiff.WIDTH / 2.0;
        AABB hull = new AABB(feet.x - radius, feet.y, feet.z - radius,
                feet.x + radius, feet.y + .55 + player.getDimensions(Pose.STANDING).height(), feet.z + radius);
        var border = level.getWorldBorder();
        if (hull.minX < border.getMinX() || hull.maxX > border.getMaxX()
                || hull.minZ < border.getMinZ() || hull.maxZ > border.getMaxZ() || hull.maxY > level.getMaxBuildHeight()) return false;
        if (!level.noCollision(player, hull) || !level.getEntities(player, hull, entity -> entity.isAlive()
                && !entity.isSpectator() && entity.isPickable()).isEmpty()) return false;
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(hull.minX), Mth.floor(hull.minY), Mth.floor(hull.minZ),
                Mth.floor(hull.maxX), Mth.floor(hull.maxY), Mth.floor(hull.maxZ))) {
            if (hazard(level.getBlockState(pos))) return false;
        }
        return true;
    }
    private static boolean supported(ServerLevel level, ServerPlayer player, double x, double z, double feet) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        for (int y = Mth.floor(feet - EPSILON); y >= Mth.floor(feet - MAX_DROP); y--) {
            BlockPos pos = new BlockPos(bx, y, bz);
            var state = level.getBlockState(pos);
            for (var shape : state.getCollisionShape(level, pos, CollisionContext.of(player)).toAabbs()) {
                double top = y + shape.maxY;
                if (x > bx + shape.minX - EPSILON && x < bx + shape.maxX + EPSILON
                        && z > bz + shape.minZ - EPSILON && z < bz + shape.maxZ + EPSILON
                        && top <= feet + EPSILON && top >= feet - MAX_DROP) return true;
            }
        }
        return false;
    }

    private static boolean hazard(BlockState state) {
        return !state.getFluidState().isEmpty() || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.POINTED_DRIPSTONE)
                || state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY)
                || ((state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)) && state.getValue(BlockStateProperties.LIT));
    }
}
