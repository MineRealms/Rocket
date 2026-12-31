package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;

final class CanopyKeeper extends AbstractVillager implements ResidentBehavior.Resident {
    private final ResidentBehavior resident = new ResidentBehavior(this, ResidentBehavior.Community.PROXIMA, ResidentBehavior.Role.CIVILIAN);

    CanopyKeeper(EntityType<? extends CanopyKeeper> type, Level level) {
        super(type, level);
        resident.install(goalSelector, 3);
    }

    @Override public ResidentBehavior residentBehavior() { return resident; }

    @Override public boolean isAlliedTo(Entity other) {
        return super.isAlliedTo(other) || other instanceof ProximaColonist colonist && colonist.ant();
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 26).add(Attributes.MOVEMENT_SPEED, .26)
                .add(Attributes.FOLLOW_RANGE, 16).add(Attributes.ATTACK_DAMAGE, 2);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new TradeWithPlayerGoal(this));
        goalSelector.addGoal(3, new MoveTowardsRestrictionGoal(this, .95));
        goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 6));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, .65));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    @Override public void aiStep() {
        updateSwingTime();
        if (!level().isClientSide && !hasRestriction()) restrictTo(blockPosition(), 8);
        super.aiStep();
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!isAlive() || isSleeping() || getTarget() != null || isTrading() || player.isSpectator() || hand != InteractionHand.MAIN_HAND)
            return super.mobInteract(player, hand);
        if (!level().isClientSide) {
            setTradingPlayer(player);
            openTradingScreen(player, getDisplayName(), 1);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override protected void updateTrades() {
        var berry = ProximaFrontier.BERRY.get();
        var cap = ProximaFrontier.CAP.get();
        var knot = ProximaFrontier.TOKEN.get();
        if (getType() == ProximaFrontier.GROWER.get()) {
            trade(berry, 6, knot, 1);
            trade(cap, 3, ProximaFrontier.RIB.get(), 6);
            trade(knot, 2, ProximaFrontier.LAMP.get(), 2);
        } else {
            trade(cap, 5, knot, 1);
            trade(berry, 3, ProximaFrontier.TILE.get(), 6);
            getOffers().add(new MerchantOffer(new ItemCost(knot), java.util.Optional.of(new ItemCost(cap, 2)),
                    new ItemStack(ProximaFrontier.CAKE.get(), 2), Integer.MAX_VALUE, 0, 0));
        }
    }

    private void trade(ItemLike payment, int cost, ItemLike result, int count) {
        getOffers().add(new MerchantOffer(new ItemCost(payment, cost), new ItemStack(result, count), Integer.MAX_VALUE, 0, 0));
    }

    @Override protected void rewardTradeXp(MerchantOffer offer) {}
    @Override public boolean showProgressBar() { return false; }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) { return null; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hasRestriction()) tag.putLong("CanopyHome", getRestrictCenter().asLong());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("CanopyHome", Tag.TAG_LONG)) restrictTo(BlockPos.of(tag.getLong("CanopyHome")), 8);
    }
}
