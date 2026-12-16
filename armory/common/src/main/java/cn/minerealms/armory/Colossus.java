package cn.minerealms.armory;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A stationary, opt-in encounter. The projection owns the round, never the player's archive. */
abstract class Colossus extends PathfinderMob implements Enemy {
    protected static final EntityDataAccessor<Integer> CROWN =
            SynchedEntityData.defineId(Colossus.class, EntityDataSerializers.INT);
    private static final int DURATION = 20 * 120;
    private static final int RADIUS = 12;
    private static final String CLEARED = "mrarmory.lighthouse";
    private final Set<UUID> crew = new LinkedHashSet<>();
    private final ServerBossEvent bar = new ServerBossEvent(Component.empty(),
            BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_10);
    private BlockPos desk;
    private int remaining = DURATION, absent, beat, recovery;
    private boolean outer, used;
    private static final byte SHATTER = 100;
    private int shatterStart = -100;

    @Override public void handleEntityEvent(byte event) {
        if (event == SHATTER) shatterStart = tickCount;
        else super.handleEntityEvent(event);
    }

    float shatterProgress(float partial) {
        return Math.min(1, (tickCount - shatterStart + partial) / 20f);
    }

    protected Colossus(EntityType<? extends Colossus> type, Level level) {
        super(type, level);
        setNoAi(true);
        setNoGravity(true);
        setPersistenceRequired();
    }

