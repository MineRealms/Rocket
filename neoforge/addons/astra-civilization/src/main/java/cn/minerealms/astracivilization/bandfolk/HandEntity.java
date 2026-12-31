package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcFuse;
import cn.minerealms.astracivilization.storage.NpcLifeMap;
import java.util.Locale;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.neoforge.common.Tags;
import cn.minerealms.astracivilization.bandfolk.BandData.*;

public final class HandEntity extends Villager implements HandTrades.Host {
    private static final EntityDataAccessor<Integer> JOB = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> NAME = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HIRED = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> VILLAGE_LORD = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.BOOLEAN);
    private static final net.minecraft.resources.ResourceLocation CREW_ATTRIBUTE = net.minecraft.resources.ResourceLocation.parse("bandfolk:crew_attribute");
    private TradeTheme theme = TradeTheme.FIELD;
    private UUID commander;
    private int loyalty, hunger;
    private boolean restoreMembership = true;
    private boolean savingVillagerOffers;
    private boolean wasHired, surveyedHome;
    private Long homeVillage;
    private LivingEntity villageTarget;
    private boolean villageRetreat;
    private PathNavigation landNavigation;
    private MoveControl landMoveControl;
    private WaterBoundPathNavigation waterNavigation;
    private float landWaterMalus;
    private SmoothSwimmingMoveControl waterMoveControl;
    final HandJobs jobs = new HandJobs();
    final HandTrades trades = new HandTrades(this);
    final SimpleContainer provisions = new SimpleContainer(4);
    final SimpleContainer valuables = new SimpleContainer(4);
    final HandBrain brain = new HandBrain(this);
    final HandRecovery recovery = new HandRecovery(this);
    private final VillageFarming farming = new VillageFarming(this);
    final NpcFuse fuse = new NpcFuse(this);

    public HandEntity(EntityType<? extends Villager> type, Level level) {
        super(type, level);
        lookControl = new LookControl(this) {
            // Levelling the head every tick would cancel the pitch the swimming move control steers with.
            @Override public void tick() { if (!swimFollowing()) super.tick(); }
        };
    }
    public HandTrades handTrades() { return trades; }
    public Profession profession() { return Profession.values()[entityData.get(JOB)]; }
    public TradeTheme theme() { return theme; }
    public UUID commander() { return commander; }
    public int loyalty() { return loyalty; }
    public int hunger() { return hunger; }
    public void setHunger(int value) { hunger = Mth.clamp(value, 0, 100); }
    public void setTheme(TradeTheme value) { theme = value; }
    public boolean walkTo(BlockPos pos, double speed) { return brain.walk(pos, speed); }
    boolean wasHired() { return wasHired; }
    Long homeVillage() { return homeVillage; }
    void setHomeVillage(long key) { homeVillage = key; }
    void identifyVillage() {
        if (surveyedHome) return;
        if (level() instanceof ServerLevel server && !server.hasChunkAt(blockPosition())) return;
        VillageRules.assignHome(this);
        surveyedHome = true;
    }
    boolean isVillageLord() { return entityData.get(VILLAGE_LORD); }
    void setVillageLord(boolean lord) { entityData.set(VILLAGE_LORD, lord); setCustomNameVisible(lord); }

    @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder); builder.define(JOB, 0); builder.define(NAME, 0);
        builder.define(HIRED, false);
        builder.define(VILLAGE_LORD, false);
    }

    Component crewName() {
        var customName = getCustomName();
        return customName != null ? customName : Component.translatable("hand.bandfolk.name." + entityData.get(NAME));
    }

    @Override protected Component getTypeName() {
        if (isVillageLord()) return Component.translatable("village.bandfolk.lord");
        if (entityData.get(HIRED)) return crewName();
        var role = profession();
        var title = isBaby() ? super.getTypeName() : Component.translatable(role == Profession.WARDEN
                ? "village.bandfolk.warden" : "profession.bandfolk." + role.name().toLowerCase(Locale.ROOT));
        return Component.translatable("hand.bandfolk.villager", title);
    }

    public void setProfession(Profession value) {
        entityData.set(JOB, value.ordinal());
        if (entityData.get(HIRED)) applyCrewStats(value);
    }

    void matchVillageWorkstation() {
        if (isVillageLord()) return;
        var trade = getVillagerData().getProfession();
        if (trade == VillagerProfession.FARMER) setProfession(Profession.FARMHAND);
        else if (profession() == Profession.FARMHAND && trade != VillagerProfession.NONE
                && trade != VillagerProfession.NITWIT) setProfession(Profession.TRADER);
    }

    private void applyCrewStats(@Nullable Profession role) {
        boolean warden = role == Profession.WARDEN;
        updateCrewAttribute(Attributes.MAX_HEALTH, role == null ? 0 : warden ? 16 : 4, AttributeModifier.Operation.ADD_VALUE);
        updateCrewAttribute(Attributes.MOVEMENT_SPEED, role == null ? 0 : role == Profession.HAULER ? -0.40 : -0.44,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        updateCrewAttribute(Attributes.ATTACK_DAMAGE, warden ? 3 : 0, AttributeModifier.Operation.ADD_VALUE);
        if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
    }

    private void updateCrewAttribute(net.minecraft.core.Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
        var instance = getAttribute(attribute);
        instance.removeModifier(CREW_ATTRIBUTE);
        if (amount != 0) instance.addTransientModifier(new AttributeModifier(CREW_ATTRIBUTE, amount, operation));
    }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
            MobSpawnType reason, @Nullable SpawnGroupData group) {
        group = super.finalizeSpawn(level, difficulty, reason, group);
        setProfession(Profession.values()[random.nextInt(Profession.values().length)]);
        setTheme(TradeTheme.values()[random.nextInt(TradeTheme.values().length)]);
        entityData.set(NAME, random.nextInt(24));
        return group;
    }

    @Override protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(0, new FloatGoal(this) {
            @Override public boolean canUse() { return commander != null && !swimFollowing() && super.canUse(); }
        });
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8) {
            @Override public boolean canUse() { return commander != null && super.canUse(); }
            @Override public boolean canContinueToUse() { return commander != null && super.canContinueToUse(); }
        });
    }

    @Override public void aiStep() {
        updateSwingTime();
        super.aiStep();
    }

    boolean swimFollowing() { return waterNavigation != null && navigation == waterNavigation; }

    void swimFollowing(boolean enabled) {
        if (enabled == swimFollowing()) return;
        navigation.stop();
        if (enabled && waterNavigation == null) {
            landNavigation = navigation;
            landMoveControl = moveControl;
            waterNavigation = new WaterBoundPathNavigation(this, level());
            waterMoveControl = new SmoothSwimmingMoveControl(this, 65, 12, .3f, .1f, false);
        }
        navigation = enabled ? waterNavigation : landNavigation;
        moveControl = enabled ? waterMoveControl : landMoveControl;
        var water = net.minecraft.world.level.pathfinder.PathType.WATER;
        if (enabled) landWaterMalus = getPathfindingMalus(water);
        setPathfindingMalus(water, enabled ? 0 : landWaterMalus);
        setSwimming(enabled);
    }

    @Override public void travel(net.minecraft.world.phys.Vec3 input) {
        if (isEffectiveAi() && swimFollowing() && isInWater()) {
            // SmoothSwimmingMoveControl has already scaled the input by movement
            // speed. Keep a fixed stroke strength for slower hired villagers.
            moveRelative(.12f, input);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(.85));
        } else super.travel(input);
    }

    @Override protected void customServerAiStep() {
        if ((tickCount + getId()) % 20 == 0) NpcLifeMap.tick(this);
        else if ((tickCount&1)==0) NpcLifeMap.moving(this);
        if (NpcLifeMap.visitDue(this,120) && (commander!=null || homeVillage!=null)
                && !isTrading() && !isSleeping() && getTarget()==null) {
            var peers=level().getEntitiesOfClass(HandEntity.class,getBoundingBox().inflate(3),
                    p->p!=this && !p.isTrading() && !p.isNoAi() && (commander!=null
                            ? commander.equals(p.commander()) : p.commander()==null && homeVillage.equals(p.homeVillage())));
            if (peers.size()>1 && getPersistentData().contains("AstraErrands"))
                peers.sort(java.util.Comparator.comparingDouble(p->-NpcLifeMap.partner(this,p.getUUID())));
            for (var peer:peers) if (NpcLifeMap.consult(this,peer)) break;
        }
        var level = (ServerLevel)level();
        if (restoreMembership) {
            var band = BandData.get(level).forHand(getUUID());
            syncBand(band, band == null ? null : band.hands.get(getUUID()));
            restoreMembership = false;
        }
        if (commander == null || !isInWater()) swimFollowing(false);
        recovery.tickRest();
        if (fuse.live()) {
            if (!fuse.evading()) {
                brain.stopScavenging();
                if (commander != null) jobs.interrupt(this);
                else jobs.stopStoring(this);
                recovery.stopSeeking();
                getBrain().stopAll(level, this);
                getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            }
            farming.pause();
            fuse.flee(level);
            brain.usePathDoors();
            return;
        }
        if (fuse.evading()) fuse.stop();
        if (commander == null) {
            if (!surveyedHome) {
                identifyVillage();
            }
            boolean night = level().isNight();
            boolean canRunErrands = !night && brain.villageCanRunErrands();
            if (tickVillageDefense(night) || recovery.seek(level, null, !night && (canRunErrands || recovery.urgent()))) {
                farming.pause();
                brain.usePathDoors();
                return;
            }
            if (!night && getTradingPlayer() == null && !isSleeping()) {
                if (tickCount % 20 == 0) cn.minerealms.astracivilization.storage.NpcMeals.tick(this, getInventory(), -1, amount -> {});
                if (farming.tick(level)) { brain.usePathDoors(); return; }
                if (!canRunErrands) brain.stopScavenging();
                if ((canRunErrands && brain.scavenge()) || jobs.storeSupplies(level, this, null, canRunErrands)) {
                    brain.usePathDoors();
                    return;
                }
                brain.villageRoutine(level);
            }
            brain.stopScavenging();
            if (night && (homeVillage != null || wasHired)) brain.seekNightShelter();
            super.customServerAiStep();
            return;
        }
        if (tickCount % 20 == 0) {
            var data = BandData.get((ServerLevel)level());
            var band = data.owned(commander);
            var record = band == null ? null : band.hands.get(getUUID());
            if (record != null) {
                data.remember(this, record);
                if (!getName().getString().equals(record.name)) {
                    record.name = getName().getString();
                    data.setDirty();
                }
            }
        }
        brain.tick();
        if (tickCount % 20 == 0 && !isTrading()) cn.minerealms.astracivilization.storage.NpcMeals.tick(this, provisions, hunger,
                amount -> setHunger(hunger - amount));
        recovery.tickApproach();
        brain.usePathDoors();
        if (tickCount % 20 == 0 && profession() == Profession.TRADER) trades.tick();
    }

    private boolean tickVillageDefense(boolean night) {
        if (villageTarget != null && !canDefendAgainst(villageTarget, night)) {
            villageTarget = null;
            villageRetreat = false;
            brain.stopVillageDefense();
        }
        if (night && isSleeping()) return false;
        if (tickCount % 10 == 0) {
            LivingEntity suspect = brain.retainTarget();
            if (suspect != null && !canDefendAgainst(suspect, night)) suspect = null;
            if (suspect == null) suspect = VillageRules.enemy(this);
            LivingEntity attacker = getLastHurtByMob();
            if (suspect == null && (attacker instanceof Enemy || isHiredAggressor(attacker))
                    && attacker.isAlive() && attacker.level() == level()
                    && tickCount - getLastHurtByMobTimestamp() <= 160 && distanceToSqr(attacker) <= (night ? 64 : 256)
                    && brain.canAcquire(attacker))
                suspect = attacker;
            if (suspect == null) suspect = night ? brain.immediateThreat() : brain.nearbyMonster(false, null);
            boolean retreat = suspect != null && (night && !(suspect instanceof ServerPlayer)
                    || brain.shouldRetreat(suspect, suspect == villageTarget && villageRetreat));
            if (villageTarget != null && (suspect != villageTarget || retreat != villageRetreat)) brain.stopVillageDefense();
            if (suspect != null && villageTarget == null) {
                brain.stopScavenging();
                getBrain().stopAll((ServerLevel)level(), this);
                getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                if (isSleeping()) stopSleeping();
            }
            villageTarget = suspect;
            villageRetreat = retreat;
            brain.lockOn(suspect);
        }
        if (villageTarget == null) return false;
        brain.stopScavenging();
        jobs.stopStoring(this);
        recovery.stopSeeking();
        recovery.combatSupplies((ServerLevel) level(), null, !villageRetreat);
        if (villageRetreat) brain.flee(villageTarget);
        else brain.defendVillage(villageTarget);
        return true;
    }

    private boolean canDefendAgainst(LivingEntity target, boolean night) {
        if (!target.isAlive() || target.level() != level()) return false;
        if (target instanceof ServerPlayer player) return !isSleeping() && VillageRules.withinPursuit(this, player);
        if (target instanceof HandEntity && !isHiredAggressor(target)) return false;
        if (night) return villageRetreat && !isSleeping() && (target instanceof Enemy || isHiredAggressor(target))
                && distanceToSqr(target) <= 64;
        return distanceToSqr(target) <= 16 * 16;
    }

    private boolean isHiredAggressor(@Nullable LivingEntity attacker) {
        return attacker instanceof HandEntity other && other.commander() != null && attacker == getLastHurtByMob()
                && tickCount - getLastHurtByMobTimestamp() <= 160;
    }

    public void syncBand(@Nullable Band band, @Nullable Member member) {
        boolean leaving = commander != null && (band == null || member == null);
        boolean joining = commander == null && band != null && member != null;
        if (leaving || joining) {
            recovery.stopSeeking();
            jobs.stopStoring(this);
        }
        if (leaving || (member != null && member.profession != profession())) {
            trades.close();
            if (leaving) CrewOrders.release(this, false);
            jobs.returnCargo(this);
            brain.reset();
            if (leaving) dropGear();
        }
        if (band == null || member == null) {
            commander = null;
            loyalty = 0;
            entityData.set(HIRED, false);
            if (leaving) {
                hunger = 0;
                applyCrewStats(null);
                refreshBrain((ServerLevel)level());
            }
            return;
        }
        if (joining) {
            brain.stopScavenging();
            if (villageTarget != null) {
                villageTarget = null;
                villageRetreat = false;
                brain.stopVillageDefense();
            }
            var customer = super.getTradingPlayer();
            if (customer != null) customer.closeContainer();
            getBrain().stopAll((ServerLevel)level(), this);
            getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            getNavigation().stop();
            if (isSleeping()) stopSleeping();
            releasePoi(MemoryModuleType.HOME);
            getBrain().eraseMemory(MemoryModuleType.HOME);
        }
        commander = band.commander;
        if (joining && !level().isClientSide) member.joined(this);
        wasHired = true;
        loyalty = member.loyalty;
        if (!entityData.get(HIRED) || member.profession != profession()) {
            entityData.set(HIRED, true);
            setProfession(member.profession);
        }
        setTheme(member.theme);
        brain.updateOrder(band.effectiveOrder(getUUID()));
    }

    @Override public void remove(RemovalReason reason) {
        if (commander != null && level() instanceof ServerLevel level && reason == RemovalReason.UNLOADED_TO_CHUNK) {
            var data = BandData.get(level);
            var band = data.forHand(getUUID());
            var member = band == null ? null : band.hands.get(getUUID());
            if (member != null) data.remember(this, member);
        }
        super.remove(reason);
    }

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (stack.is(Bandfolk.LEDGER.get()) || stack.is(Items.NAME_TAG) || stack.getItem() instanceof SpawnEggItem) return InteractionResult.PASS;
        boolean hiring = !isBaby() && player.isShiftKeyDown() && stack.is(Items.EMERALD);
        if (hiring && commander == null && player instanceof ServerPlayer) identifyVillage();
        if (isVillageLord()) {
            if (player instanceof ServerPlayer server) {
                if (hiring) VillageRules.buyPermit(server, this);
                else server.displayClientMessage(Component.translatable("village.bandfolk.permit_price"), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!(player instanceof ServerPlayer serverPlayer))
            return hiring || entityData.get(HIRED) ? InteractionResult.SUCCESS : super.mobInteract(player, hand);
        var band = BandData.get(serverPlayer.serverLevel()).forHand(getUUID());
        syncBand(band, band == null ? null : band.hands.get(getUUID()));
        if (commander == null) {
            if (!hiring) return super.mobInteract(player, hand);
            BandService.hire(serverPlayer, this, hand);
            return InteractionResult.CONSUME;
        }
        if (hand == InteractionHand.MAIN_HAND && player.isShiftKeyDown()) {
            if (band.canManage(player.getUUID())) HandEquipmentMenu.open(serverPlayer, this);
            else player.displayClientMessage(Component.translatable("bandfolk.status.only_management"), true);
            return InteractionResult.CONSUME;
        }
        if (hand == InteractionHand.MAIN_HAND && band.canManage(player.getUUID()))
            BandService.toggleFollow(serverPlayer, this, band);
        else if (profession() == Profession.TRADER) trades.open(serverPlayer);
        return InteractionResult.CONSUME;
    }

    @Override public boolean wantsToPickUp(ItemStack stack) {
        if (isCombatGear(stack)) {
            if (isBaby()) return false;
            var equipped = getItemBySlot(getEquipmentSlotForItem(stack));
            if (canReplaceCurrentItem(stack, equipped) && (equipped.isEmpty() || valuables.canAddItem(equipped))) return true;
            return !brain.isWorkingHauler() && valuables.canAddItem(stack);
        }
        if (isCollectible(stack))
            return !brain.isWorkingHauler() && valuables.canAddItem(stack);
        return commander == null && super.wantsToPickUp(stack);
    }

    @Override protected void pickUpItem(ItemEntity item) {
        var stack = item.getItem();
        boolean gear = isCombatGear(stack);
        if (!isCollectible(stack)) {
            if (commander == null) super.pickUpItem(item);
            return;
        }
        if (!canGather(item)) return;
        var slot = getEquipmentSlotForItem(stack);
        var old = getItemBySlot(slot);
        if (!gear || !canReplaceCurrentItem(stack, old) || !old.isEmpty() && !valuables.canAddItem(old)) {
            int originalCount = stack.getCount();
            ItemStack remaining = valuables.addItem(stack);
            finishPickup(item, remaining, originalCount - remaining.getCount());
            return;
        }
        if (!old.isEmpty()) {
            ItemStack remaining = valuables.addItem(old);
            if (!remaining.isEmpty()) {
                setItemSlot(slot, remaining);
                return;
            }
        }
        var equipped = stack.split(1);
        equipFoundGear(equipped);
        finishPickup(item, stack, 1);
    }

    boolean canGather(ItemEntity item) {
        return item.isAlive() && !item.hasPickUpDelay() && wantsToPickUp(item.getItem()) && HandJobs.unreserved(item);
    }

    void equipFoundGear(ItemStack stack) {
        setItemSlotAndDropWhenKilled(getEquipmentSlotForItem(stack), stack);
    }

    void finishPickup(ItemEntity item, ItemStack remaining, int pickedUp) {
        if (pickedUp <= 0) return;
        onItemPickup(item);
        take(item, pickedUp);
        if (remaining.isEmpty()) item.discard();
        else item.setItem(remaining);
    }

    static boolean isValuable(ItemStack stack) {
        return stack.is(Tags.Items.GEMS) || stack.is(Items.EMERALD) || stack.is(Items.AMETHYST_SHARD)
                || stack.is(Items.GOLD_INGOT) || stack.is(Items.NETHERITE_INGOT)
                || stack.is(Items.NETHERITE_SCRAP) || stack.is(Items.ANCIENT_DEBRIS);
    }

    static boolean isCollectible(ItemStack stack) {
        return !stack.isEmpty() && (isValuable(stack) || isStorableGear(stack));
    }

    static boolean isStorableGear(ItemStack stack) {
        var item = stack.getItem();
        return isCombatGear(stack) || stack.is(Items.ENCHANTED_BOOK) || item instanceof TieredItem
                || item instanceof ShieldItem || item instanceof BowItem || item instanceof CrossbowItem || item instanceof ShearsItem;
    }

    static EquipmentSlot gearSlot(ItemStack stack) {
        var wearable = net.minecraft.world.item.Equipable.get(stack);
        return wearable == null ? EquipmentSlot.MAINHAND : wearable.getEquipmentSlot();
    }

    public static boolean isCombatGear(ItemStack stack) {
        return gearSlot(stack).isArmor() || stack.getItem() instanceof SwordItem
                || stack.getItem() instanceof AxeItem || stack.getItem() instanceof TridentItem;
    }

    private boolean crewTrading() { return commander != null && profession() == Profession.TRADER; }

    @Override public MerchantOffers getOffers() {
        return crewTrading() && !savingVillagerOffers ? HandTrades.Host.super.getOffers() : super.getOffers();
    }

    @Override public void setTradingPlayer(@Nullable Player player) {
        if (crewTrading()) HandTrades.Host.super.setTradingPlayer(player);
        else super.setTradingPlayer(player);
    }

    @Override @Nullable public Player getTradingPlayer() {
        return crewTrading() ? HandTrades.Host.super.getTradingPlayer() : super.getTradingPlayer();
    }

    @Override public void notifyTrade(MerchantOffer offer) {
        if (crewTrading()) HandTrades.Host.super.notifyTrade(offer);
        else super.notifyTrade(offer);
    }

    @Override public void notifyTradeUpdated(ItemStack stack) {
        if (!crewTrading()) super.notifyTradeUpdated(stack);
    }

    @Override public int getVillagerXp() { return crewTrading() ? 0 : super.getVillagerXp(); }
    @Override public boolean showProgressBar() { return !crewTrading() && super.showProgressBar(); }

    @Override public void setTarget(@Nullable LivingEntity target) {
        if (target == null || commander == null || brain.canEngage(target) || brain.isOrderedTarget(target)) super.setTarget(target);
    }

    private void dropGear() {
        for (var slot : EquipmentSlot.values()) {
            ItemStack gear = getItemBySlot(slot);
            if (!gear.isEmpty()) { setItemSlot(slot, ItemStack.EMPTY); spawnAtLocation(gear); }
        }
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        boolean hit = super.hurt(source, damage);
        if (!hit || level().isClientSide) return hit;
        if (commander == null) VillageRules.attacked(this, source);
        if (isAlive()) {
            recovery.damaged();
            if (commander != null && source.getEntity() instanceof LivingEntity attacker) brain.attacked(attacker);
        }
        return true;
    }

    @Override public void onReputationEventFrom(ReputationEventType event, Entity actor) {
        if (event == ReputationEventType.VILLAGER_HURT && actor instanceof Player && commander != null
                && level() instanceof ServerLevel level) {
            var crew = BandData.get(level).forHand(getUUID());
            if (crew != null) return;
        }
        super.onReputationEventFrom(event, actor);
    }

    @Override public void die(DamageSource source) {
        boolean notifyVillage = !level().isClientSide && !dead && isVillageLord();
        UUID crew = commander;
        boolean witnessed = !level().isClientSide && !dead && (crew!=null || homeVillage!=null);
        if (!level().isClientSide && !dead && level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBLOOT))
            valuables.removeAllItems().forEach(this::spawnAtLocation);
        if (!level().isClientSide && !dead && commander != null) {
            CrewOrders.release(this, true);
            jobs.dropCargo(this); dropGear();
            provisions.removeAllItems().forEach(this::spawnAtLocation);
            BandService.died(this);
        }
        super.die(source);
        if (witnessed && dead) {
            for (var peer:level().getEntitiesOfClass(HandEntity.class,getBoundingBox().inflate(12),
                    p -> p!=this && p.isAlive() && !p.isSleeping() && !p.isNoAi()
                            && (crew!=null ? crew.equals(p.commander()) : p.commander()==null
                            && homeVillage!=null && homeVillage.equals(p.homeVillage()))
                            && p.hasLineOfSight(this)))
                cn.minerealms.astracivilization.storage.ResidentPose.mourn(peer);
        }
        if (notifyVillage && dead) VillageRules.lordDied(this, source.getEntity());
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        savingVillagerOffers = true;
        try { super.addAdditionalSaveData(tag); }
        finally { savingVillagerOffers = false; }
        var crew = new CompoundTag();
        crew.putInt("nameIndex",entityData.get(NAME)); crew.putString("profession",profession().name());
        crew.putString("theme",theme.name()); if (commander != null) crew.putUUID("commander",commander);
        crew.putInt("loyalty",loyalty); crew.putInt("hunger",hunger);
        if (homeVillage != null) crew.putLong("HomeVillage", homeVillage);
        if (surveyedHome) crew.putBoolean("SurveyedHome", true);
        if (isVillageLord()) crew.putBoolean("VillageLord", true);
        if (wasHired) crew.putBoolean("WasHired", true);
        if (!valuables.isEmpty()) crew.put("Valuables", valuables.createTag(registryAccess()));
        crew.put("Provisions", provisions.createTag(registryAccess())); brain.save(crew); jobs.save(crew, registryAccess()); trades.save(crew);
        tag.put("Bandfolk", crew);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        boolean legacyHand = "bandfolk:hand".equals(tag.getString("id"));
        var crew = legacyHand ? tag : tag.getCompound("Bandfolk");
        entityData.set(NAME, crew.contains("nameIndex", Tag.TAG_INT) ? Mth.clamp(crew.getInt("nameIndex"),0,23)
                : Math.floorMod(getUUID().hashCode(), 24));
        if (crew.contains("profession", Tag.TAG_STRING))
            setProfession(BandData.value(Profession.class, crew.getString("profession"), Profession.HAULER));
        if (crew.contains("theme", Tag.TAG_STRING))
            setTheme(BandData.value(TradeTheme.class, crew.getString("theme"), TradeTheme.FIELD));
        commander = crew.hasUUID("commander") ? crew.getUUID("commander") : null;
        homeVillage = crew.contains("HomeVillage", Tag.TAG_LONG) ? crew.getLong("HomeVillage") : null;
        entityData.set(VILLAGE_LORD, crew.getBoolean("VillageLord") && homeVillage != null);
        wasHired = commander != null || crew.getBoolean("WasHired");
        surveyedHome = homeVillage != null || crew.getBoolean("SurveyedHome");
        if (legacyHand) {
            var defaults = Villager.createAttributes().build();
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(defaults.getBaseValue(Attributes.MAX_HEALTH));
            getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(defaults.getBaseValue(Attributes.MOVEMENT_SPEED));
            getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1);
        }
        entityData.set(HIRED, commander != null);
        applyCrewStats(commander == null ? null : profession());
        if (tag.contains("Health", Tag.TAG_ANY_NUMERIC)) setHealth(tag.getFloat("Health"));
        loyalty = Mth.clamp(crew.getInt("loyalty"),0,100); setHunger(crew.getInt("hunger"));
        valuables.clearContent();
        valuables.fromTag(crew.getList("Valuables", Tag.TAG_COMPOUND), registryAccess());
        provisions.fromTag(crew.getList("Provisions",Tag.TAG_COMPOUND), registryAccess()); brain.load(crew); jobs.load(crew, registryAccess()); trades.load(crew);
        restoreMembership = true;
    }
}
