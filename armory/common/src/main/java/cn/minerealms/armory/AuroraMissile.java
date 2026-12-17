package cn.minerealms.armory;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** One entity per plinth. Its entire animation stays in the same Minecraft chunk. */
abstract class AuroraMissile extends Entity {
    protected static final EntityDataAccessor<BlockPos> ORIGIN =
            SynchedEntityData.defineId(AuroraMissile.class, EntityDataSerializers.BLOCK_POS);
    protected static final EntityDataAccessor<Integer> ELAPSED =
            SynchedEntityData.defineId(AuroraMissile.class, EntityDataSerializers.INT);
    static final int LIFT = 40, BLOOM = 120, END = 150;
    private static final int HEIGHT = 24;
    private UUID owner;
    private boolean paid;
    private int age;

    AuroraMissile(EntityType<? extends AuroraMissile> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    static Component text(String id) { return Component.translatable("mrarmory.aurora." + id); }
    BlockPos pad() { return entityData.get(ORIGIN); }
    int time() { return entityData.get(ELAPSED); }

    private static boolean hasPad(Level level, BlockPos pos) {
        return level.getBlockState(pos).is(Armory.BLOCKS.get(Gear.AURORA_PAD).get());
    }

    private static boolean access(ServerPlayer p, BlockPos pos) {
        return p.isAlive() && !p.isSpectator() && p.mayBuild() && p.distanceToSqr(Vec3.atCenterOf(pos)) <= 36
                && p.level().mayInteract(p, pos) && hasPad(p.level(), pos);
    }

    private static boolean space(ServerLevel level, BlockPos pos, int height) {
        var room = new AABB(pos.above()).expandTowards(0, height - 1, 0).deflate(.01);
        return !level.isOutsideBuildHeight(pos.above(height)) && level.getWorldBorder().isWithinBounds(room)
                && level.noCollision(room);
    }

    static void place(ServerPlayer p, BlockPos pos) {
        var stack = p.getMainHandItem();
        var level = p.serverLevel();
        if (!stack.is(Armory.item(Gear.AURORA_MISSILE)) || !access(p, pos)) return;
        if (!level.getEntitiesOfClass(AuroraMissile.class, new AABB(pos.above()).expandTowards(0, HEIGHT + 5, 0),
                e -> !e.isRemoved() && e.pad().equals(pos)).isEmpty()) {
            p.displayClientMessage(text("occupied"), true);
            return;
        }
        if (!space(level, pos, 5)) {
            p.displayClientMessage(text("blocked"), true);
            return;
        }
        var entity = Platform.AURORA.get().create(level);
        if (entity == null) return;
        entity.owner = p.getUUID();
        entity.paid = !p.getAbilities().instabuild;
        entity.entityData.set(ORIGIN, pos.immutable());
        entity.setPos(Vec3.atBottomCenterOf(pos.above()));
        if (!level.addFreshEntity(entity)) return;
        if (entity.paid) stack.shrink(1);
        p.displayClientMessage(text("placed"), true);
    }

    boolean editable(ServerPlayer p) {
        return !isRemoved() && age == 0 && p.level() == level() && p.getUUID().equals(owner) && access(p, pad());
    }

    @Override public boolean isPickable() { return time() == 0 && !isRemoved(); }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p) {
            if (editable(p)) p.openMenu(new SimpleMenuProvider((id, inv, user) -> new AuroraMenu(id, inv, this), text("title")));
            else p.displayClientMessage(text("private"), true);
        }
        return InteractionResult.SUCCESS;
    }

    boolean choose(ServerPlayer p, int action) {
        if (!editable(p)) return false;
        if (action == AuroraMenu.REMOVE) {
            refund();
            return true;
        }
        if (action != AuroraMenu.START) return false;
        if (!clear()) {
            p.displayClientMessage(text("blocked"), true);
            return false;
        }
        paid = false;
        setTime(1);
        sound(.6f);
        return true;
    }

    boolean clear() { return level() instanceof ServerLevel server && space(server, pad(), HEIGHT + 5); }

    private void refund() {
        if (paid && !isRemoved()) {
            paid = false;
            level().addFreshEntity(new ItemEntity(level(), getX(), getY() + .3, getZ(),
                    new ItemStack(Armory.item(Gear.AURORA_MISSILE))));
        }
        discard();
    }

    private void setTime(int next) {
        age = next;
        if (age == 1 || age % 5 == 0) entityData.set(ELAPSED, age);
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == ELAPSED && level().isClientSide) age = time();
    }

    float frame(float partial) { return age == 0 ? 0 : age + partial; }

    private void sound(float pitch) {
        level().playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.6f, pitch);
    }

    @Override public void tick() {
        super.tick();
        if (isRemoved()) return;
        if (level() instanceof ServerLevel server) {
            if (owner == null || !blockPosition().equals(BlockPos.containing(positionAt(age)))) {
                discard();
                return;
            }
            if (age < LIFT && !hasPad(server, pad())) {
                refund();
                return;
            }
            if (age == 0) return;
            setTime(age + 1);
            if (age >= END) {
                discard();
                return;
            }
            if (age == 20 || age == LIFT) sound(age == 20 ? 1 : 1.5f);
            if (age > LIFT && age <= BLOOM) {
                Vec3 next = positionAt(age);
                if (!server.noCollision(this, getBoundingBox().expandTowards(next.subtract(position())))) {
                    server.sendParticles(ParticleTypes.SNOWFLAKE, getX(), getY(), getZ(), 25, .5, .6, .5, .05);
                    discard();
                    return;
                }
                setPos(next);
                if (age == BLOOM) bloom(server);
            }
        } else if (age > 0) {
            age = Math.min(END, age + 1);
            setPos(positionAt(age));
            if (age < BLOOM && age >= LIFT) {
                level().addParticle(ParticleTypes.END_ROD, getX(), getY(), getZ(), 0, -.16, 0);
                level().addParticle(ParticleTypes.CLOUD, getX(), getY() - .2, getZ(), 0, -.05, 0);
            }
        }
    }

    private Vec3 positionAt(int frame) {
        double t = Math.min(1, Math.max(0, (frame - LIFT) / (double)(BLOOM - LIFT)));
        return Vec3.atBottomCenterOf(pad().above()).add(0, HEIGHT * t * t * (3 - 2 * t), 0);
    }

    private void bloom(ServerLevel level) {
        sound(1.8f);
        level.sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 70, 1, .35, 1, .25);
        var player = level.getServer().getPlayerList().getPlayer(owner);
        if (player != null && player.level() == level && player.isAlive() && !player.isSpectator()
                && player.distanceToSqr(Vec3.atCenterOf(pad())) <= 32 * 32 && level.mayInteract(player, pad()))
            applyFrost(player);
    }

    // Only the local PvE status effect. No terrain changes or remote chunk requests.
    void applyFrost(ServerPlayer player) {
        Vec3 center = Vec3.atCenterOf(pad());
        for (var mob : level().getEntitiesOfClass(Mob.class, new AABB(pad()).inflate(12, 6, 12))) {
            if (!(mob instanceof Enemy) || mob instanceof Colossus || !mob.isAlive()
                    || mob.distanceToSqr(center) > 144 || mob.isAlliedTo(player) || player.isAlliedTo(mob)
                    || !player.hasLineOfSight(mob) || GearItem.frostImmune(mob)) continue;
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 200, 3));
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 200));
        }
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("Pad", pad().asLong());
        if (owner != null) tag.putUUID("PlacedBy", owner);
        tag.putInt("SceneTick", age);
        tag.putBoolean("Paid", paid);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        owner = tag.hasUUID("PlacedBy") && tag.contains("Pad") ? tag.getUUID("PlacedBy") : null;
        entityData.set(ORIGIN, BlockPos.of(tag.getLong("Pad")));
        age = Math.min(END, Math.max(0, tag.getInt("SceneTick")));
        paid = age == 0 && tag.getBoolean("Paid");
        entityData.set(ELAPSED, age);
    }
}
