package cn.minerealms.armory;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

abstract class LaserStation extends BlockEntity implements net.minecraft.world.MenuProvider {
    static final int ROUTE = 1, AREA = 2, GUARD = 4, CHARGE = 8;
    static final int CAPACITY = 524288, COST = 4096;
    private UUID owner;
    int flags = ROUTE, stored, status, shipEU;

    LaserStation(BlockPos pos, BlockState state) {
        super(Platform.LASER_TILE.get(), pos, state);
    }

    static Component label(String key) { return Component.translatable("mrarmory.laser." + key); }

    void bind(ServerPlayer p) {
        owner = p.getUUID();
        setChanged();
    }

    void readStation(CompoundTag tag) {
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        flags = tag.getInt("Modes") & 7;
        stored = Math.max(0, Math.min(CAPACITY, tag.getInt("EU")));
    }

    void writeStation(CompoundTag tag) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putInt("Modes", flags);
        tag.putInt("EU", stored);
    }

    @Override public Component getDisplayName() { return label("title"); }
    @Override public LaserMenu createMenu(int id, net.minecraft.world.entity.player.Inventory inventory,
                                           net.minecraft.world.entity.player.Player user) {
        return user instanceof ServerPlayer p && access(p) ? new LaserMenu(id,inventory,this) : null;
    }

    boolean access(ServerPlayer p) {
        return !isRemoved() && p.level() == level && p.isAlive() && !p.isSpectator() && p.mayBuild()
                && p.getUUID().equals(owner) && (p.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 36
                    || (aboard() && Bridge.manage(p,worldPosition)))
                && level.getBlockEntity(worldPosition) == this && level.mayInteract(p, worldPosition);
    }

    boolean aboard() {
        return level != null && level.dimension().location().toString().equals("immersiveastra:vessel_interiors");
    }

    boolean change(ServerPlayer p, int action) {
        if (!access(p)) return false;
        if (action == CHARGE && !aboard() && stored < CAPACITY) {
            var stack = p.getOffhandItem();
            var cell = stack.isEmpty() ? null : GTCapabilityHelper.getElectricItem(stack);
            long amount = cell == null || cell.getTier() < 5 ? 0 :
                    cell.discharge(CAPACITY - stored, cell.getTier(), true, true, false);
            if (amount <= 0) {
                p.displayClientMessage(label("battery"), true);
                return false;
            }
            stored += (int)amount;
            p.getInventory().setChanged();
        } else if (action == GUARD || ((action == ROUTE || action == AREA) && aboard() && Bridge.SERVICE != null)) {
            flags ^= action;
        } else return false;
        status = 0;
        setChanged();
        return true;
    }

    // No IA classes in any signature or field descriptor. An old host cannot fall back to ground mode in a cabin.
    private static final class Bridge {
        static final boolean IA = Platform.loaded("immersiveastra");
        static final Method GUARD_POLICY = findGuardPolicy();
        static final Method SERVICE = find();
        static final Method MANAGE = findManage();
        private static Method findGuardPolicy() {
            if (!IA) return null;
            try {
                return Class.forName("cn.minerealms.ImmersiveAstra.civilization.ThreatPolicy", false,
                        LaserStation.class.getClassLoader()).getMethod("groundGuardV1",
                        ServerPlayer.class, BlockPos.class, Mob.class);
            } catch (ReflectiveOperationException | LinkageError absent) { return null; }
        }
        static boolean guard(ServerPlayer owner, BlockPos mount, Mob mob) {
            if (mob.getTarget() != owner) return false;
            if (!IA) return !owner.isCreative() && !owner.isInvulnerable() && mob.canAttack(owner)
                    && (!(mob instanceof NeutralMob neutral) || neutral.isAngryAt(owner));
            // Never bypass treaties or sanctuary checks if an installed host is incompatible.
            try { return GUARD_POLICY != null && Boolean.TRUE.equals(GUARD_POLICY.invoke(null, owner, mount, mob)); }
            catch (ReflectiveOperationException | LinkageError unavailable) { return false; }
        }
        private static Method findManage() {
            if (SERVICE == null) return null;
            try { return SERVICE.getDeclaringClass().getMethod("manageV1",ServerPlayer.class,BlockPos.class); }
            catch (ReflectiveOperationException | LinkageError absent) { return null; }
        }
        static boolean manage(ServerPlayer player,BlockPos mount) {
            try { return MANAGE != null && Boolean.TRUE.equals(MANAGE.invoke(null,player,mount)); }
            catch (ReflectiveOperationException | LinkageError absent) { return false; }
        }
        static Method find() {
            if (!IA) return null;
            try {
                return Class.forName("cn.minerealms.ImmersiveAstra.belt.vessel.VesselWork", false,
                        LaserStation.class.getClassLoader()).getMethod("serviceV1", ServerLevel.class,
                        BlockPos.class, UUID.class, int.class, BiPredicate.class, BiConsumer.class);
            } catch (ReflectiveOperationException | LinkageError absent) { return null; }
        }
    }

    private static boolean affect(ServerPlayer owner, Mob mob) {
        if (!mob.isAlive() || mob.isInvulnerable() || mob.isAlliedTo(owner) || owner.isAlliedTo(mob)
                || mob instanceof TamableAnimal pet && pet.isTame()
                || mob instanceof OwnableEntity owned && owned.getOwnerUUID() != null
                || mob.getControllingPassenger() instanceof Player || mob instanceof Colossus
                || GearItem.laserImmune(mob)) return false;
        return mob.hurt(mob.damageSources().magic(), 10);
    }

    private static void beam(ServerLevel world, Vec3[] ends) {
        Vec3 offset = ends[1].subtract(ends[0]);
        // Vanilla particle buffers work with shader packs and respect the player's particle settings.
        int steps = Math.min(32, 1 + (int)offset.length());
        for (int i = 0; i < steps; i++) {
            Vec3 v = ends[0].add(offset.scale(i / (double)steps));
            world.sendParticles(ParticleTypes.ELECTRIC_SPARK,v.x,v.y,v.z,1,0,0,0,0);
        }
        world.sendParticles(ParticleTypes.END_ROD,ends[1].x,ends[1].y,ends[1].z,8,.16,.16,.16,.025);
    }

    void step() {
        if (!(level instanceof ServerLevel world) || owner == null ||
                Math.floorMod(world.getGameTime() + worldPosition.hashCode(), 20) != 0) return;
        if (aboard()) {
            if (Bridge.SERVICE == null) { status = 7; return; }
            try {
                int[] result = (int[]) Bridge.SERVICE.invoke(null, world, worldPosition, owner, flags,
                        (BiPredicate<ServerPlayer,Mob>) LaserStation::affect, (BiConsumer<ServerLevel,Vec3[]>) LaserStation::beam);
                status = result[0];
                shipEU = result[1];
            } catch (ReflectiveOperationException | LinkageError ex) {
                if (status != 7) com.mojang.logging.LogUtils.getLogger().warn("IA vessel module unavailable", ex);
                status = 7;
            }
            return;
        }
        status = 0;
        if ((flags & GUARD) == 0) return;
        // Main-belt rock collision and permissions require the vessel adapter.
        if (world.dimension().location().toString().equals("immersiveastra:asteroid_belt")) { status = 4; return; }
        if (stored < COST) { status = 3; return; }
        var p = world.getServer().getPlayerList().getPlayer(owner);
        Vec3 from = Vec3.atCenterOf(worldPosition).add(0,.55,0);
        if (p == null || p.level() != world || !p.isAlive() || p.isSpectator() || !p.mayBuild()
                || p.distanceToSqr(from) > 32*32 || !world.mayInteract(p, worldPosition)) { status = 4; return; }
        defend(world,p,from);
    }

    void defend(ServerLevel world,ServerPlayer p,Vec3 from) {
        if (!p.getUUID().equals(owner) || p.level() != world || !p.isAlive() || p.isSpectator()
                || stored<COST || (flags&GUARD)==0) return;
        if (Bridge.IA && Bridge.GUARD_POLICY == null) { status = 7; return; }
        status = 1;
        for (var mob : world.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(16))) {
            if (mob.distanceToSqr(from) > 16*16 || !world.hasChunksAt(worldPosition,mob.blockPosition())
                    || !world.mayInteract(p,mob.blockPosition()) || !Bridge.guard(p, worldPosition, mob)) continue;
            var to = mob.getEyePosition();
            if (world.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob))
                    .getType() != HitResult.Type.MISS) continue;
            var blockers = world.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(.1),
                    e -> e != mob && e.isAlive() && !e.isSpectator() && (e.getBoundingBox().contains(from)
                            || e.getBoundingBox().clip(from, to).isPresent()));
            if (!blockers.isEmpty() || !affect(p, mob)) continue;
            stored -= COST;
            setChanged();
            status = 6;
            beam(world,new Vec3[]{from,to});
            break;
        }
    }
}
