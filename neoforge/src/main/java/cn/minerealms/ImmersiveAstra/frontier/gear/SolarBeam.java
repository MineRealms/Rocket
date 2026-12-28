package cn.minerealms.ImmersiveAstra.frontier.gear;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class SolarBeam {
    static final int CAPACITY = 24;
    static final int CHARGE_INTERVAL = 12;

    record Hit(Vec3 end, @Nullable LivingEntity target) {}

    static boolean sunny(Level level, BlockPos pos) {
        return level.dimensionType().hasSkyLight() && level.getSkyDarken() < 4 && level.canSeeSky(pos);
    }

    static Hit trace(ServerLevel level, @Nullable LivingEntity shooter, Vec3 from, Vec3 aim) {
        Vec3 end = loadedEnd(level, from, aim);
        var context = shooter == null ? net.minecraft.world.phys.shapes.CollisionContext.empty()
                : net.minecraft.world.phys.shapes.CollisionContext.of(shooter);
        end = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context)).getLocation();
        double best = end.distanceToSqr(from);
        LivingEntity target = null;
        Vec3 impact = end;
        for (var candidate : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(.25),
                entity -> entity != shooter && entity.isAlive() && entity.isPickable() && !entity.isSpectator())) {
            var box = candidate.getBoundingBox().inflate(.12);
            var point = box.contains(from) ? from : box.clip(from, end).orElse(null);
            if (point == null || from.distanceToSqr(point) >= best) continue;
            best = from.distanceToSqr(point);
            target = candidate;
            impact = point;
        }
        return new Hit(impact, target);
    }

    private static Vec3 loadedEnd(ServerLevel level, Vec3 from, Vec3 aim) {
        int steps = Math.max(1, (int) Math.ceil(from.distanceTo(aim)));
        Vec3 previous = from;
        for (int i = 1; i <= steps; i++) {
            var pos = from.lerp(aim, i / (double) steps);
            if (!level.hasChunkAt(BlockPos.containing(pos))) break;
            previous = pos;
        }
        return previous;
    }

    public static boolean clearShot(ServerLevel level, LivingEntity shooter, Vec3 from, LivingEntity intended) {
        var aim = intended.getBoundingBox().getCenter();
        return from.distanceToSqr(aim) <= 32 * 32 && trace(level, shooter, from, aim).target() == intended;
    }

    /** A duel shot must not hit anyone between the hunter and its opponent. */
    public static boolean fireAt(ServerLevel level, LivingEntity shooter, LivingEntity intended) {
        var from = shooter.getEyePosition();
        var aim = intended.getBoundingBox().getCenter();
        if (from.distanceToSqr(aim) > 32 * 32) return false;
        var hit = trace(level, shooter, from, aim);
        if (hit.target() != intended) return false;
        fire(level, from, hit, level.damageSources().mobProjectile(shooter, shooter), shooter);
        return true;
    }

    static void fire(ServerLevel level, Vec3 from, Hit hit, DamageSource damage, @Nullable LivingEntity ally) {
        var target = hit.target();
        if (target != null && (ally == null || !ally.isAlliedTo(target)) && target.hurt(damage, 7)) target.igniteForSeconds(4);
        int steps = Math.max(1, (int) (from.distanceTo(hit.end()) * 1.5));
        for (int i = 0; i <= steps; i++) {
            var point = from.lerp(hit.end(), i / (double) steps);
            level.sendParticles(ParticleTypes.FLAME, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, BlockPos.containing(from), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, .65f, 1.45f);
    }

    private SolarBeam() {}
}
