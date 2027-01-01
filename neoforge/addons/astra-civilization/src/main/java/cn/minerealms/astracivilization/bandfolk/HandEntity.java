package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcLifeMap;
import cn.minerealms.astracivilization.storage.NpcCombat;
import cn.minerealms.astracivilization.storage.NpcEmergency;
import cn.minerealms.astracivilization.storage.NpcGroundNavigation;
import cn.minerealms.astracivilization.storage.NpcRescue;
import cn.minerealms.astracivilization.storage.NpcSight;
import cn.minerealms.astracivilization.storage.NpcLoadout;
import cn.minerealms.astracivilization.storage.NpcLoot;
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
import net.minecraft.world.damagesource.DamageTypes;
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
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import cn.minerealms.astracivilization.bandfolk.BandData.*;

public final class HandEntity extends Villager implements HandTrades.Host {
    private final NpcEmergency emergency = new NpcEmergency(this).woodworking(
            worker -> worker instanceof HandEntity hand && hand.commander() == null && !hand.wasHired()
                    && (worker == this || VillageRules.home(hand) == VillageRules.home(this)) ? hand.getInventory() : null,
            (level, pos) -> HandStorage.streetBin(level, pos) || HandStorage.locked(level, pos)
                    ? null : HandStorage.available(level, null, pos),
            () -> profession() == Profession.HAULER && !isVillageLord());
    private UUID selfDefenseTarget;
    private long selfDefenseUntil;
    private UUID recentPlayerAttacker;
    private int recentPlayerAttackTick;
    private static final EntityDataAccessor<Integer> JOB = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> NAME = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HIRED = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> VILLAGE_LORD = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> RANGED_STANCE = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> COMBAT_READY = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<ItemStack> WORK_TOOL = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.ITEM_STACK);
    private int toolUntil;
    private static final String TRADE_WEAPON_REPAIRED = "BandfolkTradeWeaponRepaired";
    private static final String GUARD_BOW_ISSUED = "BandfolkGuardBowIssued";
    private static final String CITY_ROLE = "BandfolkCityRole";
    private static final String CITY_POST = "BandfolkCityPost";
    private static final net.minecraft.resources.ResourceLocation CREW_ATTRIBUTE = net.minecraft.resources.ResourceLocation.parse("bandfolk:crew_attribute");
    private TradeTheme theme = TradeTheme.FIELD;
    private UUID commander;
    private int loyalty, hunger;
    private boolean restoreMembership = true;
    private boolean checkedVillageGear;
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
    final HandMind mind = new HandMind(this);
    final HandTrades trades = new HandTrades(this);
    final SimpleContainer provisions = new SimpleContainer(4);
    final SimpleContainer valuables = new SimpleContainer(4);
    final HandBrain brain = new HandBrain(this);
    final HandRecovery recovery = new HandRecovery(this);
    private final VillageFarming farming = new VillageFarming(this);
    private boolean escapingPit;
    private final NpcRescue rescue = new NpcRescue(this, () -> java.util.List.of(valuables, getInventory()),
            () -> commander == null && !wasHired, this::canRescueAt);

    private boolean canRescueAt(BlockPos pos) {
        var town = VillageTerritories.at((ServerLevel) level(), pos);
        return town == null || town == VillageRules.home(this);
    }

    public HandEntity(EntityType<? extends Villager> type, Level level) {
        super(type, level);
        lookControl = new LookControl(this) {
            // Levelling the head every tick would cancel the pitch the swimming move control steers with.
            @Override public void tick() { if (!swimFollowing()) super.tick(); }
        };
        goalSelector.addGoal(9, mind.social.life.stroll(() -> commander == null && !wasHired && !isBaby()
                && cityGuardPost() == null && !isVillageLord() && level() instanceof ServerLevel server
                && atLeisure(server)));
    }
    @Override public Villager getBreedOffspring(ServerLevel level, net.minecraft.world.entity.AgeableMob partner) {
        var child=super.getBreedOffspring(level,partner);
        if (child instanceof HandEntity newborn && partner instanceof HandEntity other && other!=this)
            newborn.mind.social.parents(mind.social,other.mind.social);
        return child;
    }

    public HandTrades handTrades() { return trades; }
    public Profession profession() { return Profession.values()[entityData.get(JOB)]; }
    public TradeTheme theme() { return theme; }
    public UUID commander() { return commander; }
    boolean protectedResident() { return commander == null && !BandConfig.get().legacyVillageAutonomy; }

    private boolean defendingAgainst(LivingEntity actor) {
        return actor != null && actor.isAlive() && actor.level() == level() && !actor.isSpectator()
                && actor.getUUID().equals(selfDefenseTarget) && level().getGameTime() < selfDefenseUntil
                && !(actor instanceof Player p && p.isCreative()) && !isAlliedTo(actor)
                && distanceToSqr(actor) <= 16 * 16;
    }

    boolean atLeisure(ServerLevel level) {
        return !isTrading() && !combatReady() && !escapingPit && !emergency.isWorking() && !emergency.isEvading()
                && !recovery.critical() && !recovery.occupied() && !farming.isWorking() && !emergency.hasLiveFuse()
                && !jobs.delivery.active() && !jobs.pursuingWork() && !jobs.storingSupplies() && !restoreMembership
                && jobs.gatherId == null && jobs.freight.isEmpty()
                && (commander == null ? !level.isNight() : brain.atRest() && !CrewOrder.assigned(level, this));
    }

    private void civilianTick(ServerLevel level) {
        // Only damage to this resident gives it a short defensive response.
        var attacker = selfDefenseTarget == null ? null : level.getEntity(selfDefenseTarget);
        if (attacker instanceof LivingEntity target && defendingAgainst(target) && !isSleeping()) {
            if (villageTarget != target) {
                beginVillageDefense();
                villageTarget = target;
                villageRetreat = brain.shouldRetreat(target, false);
            }
            if (villageRetreat) brain.flee(target);
            else brain.defendVillage(target);
            return;
        }
        selfDefenseTarget = null;
        if (villageTarget != null || getTarget() != null) {
            villageTarget = null;
            brain.stopVillageDefense();
        }
        if (recovery.seek(level, null, true)) {
            recovery.tickApproach();
            return;
        }
        mind.idle(level);
        if (level.isNight() && (homeVillage != null || wasHired)) brain.seekNightShelter();
        super.customServerAiStep();
    }
    public int loyalty() { return loyalty; }
    public int hunger() { return hunger; }
    public void setHunger(int value) { hunger = Mth.clamp(value, 0, 100); }
    public void setTheme(TradeTheme value) { theme = value; }
    public boolean walkTo(BlockPos pos, double speed) { return brain.walk(pos, speed); }
    boolean wasHired() { return wasHired; }
    Long homeVillage() { return homeVillage; }
    void setHomeVillage(long key) { homeVillage = key; }
    void identifyVillage() {
        if (surveyedHome || homeVillage != null || wasHired) return;
        if (level() instanceof ServerLevel server && !server.hasChunkAt(blockPosition())) return;
        VillageRules.assignHome(this);
        surveyedHome = true;
    }
    boolean isVillageLord() { return entityData.get(VILLAGE_LORD); }

    boolean availableForRetraining() {
        return isAlive() && !isBaby() && !wasHired && commander == null && !protectedResident() && !isVillageLord()
                && cityGuardPost() == null && !isTrading() && !isSleeping() && villageTarget == null
                && !emergency.isWorking() && !emergency.hasCommitment() && !farming.isWorking();
    }
    void setVillageLord(boolean lord) { entityData.set(VILLAGE_LORD, lord); setCustomNameVisible(lord); }

    @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder); builder.define(JOB, 0); builder.define(NAME, 0);
        builder.define(HIRED, false);
        builder.define(VILLAGE_LORD, false);
        builder.define(RANGED_STANCE, false);
        builder.define(COMBAT_READY, false);
        builder.define(WORK_TOOL, ItemStack.EMPTY);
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
        if (!availableForRetraining()) return;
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
        var cityRole = reason == MobSpawnType.STRUCTURE ? getPersistentData().getString(CITY_ROLE) : "";
        setProfession(cityRole.isEmpty() ? Profession.values()[random.nextInt(Profession.values().length)]
                : BandData.value(Profession.class, cityRole, Profession.HAULER));
        if (!cityRole.isEmpty()) {
            if (profession() == Profession.FARMHAND) setVillagerData(getVillagerData().setProfession(VillagerProfession.FARMER));
            if (profession() == Profession.WARDEN) getPersistentData().putLong(CITY_POST, blockPosition().asLong());
        }
        setTheme(TradeTheme.values()[random.nextInt(TradeTheme.values().length)]);
        entityData.set(NAME, random.nextInt(24));
        equipStartingGear();
        return group;
    }

    void equipStartingGear() {
        NpcLoadout.equip(this, profession() == Profession.WARDEN, true);
    }

    @Nullable BlockPos cityGuardPost() {
        var data = getPersistentData();
        return profession() == Profession.WARDEN && data.contains(CITY_POST, Tag.TAG_LONG)
                ? BlockPos.of(data.getLong(CITY_POST)) : null;
    }

    private void issueVillageGuardBow() {
        var data = getPersistentData();
        if (profession() != Profession.WARDEN || data.getBoolean(GUARD_BOW_ISSUED)) return;
        if (!carriesBow() && !stashGuardBow()) return;
        data.putBoolean(GUARD_BOW_ISSUED, true);
    }

    private boolean carriesBow() {
        return getMainHandItem().getItem() instanceof BowItem || getOffhandItem().getItem() instanceof BowItem
                || valuables.hasAnyMatching(stack -> stack.getItem() instanceof BowItem)
                || getInventory().hasAnyMatching(stack -> stack.getItem() instanceof BowItem);
    }

    private boolean stashGuardBow() {
        if (getOffhandItem().isEmpty()) {
            setItemSlot(EquipmentSlot.OFFHAND, NpcLoadout.guardBow());
            setDropChance(EquipmentSlot.OFFHAND, 0);
            return true;
        }
        var bow = NpcLoadout.guardBow();
        if (valuables.canAddItem(bow)) return valuables.addItem(bow).isEmpty();
        return getInventory().addItem(bow).isEmpty();
    }

    private void repairWeaponLostToVanillaTasks() {
        var savedData = getPersistentData();
        if (savedData.getBoolean(TRADE_WEAPON_REPAIRED)) return;
        savedData.putBoolean(TRADE_WEAPON_REPAIRED, true);
        if (!NpcLoadout.hasIssuedEquipment(this) || !needsWeapon()
                || valuables.hasAnyMatching(HandEntity::isMeleeWeapon) || getInventory().hasAnyMatching(HandEntity::isMeleeWeapon)) return;

        var replacement = new ItemStack(Items.IRON_SWORD);
        if (getMainHandItem().isEmpty() || getOffhandItem().isEmpty()) {
            var slot = getMainHandItem().isEmpty() ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
            setItemSlot(slot, replacement);
            setDropChance(slot, 0);
        } else if (valuables.canAddItem(replacement)) {
            valuables.addItem(replacement);
        } else if (getInventory().canAddItem(replacement)) {
            getInventory().addItem(replacement);
        }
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
        if (commander!=null && level() instanceof ServerLevel server && net.neoforged.fml.ModList.get().isLoaded("immersiveastra"))
            LunarService.life(server,this);
    }

    @Override protected PathNavigation createNavigation(Level level) {
        var mods=net.neoforged.fml.ModList.get();
        return new NpcGroundNavigation(this,level,mods.isLoaded("gtceu")?LineGT::isPipe:null,
                level instanceof ServerLevel server && !level.dimension().equals(Level.OVERWORLD)
                        && mods.isLoaded("immersiveastra")
                        ? eyes->CrewSpace.call("walkAir",server,eyes,this,null).getBoolean("Safe") : null);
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

    @Override public void travel(Vec3 input) {
        if (isEffectiveAi() && swimFollowing() && isInWater()) {
            // SmoothSwimmingMoveControl has already scaled the input by movement
            // speed. Keep a fixed stroke strength for slower hired villagers.
            moveRelative(.12f, input);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(.85));
        } else super.travel(input);
    }

    private boolean escapePit(ServerLevel level) {
        if (!isTrading() && !emergency.isWorking() && rescue.tick(level)) {
            escapingPit = true;
            return true;
        }
        endEscape();
        return false;
    }

    private void endEscape() {
        if (!escapingPit) return;
        escapingPit = false;
        rescue.stop();
        brain.resumeAfterEscape();
    }

    ItemStack workTool() { return entityData.get(WORK_TOOL); }

    void displayTool(ItemStack tool) {
        toolUntil = tickCount + 15;
        if (!ItemStack.matches(tool, workTool())) entityData.set(WORK_TOOL, tool.copy());
    }

    // Transient by design. A loaded entity must actually resume AI before accepting a new depot order.
    long lastDepotTick = Long.MIN_VALUE;

    @Override protected void customServerAiStep() {
        if ((tickCount + getId()) % 20 == 0) NpcLifeMap.tick(this);
        lastDepotTick = level().getGameTime();
        if (tickCount >= toolUntil && !workTool().isEmpty()) entityData.set(WORK_TOOL, ItemStack.EMPTY);
        var level = (ServerLevel)level();
        if (restoreMembership) {
            var band = BandData.get(level).forHand(getUUID());
            syncBand(band, band == null ? null : band.hands.get(getUUID()));
            restoreMembership = false;
        }
        if (commander == null || !isInWater()) swimFollowing(false);
        if ((tickCount+getId())%80==0) mind.social.life.surroundings(level);
        recovery.tickRest();
        if (emergency.hasLiveFuse()) {
            endEscape();
            if (!emergency.isEvading()) {
                if (commander != null) HandTerrain.pause(this, false);
                if (commander != null) jobs.pauseWork(this);
                stopForEmergency(level);
            }
            farming.pause();
            emergency.fleeBlast(level);
            brain.usePathDoors();
            return;
        }
        if (emergency.isEvading()) emergency.stopEvading();
        if (commander == null) {
            if (!surveyedHome) identifyVillage();
            // Existing villagers and villagers loaded from a structure may never have run finalizeSpawn.
            if (!checkedVillageGear && !isBaby() && !wasHired) {
                checkedVillageGear = true;
                repairWeaponLostToVanillaTasks();
                equipStartingGear();
                issueVillageGuardBow();
            }
            if (protectedResident()) {
                civilianTick(level);
                return;
            }
            boolean night = level().isNight();
            boolean canRunErrands = !night && brain.villageCanRunErrands();
            if (!wasHired && !isTrading() && respondToEmergency(level, true)) {
                farming.pause();
                brain.usePathDoors();
                return;
            }
            if (tickVillageDefense(night)) {
                endEscape();
                farming.pause();
                emergency.stop();
                brain.usePathDoors();
                return;
            }
            if (escapePit(level)) {
                farming.pause();
                brain.usePathDoors();
                return;
            }
            boolean canWork = !night && !wasHired && !isSleeping() && !isTrading() && !recovery.critical();
            boolean committed = canWork && emergency.hasCommitment();
            if (committed && respondToEmergency(level, false)) {
                farming.pause();
                brain.usePathDoors();
                return;
            }
            if (canWork && farming.isWorking() && farming.tick(level)) {
                brain.usePathDoors();
                return;
            }
            if (canWork && homeVillage != null && net.neoforged.fml.ModList.get().isLoaded("gtceu")
                    && WorkshopCare.tick(level, this)) {
                brain.usePathDoors();
                return;
            }
            if (!night && !isSleeping() && !isTrading() && !recovery.critical()
                    && (jobs.storingSupplies() && jobs.storeSupplies(level, this, null, true)
                        || brain.gatheringSupplies() && brain.scavenge())) {
                brain.usePathDoors();
                return;
            }
            if (canWork && !committed && respondToEmergency(level, false)) {
                farming.pause();
                brain.usePathDoors();
                return;
            }
            emergency.stop();
            if (recovery.seek(level, null, !night && (canRunErrands || recovery.critical()))) {
                farming.pause();
                recovery.tickApproach();
                brain.usePathDoors();
                return;
            }
            if (farming.tick(level)) {
                brain.usePathDoors();
                return;
            }
            if (!night && getTradingPlayer() == null && !isSleeping()) {
                if (!canRunErrands) brain.stopScavenging();
                boolean carryLitter = valuables.hasAnyMatching(HandEntity::isStreetLitter);
                if ((carryLitter && jobs.storeSupplies(level, this, null, true))
                        || (canRunErrands ? brain.scavenge() : brain.tidyWithinReach())
                        || jobs.storeSupplies(level, this, null, canRunErrands)) {
                    brain.usePathDoors();
                    return;
                }
                brain.villageRoutine(level);
            }
            brain.stopScavenging();
            mind.idle(level);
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
        if (jobs.delivery.active() && jobs.delivery.check(level, this, BandData.get(level).forHand(getUUID()))
                && jobs.delivery.escape(level, this)) {
            endEscape();
            brain.usePathDoors();
            return;
        }
        if (commander != null && ColonyMigration.stayAtDock(this,level)) {
            getNavigation().stop();
            return;
        }
        if (commander != null && CrewOrder.assigned(level, this)) {
            endEscape();
            if (!isPassenger()) brain.tick();
        } else if (escapePit(level)) {
            brain.usePathDoors();
            return;
        } else brain.tick();
        mind.idle(level);
        recovery.tickApproach();
        brain.usePathDoors();
        if (tickCount % 20 == 0 && profession() == Profession.TRADER) trades.tick();
    }

    @Override public void remove(RemovalReason reason) {
        if (jobs.delivery.active() && level() instanceof ServerLevel server) HandJobs.release(server, this);
        emergency.stop();
        if (commander != null && level() instanceof ServerLevel level && reason == RemovalReason.UNLOADED_TO_CHUNK) {
            var data = BandData.get(level);
            var band = data.forHand(getUUID());
            var member = band == null ? null : band.hands.get(getUUID());
            if (member != null) data.remember(this, member);
        }
        super.remove(reason);
    }

    void heardFuse(PrimedTnt tnt) { emergency.heardFuse(tnt); }

    private boolean respondToEmergency(ServerLevel level, boolean urgentOnly) {
        var village = VillageRules.home(this);
        if (village == null) return false;
        if (urgentOnly) {
            if (emergency.beginUrgent(level, village::protects, village.id)) stopForEmergency(level);
            if (!emergency.isUrgent()) return false;
        } else if (!emergency.isWorking()) {
            if (!emergency.begin(level, village::protects, village.id)) return false;
            stopForEmergency(level);
        }
        return emergency.advance(level, village::protects);
    }

    private void stopForEmergency(ServerLevel level) {
        endEscape();
        brain.stopScavenging();
        jobs.stopStoring(this);
        recovery.stopSeeking();
        getBrain().stopAll(level, this);
        getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }

    private boolean tickVillageDefense(boolean night) {
        if (villageTarget != null && !canDefendAgainst(villageTarget, night)) {
            villageTarget = null;
            villageRetreat = false;
            brain.stopVillageDefense();
        }
        boolean checkForThreats = (tickCount + getId()) % 10 == 0;
        ServerPlayer avenged = checkForThreats ? VillageRules.vengeanceEnemy(this) : null;
        if (night && isSleeping() && avenged == null) return false;
        var playerAttacker = recentPlayerAttacker != null && tickCount - recentPlayerAttackTick <= 120
                && ((ServerLevel) level()).getPlayerByUUID(recentPlayerAttacker) instanceof ServerPlayer player
                && canDefendAgainst(player, night) ? player : null;
        if (checkForThreats) {
            LivingEntity suspect = avenged == null ? brain.retainTarget() : avenged;
            if (suspect != null && !canDefendAgainst(suspect, night)) suspect = null;
            if (suspect == null) suspect = VillageRules.enemy(this);
            if (suspect == null && playerAttacker != null) suspect = playerAttacker;
            LivingEntity attacker = getLastHurtByMob();
            if (suspect == null && (attacker instanceof Enemy || isHiredAggressor(attacker))
                    && attacker.isAlive() && attacker.level() == level() && brain.canEngage(attacker)
                    && tickCount - getLastHurtByMobTimestamp() <= 160
                    && NpcCombat.inReachOfPursuit(this, attacker, NpcSight.VIEW_RANGE)) {
                if (brain.canAcquire(attacker)) suspect = attacker;
                else getLookControl().setLookAt(attacker, 30, 30);
            }
            if (suspect == null) suspect = brain.villageSupport();
            if (suspect == null) suspect = night ? brain.immediateThreat() : brain.nearbyMonster();
            if (suspect == null && night) suspect = brain.visibleIntruder(position());
            boolean retreat = suspect != null && avenged == null
                    && brain.shouldRetreat(suspect, suspect == villageTarget && villageRetreat);
            if (villageTarget != null && (suspect != villageTarget || retreat != villageRetreat)) brain.stopVillageDefense();
            if (suspect != null && villageTarget == null) beginVillageDefense();
            villageTarget = suspect;
            villageRetreat = retreat;
            brain.lockOn(suspect);
        }
        if (villageTarget == null) {
            if (playerAttacker == null) return false;
            getLookControl().setLookAt(playerAttacker, 40, 30);
            return true;
        }
        brain.stopScavenging();
        jobs.stopStoring(this);
        recovery.stopSeeking();
        recovery.combatSupplies((ServerLevel) level(), null, !villageRetreat);
        if (villageRetreat) brain.flee(villageTarget);
        else brain.defendVillage(villageTarget);
        return true;
    }

    void witnessedDangerousPlayer(ServerPlayer suspect) {
        if (protectedResident()) return;
        if (villageTarget != null || isBaby() || !VillageRules.withinPursuit(this, suspect)) return;
        beginVillageDefense();
        villageTarget = suspect;
        villageRetreat = brain.shouldRetreat(suspect, false);
        brain.lockOn(suspect);
    }

    private void beginVillageDefense() {
        brain.stopScavenging();
        getBrain().stopAll((ServerLevel) level(), this);
        getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        if (isSleeping()) stopSleeping();
    }

    private boolean canDefendAgainst(LivingEntity target, boolean night) {
        if (!target.isAlive() || target.level() != level()) return false;
        if (target instanceof ServerPlayer player)
            return !isSleeping() && (VillageRules.withinPursuit(this, player) || canRepelRecentPlayerAttack(player));
        if (target instanceof HandEntity && !isHiredAggressor(target))
            return !isSleeping() && VillageRules.withinPursuit(this, target);
        if (target instanceof Enemy && !brain.canEngage(target)) return false;
        if (night) return !isSleeping() && (HandBrain.isIntruder(target)
                || target == villageTarget && (target instanceof Enemy || isHiredAggressor(target)))
                && NpcCombat.inReachOfPursuit(this, target, HandBrain.isIntruder(target) ? 8 : NpcSight.VIEW_RANGE);
        return !isSleeping() && NpcCombat.inReachOfPursuit(this, target, NpcSight.VIEW_RANGE);
    }

    private boolean canRepelRecentPlayerAttack(ServerPlayer player) {
        return !isBaby() && !player.isCreative() && !player.isSpectator() && !isAlliedTo(player)
                && player.getUUID().equals(recentPlayerAttacker) && tickCount - recentPlayerAttackTick <= 120
                && (distanceToSqr(player) <= 16 || NpcCombat.isRaised(this, player)
                    && NpcCombat.inReachOfPursuit(this, player, NpcSight.VIEW_RANGE));
    }

    private boolean isHiredAggressor(@Nullable LivingEntity attacker) {
        return attacker instanceof HandEntity other && other.commander() != null && attacker == getLastHurtByMob()
                && tickCount - getLastHurtByMobTimestamp() <= 160;
    }

    public void syncBand(@Nullable Band band, @Nullable Member member) {
        boolean leaving = commander != null && (band == null || member == null);
        boolean joining = commander == null && band != null && member != null;
        if (leaving || joining) {
            selfDefenseTarget = null;
            emergency.abandonCivilianWork();
            if (level() instanceof ServerLevel level) farming.stop(level);
            recovery.stopSeeking();
            jobs.stopStoring(this);
        }
        if (leaving || (member != null && member.profession != profession())) {
            trades.close();
            if (leaving && jobs.delivery.active() && level() instanceof ServerLevel server)
                jobs.delivery.finish(server, this, ErrandPlan.Reason.WRONG_ORDER);
            if (!jobs.delivery.active()) jobs.returnCargo(this);
            brain.reset();
            if (leaving) { jobs.releaseFreight(this); dropGear(); }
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

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (stack.is(Bandfolk.LEDGER.get()) || stack.is(Items.NAME_TAG) || stack.getItem() instanceof SpawnEggItem) return InteractionResult.PASS;
        boolean hiring = !isBaby() && player.isShiftKeyDown() && stack.is(Items.EMERALD);
        if (commander == null && player instanceof ServerPlayer suspect && VillageRules.interstellarWanted(suspect))
            return InteractionResult.FAIL;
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
        else if (profession() == Profession.TRADER && !VillageRules.interstellarWanted(serverPlayer)) trades.open(serverPlayer);
        return InteractionResult.CONSUME;
    }

    @Override public boolean wantsToPickUp(ItemStack stack) {
        if (protectedResident()) return false;
        if (isSleeping() || isTrading() || isCombatGear(stack) && isBaby()) return false;
        if (canEquipDrop(stack)) return true;
        if (isCollectible(stack)) return getTarget() == null && !brain.isWorkingHauler() && valuables.canAddItem(stack);
        return !isStreetLitter(stack) && commander == null && super.wantsToPickUp(stack);
    }

    boolean canEquipDrop(ItemStack stack) {
        if (isBaby()) return false;
        if (stack.getItem() instanceof BowItem)
            return getOffhandItem().isEmpty() && !(getMainHandItem().getItem() instanceof BowItem);
        if (!isCombatGear(stack)) return false;
        var worn = getItemBySlot(getEquipmentSlotForItem(stack));
        return canStowReplacedGear(worn) && (isMeleeWeapon(stack) && needsWeapon() || canReplaceCurrentItem(stack, worn));
    }

    @Override protected void pickUpItem(ItemEntity item) {
        var stack = item.getItem();
        if (!canGather(item)) return;
        if (!isCollectible(stack) && !isStreetLitter(stack)) {
            if (commander == null) super.pickUpItem(item);
            return;
        }
        if (canEquipDrop(stack)) {
            equipFoundGear(stack.split(1));
            finishPickup(item, stack, 1);
            return;
        }
        int originalCount = stack.getCount();
        ItemStack remaining = valuables.addItem(stack);
        finishPickup(item, remaining, originalCount - remaining.getCount());
    }

    boolean canGather(ItemEntity item) {
        return (wantsToPickUp(item.getItem()) || canSweep(item)) && NpcLoot.available(item, this);
    }

    boolean canSweep(ItemEntity item) {
        if (wasHired || commander != null || isBaby() || isSleeping() || isTrading() || getTarget() != null
                || item.getAge() < 200 || !isStreetLitter(item.getItem())
                || !valuables.canAddItem(item.getItem()) || valuables.hasAnyMatching(HandEntity::isStreetLitter)) return false;
        var village = VillageRules.home(this);
        return village != null && village.protects(item.blockPosition())
                && NpcEmergency.isWalkway(level().getBlockState(item.blockPosition().below()));
    }

    static boolean isStreetLitter(ItemStack stack) {
        return NpcLoot.litter(stack);
    }

    boolean rangedStance() { return entityData.get(RANGED_STANCE); }
    void setRangedStance(boolean ranged) { entityData.set(RANGED_STANCE, ranged); }
    void setCombatReady(boolean ready) { entityData.set(COMBAT_READY, ready); }
    boolean combatReady() { return entityData.get(COMBAT_READY); }

    boolean displaysGear(InteractionHand hand) {
        var stack = getItemInHand(hand);
        var other = getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        boolean bow = stack.getItem() instanceof BowItem;
        if (!combatReady() && !swinging && !isUsingItem() && (bow || isMeleeWeapon(stack)))
            return false;
        if (!(bow && isMeleeWeapon(other) || isMeleeWeapon(stack) && other.getItem() instanceof BowItem)) return true;
        if (swinging && swingingArm != null) return hand == swingingArm;
        if (isUsingItem() && getUseItem().getItem() instanceof BowItem) return hand == getUsedItemHand();
        return bow == rangedStance();
    }

    boolean keepsArrows(ItemStack stack) {
        return stack.getItem() instanceof ArrowItem
                && (NpcCombat.usesCarriedArrows(getMainHandItem()) || NpcCombat.usesCarriedArrows(getOffhandItem()));
    }

    boolean needsWeapon() {
        return !isMeleeWeapon(getMainHandItem()) && !isMeleeWeapon(getOffhandItem());
    }

    void readyMeleeWeapon() {
        var main = getMainHandItem();
        var off = getOffhandItem();
        if (isMeleeWeapon(main) || !isMeleeWeapon(off)) return;
        float mainDrop = getEquipmentDropChance(EquipmentSlot.MAINHAND);
        float offDrop = getEquipmentDropChance(EquipmentSlot.OFFHAND);
        setItemSlot(EquipmentSlot.MAINHAND, off);
        setItemSlot(EquipmentSlot.OFFHAND, main);
        setDropChance(EquipmentSlot.MAINHAND, offDrop);
        setDropChance(EquipmentSlot.OFFHAND, mainDrop);
    }

    boolean canStowReplacedGear(ItemStack worn) {
        return worn.isEmpty() || canReserveBow(worn) || valuables.canAddItem(worn);
    }

    private boolean canReserveBow(ItemStack worn) {
        var offhand = getOffhandItem();
        return worn == getMainHandItem() && worn.getItem() instanceof BowItem
                && (offhand.isEmpty() || offhand.getItem() instanceof ArrowItem && getInventory().canAddItem(offhand));
    }

    void equipFoundGear(ItemStack stack) {
        var slot = stack.getItem() instanceof BowItem ? EquipmentSlot.OFFHAND : getEquipmentSlotForItem(stack);
        var worn = getItemBySlot(slot);
        if (canReserveBow(worn)) {
            if (!getOffhandItem().isEmpty()) getInventory().addItem(getOffhandItem());
            setItemSlot(EquipmentSlot.OFFHAND, worn);
            setDropChance(EquipmentSlot.OFFHAND, getEquipmentDropChance(EquipmentSlot.MAINHAND));
        } else if (!worn.isEmpty()) {
            valuables.addItem(worn);
        }
        setItemSlotAndDropWhenKilled(slot, stack);
    }

    void finishPickup(ItemEntity item, ItemStack remaining, int pickedUp) {
        if (pickedUp <= 0) return;
        onItemPickup(item);
        take(item, pickedUp);
        if (remaining.isEmpty()) item.discard();
        else item.setItem(remaining);
    }

    static boolean isValuable(ItemStack stack) {
        return NpcLoot.valuable(stack);
    }

    static boolean isCollectible(ItemStack stack) {
        return NpcLoot.priority(stack) > 0;
    }

    static boolean isStorableGear(ItemStack stack) {
        return stack.is(Items.ENCHANTED_BOOK) || NpcLoot.equipment(stack);
    }

    public static boolean isCombatGear(ItemStack stack) {
        return gearSlot(stack).isArmor() || isMeleeWeapon(stack);
    }

    static boolean isMeleeWeapon(ItemStack stack) {
        return stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem || stack.getItem() instanceof TridentItem;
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
        if (target != null && protectedResident() && !defendingAgainst(target)) return;
        if (target == null || commander == null || brain.canEngage(target) || brain.isOrderedTarget(target)) super.setTarget(target);
    }

    private void dropGear() {
        for (var slot : EquipmentSlot.values()) {
            ItemStack gear = getItemBySlot(slot);
            if (!gear.isEmpty()) { setItemSlot(slot, ItemStack.EMPTY); spawnAtLocation(gear); }
        }
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        float beforeHit = getHealth();
        boolean hit = super.hurt(source, damage);
        if (!hit || level().isClientSide) return hit;
        if (commander == null && (source.getEntity() instanceof ServerPlayer || getHealth() < beforeHit))
            VillageRules.attacked(this, source);
        if (isAlive()) {
            mind.hurt(source.getEntity() == null ? null : source.getEntity().getUUID());
            if (source.getEntity() instanceof LivingEntity aggressor && !source.is(DamageTypes.THORNS))
                mind.attacked(aggressor);
            recovery.damaged();
            if (source.getEntity() instanceof LivingEntity attacker) {
                if (isSleeping()) stopSleeping();
                getLookControl().setLookAt(attacker, 30, 30);
                if (commander != null) brain.attacked(attacker);
                else if (protectedResident()) {
                    if (!source.is(DamageTypes.THORNS) && attacker != this && !isAlliedTo(attacker)) {
                        selfDefenseTarget = attacker.getUUID();
                        selfDefenseUntil = level().getGameTime() + 160;
                    }
                }
                else if (attacker instanceof RebelEntity && villageTarget == null && !isBaby()
                        && !source.is(DamageTypes.THORNS) && canDefendAgainst(attacker, false)
                        && hasLineOfSight(attacker)) {
                    // A real hit gives a direction. A one-tick look request alone is
                    // overwritten by the villager's walk target before it can turn.
                    lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, attacker.getEyePosition());
                    if (brain.canAcquire(attacker)) {
                        beginVillageDefense();
                        getNavigation().stop();
                        villageTarget = attacker;
                        villageRetreat = brain.shouldRetreat(attacker, false);
                        brain.lockOn(attacker);
                    }
                } else if (attacker instanceof ServerPlayer player && !player.isCreative() && !player.isSpectator()
                        && !isAlliedTo(player) && !source.is(DamageTypes.THORNS)) {
                    recentPlayerAttacker = player.getUUID();
                    recentPlayerAttackTick = tickCount;
                }
            }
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
        if (!level().isClientSide && !dead) mind.mourn();
        if (!level().isClientSide && !dead && level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBLOOT))
            valuables.removeAllItems().forEach(this::spawnAtLocation);
        if (!level().isClientSide && !dead && commander != null) {
            jobs.releaseFreight(this);
            jobs.dropCargo(this);
            if (jobs.delivery.active()) jobs.delivery.finish((ServerLevel)level(), this, ErrandPlan.Reason.GONE);
            dropGear();
            provisions.removeAllItems().forEach(this::spawnAtLocation);
            BandService.died(this);
        }
        super.die(source);
        if (notifyVillage && dead) {
            var issuer = NpcCombat.orderIssuer(source, this);
            VillageRules.lordDied(this, issuer != null && !issuer.isCreative() ? issuer : source.getEntity());
        }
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
        crew.put("Provisions", provisions.createTag(registryAccess())); brain.save(crew); jobs.save(crew); trades.save(crew);
        tag.put("Bandfolk", crew);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // Shared structure templates and imported Forge saves predate NeoForge's persistent-data key.
        if (!tag.contains("NeoForgeData", Tag.TAG_COMPOUND) && tag.contains("ForgeData", Tag.TAG_COMPOUND))
            getPersistentData().merge(tag.getCompound("ForgeData"));
        boolean legacyHand = "bandfolk:hand".equals(tag.getString("id"));
        var crew = legacyHand ? tag : tag.getCompound("Bandfolk");
        entityData.set(NAME, crew.contains("nameIndex", Tag.TAG_INT) ? Mth.clamp(crew.getInt("nameIndex"),0,23)
                : Math.floorMod(getUUID().hashCode(), 24));
        if (crew.contains("profession", Tag.TAG_STRING))
            setProfession(BandData.value(Profession.class, crew.getString("profession"), Profession.HAULER));
        else if (getVillagerData().getProfession() == VillagerProfession.FARMER) setProfession(Profession.FARMHAND);
        else setProfession(Math.floorMod(getUUID().hashCode(), 5) == 0 ? Profession.WARDEN : Profession.HAULER);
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
        rescue.loadLegacy(crew);
        provisions.fromTag(crew.getList("Provisions",Tag.TAG_COMPOUND), registryAccess()); brain.load(crew); jobs.load(crew); trades.load(crew);
        restoreMembership = true;
    }

    static EquipmentSlot gearSlot(ItemStack stack) {
        var wearable = net.minecraft.world.item.Equipable.get(stack);
        return wearable == null ? EquipmentSlot.MAINHAND : wearable.getEquipmentSlot();
    }
}
