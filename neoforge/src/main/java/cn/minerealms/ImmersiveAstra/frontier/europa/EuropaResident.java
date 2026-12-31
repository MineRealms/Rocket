package cn.minerealms.ImmersiveAstra.frontier.europa;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.TradeWithPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.level.Level;

final class EuropaResident extends AbstractVillager implements ResidentBehavior.Resident {
    private final boolean leader;
    private final ResidentBehavior resident = new ResidentBehavior(this, ResidentBehavior.Community.EUROPA,
            ResidentBehavior.Role.CIVILIAN);
    private long restocked = Long.MIN_VALUE;

    EuropaResident(EntityType<? extends EuropaResident> type, Level level, boolean leader) {
        super(type, level);
        this.leader = leader;
        resident.install(goalSelector, 4);
        setCanPickUpLoot(true);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new TradeWithPlayerGoal(this));
        goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, .85));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, .6) {
            @Override public boolean canUse() { return !isSleeping() && super.canUse(); }
        });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 7));
    }

    static AttributeSupplier.Builder attributes(boolean leader) {
        return createMobAttributes().add(Attributes.MAX_HEALTH, leader ? 64 : 24)
                .add(Attributes.MOVEMENT_SPEED, .24).add(Attributes.FOLLOW_RANGE, 20)
                .add(Attributes.ATTACK_DAMAGE, leader ? 7 : 3).add(Attributes.ARMOR, leader ? 8 : 2);
    }

    @Override public ResidentBehavior residentBehavior() { return resident; }

    @Override public void aiStep() {
        updateSwingTime();
        super.aiStep();
    }
    @Override public int territoryLeaderPriority() { return leader ? 1 : 0; }
    @Override public ResidentBehavior.Species leadershipSpecies() { return leader ? ResidentBehavior.Species.EUROPA_MEDUSAN : null; }
    @Override public boolean standsGround() { return leader; }
    @Override public boolean isAlliedTo(Entity other) { return other instanceof EuropaResident || super.isAlliedTo(other); }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean showProgressBar() { return false; }
    @Nullable @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) { return null; }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!hasRestriction()) restrictTo(blockPosition(), 18);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || isSleeping() || isTrading() || getTarget() != null)
            return InteractionResult.PASS;
        if (!level().isClientSide) {
            long day = level().getGameTime() / 24000;
            if (restocked != day) {
                restocked = day;
                getOffers().forEach(MerchantOffer::resetUses);
            }
            setTradingPlayer(player);
            openTradingScreen(player, getDisplayName(), 1);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override protected void updateTrades() {
        getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 12), new ItemStack(Items.LODESTONE), 6, 0, 0f));
        getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 4), new ItemStack(Europa.PEARL.get(), 2), 12, 0, 0f));
        getOffers().add(new MerchantOffer(new ItemCost(Europa.PEARL.get(), 3), new ItemStack(Europa.GLASS_ITEM.get(), 8), 12, 0, 0f));
    }

    @Override protected void rewardTradeXp(MerchantOffer offer) {}

    @Override protected void dropCustomDeathLoot(ServerLevel server, DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(server, source, recentlyHit);
        if (leader) spawnAtLocation(Europa.BARRIER.get());
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hasRestriction()) tag.putLong("EuropaPost", getRestrictCenter().asLong());
        tag.putLong("EuropaMarketDay", restocked);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("EuropaPost")) restrictTo(BlockPos.of(tag.getLong("EuropaPost")), 18);
        if (tag.contains("EuropaMarketDay")) restocked = tag.getLong("EuropaMarketDay");
    }
}
