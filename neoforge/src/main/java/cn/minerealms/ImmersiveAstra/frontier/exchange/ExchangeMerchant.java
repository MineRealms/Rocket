package cn.minerealms.ImmersiveAstra.frontier.exchange;

import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.trading.ItemCost;
import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class ExchangeMerchant extends PathfinderMob implements Merchant {
    static final int CYCLE = 6000;
    private final CompoundTag demand = new CompoundTag();

    // Explicit catalogue only. Optional integrations never enumerate a whole mod or ore tag.
    private record Lot(String id, int amount, int price) {}
    private static final List<Lot> STOCK = List.of(
            new Lot("minecraft:iron_ingot", 4, 2), new Lot("minecraft:copper_ingot", 8, 1),
            new Lot("minecraft:redstone", 12, 2), new Lot("minecraft:lapis_lazuli", 6, 2),
            new Lot("minecraft:quartz", 8, 2), new Lot("minecraft:gold_ingot", 3, 4),
            new Lot("minecraft:amethyst_shard", 6, 3), new Lot("minecraft:glowstone_dust", 6, 2),
            new Lot("minecraft:slime_ball", 3, 3), new Lot("minecraft:blaze_powder", 3, 4),
            new Lot("minecraft:ender_pearl", 1, 5), new Lot("minecraft:diamond", 1, 9),
            new Lot("minecraft:ghast_tear", 1, 8), new Lot("minecraft:nautilus_shell", 1, 7),
            new Lot("immersiveastra:magic_sulfur", 1, 6), new Lot("thaumcraft:fire_shard", 2, 4),
            new Lot("thaumcraft:order_shard", 2, 4), new Lot("thaumcraft:salis_mundus", 1, 6),
            new Lot("botania:manasteel_ingot", 1, 5));
    private static final List<Lot> ORES = List.of(
            new Lot("minecraft:coal_ore", 6, 1), new Lot("minecraft:copper_ore", 5, 2),
            new Lot("minecraft:iron_ore", 4, 3), new Lot("minecraft:deepslate_iron_ore", 4, 3),
            new Lot("minecraft:gold_ore", 3, 5), new Lot("minecraft:redstone_ore", 3, 3),
            new Lot("minecraft:lapis_ore", 2, 4), new Lot("minecraft:diamond_ore", 1, 12),
            new Lot("minecraft:nether_quartz_ore", 5, 3), new Lot("minecraft:nether_gold_ore", 6, 3),
            new Lot("gtceu:nickel_ore", 3, 5), new Lot("gtceu:tin_ore", 4, 3),
            new Lot("gtceu:silver_ore", 3, 5));

    private Player customer;
    private MerchantOffers offers;
    private long refreshAt;

    ExchangeMerchant(EntityType<? extends ExchangeMerchant> type, Level level) {
        super(type, level);
        if (!broker()) setPersistenceRequired();
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 26).add(Attributes.MOVEMENT_SPEED, .27)
                .add(Attributes.FOLLOW_RANGE, 40).add(Attributes.ATTACK_DAMAGE, 5);
    }

    boolean broker() { return getType() == Exchange.BROKER.get(); }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        if (!broker()) ExchangeSecurity.install(this, goalSelector);
        else goalSelector.addGoal(1, new PanicGoal(this, 1.3));
        goalSelector.addGoal(3, new MoveTowardsRestrictionGoal(this, .9));
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, .55) {
            @Override public boolean canUse() { return customer == null && super.canUse(); }
        });
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 7));
    }

    @Override public void aiStep() {
        updateSwingTime();
        if (!level().isClientSide) {
            if (!hasRestriction()) restrictTo(blockPosition(), broker() ? 8 : 3);
            if (customer != null && (!customer.isAlive() || distanceToSqr(customer) > 36 || getTarget() != null
                    || level().getGameTime() >= refreshAt || !broker() && ExchangeLaw.wanted(customer))) {
                customer.closeContainer();
                customer = null;
            }
            if (customer != null) {
                getNavigation().stop();
                getLookControl().setLookAt(customer, 30, 30);
            }
        }
        super.aiStep();
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !isAlive() || player.isSpectator() || getTarget() != null)
            return InteractionResult.PASS;
        if (player instanceof ServerPlayer server) {
            if (!broker() && ExchangeLaw.wanted(player)) return InteractionResult.FAIL;
            var held = player.getItemInHand(hand);
            if (broker() && cleanse(held)) {
                player.getInventory().setChanged();
                ExchangeTerminal.message(player, "clean");
                return InteractionResult.CONSUME;
            }
            if (customer != null) return InteractionResult.FAIL;
            getOffers();
            setTradingPlayer(player);
            if (broker()) ExchangeLaw.allowBroker(server, this);
            openTradingScreen(player, getDisplayName(), 1);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    static boolean cursed(ItemStack stack) {
        return stack.getTagEnchantments().keySet().stream().anyMatch(e -> e.is(Enchantments.VANISHING_CURSE));
    }

    static boolean cleanse(ItemStack stack) {
        if (!stack.is(Items.EMERALD) || !cursed(stack)) return false;
        EnchantmentHelper.updateEnchantments(stack, enchants -> enchants.removeIf(e -> e.is(Enchantments.VANISHING_CURSE)));
        return true;
    }

    @Override public MerchantOffers getOffers() {
        if (offers == null || customer == null && level().getGameTime() >= refreshAt) {
            offers = new MerchantOffers();
            refreshAt = level().getGameTime() + CYCLE;
            var pool = new ArrayList<>(broker() ? ORES : STOCK);
            while (offers.size() < (broker() ? 5 : 8) && !pool.isEmpty()) {
                int pick = random.nextInt(pool.size());
                // One extra draw for ONE slot only. No change to the whitelist, prices or refresh interval.
                if (offers.isEmpty()) {
                    int alternate = random.nextInt(pool.size());
                    if (demand.getInt(pool.get(alternate).id) > demand.getInt(pool.get(pick).id)) pick = alternate;
                }
                var lot = pool.remove(pick);
                var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(lot.id));
                if (item == null || item == Items.AIR) continue;
                var cost = new ItemCost(Items.EMERALD, lot.price);
                offers.add(new MerchantOffer(cost, new ItemStack(item, lot.amount), 12, 0, 0));
            }
        }
        return offers;
    }

    @Override public void addAdditionalSaveData(CompoundTag data) {
        super.addAdditionalSaveData(data);
        if (!demand.isEmpty()) data.put("ExchangeDemand", demand.copy());
        if (hasRestriction()) data.putLong("ExchangePost", getRestrictCenter().asLong());
        if (offers != null) {
            data.put("ExchangeOffers", MerchantOffers.CODEC.encodeStart(registryAccess().createSerializationContext(NbtOps.INSTANCE), offers).getOrThrow());
            data.putLong("RefreshAt", refreshAt);
        }
    }

    @Override public void readAdditionalSaveData(CompoundTag data) {
        super.readAdditionalSaveData(data);
        demand.merge(data.getCompound("ExchangeDemand"));
        if (data.contains("ExchangePost")) restrictTo(BlockPos.of(data.getLong("ExchangePost")), broker() ? 8 : 3);
        if (data.contains("ExchangeOffers")) {
            offers = MerchantOffers.CODEC.parse(registryAccess().createSerializationContext(NbtOps.INSTANCE),
                    data.get("ExchangeOffers")).result().orElse(null);
            refreshAt = data.getLong("RefreshAt");
        }
    }

    @Override public void setTradingPlayer(Player player) { customer = player; }
    @Override public Player getTradingPlayer() { return customer; }
    @Override public void overrideOffers(MerchantOffers value) { offers = value; }
    @Override public void notifyTrade(MerchantOffer offer) {
        offer.increaseUses();
        if (!level().isClientSide) {
            var id = BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()).toString();
            demand.putInt(id, Math.min(64, demand.getInt(id) + 1));
        }
    }
    @Override public void notifyTradeUpdated(ItemStack stack) {}
    @Override public int getVillagerXp() { return 0; }
    @Override public void overrideXp(int xp) {}
    @Override public boolean showProgressBar() { return false; }
    @Override public SoundEvent getNotifyTradeSound() { return SoundEvents.VILLAGER_YES; }
    @Override public boolean isClientSide() { return level().isClientSide; }

    // Ceres has an empty vanilla spawn table. Sample loaded surface columns near actual visitors only.
    @SubscribeEvent public static void visit(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.isSpectator() || !player.isAlive() || (player.tickCount + player.getId()) % 400 != 0) return;
        var level = player.serverLevel();
        if (!level.dimension().location().equals(Exchange.CERES) || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                || !level.random.nextBoolean() || !level.getEntities(Exchange.BROKER.get(),
                player.getBoundingBox().inflate(72), ExchangeMerchant::isAlive).isEmpty()) return;
        placeBroker(level, player.blockPosition());
    }

    static boolean placeBroker(ServerLevel level, BlockPos center) {
        if (!level.dimension().location().equals(Exchange.CERES)) return false;
        for (int i = 0; i < 12; i++) {
            var column = center.offset(level.random.nextInt(81) - 40, 0, level.random.nextInt(81) - 40);
            if (column.closerThan(center, 18) || !level.hasChunkAt(column)) continue;
            var pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (!pos.closerThan(center, 48) || !level.getBlockState(pos.below()).isSolidRender(level, pos.below())
                    || !level.noCollision(new AABB(pos).expandTowards(0, 1, 0).inflate(.65, 0, .65))
                    || !level.getFluidState(pos).isEmpty()) continue;
            var mob = Exchange.BROKER.get().create(level);
            if (mob == null) return false;
            mob.moveTo(pos, level.random.nextFloat() * 360, 0);
            return level.addFreshEntity(mob);
        }
        return false;
    }
}
