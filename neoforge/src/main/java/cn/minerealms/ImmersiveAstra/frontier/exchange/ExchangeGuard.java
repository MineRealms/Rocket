package cn.minerealms.ImmersiveAstra.frontier.exchange;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

public final class ExchangeGuard extends PathfinderMob {
    private final cn.minerealms.ImmersiveAstra.storage.ResidentMind learning =
            new cn.minerealms.ImmersiveAstra.storage.ResidentMind(this);

    public cn.minerealms.ImmersiveAstra.storage.NpcSocial social() {
        learning.social.life.duty(true);
        return learning.social;
    }
    private int rating, nextRoute, stuckTicks;
    private BlockPos post;
    private double bestDistance = Double.MAX_VALUE;
    ExchangeGuard(EntityType<? extends ExchangeGuard> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 50).add(Attributes.MOVEMENT_SPEED, .32)
                .add(Attributes.FOLLOW_RANGE, 44).add(Attributes.ATTACK_DAMAGE, 12);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        ExchangeSecurity.install(this, goalSelector);
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 10));
    }

    private int roll(int span) { return Math.min(random.nextInt(span + 1), random.nextInt(span + 1)); }

    @Override public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level().isClientSide) return;
        if (post == null) post = blockPosition().immutable();
        restrictTo(post, 32);
        if (rating == 0) equip();
        // Worldgen staff can be queried before their first equipment-sync tick.
        for (var slot : EquipmentSlot.values())
            getItemBySlot(slot).forEachModifier(slot, (attribute, modifier) -> {
                var instance = getAttribute(attribute);
                if (instance != null && !instance.hasModifier(modifier.id())) instance.addTransientModifier(modifier);
            });
    }

    private void equip() {
        rating = 20 + roll(30);
        int attack = 12 + roll(20);
        boolean heavy = rating >= 30;
        setItemSlot(EquipmentSlot.HEAD, new ItemStack(heavy ? Items.DIAMOND_HELMET : Items.IRON_HELMET));
        setItemSlot(EquipmentSlot.CHEST, new ItemStack(heavy ? Items.DIAMOND_CHESTPLATE : Items.IRON_CHESTPLATE));
        setItemSlot(EquipmentSlot.LEGS, new ItemStack(heavy ? Items.DIAMOND_LEGGINGS : Items.IRON_LEGGINGS));
        setItemSlot(EquipmentSlot.FEET, new ItemStack(heavy ? Items.DIAMOND_BOOTS : Items.IRON_BOOTS));
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(attack >= 22 ? Items.DIAMOND_SWORD : Items.IRON_SWORD));
        for (var slot : EquipmentSlot.values()) setDropChance(slot, 0);
        getAttribute(Attributes.ARMOR).setBaseValue(rating - (heavy ? 20 : 15));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(attack - (attack >= 22 ? 6 : 5));
    }

    // Vanilla clamps the displayed armour attribute at 30. Preserve the guard's full rating in combat.
    @Override protected float getDamageAfterArmorAbsorb(DamageSource source, float damage) {
        if (rating <= 30 || source.is(DamageTypeTags.BYPASSES_ARMOR))
            return super.getDamageAfterArmorAbsorb(source, damage);
        hurtArmor(source, damage);
        return CombatRules.getDamageAfterAbsorb(this, damage, source, rating, (float)getAttributeValue(Attributes.ARMOR_TOUGHNESS));
    }

    int rating() { return rating; }
    BlockPos post() { return post; }

    // A target in the sealed vault or on another floor must not draw guards into walls or stairwells.
    boolean canRespond(LivingEntity target) {
        if (post == null || !(level() instanceof ServerLevel level) || target.level() != level) return false;
        var site = ExchangeSite.at(level, post);
        if (site == null) return post.closerToCenterThan(target.position(), 12);
        return site.contains(target.blockPosition()) && site.floor(post) == site.floor(target.blockPosition())
                && site.contains(blockPosition()) && site.floor(post) == site.floor(blockPosition());
    }

    @Override public void aiStep() {
        updateSwingTime();
        super.aiStep();
        if (level().isClientSide || post == null || isNoAi() || !isAlive()) return;
        if (getTarget() != null || isPassenger() || isLeashed()) {
            learning.interrupt();
            resetReturn();
            return;
        }
        var home = Vec3.atBottomCenterOf(post);
        double distance = distanceToSqr(home);
        if (distance <= .25) {
            learning.arrive(true);
            if (!getNavigation().isDone()) getNavigation().stop();
            resetReturn();
            return;
        }
        if (!level().hasChunkAt(post)) return;
        if (distance + .04 < bestDistance) {
            bestDistance = distance;
            stuckTicks = 0;
        }
        // A knockback can strand a guard below the sealed floor. Recover only onto a clear, loaded post.
        if (++stuckTicks >= 120 && onGround() && level().getBlockState(post.below()).isSolidRender(level(), post.below())
                && level().noCollision(this, getBoundingBox().move(home.subtract(position())))
                && level().getEntities(this, getBoundingBox().move(home.subtract(position()))).isEmpty()) {
            getNavigation().stop();
            learning.arrive(false);
            teleportTo(home.x, home.y, home.z);
            resetReturn();
        } else if (distance < 2.25 && Math.abs(home.y - getY()) < .5) {
            getNavigation().stop();
            getMoveControl().setWantedPosition(home.x, home.y, home.z, .7);
        } else if (tickCount >= nextRoute && getNavigation().isDone()) {
            learning.arrive(false);
            // Back off only the failed path search. Never move the post or expand the patrol floor.
            nextRoute = tickCount + 15 + (int) Math.max(0, learning.routeCost(blockPosition(), post));
            learning.depart(post);
            if (!getNavigation().moveTo(home.x, home.y, home.z, 1)) learning.arrive(false);
        }
    }

    private void resetReturn() {
        stuckTicks = nextRoute = 0;
        bestDistance = Double.MAX_VALUE;
    }

    @Override public void addAdditionalSaveData(CompoundTag data) {
        super.addAdditionalSaveData(data);
        data.putInt("ExchangeDefence", rating);
        if (post != null) data.putLong("GuardPost", post.asLong());
    }

    @Override public void readAdditionalSaveData(CompoundTag data) {
        super.readAdditionalSaveData(data);
        rating = data.getInt("ExchangeDefence");
        if (data.contains("GuardPost")) post = BlockPos.of(data.getLong("GuardPost"));
    }
}
