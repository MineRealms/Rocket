package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;


final class AirWeapons {
    static final int SHOT_TICKS = 4, BOMB_TICKS = 60;
    static final int RANGE = 64, FIELD_RANGE = 110, AA_RANGE = 1100;
    static final int CANNON_DAMAGE = 28, FIELD_DAMAGE = 18;
    private static final int ENTITY_STEP = 64;
    private static final ResourceKey<DamageType> CANNON = ResourceKey.create(Registries.DAMAGE_TYPE,
            ArmoredVehicles.id("aircraft_cannon"));

    private AirWeapons() {}

    static boolean fire(ServerLevel level, Aircraft plane, LivingEntity pilot, Vec3 direction) {
        if (plane.bomber()) {
            if (!release(level, plane, pilot)) return false;
        } else {
            cannon(level, plane, pilot, direction);
        }
        level.gameEvent(GameEvent.PROJECTILE_SHOOT, pilot.position(), GameEvent.Context.of(pilot));
        return true;
    }

    static ItemStack bombAmmo(Player player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.is(Items.TNT)) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static boolean release(ServerLevel level, Aircraft plane, LivingEntity pilot) {
        if (pilot instanceof StarPilot && !net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(level, pilot))
            return false;
        var tnt = new ImpactBomb(plane, pilot);
        if (!level.noCollision(tnt, tnt.getBoundingBox()) || tnt.getY() < level.getMinBuildHeight()) return false;
        var ammo = ItemStack.EMPTY;
        if (pilot instanceof Player player && !player.getAbilities().instabuild) {
            ammo = bombAmmo(player);
            if (ammo.isEmpty()) {
                if (plane.tickCount % 20 == 0)
                    player.displayClientMessage(Component.translatable("aircraft.immersiveastra.no_tnt"), true);
                return false;
            }
        }
        if (!level.addFreshEntity(tnt)) return false;
        if (!ammo.isEmpty()) {
            ammo.shrink(1);
            ((Player)pilot).getInventory().setChanged();
        }
        level.playSound(null, plane.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1, 1);
        return true;
    }

    private static void cannon(ServerLevel level, Aircraft plane, LivingEntity pilot, Vec3 direction) {
        shoot(level, plane, pilot, direction, RANGE, CANNON_DAMAGE);
    }

    record Aim(Vec3 end, @Nullable Entity hit, boolean terrain) {}

    // Both the client sight and server fire control stop at the first solid obstruction.
    static Aim aim(Level level, Entity mount, LivingEntity pilot, Vec3 direction, int range) {
        var start = mount instanceof ArmoredVehicle ? mount.position().add(0, ArmoredVehicle.GUN_HEIGHT, 0)
                : pilot.getEyePosition();
        var view = new LoadedAirspace(level);
        var axis = direction.normalize();
        var block = view.clip(new ClipContext(start, start.add(axis.scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pilot));
        var end = block.getLocation();
        boolean terrain = block.getType() == HitResult.Type.BLOCK && view.loaded(block.getBlockPos());
        // Query narrow, consecutive sections of the in-memory entity index. A single diagonal
        // 1100 m bounding box would scan a large volume nowhere near the sight line.
        double length = start.distanceTo(end);
        int step = Math.abs(end.x - start.x) <= 16 && Math.abs(end.z - start.z) <= 16
                ? range : ENTITY_STEP;
        for (int offset = 0; offset < length; offset += step) {
            var from = start.add(axis.scale(offset));
            var to = offset + step >= length ? end : start.add(axis.scale(offset + step));
            Entity hit = null;
            Vec3 point = to;
            for (var entity : level.getEntities(mount, new AABB(from, to).inflate(.15),
                    e -> e.isAlive() && e.isPickable() && !e.isSpectator() && !mount.isPassengerOfSameVehicle(e))) {
                var box = entity.getBoundingBox().inflate(.08);
                var contact = box.contains(from) ? from : box.clip(from, point).orElse(null);
                if (contact == null) continue;
                hit = entity;
                point = contact;
            }
            if (hit != null) return new Aim(point, hit, false);
        }
        return new Aim(end, null, terrain);
    }

    static void shoot(ServerLevel level, Entity mount, LivingEntity pilot, Vec3 direction, int range, float power) {
        var aim = aim(level, mount, pilot, direction, range);
        var hit = aim.hit();
        var end = aim.end();
        // A patrolling pilot must not start a second fight by shooting through a bystander.
        if (hit != null && (!(pilot instanceof StarPilot) || mount instanceof Aircraft plane && plane.target(level) == hit)
                && !(pilot instanceof Player a && hit instanceof Player b && !a.canHarmPlayer(b))) {
            var damage = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(CANNON);
            hit.hurt(new DamageSource(damage, mount, pilot), power);
        }
        var muzzle = mount instanceof MountedGun gunMount ? gunMount.nextMuzzle(direction)
                : mount instanceof ArmoredVehicle ? mount.position().add(0, ArmoredVehicle.GUN_HEIGHT, 0)
                        .add(direction.scale(ArmoredVehicle.BARREL_LENGTH))
                : mount.position().add(0,.82,0).add(Vec3.directionFromRotation(0, mount.getYRot()).scale(1.65));
        // A nearby surface can be closer than the end of a long barrel.
        if (!(mount instanceof Aircraft) && end.subtract(muzzle).dot(direction) < 0)
            muzzle = pilot.getEyePosition().lerp(end, .45);
        int color = mount instanceof Aircraft ? 0x37dbff
                : mount instanceof MountedGun gun && gun.antiAir() ? 0xff632b : 0xffbe3d;
        ArmoredVehicleNetwork.trace(mount, muzzle, end, color);
        level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 3, .045, .045, .045, .02);
        if (hit != null || aim.terrain())
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 7, .08, .08, .08, .14);
        level.playSound(null, mount.blockPosition(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, .7f, 1.75f);
    }
}