    static AttributeSupplier attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 90)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).build();
    }

    private static Component line(String key, Object... args) {
        return Component.translatable("mrarmory.echo." + key, args);
    }

    static int chapter(ServerPlayer player) {
        return player.getPersistentData().getCompound("PlayerPersisted").getInt("mrarmory.story");
    }

    private static boolean canRead(ServerPlayer p, BlockPos at) {
        if (!p.isAlive() || p.isSpectator() || !p.mayBuild() || p.level().dimension() != Level.OVERWORLD
                || p.distanceToSqr(Vec3.atCenterOf(at)) > 36 || !p.level().mayInteract(p, at)
                || !p.level().getBlockState(at).is(Armory.BLOCKS.get(Gear.ARCHIVE_DESK).get())) {
            p.displayClientMessage(line("site"), true);
            return false;
        }
        if (chapter(p) < 1) {
            p.displayClientMessage(line("chapter"), true);
            return false;
        }
        return true;
    }

    static void open(ServerPlayer p, BlockPos at) {
        if (!canRead(p, at)) return;
        var level = p.serverLevel();
        var nearby = level.getEntitiesOfClass(Colossus.class, new AABB(at).inflate(26));
        for (var echo : nearby) {
            if (!at.equals(echo.desk)) continue;
            if (p.isShiftKeyDown()) {
                if (!echo.crew.remove(p.getUUID())) {
                    p.displayClientMessage(line("outsider"), true);
                    return;
                }
                echo.bar.removePlayer(p);
                p.displayClientMessage(line("left"), true);
                if (echo.crew.isEmpty()) echo.close(false);
            } else echo.join(p);
            return;
        }
        if (!nearby.isEmpty()) {
            p.displayClientMessage(line("busy"), true);
            return;
        }
        if (p.isShiftKeyDown()) {
            boolean won = p.getPersistentData().getCompound("PlayerPersisted").getBoolean(CLEARED);
            p.sendSystemMessage(line(won ? "memory" : "summary"));
            return;
        }
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            p.sendSystemMessage(line("peace"));
            return;
        }
        var room = new AABB(Vec3.atLowerCornerOf(at.offset(-1, 1, -1)), Vec3.atLowerCornerOf(at.offset(2, 6, 2)));
        if (level.isOutsideBuildHeight(at.above(5)) || !level.getWorldBorder().isWithinBounds(room)
                || !level.hasChunksAt(at.offset(-1, 1, -1), at.offset(1, 5, 1))
                || !level.noCollision(room)
                || !level.getEntitiesOfClass(LivingEntity.class, room).isEmpty()) {
            p.displayClientMessage(line("room"), true);
            return;
        }
        var echo = Platform.COLOSSUS.get().create(level);
        if (echo == null) return;
        echo.desk = at.immutable();
        echo.moveTo(at.getX() + .5, at.getY() + 1, at.getZ() + .5, 0, 0);
        echo.crew.add(p.getUUID());
        if (!level.addFreshEntity(echo)) {
            p.displayClientMessage(line("busy"), true);
            return;
        }
        echo.join(p);
        echo.flash();
    }

    static void offer(ServerPlayer p, BlockPos at) {
        if (!canRead(p, at)) return;
        for (var echo : p.serverLevel().getEntitiesOfClass(Colossus.class, new AABB(at).inflate(4))) {
            if (at.equals(echo.desk)) {
                echo.breakCrown(p);
                return;
            }
        }
        p.displayClientMessage(line("summary"), true);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        var held = player.getItemInHand(hand);
        if (held.is(Armory.item(Gear.SHATTER_CROWN))) {
            if (player instanceof ServerPlayer p) breakCrown(p);
        } else if (held.is(Armory.item(Gear.STARFALL))) {
            if (player instanceof ServerPlayer p && desk != null) open(p, desk);
        } else return InteractionResult.PASS;
        return InteractionResult.SUCCESS;
    }

    private void join(ServerPlayer p) {
        if (crew.size() >= 8 && !crew.contains(p.getUUID())) {
            p.displayClientMessage(line("full"), true);
            return;
        }
        crew.add(p.getUUID());
        bar.addPlayer(p);
        p.sendSystemMessage(line("join"));
        updateBar();
    }

    private boolean present(ServerPlayer p) {
        return !isRemoved() && desk != null && p.isAlive() && !p.isSpectator()
                && p.level() == level() && crew.contains(p.getUUID())
                && p.distanceToSqr(this) <= RADIUS * RADIUS && p.mayBuild()
                && level().mayInteract(p, desk);
    }

    int shell() { return entityData.get(CROWN); }

    private void breakCrown(ServerPlayer p) {
        if (!present(p) || chapter(p) < 1 || !p.getMainHandItem().is(Armory.item(Gear.SHATTER_CROWN))) {
            p.displayClientMessage(line("outsider"), true);
        } else if (used || shell() == 0) {
            p.displayClientMessage(line(used ? "spent" : "wait"), true);
        } else {
            used = true;
            entityData.set(CROWN, 0);
            level().broadcastEntityEvent(this, SHATTER);
            announce("shatter");
            flash();
            updateBar();
        }
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!(source.getEntity() instanceof ServerPlayer p) || !Float.isFinite(amount) || amount <= 0) return false;
        if (!present(p)) {
            p.displayClientMessage(line("outsider"), true);
            return false;
        }
        if (recovery > 0) return false;
        recovery = 10;
        if (shell() > 0) {
            entityData.set(CROWN, shell() - 1);
            if (shell() == 0) announce("cracked");
        } else {
            float hp = getHealth();
            float floor = hp > 60 ? 60 : hp > 30 ? 30 : 0;
            float next = Math.max(floor, hp - Math.min(10, amount));
            if (next <= 0) {
                close(true);
                return true;
            }
            setHealth(next);
            if (next == floor) {
                if (floor == 30) entityData.set(CROWN, 3);
                announce(floor == 60 ? "first" : "second");
                flash();
            }
        }
        ((ServerLevel) level()).sendParticles(ParticleTypes.END_ROD, getX(), getY() + 2, getZ(), 8, .6, .7, .6, .04);
        updateBar();
        return true;
    }

    private void flash() {
        var level = (ServerLevel) level();
        level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 3.5, getZ(), 36, .85, .25, .85, .09);
        level.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1, .8f);
    }

    private void announce(String key) {
        for (var p : bar.getPlayers()) p.sendSystemMessage(line(key));
    }

    private void updateBar() {
        bar.setProgress(getHealth() / getMaxHealth());
        bar.setColor(shell() > 0 ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.BLUE);
        bar.setName(line("bar", (remaining + 19) / 20, shell(), line(outer ? "outer" : "inner"), (100 - beat + 19) / 20));
    }

    // Wrong side of the bell costs only archive time. No player health or world changes.
    private void ring(ServerLevel level) {
        if (beat >= 60 && beat % 10 == 0) {
            for (int i = 0; i < 32; i++) {
                double a = Math.PI * i / 16;
                level.sendParticles(ParticleTypes.END_ROD, getX() + 5 * Math.cos(a), getY() - .75,
                        getZ() + 5 * Math.sin(a), 1, 0, 0, 0, 0);
            }
        }
        if (beat < 100) return;
        boolean matched = false;
        for (var p : bar.getPlayers()) {
            if (!present(p)) continue;
            double x = p.getX() - getX(), z = p.getZ() - getZ();
            if ((x*x + z*z >= 25) == outer) matched = true;
        }
        if (!matched) {
            remaining = Math.max(0, remaining - 100);
            announce("miss");
        }
        level.playSound(null, blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, .65f, outer ? .8f : 1.2f);
        beat = 0;
        outer = !outer;
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        if (desk == null || !blockPosition().equals(desk.above()) || level.dimension() != Level.OVERWORLD || level.getDifficulty() == Difficulty.PEACEFUL
                || !level.getBlockState(desk).is(Armory.BLOCKS.get(Gear.ARCHIVE_DESK).get())) {
            close(false);
            return;
        }
        setDeltaMovement(Vec3.ZERO);
        setPos(desk.getX() + .5, desk.getY() + 1, desk.getZ() + .5);
        if (recovery > 0) recovery--;
        if (tickCount == 1 || tickCount % 10 == 0) {
            for (var p : List.copyOf(bar.getPlayers())) if (!present(p)) bar.removePlayer(p);
            if (tickCount == 1) updateBar();
            for (UUID id : crew) {
                var p = level.getServer().getPlayerList().getPlayer(id);
                if (p != null && present(p)) bar.addPlayer(p);
            }
        }
        if (bar.getPlayers().isEmpty()) {
            if (++absent >= 600) close(false);
            return;
        }
        absent = 0;
        remaining--;
        beat++;
        ring(level);
        if (remaining <= 0) close(false);
        else if (beat % 20 == 0) updateBar();
    }

    private void close(boolean won) {
        if (isRemoved()) return;
        if (won) {
            flash();
            for (var p : bar.getPlayers()) {
                if (!present(p)) continue;
                var data = p.getPersistentData();
                var record = data.getCompound("PlayerPersisted");
                boolean repeat = record.getBoolean(CLEARED);
                record.putBoolean(CLEARED, true);
                data.put("PlayerPersisted", record);
                p.sendSystemMessage(line(repeat ? "repeat" : "memory"));
            }
        } else announce("end");
        bar.removeAllPlayers();
        discard();
    }

    @Override public boolean isPushable() { return false; }
    @Override public boolean isAffectedByPotions() { return false; }
    @Override public void stopSeenByPlayer(ServerPlayer p) {
        super.stopSeenByPlayer(p);
        bar.removePlayer(p);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (desk != null) tag.putLong("Desk", desk.asLong());
        tag.putInt("Time", remaining);
        tag.putInt("Beat", beat);
        tag.putInt("Recovery", recovery);
        tag.putInt("Shell", shell());
        tag.putBoolean("Outer", outer);
        tag.putBoolean("Used", used);
        tag.putInt("Absent", absent);
        var list = new ListTag();
        for (UUID id : crew) list.add(NbtUtils.createUUID(id));
        tag.put("Crew", list);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        desk = tag.contains("Desk") ? BlockPos.of(tag.getLong("Desk")) : null;
        remaining = Math.max(0, Math.min(DURATION, tag.getInt("Time")));
        beat = Math.max(0, Math.min(99, tag.getInt("Beat")));
        recovery = Math.max(0, Math.min(10, tag.getInt("Recovery")));
        absent = Math.max(0, Math.min(600, tag.getInt("Absent")));
        outer = tag.getBoolean("Outer");
        used = tag.getBoolean("Used");
        entityData.set(CROWN, used ? 0 : Math.max(0, Math.min(3, tag.getInt("Shell"))));
        crew.clear();
        for (var value : tag.getList("Crew", Tag.TAG_INT_ARRAY))
            if (crew.size() < 8 && ((IntArrayTag) value).size() == 4) crew.add(NbtUtils.loadUUID(value));
    }
}
