package cn.minerealms.ImmersiveAstra.frontier.raid;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.environment.industry.IndustrialSecurity;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeSecurity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.UUID;

public final class StarRaider extends Monster {
    private int defense;
    private BlockPos objective;
    private UUID industrialOwner;
    private boolean scouting;
    private long retiredUntil;

    public boolean onIndustrialPatrol() { return industrialOwner != null; }
    public boolean scoutingIndustry() { return scouting; }

    public void scoutIndustry() {
        scouting = true;
        getNavigation().stop();
    }

    public void startIndustrialPatrol(BlockPos site, UUID owner) {
        scouting = false;
        industrialOwner = owner;
        marchTo(site);
        getNavigation().stop();
    }

    public void endIndustrialPatrol() {
        if (!scouting && industrialOwner == null) return;
        scouting = false;
        industrialOwner = null;
        retiredUntil = level().getGameTime() + 1200;
        objective = null;
        clearRestriction();
        setTarget(null);
        getNavigation().stop();
    }

    StarRaider(EntityType<? extends StarRaider> type, Level level) {
        super(type, level);
        if (getNavigation() instanceof GroundPathNavigation ground) ground.setCanOpenDoors(true);
    }

    static AttributeSupplier.Builder attributes(boolean elite) {
        return createMonsterAttributes().add(Attributes.MAX_HEALTH, elite ? 45 : 30)
                .add(Attributes.ATTACK_DAMAGE, elite ? 8 : 5).add(Attributes.ARMOR, elite ? 20 : 15)
                .add(Attributes.FOLLOW_RANGE, 36).add(Attributes.MOVEMENT_SPEED, elite ? .30 : .27);
    }

    @Override public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level().isClientSide) return;
        if (defense == 0) {
            boolean elite = getType() == Raiders.ELITE.get();
            defense = elite ? 20 + random.nextInt(16) : 15 + random.nextInt(11);
            int attack = elite ? 8 + random.nextInt(8) : 5 + random.nextInt(5);
            getAttribute(Attributes.ARMOR).setBaseValue(defense);
            getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(attack);
            // The suit and blade are included in the rolled ratings.
            var sword = new ItemStack(elite ? Items.DIAMOND_SWORD : Items.IRON_SWORD);
            sword.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
            setItemSlot(EquipmentSlot.MAINHAND, sword);
            setDropChance(EquipmentSlot.MAINHAND, 0);
        }
        if (objective != null) restrictTo(objective, 36);
    }

    void marchTo(BlockPos target) {
        objective = target.immutable();
        restrictTo(objective, 36);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true) {
            @Override public boolean canUse() { return !onIndustrialPatrol() && super.canUse(); }
        });
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
        goalSelector.addGoal(3, new Goal() {
            private int retry;
            { setFlags(java.util.EnumSet.of(Flag.MOVE)); }
            @Override public boolean canUse() {
                return objective != null && getTarget() == null && tickCount >= retry
                        && !objective.closerToCenterThan(position(), 4);
            }
            @Override public void start() {
                retry = tickCount + 40;
                getNavigation().moveTo(objective.getX() + .5, objective.getY(), objective.getZ() + .5, 1.0);
            }
            @Override public boolean canContinueToUse() {
                return objective != null && getTarget() == null && !getNavigation().isDone()
                        && !objective.closerToCenterThan(position(), 4);
            }
            @Override public void stop() { getNavigation().stop(); }
        });
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, .8) {
            @Override public boolean canUse() { return !scouting && super.canUse(); }
        });
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 12));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this, StarRaider.class).setAlertOthers());
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Mob.class, 10, true, false,
                entity -> entity instanceof AbstractVillager || entity instanceof IronGolem
                        || entity instanceof ResidentBehavior.Resident || ExchangeSecurity.staff(entity)));
    }

    @Override public boolean canAttack(LivingEntity target) {
        if (onIndustrialPatrol() && (!(target instanceof ServerPlayer player)
                || !industrialOwner.equals(player.getUUID()))) return false;
        if (scouting || level().getGameTime() < retiredUntil) return false;
        return !(target instanceof StarRaider) && !ExchangeLaw.protectedBlock(level(), target.blockPosition())
                && !ExchangeLaw.protectedBlock(level(), blockPosition()) && super.canAttack(target);
    }

    @Override public boolean doHurtTarget(Entity victim) {
        return victim instanceof LivingEntity living && canAttack(living)
                && (!onIndustrialPatrol() || IndustrialSecurity.strike(this, (ServerPlayer)living))
                && super.doHurtTarget(victim);
    }

    @Override protected void customServerAiStep() {
        // Raiders saved before the protection update may still be marching on this site.
        if (objective != null && ExchangeLaw.protectedBlock(level(), objective)) {
            objective = null;
            clearRestriction();
            getNavigation().stop();
        }
        if (getTarget() != null && !canAttack(getTarget())) {
            setTarget(null);
            getNavigation().stop();
        }
        super.customServerAiStep();
    }

    // Preserve the part of the suit rating above vanilla's 30 point attribute ceiling.
    @Override public int getArmorValue() {
        return super.getArmorValue() + Math.max(0, defense - 30);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("SuitDefense", defense);
        // A patrol is valid only while the server holds its live warning and sponsor.
        if (objective != null && !onIndustrialPatrol()) tag.putLong("RaidTarget", objective.asLong());
        if (retiredUntil > level().getGameTime()) tag.putLong("IndustrialRetreat", retiredUntil);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        defense = tag.getInt("SuitDefense");
        retiredUntil = tag.getLong("IndustrialRetreat");
        if (tag.contains("RaidTarget")) marchTo(BlockPos.of(tag.getLong("RaidTarget")));
    }
}
