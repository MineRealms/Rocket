package cn.minerealms.astrathief;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
import net.minecraft.core.registries.BuiltInRegistries;

import javax.annotation.Nullable;

public final class ThiefEntity extends Monster {
    private static final EntityDataAccessor<Boolean> CLIMBING =
            SynchedEntityData.defineId(ThiefEntity.class, EntityDataSerializers.BOOLEAN);
    static final int THEFT_SLOTS = 5;
    private static final int LEGACY_SLOTS = 9;
    private static final int LEGACY_SCAFFOLD_BLOCKS = 8;
    private final SimpleContainer stolen = new SimpleContainer(LEGACY_SLOTS);
    private int scaffoldBlocks = ThiefScaffold.CAPACITY;
    private long nextThreatScan;
    private long threatUntil;
    @Nullable private Vec3 threat;
    @Nullable private Mob seenPursuer;
    @Nullable private BlockPos lootEscapeOrigin;
    private boolean lootEscapeComplete;
    private boolean slidingDownWall;
    @Nullable private Vec3 swimTarget;
    private int swimmingUntil;

    void swimTo(@Nullable Vec3 pos) {
        swimTarget = pos;
        swimmingUntil = pos == null ? 0 : tickCount + 2;
    }

    @Override public boolean isVisuallySwimming() {
        // Surface strokes do not always submerge the eyes. Keep the standing collision box
        // used by the two-block clearance checks, and blend back to upright at the bank.
        return super.isVisuallySwimming() || isSprinting() && isInWater() && !climbing() && !isPassenger();
    }

    @Override public boolean canDrownInFluidType(FluidType type) {
        return type != NeoForgeMod.WATER_TYPE.value() && super.canDrownInFluidType(type);
    }

    @Override public void travel(Vec3 input) {
        var target = swimTarget;
        swimTarget = null;
        if (target != null && isEffectiveAi() && (isInWater()
                || level().getFluidState(blockPosition().below()).is(FluidTags.WATER))) {
            // One steering command per tick. Use vanilla travel for collision and fluid physics.
            var delta = target.subtract(position());
            double speed = isSprinting() ? .31 : .22;
            setDeltaMovement(delta.lengthSqr() <= speed * speed ? delta : delta.normalize().scale(speed));
            super.travel(Vec3.ZERO);
        } else super.travel(input);
    }

    ThiefEntity(EntityType<? extends ThiefEntity> type, Level level) {
        super(type, level);
        var navigation = (GroundPathNavigation) getNavigation();
        navigation.setCanOpenDoors(true);
        navigation.setCanPassDoors(true);
    }

