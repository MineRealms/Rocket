package cn.minerealms.ImmersiveAstra.frontier.mars;

import static cn.minerealms.ImmersiveAstra.frontier.mars.MarsFrontier.*;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.frontier.biology.BioResources;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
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
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;

final class GuildTrader extends AbstractVillager implements ResidentBehavior.Resident {
    private final ResidentBehavior resident = new ResidentBehavior(this, ResidentBehavior.Community.MARTIAN, ResidentBehavior.Role.CIVILIAN);
    private static final ResourceLocation MARS = ResourceLocation.parse("gcyr:mars");
    private long marketDay = -1;
    private final WaterContract water = new WaterContract();

    GuildTrader(EntityType<? extends GuildTrader> type, Level level) {
        super(type, level);
        resident.install(goalSelector, 3);
    }

    @Override public ResidentBehavior residentBehavior() { return resident; }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 28).add(Attributes.MOVEMENT_SPEED, .27)
                .add(Attributes.FOLLOW_RANGE, 16).add(Attributes.ATTACK_DAMAGE, 2);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new TradeWithPlayerGoal(this));
        goalSelector.addGoal(3, new MoveTowardsRestrictionGoal(this, .95));
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, .6));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 7));
    }

    @Override public void aiStep() {
        if (!level().isClientSide) {
            if (!hasRestriction()) restrictTo(blockPosition(), 5);
            if (isTrading() && GuildRecord.embargo(getTradingPlayer())) setTradingPlayer(null);
        }
        super.aiStep();
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getEntity() instanceof Player player) GuildRecord.alarm(player);
        return hurt;
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player.isSpectator() || !isAlive() || isSleeping() || getTarget() != null || isTrading() || hand != InteractionHand.MAIN_HAND)
            return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (GuildRecord.embargo(player)) {
            player.displayClientMessage(message("closed"), true);
            return InteractionResult.CONSUME;
        }
        if (getType() == BRINE.get() && player.isShiftKeyDown()
                && level().dimension().location().equals(MARS)) {
            water.serve(player);
            return InteractionResult.CONSUME;
        }
        if (guild() == 3 && getOffers().stream().noneMatch(offer -> offer.getResult().is(BioResources.CLONER_ITEM.get())))
            offerCloner();
        long today = level().getGameTime() / 24000L;
        if (today > marketDay) {
            getOffers().forEach(MerchantOffer::resetUses);
            marketDay = today;
        }
        setTradingPlayer(player);
        openTradingScreen(player, getDisplayName(), 1);
        return InteractionResult.CONSUME;
    }

    int guild() {
        for (int i = 0; i < GUILDS.size(); i++) if (getType() == GUILDS.get(i).get()) return i;
        throw new IllegalStateException("Unregistered Redvault trader");
    }

    private void exchange(ItemLike in, int price, ItemLike out, int count) {
        exchange(in, price, Items.AIR, 0, out, count);
    }

    private void exchange(ItemLike in, int price, ItemLike second, int extra, ItemLike out, int count) {
        getOffers().add(new MerchantOffer(new ItemCost(in, price), extra <= 0 ? java.util.Optional.empty() : java.util.Optional.of(new ItemCost(second, extra)),
                new ItemStack(out, count), 12, 0, 0f));
    }

    @Override protected void updateTrades() {
        var mark = MARK.get();
        switch (guild()) {
            case 0 -> {
                var fruit = BuiltInRegistries.ITEM.get(id("martian_lantern_fruit"));
                var seeds = BuiltInRegistries.ITEM.get(id("martian_lantern_seeds"));
                exchange(fruit, 6, FRUIT_CASE.get(), 1);
                exchange(Items.CARROT, 8, mark, 1);
                exchange(mark, 1, seeds, 2);
                exchange(mark, 2, LINEN.get(), 8);
            }
            case 1 -> {
                exchange(FRUIT_CASE.get(), 1, Items.SNOWBALL, 4, PRESERVES.get(), 1);
                exchange(Items.ICE, 1, mark, 1);
                exchange(mark, 1, Items.SNOWBALL, 4);
                exchange(mark, 2, SALT.get(), 8);
                exchange(mark, 2, CHANNEL.get(), 4);
            }
            case 2 -> {
                exchange(PRESERVES.get(), 1, Items.CLAY_BALL, 3, AMPHORA.get(), 1);
                exchange(Items.BRICK, 8, mark, 1);
                exchange(mark, 1, Items.CLAY_BALL, 3);
                exchange(mark, 2, PILLAR.get(), 8);
                exchange(mark, 2, KILN.get(), 2);
            }
            case 3 -> {
                exchange(AMPHORA.get(), 1, mark, 8);
                exchange(mark, 2, BuiltInRegistries.ITEM.get(id("martian_stew")), 1);
                exchange(mark, 2, LAMP.get(), 4);
                exchange(mark, 2, FRIEZE.get(), 8);
                exchange(mark, 1, FLOOR.get(), 12);
                exchange(mark, 3, BOARD.get(), 1);
                offerCloner();
            }
        }
    }

    private void offerCloner() {
        exchange(MARK.get(), 16, BioResources.CLONER_ITEM.get(), 1);
    }

    @Override protected void rewardTradeXp(MerchantOffer offer) {
        var player = getTradingPlayer();
        if (player != null && !level().isClientSide && !GuildRecord.embargo(player)) GuildRecord.stamp(player, guild());
    }

    @Override public boolean showProgressBar() { return false; }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) { return null; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (hasRestriction()) tag.putLong("Stall", getRestrictCenter().asLong());
        tag.putLong("MarketDay", marketDay);
        if (getType() == BRINE.get()) water.save(tag);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Stall")) restrictTo(BlockPos.of(tag.getLong("Stall")), 5);
        if (tag.contains("MarketDay")) marketDay = tag.getLong("MarketDay");
        if (getType() == BRINE.get()) water.load(tag);
    }
}
