package cn.minerealms.ImmersiveAstra.frontier.banking;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.core.registries.BuiltInRegistries;

public final class InterstellarBanker extends AbstractVillager implements ResidentBehavior.Resident {
    record Rate(String currency, int emeraldPrice, int unitsSold, int unitsBought, int emeraldPayout) {}
    private static final Rate[] RATES = {
            new Rate("mars_city_mark", 2, 1, 2, 1),
            new Rate("proxima_seed_knot", 2, 1, 1, 1),
            new Rate("venus_exchange_voucher", 4, 1, 1, 2),
            new Rate("mercury_prism_grit", 1, 4, 8, 1)
    };
    private final ResidentBehavior resident;
    private long marketDay = -1;

    InterstellarBanker(EntityType<? extends InterstellarBanker> type, Level level) {
        super(type, level);
        var community = switch (level.dimension().location().getPath()) {
            case "venus" -> ResidentBehavior.Community.VENUS;
            case "mercury" -> ResidentBehavior.Community.MERCURY;
            case "proxima_centauri_b" -> ResidentBehavior.Community.PROXIMA;
            case "luna" -> ResidentBehavior.Community.LUNAR;
            default -> ResidentBehavior.Community.MARTIAN;
        };
        resident = new ResidentBehavior(this, community, ResidentBehavior.Role.CIVILIAN);
        resident.install(goalSelector, 3);
        setPersistenceRequired();
    }

    @Override public ResidentBehavior residentBehavior() { return resident; }
    @Override public ResidentBehavior.Species leadershipSpecies() { return null; }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.MOVEMENT_SPEED, .23)
                .add(Attributes.FOLLOW_RANGE, 14).add(Attributes.ATTACK_DAMAGE, 2);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeSecurity.install(this, goalSelector);
        goalSelector.addGoal(2, new TradeWithPlayerGoal(this));
        goalSelector.addGoal(3, new MoveTowardsRestrictionGoal(this, .9));
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, .55));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 7));
    }

    @Override public void aiStep() {
        updateSwingTime();
        if (!level().isClientSide && !hasRestriction()) restrictTo(blockPosition(), 5);
        super.aiStep();
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !isAlive() || isSleeping() || isTrading() || player.isSpectator() || getTarget() != null)
            return InteractionResult.PASS;
        if (!level().isClientSide) {
            refreshOffers(level().getGameTime()/24000);
            setTradingPlayer(player);
            openTradingScreen(player, getDisplayName(), 1);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override protected void updateTrades() {
        for (var rate : RATES) {
            var id = Banking.id(rate.currency());
            if (!BuiltInRegistries.ITEM.containsKey(id)) continue;
            var currency = BuiltInRegistries.ITEM.get(id);
            getOffers().add(new MerchantOffer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD, rate.emeraldPrice()),
                    new ItemStack(currency, rate.unitsSold()), 32, 0, 0));
            getOffers().add(new MerchantOffer(new net.minecraft.world.item.trading.ItemCost(currency, rate.unitsBought()),
                    new ItemStack(Items.EMERALD, rate.emeraldPayout()), 32, 0, 0));
        }
    }

    void refreshOffers(long day) {
        if (day<=marketDay || isTrading() || level().isClientSide) return;
        var offers=getOffers();
        // Actual uses already persist with each direction of exchange. Present yesterday's
        // busiest side first, without changing terms, limits or indices in a live session.
        if (day==marketDay+1)
            offers.sort(java.util.Comparator.comparingInt(MerchantOffer::getUses).reversed());
        offers.forEach(MerchantOffer::resetUses);
        marketDay=day;
    }

    @Override protected void rewardTradeXp(MerchantOffer offer) {
        if (!(level() instanceof ServerLevel) || !isTrading() || offer.getUses()<=0 || !getOffers().contains(offer)) return;
        var social=ResidentBehavior.expressionOwner(this);
        if (social!=null) social.life.exchangeAtPost(!cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeSecurity.staff(this));
    }
    @Override public boolean showProgressBar() { return false; }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob parent) { return null; }

    @Override public void addAdditionalSaveData(CompoundTag data) {
        super.addAdditionalSaveData(data);
        if (hasRestriction()) data.putLong("BankPost", getRestrictCenter().asLong());
        data.putLong("MarketDay", marketDay);
    }

    @Override public void readAdditionalSaveData(CompoundTag data) {
        super.readAdditionalSaveData(data);
        if (data.contains("BankPost", Tag.TAG_LONG)) restrictTo(BlockPos.of(data.getLong("BankPost")), 5);
        marketDay = data.getLong("MarketDay");
    }
}
