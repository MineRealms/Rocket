package cn.minerealms.ImmersiveAstra.bandfolk;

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
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import cn.minerealms.ImmersiveAstra.bandfolk.BandData.*;

public final class HandEntity extends Villager implements HandTrades.Host {
    private static final EntityDataAccessor<Integer> JOB = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> NAME = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HIRED = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> VILLAGE_LORD = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.BOOLEAN);
    private static final UUID CREW_ATTRIBUTE = UUID.fromString("9c676652-e106-4376-a255-cac7aea0892f");
    private TradeTheme theme = TradeTheme.FIELD;
    private UUID commander;
    private int loyalty, hunger;
    private boolean restoreMembership = true;
    private boolean savingVillagerOffers;
    private boolean wasHired, surveyedHome;
    private Long homeVillage;
    private ServerPlayer villageTarget;
    final HandJobs jobs = new HandJobs();
    final HandTrades trades = new HandTrades(this);
    final SimpleContainer provisions = new SimpleContainer(4);
    final HandBrain brain = new HandBrain(this);

    public HandEntity(EntityType<? extends Villager> type, Level level) { super(type, level); }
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
    boolean isVillageLord() { return entityData.get(VILLAGE_LORD); }
    void setVillageLord(boolean lord) { entityData.set(VILLAGE_LORD, lord); setCustomNameVisible(lord); }

    @Override protected void defineSynchedData() {
        super.defineSynchedData(); entityData.define(JOB, 0); entityData.define(NAME, 0);
        entityData.define(HIRED, false);
        entityData.define(VILLAGE_LORD, false);
    }

    Component crewName() {
        var customName = getCustomName();
        return customName != null ? customName : Component.translatable("hand.bandfolk.name." + entityData.get(NAME));
    }

    @Override protected Component getTypeName() {
        if (isVillageLord()) return Component.translatable("village.bandfolk.lord");
        return entityData.get(HIRED) ? crewName() : super.getTypeName();
    }

    public void setProfession(Profession value) {
        entityData.set(JOB, value.ordinal());
        if (entityData.get(HIRED)) applyCrewStats(value);
    }

    private void applyCrewStats(@Nullable Profession role) {
        boolean warden = role == Profession.WARDEN;
        updateCrewAttribute(Attributes.MAX_HEALTH, role == null ? 0 : warden ? 16 : 4, AttributeModifier.Operation.ADDITION);
        updateCrewAttribute(Attributes.MOVEMENT_SPEED, role == null ? 0 : role == Profession.HAULER ? -0.40 : -0.44,
                AttributeModifier.Operation.MULTIPLY_TOTAL);
        updateCrewAttribute(Attributes.ATTACK_DAMAGE, warden ? 3 : 0, AttributeModifier.Operation.ADDITION);
        if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
    }

    private void updateCrewAttribute(Attribute attribute, double amount, AttributeModifier.Operation operation) {
        var instance = getAttribute(attribute);
        instance.removeModifier(CREW_ATTRIBUTE);
        if (amount != 0) instance.addTransientModifier(new AttributeModifier(CREW_ATTRIBUTE, "Bandfolk profession", amount, operation));
    }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
            MobSpawnType reason, @Nullable SpawnGroupData group, @Nullable CompoundTag tag) {
        group = super.finalizeSpawn(level, difficulty, reason, group, tag);
        setProfession(Profession.values()[random.nextInt(Profession.values().length)]);
        setTheme(TradeTheme.values()[random.nextInt(TradeTheme.values().length)]);
        entityData.set(NAME, random.nextInt(24));
        return group;
    }

    @Override protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(0, new FloatGoal(this) {
            @Override public boolean canUse() { return commander != null && super.canUse(); }
        });
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8) {
            @Override public boolean canUse() { return commander != null && super.canUse(); }
            @Override public boolean canContinueToUse() { return commander != null && super.canContinueToUse(); }
        });
    }

    @Override protected void customServerAiStep() {
        if (restoreMembership) {
            var band = BandData.get((ServerLevel)level()).forHand(getUUID());
            syncBand(band, band == null ? null : band.hands.get(getUUID()));
            restoreMembership = false;
        }
        if (commander == null) {
            if (!surveyedHome) {
                VillageRules.assignHome(this);
                surveyedHome = true;
            }
            if (tickVillageDefense()) return;
            super.customServerAiStep();
            return;
        }
        if (tickCount % 20 == 0) {
            var data = BandData.get((ServerLevel)level());
            var band = data.owned(commander);
            var record = band == null ? null : band.hands.get(getUUID());
            if (record != null && !getName().getString().equals(record.name)) {
                record.name = getName().getString();
                data.setDirty();
            }
        }
        brain.tick();
        if (tickCount % 20 == 0 && profession() == Profession.TRADER) trades.tick();
    }

    private boolean tickVillageDefense() {
        if (homeVillage == null || wasHired) return false;
        if (villageTarget != null && !VillageRules.canPursue(this, villageTarget)) {
            villageTarget = null;
            brain.stopVillageDefense();
        }
        if (tickCount % 10 == 0) {
            var suspect = VillageRules.enemy(this);
            if (suspect == null && villageTarget != null) brain.stopVillageDefense();
            if (suspect != null && villageTarget == null) {
                getBrain().stopAll((ServerLevel)level(), this);
                if (isSleeping()) stopSleeping();
            }
            villageTarget = suspect;
        }
        if (villageTarget == null) return false;
        brain.defendVillage(villageTarget);
        return true;
    }

    public void syncBand(@Nullable Band band, @Nullable Member member) {
        boolean leaving = commander != null && (band == null || member == null);
        boolean joining = commander == null && band != null && member != null;
        if (leaving || (member != null && member.profession != profession())) {
            trades.close(); jobs.returnCargo(this); brain.reset(); dropGear();
        }
        if (band == null || member == null) {
            commander = null;
            loyalty = 0;
            entityData.set(HIRED, false);
            brain.updateCombatMode(false);
            if (leaving) {
                hunger = 0;
                applyCrewStats(null);
                refreshBrain((ServerLevel)level());
            }
            return;
        }
        if (joining) {
            if (villageTarget != null) {
                villageTarget = null;
                brain.stopVillageDefense();
            }
            var customer = super.getTradingPlayer();
            if (customer != null) customer.closeContainer();
            getBrain().stopAll((ServerLevel)level(), this);
            getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            getNavigation().stop();
            if (isSleeping()) stopSleeping();
        }
        commander = band.commander;
        wasHired = true;
        loyalty = member.loyalty;
        if (!entityData.get(HIRED) || member.profession != profession()) {
            entityData.set(HIRED, true);
            setProfession(member.profession);
        }
        setTheme(member.theme);
        brain.updateCombatMode(band.ceaseCombat);
        brain.updateOrder(band.effectiveOrder(getUUID()));
    }

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (stack.is(Bandfolk.LEDGER.get()) || stack.is(Items.NAME_TAG) || stack.getItem() instanceof SpawnEggItem) return InteractionResult.PASS;
        boolean hiring = !isBaby() && player.isShiftKeyDown() && stack.is(Items.EMERALD);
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
        EquipmentSlot slot = stack.getItem() instanceof SwordItem ? EquipmentSlot.MAINHAND :
                stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == EquipmentSlot.CHEST ? EquipmentSlot.CHEST : null;
        if (player.isShiftKeyDown() && slot != null && profession() == Profession.WARDEN) {
            if (commander.equals(player.getUUID())) {
                var old = getItemBySlot(slot);
                setItemSlot(slot, stack.split(1));
                if (!old.isEmpty()) spawnAtLocation(old);
            } else player.displayClientMessage(Component.translatable("hand.bandfolk.commander_only"), true);
        } else if (profession() == Profession.TRADER) trades.open(serverPlayer);
        return InteractionResult.CONSUME;
    }

    @Override public boolean wantsToPickUp(ItemStack stack) { return commander == null && super.wantsToPickUp(stack); }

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
        if (target == null || commander == null || brain.canEngage(target)) super.setTarget(target);
    }

    private void dropGear() {
        for (var slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.CHEST}) {
            ItemStack gear = getItemBySlot(slot);
            if (!gear.isEmpty()) { setItemSlot(slot, ItemStack.EMPTY); spawnAtLocation(gear); }
        }
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        boolean hit = super.hurt(source, damage);
        if (hit && isAlive() && commander != null && !level().isClientSide && source.getEntity() instanceof LivingEntity attacker)
            brain.attacked(attacker);
        return hit;
    }

    @Override public void onReputationEventFrom(ReputationEventType event, Entity actor) {
        if (event == ReputationEventType.VILLAGER_HURT && actor instanceof Player && commander != null
                && level() instanceof ServerLevel level) {
            var crew = BandData.get(level).forHand(getUUID());
            if (crew != null && crew.ceaseCombat) return;
        }
        super.onReputationEventFrom(event, actor);
    }

    @Override public void die(DamageSource source) {
        boolean notifyVillage = !level().isClientSide && !dead && isVillageLord();
        if (!level().isClientSide && !dead && commander != null) {
            jobs.dropCargo(this); dropGear();
            provisions.removeAllItems().forEach(this::spawnAtLocation);
            BandService.died(this);
        }
        super.die(source);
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
        if (isVillageLord()) crew.putBoolean("VillageLord", true);
        if (wasHired) crew.putBoolean("WasHired", true);
        crew.put("Provisions", provisions.createTag()); brain.save(crew); jobs.save(crew); trades.save(crew);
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
        provisions.fromTag(crew.getList("Provisions",Tag.TAG_COMPOUND)); brain.load(crew); jobs.load(crew); trades.load(crew);
        restoreMembership = true;
    }
}
