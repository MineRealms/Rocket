package cn.minerealms.ImmersiveAstra.civilization;

import java.util.Comparator;
import java.util.EnumSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;

public final class IcePackBeast extends Animal {
    private static final EntityDataAccessor<Boolean> GUARDING = SynchedEntityData.defineId(IcePackBeast.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> LADEN = SynchedEntityData.defineId(IcePackBeast.class, EntityDataSerializers.BOOLEAN);
    private int alarmTicks;

    public IcePackBeast(EntityType<? extends IcePackBeast> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Animal.createMobAttributes().add(Attributes.MAX_HEALTH, 26).add(Attributes.MOVEMENT_SPEED, 0.22)
                .add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.FOLLOW_RANGE, 16);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);

        builder.define(GUARDING, false);
        builder.define(LADEN, false);
    }

    public boolean isGuarding() { return entityData.get(GUARDING); }
    public boolean isLaden() { return entityData.get(LADEN); }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.15, true));
        goalSelector.addGoal(2, new PanicGoal(this, 1.25));
        goalSelector.addGoal(3, new BreedGoal(this, 1.0));
        goalSelector.addGoal(4, new TemptGoal(this, 1.0, Ingredient.of(Items.CARROT), false));
        goalSelector.addGoal(5, new FollowParentGoal(this, 1.0));
        goalSelector.addGoal(6, new FollowPorter());
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.65));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 6));
    }

    @Override public boolean isFood(ItemStack stack) { return stack.is(Items.CARROT); }

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.GOAT_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.GOAT_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.GOAT_DEATH; }

    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
        return Civilization.ICE_PACK_BEAST.get().create(level);
    }

    @Override public void spawnChildFromBreeding(ServerLevel level, Animal partner) {
        if (!(partner instanceof IcePackBeast)) return;
        if (getRandom().nextInt(5) != 0) {
            setAge(12000);
            partner.setAge(12000);
            resetLove();
            partner.resetLove();
            return;
        }
        super.spawnChildFromBreeding(level, partner);
        if (getAge() >= 6000) {
            setAge(36000);
            partner.setAge(36000);
        }
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!super.hurt(source, amount)) return false;
        if (isBaby() && level() instanceof ServerLevel server && source.getEntity() instanceof LivingEntity attacker
                && !(attacker instanceof IcePackBeast) && level().getDifficulty() != Difficulty.PEACEFUL) {
            for (var adult : server.getEntitiesOfClass(IcePackBeast.class, getBoundingBox().inflate(10),
                    beast -> !beast.isBaby() && beast.isAlive() && beast.canAttack(attacker))) {
                adult.alarmTicks = 160;
                adult.setTarget(attacker);
                adult.entityData.set(GUARDING, true);
            }
        }
        return true;
    }

    @Override protected void customServerAiStep() {
        if (isGuarding()) {
            var target = getTarget();
            if (--alarmTicks <= 0 || target == null || !target.isAlive() || !canAttack(target) || distanceToSqr(target) > 256
                    || level().getDifficulty() == Difficulty.PEACEFUL) {
                setTarget(null);
                entityData.set(GUARDING, false);
            }
        }
        super.customServerAiStep();
    }

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack item = player.getItemInHand(hand);
        if (!isBaby() && !isGuarding() && !isLaden() && item.is(Items.ICE)) {
            if (!level().isClientSide) {
                if (!player.getAbilities().instabuild) item.shrink(1);
                entityData.set(LADEN, true);
                player.displayClientMessage(Component.translatable("site.immersiveastra.beast_loaded"), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!isBaby() && !isGuarding() && player.isShiftKeyDown() && item.isEmpty()) {
            if (!level().isClientSide) {
                boolean carried = isLaden();
                if (carried) {
                    entityData.set(LADEN, false);
                    player.setItemInHand(hand, new ItemStack(Items.ICE));
                }
                player.displayClientMessage(Component.translatable(carried ? "site.immersiveastra.beast_unloaded"
                        : "site.immersiveastra.beast_empty"), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.mobInteract(player, hand);
    }

    @Override protected void dropEquipment() {
        super.dropEquipment();
        if (isLaden()) {
            spawnAtLocation(Items.ICE);
            entityData.set(LADEN, false);
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("CarryingIce", isLaden());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(LADEN, tag.getBoolean("CarryingIce"));
    }

    private final class FollowPorter extends Goal {
        private SiteInhabitant porter;
        private long nextSearch;
        private int nextPath;
        FollowPorter() { setFlags(EnumSet.of(Flag.MOVE)); }

        @Override public boolean canUse() {
            long now = level().getGameTime();
            if (isBaby() || now < nextSearch) return false;
            nextSearch = now + 40;
            porter = level().getEntitiesOfClass(SiteInhabitant.class, getBoundingBox().inflate(12, 4, 12),
                    resident -> resident.isAlive() && resident.getType() == Civilization.PORTER.get())
                    .stream().min(Comparator.comparingDouble(IcePackBeast.this::distanceToSqr)).orElse(null);
            return porter != null && distanceToSqr(porter) > 16;
        }

        @Override public boolean canContinueToUse() {
            return porter != null && porter.isAlive() && distanceToSqr(porter) > 6.25 && distanceToSqr(porter) <= 196;
        }

        @Override public void start() { nextPath = 0; }

        @Override public void tick() {
            if (--nextPath <= 0) {
                getNavigation().moveTo(porter, 0.9);
                nextPath = adjustedTickDelay(20);
            }
        }

        @Override public void stop() { porter = null; getNavigation().stop(); }
    }
}
