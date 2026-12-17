package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

final class AirWeapons {
    static final int RANGE = 64;
    private static final ResourceKey<DamageType> CANNON = ResourceKey.create(Registries.DAMAGE_TYPE,
            ArmoredVehicles.id("aircraft_cannon"));
    private static final DustParticleOptions TRACER = new DustParticleOptions(new Vector3f(.24f,.88f,1f), .88f);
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

    private static boolean release(ServerLevel level, Aircraft plane, LivingEntity pilot) {
        if (pilot instanceof StarPilot && !net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(level, pilot))
            return false;
        var tnt = new PrimedTnt(level, plane.getX(), plane.getY() - 1.1, plane.getZ(), pilot);
        if (!level.noCollision(tnt, tnt.getBoundingBox()) || tnt.getY() < level.getMinBuildHeight()) return false;
        var ammo = ItemStack.EMPTY;
        if (pilot instanceof Player player && !player.getAbilities().instabuild) {
            var inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                if (inventory.getItem(i).is(Items.TNT)) {
                    ammo = inventory.getItem(i);
                    break;
                }
            }
            if (ammo.isEmpty()) {
                if (plane.tickCount % 20 == 0)
                    player.displayClientMessage(Component.translatable("aircraft.immersiveastra.no_tnt"), true);
                return false;
            }
        }
        // Keep the vanilla fuse, blast, damage, drops and explosion event hooks.
        tnt.setDeltaMovement(0, -.45, 0);
        if (!level.addFreshEntity(tnt)) return false;
        if (!ammo.isEmpty()) {
            ammo.shrink(1);
            ((Player)pilot).getInventory().setChanged();
        }
        level.playSound(null, plane.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1, 1);
        return true;
    }

    private static void cannon(ServerLevel level, Aircraft plane, LivingEntity pilot, Vec3 direction) {
        var start = pilot.getEyePosition();
        Vec3 end = start;
        for (int d = 1; d <= RANGE; d++) {
            var next = start.add(direction.scale(d));
            if (!level.hasChunkAt(BlockPos.containing(next)) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(next)))
                break;
            end = next;
        }
        end = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pilot)).getLocation();
        double nearest = start.distanceToSqr(end);
        net.minecraft.world.entity.Entity hit = null;
        for (var entity : level.getEntities(plane, new AABB(start, end).inflate(.15),
                e -> e.isAlive() && e.isPickable() && !e.isSpectator() && !plane.isPassengerOfSameVehicle(e))) {
            var box = entity.getBoundingBox().inflate(.08);
            var contact = box.contains(start) ? start : box.clip(start, end).orElse(null);
            if (contact == null || start.distanceToSqr(contact) >= nearest) continue;
            nearest = start.distanceToSqr(contact);
            hit = entity;
            end = contact;
        }
        // A patrolling pilot must not start a second fight by shooting through a bystander.
        if (hit != null && (!(pilot instanceof StarPilot) || plane.target(level) == hit)
                && !(pilot instanceof Player a && hit instanceof Player b && !a.canHarmPlayer(b))) {
            var damage = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(CANNON);
            hit.hurt(new DamageSource(damage, plane, pilot), 5f);
        }
        var muzzle = plane.position().add(0,.82,0).add(Vec3.directionFromRotation(0, plane.getYRot()).scale(1.65));
        int steps = Math.min(16, (int)Math.ceil(muzzle.distanceTo(end)));
        for (int i = 0; i <= steps; i++) {
            var point = muzzle.lerp(end, i / (double)Math.max(1, steps));
            level.sendParticles(TRACER, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, plane.blockPosition(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, .7f, 1.75f);
    }
}
