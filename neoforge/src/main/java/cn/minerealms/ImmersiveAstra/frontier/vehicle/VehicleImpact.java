package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

final class VehicleImpact {
    private static final int BLOCK_LIMIT = 6;
    private static final int REHIT_TICKS = 20;
    private static final float CRUSH_DAMAGE = 30f;

    static void breakAhead(ArmoredVehicle vehicle, ServerLevel level, ServerPlayer driver, Vec3 travel) {
        if (vehicle.climbing() || !driver.mayBuild()) return;
        var old = vehicle.position();
        var next = old.add(travel);
        var lead = travel.normalize();
        var area = vehicle.getBoundingBox().move(travel).deflate(.005);
        var start = BlockPos.containing(area.minX, area.minY, area.minZ);
        var end = BlockPos.containing(area.maxX, area.maxY, area.maxZ);
        var context = CollisionContext.of(vehicle);
        var yaw = vehicle.getYRot();
        long now = level.getGameTime();
        vehicle.deniedBlocks.values().removeIf(retry -> now >= retry);
        var direction = Vec3.directionFromRotation(0, yaw);
        int broken = 0;
        for (var pos : BlockPos.betweenClosed(start, end)) {
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(driver, pos)
                    || vehicle.deniedBlocks.containsKey(pos) || pos.getCenter().subtract(old).dot(lead) <= .5) continue;
            var state = level.getBlockState(pos);
            if (state.isAir() || !canBreak(level, pos)) continue;
            var shape = state.getCollisionShape(level, pos, context);
            if (shape.isEmpty()) {
                if (!state.getFluidState().isEmpty()) continue;
                shape = state.getShape(level, pos, context);
            }
            boolean hits = false;
            for (var part : shape.toAabbs()) {
                var bounds = part.move(pos);
                if (overlaps(bounds, next, direction) && !overlaps(bounds, old, direction)) {
                    hits = true;
                    break;
                }
            }
            if (!hits) continue;
            var event = new BlockEvent.BreakEvent(level, pos.immutable(), state, driver);
            if (NeoForge.EVENT_BUS.post(event).isCanceled()) {
                vehicle.deniedBlocks.put(pos.immutable(), now + 20);
                continue;
            }
            if (level.getBlockState(pos) != state) continue;
            boolean drops = !driver.getAbilities().instabuild && level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS);
            int experience = drops ? state.getExpDrop(level, pos, level.getBlockEntity(pos), driver, ItemStack.EMPTY) : 0;
            if (level.destroyBlock(pos, drops, driver)) {
                if (drops && experience > 0) ExperienceOrb.award(level, pos.getCenter(), experience);
                if (++broken >= BLOCK_LIMIT) return;
            }
        }
    }

    static boolean canBreak(ServerLevel level, BlockPos pos) {
        var hardness = level.getBlockState(pos).getDestroySpeed(level, pos);
        return hardness >= 0 && hardness < Blocks.IRON_BLOCK.defaultBlockState().getDestroySpeed(level, pos);
    }

    static void crush(ArmoredVehicle vehicle, ServerLevel level, ServerPlayer driver, AABB start, Vec3 origin, Vec3 moved) {
        var direction = Vec3.directionFromRotation(0, vehicle.getYRot());
        var lead = moved.multiply(1, 0, 1).normalize();
        var sweep = start.minmax(vehicle.getBoundingBox());
        long now = level.getGameTime();
        vehicle.recentImpacts.values().removeIf(retry -> now >= retry);
        for (var target : level.getEntitiesOfClass(LivingEntity.class, sweep, entity -> entity.isAlive() && !entity.isSpectator()
                && entity != driver && !entity.isPassengerOfSameVehicle(vehicle) && !driver.isAlliedTo(entity))) {
            if (vehicle.recentImpacts.containsKey(target.getUUID())
                    || target.position().subtract(origin).dot(lead) <= .35
                    || !(overlaps(target.getBoundingBox(), origin, direction)
                    || overlaps(target.getBoundingBox(), vehicle.position(), direction))) continue;
            if (target.hurt(level.damageSources().playerAttack(driver), CRUSH_DAMAGE))
                vehicle.recentImpacts.put(target.getUUID(), now + REHIT_TICKS);
        }
    }

    /** Compare the four horizontal separating axes of an oriented hull and an axis-aligned box. */
    private static boolean overlaps(AABB box, Vec3 vehicle, Vec3 forward) {
        if (box.maxY <= vehicle.y + .005 || box.minY >= vehicle.y + ArmoredVehicle.HEIGHT - .005) return false;
        double dx = box.getCenter().x - vehicle.x, dz = box.getCenter().z - vehicle.z;
        double bx = box.getXsize() / 2, bz = box.getZsize() / 2;
        double fx = Math.abs(forward.x), fz = Math.abs(forward.z);
        double width = ArmoredVehicle.HALF_WIDTH, length = ArmoredVehicle.HALF_LENGTH;
        return Math.abs(dx) < bx + length * fx + width * fz - 1.0e-6
                && Math.abs(dz) < bz + length * fz + width * fx - 1.0e-6
                && Math.abs(dx * forward.x + dz * forward.z) < length + bx * fx + bz * fz - 1.0e-6
                && Math.abs(dx * forward.z - dz * forward.x) < width + bx * fz + bz * fx - 1.0e-6;
    }

    private VehicleImpact() {}
}
