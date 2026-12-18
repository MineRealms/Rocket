package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

final class RebelEntity extends Monster implements RangedAttackMob {
    private boolean equipped, muster;
    private String station = "";

    RebelEntity(EntityType<? extends RebelEntity> type, Level level) {
        super(type, level);
        if (getNavigation() instanceof GroundPathNavigation nav) nav.setCanOpenDoors(true);
    }

    static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.MOVEMENT_SPEED, 0.29)
                .add(Attributes.FOLLOW_RANGE, 36);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new RangedBowAttackGoal<RebelEntity>(this, 1.05, 28, 20) {
            @Override public boolean canUse() { return !isPassenger() && super.canUse(); }
            @Override public boolean canContinueToUse() { return !isPassenger() && super.canContinueToUse(); }
        });
        goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.15, true) {
            @Override public boolean canUse() { return !isPassenger() && !isHolding(Items.BOW) && super.canUse(); }
            @Override public boolean canContinueToUse() { return !isPassenger() && super.canContinueToUse(); }
        });
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(0, new HurtByTargetGoal(this, RebelEntity.class).setAlertOthers());
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, 4, true, false, null));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, HandEntity.class, 4, true, false, null));
    }

    @Override public void onAddedToWorld() {
        super.onAddedToWorld();
        if (level().isClientSide || equipped) return;
        equipped = true;
        // Also initialise legacy garrisons and structure NBT, which may bypass finalizeSpawn.
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
        setHealth(Math.min(20, getHealth()));
        getAttribute(Attributes.ARMOR).setBaseValue(5 + random.nextInt(14));
        int power = 4 + random.nextInt(4);
        boolean bow = random.nextInt(3) == 0;
        var weapon = bow ? Items.BOW : switch (power) {
            case 4 -> Items.WOODEN_SWORD;
            case 5 -> Items.STONE_SWORD;
            case 6 -> Items.IRON_SWORD;
            default -> Items.DIAMOND_SWORD;
        };
        // Swords add 3..6 to the one point base. Bows have no attribute bonus.
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(bow ? power : 1);
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
        setDropChance(EquipmentSlot.MAINHAND, 0);
    }

    @Override public boolean canAttack(LivingEntity target) {
        return !(target instanceof RebelEntity) && super.canAttack(target);
    }

    @Override public void performRangedAttack(LivingEntity target, float draw) {
        if (isPassenger() || !canAttack(target) || !hasLineOfSight(target)) return;
        var arrow = new Arrow(level(), this);
        var delta = target.getBoundingBox().getCenter().subtract(arrow.position());
        arrow.shoot(delta.x, delta.y + delta.horizontalDistance() * .2, delta.z, 1.6f, 3);
        arrow.getPersistentData().putInt("BandfolkBow", (int)getAttributeValue(Attributes.ATTACK_DAMAGE));
        playSound(net.minecraft.sounds.SoundEvents.SKELETON_SHOOT, 1, 1);
        level().addFreshEntity(arrow);
    }

    @Override public int getMaxSpawnClusterSize() { return 1; }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor world, DifficultyInstance difficulty,
            MobSpawnType reason, SpawnGroupData data, CompoundTag tag) {
        muster = reason == MobSpawnType.NATURAL || reason == MobSpawnType.CHUNK_GENERATION;
        return super.finalizeSpawn(world, difficulty, reason, data, tag);
    }

    @Override public void tick() {
        if (level() instanceof ServerLevel level) {
            if (muster) {
                muster = false;
                if (!RebelSpawns.formSquad(level, this)) {
                    discard();
                    return;
                }
            }
            if (!station.isEmpty()) {
                RebelSites.deploy(level, this, station);
                station = "";
            }
        }
        super.tick();
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("RebelEquipped", equipped);
        if (muster) tag.putBoolean("RebelMuster", true);
        if (!station.isEmpty()) tag.putString("RebelStation", station);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        equipped = tag.getBoolean("RebelEquipped");
        muster = tag.getBoolean("RebelMuster");
        station = tag.getString("RebelStation");
    }

    static void archiveOpened(ServerLevel level, BlockPos pos, ServerPlayer player) {
        if (player.isSpectator() || player.isCreative()) return;
        if (!(level.getBlockEntity(pos) instanceof Nameable cabinet) || !cabinet.hasCustomName()
                || !(cabinet.getCustomName().getContents() instanceof TranslatableContents name)
                || !name.getKey().equals("outpost.bandfolk.archive")) return;
        var defenders = level.getEntitiesOfClass(RebelEntity.class, new AABB(pos).inflate(18, 8, 18), RebelEntity::isAlive);
        if (defenders.isEmpty()) return;
        defenders.forEach(rebel -> rebel.setTarget(player));
        player.displayClientMessage(Component.translatable("outpost.bandfolk.archive_alarm"), true);
    }
}