    static AttributeSupplier.Builder attributes() {
        return createMonsterAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.ATTACK_DAMAGE, 0)
                .add(Attributes.MOVEMENT_SPEED, 0.29).add(Attributes.FOLLOW_RANGE, 24);
    }

    @Override protected GroundPathNavigation createNavigation(Level level) {
        return new StorageNavigation(this, level);
    }

    @Override public int getMaxFallDistance() {
        return ThiefClimb.MAX_JUMP_DOWN;
    }

    @Nullable Path pathToStorage(Set<BlockPos> destinations, BlockPos storage) {
        return ((StorageNavigation) getNavigation()).findApproach(destinations, storage);
    }

    private static final class StorageNavigation extends GroundPathNavigation {
        StorageNavigation(ThiefEntity thief, Level level) {
            super(thief, level);
        }

        @Nullable Path findApproach(Set<BlockPos> destinations, BlockPos storage) {
            if (destinations.isEmpty()) return null;
            float detour = (float) Math.min(128, Math.max(96, Math.sqrt(storage.distToCenterSqr(mob.position())) * 2 + 32));
            setMaxVisitedNodesMultiplier(6);
            try {
                return createPath(destinations, 0, false, 0, detour);
            } finally {
                resetMaxVisitedNodesMultiplier();
            }
        }
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CLIMBING, false);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this) {
            @Override public boolean canUse() {
                return tickCount >= swimmingUntil && super.canUse();
            }
        });
        goalSelector.addGoal(1, new ThiefEscapeGoal(this));
        goalSelector.addGoal(2, new OpenDoorGoal(this, true));
        goalSelector.addGoal(3, new ThiefTheftGoal(this));
        var searchPatrol = new WaterAvoidingRandomStrollGoal(this, 0.9) {
            @Override public void start() {
                ThiefEntity.this.setSprinting(ThiefEntity.this.hasFreeSlot());
                super.start();
            }

            @Override public void stop() {
                ThiefEntity.this.setSprinting(false);
                super.stop();
            }
        };
        searchPatrol.setInterval(45);
        goalSelector.addGoal(5, searchPatrol);
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
            MobSpawnType reason, @Nullable SpawnGroupData group) {
        var result = super.finalizeSpawn(level, difficulty, reason, group);
        if (getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
            String suit = getType() == AstraThief.MARTIAN_THIEF.get() ? "hv_eva_kit"
                    : getType() == AstraThief.VENUSIAN_THIEF.get() ? "heat_eva_suit" : null;
            if (suit != null) {
                var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("immersiveastra", suit)).orElse(null);
                if (item != null && item != net.minecraft.world.item.Items.AIR) {
                    setItemSlot(EquipmentSlot.CHEST, item.getDefaultInstance());
                    setDropChance(EquipmentSlot.CHEST, 0);
                }
            }
        }
        return result;
    }

    @Override public boolean doHurtTarget(Entity target) {
        return false;
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        boolean accepted = super.hurt(source, amount);
        if (accepted && !level().isClientSide() && source.getEntity() instanceof LivingEntity attacker) {
            rememberThreat(attacker.position(), attacker instanceof Mob mob ? mob : null);
        }
        return accepted;
    }

    @Nullable Vec3 danger() {
        long time = level().getGameTime();
        if (seenPursuer != null && seenPursuer.isSleeping()) {
            seenPursuer = null;
            threat = null;
            threatUntil = 0;
            nextThreatScan = 0;
        }
        if (time >= nextThreatScan) {
            nextThreatScan = time + 5;
            LivingEntity nearest = null;
            double best = 25;
            for (var player : level().players()) {
                double distance = distanceToSqr(player);
                if (!player.isCreative() && !player.isSpectator() && player.isAlive() && distance < best && notices(player)) {
                    nearest = player;
                    best = distance;
                }
            }
            if (nearest == null) {
                double radius = 8;
                best = radius * radius;
                for (Mob mob : level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(radius),
                        target -> target.isAlive() && !target.isSleeping() && (target.getTarget() == this || isGuard(target)))) {
                    double distance = distanceToSqr(mob);
                    double pursuit = mob instanceof IronGolem || mob.getTarget() == this ? 64 : 6.25;
                    boolean noticed = distance < best && distance <= pursuit && notices(mob);
                    if (noticed) {
                        nearest = mob;
                        best = distance;
                    }
                }
            }
            if (nearest != null) rememberThreat(nearest.position(), nearest instanceof Mob mob ? mob : null);
        }
        return time < threatUntil ? threat : null;
    }

    private static boolean isGuard(Mob mob) {
        return mob instanceof IronGolem || mob instanceof AbstractVillager || ThiefStorage.alienResident(mob);
    }

    static boolean civilian(LivingEntity entity) {
        return entity instanceof Player player ? !player.isSpectator()
                : entity instanceof Mob mob && isGuard(mob);
    }

    boolean notices(LivingEntity other) {
        return observes(other.getEyePosition()) || observes(other.position().add(0, other.getBbHeight() * .55, 0));
    }

    private boolean observes(Vec3 end) {
        var start = getEyePosition();
        var level = level();
        int[] walls = {0};
        var context = new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this);
        return BlockGetter.traverseBlocks(start, end, context, (ray, pos) -> {
            if (!level.hasChunkAt(pos)) return false;
            var shape = ray.getBlockShape(level.getBlockState(pos), level, pos);
            return shape.clip(start, end, pos) != null && ++walls[0] > 1 ? Boolean.FALSE : null;
        }, ray -> true);
    }

    boolean injured() {
        return getHealth() < getMaxHealth() * .4f;
    }

    private void rememberThreat(Vec3 position, @Nullable Mob pursuer) {
        threat = position;
        seenPursuer = pursuer;
        threatUntil = level().getGameTime() + 70;
    }

    @Override public boolean onClimbable() {
        // A controlled descent supplies its own vertical speed instead of vanilla's ladder limit.
        return !slidingDownWall && (climbing() || super.onClimbable());
    }

    boolean climbing() {
        return entityData.get(CLIMBING);
    }

    void climbing(boolean climbing) {
        entityData.set(CLIMBING, climbing);
        if (!climbing) slidingDownWall = false;
    }

    void slideDownWall(boolean sliding) {
        climbing(true);
        slidingDownWall = sliding;
    }

    boolean hasFreeSlot() {
        for (int i = 0; i < THEFT_SLOTS; i++) {
            if (stolen.getItem(i).isEmpty()) return true;
        }
        return false;
    }

    int scaffoldBlocks() {
        return scaffoldBlocks;
    }

    void useScaffoldBlock() {
        scaffoldBlocks--;
    }

    private int availableInSlot(ItemStack carried, ItemStack incoming) {
        int limit = Math.min(incoming.getMaxStackSize(), stolen.getMaxStackSize());
        if (carried.isEmpty()) return limit;
        return ItemStack.isSameItemSameComponents(carried, incoming) ? limit - carried.getCount() : 0;
    }

    int capacityFor(ItemStack stack) {
        if (!ThiefValues.valuable(stack)) return 0;
        int count = 0;
        for (int i = 0; i < THEFT_SLOTS; i++)
            count += Math.max(0, availableInSlot(stolen.getItem(i), stack));
        return count;
    }

    int keep(ItemStack stack) {
        if (!ThiefValues.valuable(stack)) return 0;
        boolean first = stolen.isEmpty();
        int remaining = stack.getCount();
        for (int i = 0; i < THEFT_SLOTS && remaining > 0; i++) {
            var carried = stolen.getItem(i);
            int count = Math.min(remaining, availableInSlot(carried, stack));
            if (count <= 0) continue;
            if (carried.isEmpty()) stolen.setItem(i, stack.copyWithCount(count));
            else carried.grow(count);
            remaining -= count;
        }
        if (remaining != stack.getCount()) {
            stolen.setChanged();
            if (first) showFirstStolenItem();
            lootEscapeComplete = false;
            beginLootEscape();
        }
        return stack.getCount() - remaining;
    }

    private void beginLootEscape() {
        if (!lootEscapeComplete && lootEscapeOrigin == null && !hasFreeSlot()) {
            retreatWithLoot();
        }
    }

    void retreatWithLoot() {
        lootEscapeOrigin = blockPosition();
        lootEscapeComplete = false;
    }

    boolean carryingUnsettledLoot() { return !stolen.isEmpty() && !lootEscapeComplete; }

    @Nullable BlockPos lootEscapeOrigin() {
        return lootEscapeOrigin;
    }

    void reachLootShelter() {
        lootEscapeOrigin = null;
        lootEscapeComplete = true;
    }

    private void showFirstStolenItem() {
        for (int i = 0; i < stolen.getContainerSize(); i++) {
            var stack = stolen.getItem(i);
            if (!stack.isEmpty()) {
                setItemSlot(EquipmentSlot.MAINHAND, stack.copyWithCount(1));
                return;
            }
        }
    }

    @Override public boolean removeWhenFarAway(double distance) {
        return stolen.isEmpty() && super.removeWhenFarAway(distance);
    }

    @Override protected boolean shouldDespawnInPeaceful() {
        return stolen.isEmpty();
    }

    @Override protected void dropAllDeathLoot(net.minecraft.server.level.ServerLevel world, DamageSource source) {
        // The hand item is a display copy. The original stack drops from the stash below.
        if (!level().isClientSide() && !stolen.isEmpty()) setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        super.dropAllDeathLoot(world, source);
        if (level().isClientSide()) return;
        for (int i = 0; i < stolen.getContainerSize(); i++) {
            var stack = stolen.removeItemNoUpdate(i);
            if (!stack.isEmpty()) spawnAtLocation(stack);
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("StolenItems", stolen.createTag(registryAccess()));
        tag.putInt("ScaffoldBlocksUsed", ThiefScaffold.CAPACITY - scaffoldBlocks);
        if (lootEscapeOrigin != null) tag.putLong("LootEscapeOrigin", lootEscapeOrigin.asLong());
        if (lootEscapeComplete) tag.putBoolean("LootEscapeComplete", true);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // Older thieves can already have more than five stacks; retain them for their death drops.
        stolen.fromTag(tag.getList("StolenItems", Tag.TAG_COMPOUND), registryAccess());
        int spentBlocks = tag.contains("ScaffoldBlocksUsed", Tag.TAG_INT) ? tag.getInt("ScaffoldBlocksUsed")
                : tag.contains("ScaffoldBlocks", Tag.TAG_INT) ? LEGACY_SCAFFOLD_BLOCKS - tag.getInt("ScaffoldBlocks") : 0;
        scaffoldBlocks = ThiefScaffold.CAPACITY - Math.max(0, Math.min(ThiefScaffold.CAPACITY, spentBlocks));
        lootEscapeComplete = tag.getBoolean("LootEscapeComplete");
        lootEscapeOrigin = !lootEscapeComplete && tag.contains("LootEscapeOrigin", Tag.TAG_LONG)
                ? BlockPos.of(tag.getLong("LootEscapeOrigin")) : null;
        beginLootEscape();
        showFirstStolenItem();
    }
}
