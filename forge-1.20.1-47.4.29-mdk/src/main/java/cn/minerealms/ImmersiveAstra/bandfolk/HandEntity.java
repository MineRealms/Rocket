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
import net.minecraft.tags.BlockTags;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import cn.minerealms.ImmersiveAstra.bandfolk.BandData.*;

public final class HandEntity extends PathfinderMob implements HandTrades.Host {
    private static final EntityDataAccessor<Integer> JOB = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> NAME = SynchedEntityData.defineId(HandEntity.class, EntityDataSerializers.INT);
    private TradeTheme theme = TradeTheme.FIELD;
    private UUID commander;
    private int loyalty, hunger;
    private boolean restoreMembership = true;
    final HandJobs jobs = new HandJobs();
    final HandTrades trades = new HandTrades(this);
    final SimpleContainer provisions = new SimpleContainer(4);
    final HandBrain brain = new HandBrain(this);

    public HandEntity(EntityType<? extends HandEntity> type, Level level) { super(type, level); }
    public HandTrades handTrades() { return trades; }
    public Profession profession() { return Profession.values()[entityData.get(JOB)]; }
    public TradeTheme theme() { return theme; }
    public UUID commander() { return commander; }
    public int loyalty() { return loyalty; }
    public int hunger() { return hunger; }
    public void setHunger(int value) { hunger = Mth.clamp(value, 0, 100); }
    public void setTheme(TradeTheme value) { theme = value; }
    public boolean walkTo(BlockPos pos, double speed) { return brain.walk(pos, speed); }

    @Override protected void defineSynchedData() {
        super.defineSynchedData(); entityData.define(JOB, 0); entityData.define(NAME, 0);
    }

    @Override protected Component getTypeName() { return Component.translatable("hand.bandfolk.name." + entityData.get(NAME)); }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.ATTACK_DAMAGE, 1).add(Attributes.ARMOR, 0).add(Attributes.FOLLOW_RANGE, 48);
    }

    public void setProfession(Profession value) {
        entityData.set(JOB, value.ordinal());
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(value == Profession.WARDEN ? 36 : 24);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(value == Profession.HAULER ? 0.30 : 0.28);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(value == Profession.WARDEN ? 4 : 1);
        if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
    }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
            MobSpawnType reason, @Nullable SpawnGroupData group, @Nullable CompoundTag tag) {
        group = super.finalizeSpawn(level, difficulty, reason, group, tag);
        setProfession(Profession.values()[random.nextInt(Profession.values().length)]);
        setTheme(TradeTheme.values()[random.nextInt(TradeTheme.values().length)]);
        entityData.set(NAME, random.nextInt(24)); setHealth(getMaxHealth());
        return group;
    }

    public static void registerSpawns(SpawnPlacementRegisterEvent event) {
        event.register(Bandfolk.HAND.get(), SpawnPlacements.Type.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, level, reason, pos, rng) -> level.getLevel().dimension() == Level.OVERWORLD
                        && level.getFluidState(pos).isEmpty() && level.getFluidState(pos.below()).isEmpty()
                        && !level.getBlockState(pos.below()).is(BlockTags.LEAVES)
                        && !level.getBlockState(pos.below()).is(BlockTags.LOGS)
                        && level.getBlockState(pos.below()).isValidSpawn(level, pos.below(), type),
                SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8));
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (restoreMembership) {
            var band = BandData.get((ServerLevel)level()).forHand(getUUID());
            syncBand(band, band == null ? null : band.hands.get(getUUID()));
            restoreMembership = false;
        }
        if (commander != null && tickCount % 20 == 0) {
            var data = BandData.get((ServerLevel)level());
            var band = data.owned(commander);
            var record = band == null ? null : band.hands.get(getUUID());
            if (record != null && !getName().getString().equals(record.name)) {
                record.name = getName().getString();
                data.setDirty();
            }
        }
        brain.tick();
        if (tickCount % 20 == 0 && commander != null && profession() == Profession.TRADER) trades.tick();
    }

    // Preserve vanilla name-tag persistence separately so dismissal restores the wanderer's prior state.
    @Override public boolean isPersistenceRequired() { return commander != null || super.isPersistenceRequired(); }
    @Override public boolean removeWhenFarAway(double distance) { return commander == null && !hasCustomName(); }

    public void syncBand(@Nullable Band band, @Nullable Member member) {
        boolean leaving = commander != null && (band == null || member == null);
        if (leaving || (member != null && member.profession != profession())) {
            jobs.returnCargo(this); brain.reset(); dropGear();
        }
        if (band == null || member == null) {
            commander = null;
            loyalty = 0;
            if (leaving) hunger = 0;
            return;
        }
        commander = band.commander; loyalty = member.loyalty; setProfession(member.profession); setTheme(member.theme);
        brain.updateOrder(band.effectiveOrder(getUUID()));
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (stack.is(Bandfolk.LEDGER.get()) || stack.is(Items.NAME_TAG) || stack.getItem() instanceof SpawnEggItem) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
        var band = BandData.get(serverPlayer.serverLevel()).forHand(getUUID());
        syncBand(band, band == null ? null : band.hands.get(getUUID()));
        if (commander == null) {
            if (stack.is(Items.EMERALD)) BandService.hire(serverPlayer, this, hand);
            else player.displayClientMessage(Component.translatable("hand.bandfolk.unhired"), true);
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

    @Override protected void doPush(Entity other) {
        if (commander != null || !(other instanceof Player)) super.doPush(other);
    }

    @Override public void push(Entity other) {
        if (commander != null || !(other instanceof Player)) super.push(other);
    }

    @Override public void setTarget(@Nullable LivingEntity target) {
        if (target == null || commander != null) super.setTarget(target);
    }

    private void dropGear() {
        for (var slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.CHEST}) {
            ItemStack gear = getItemBySlot(slot);
            if (!gear.isEmpty()) { setItemSlot(slot, ItemStack.EMPTY); spawnAtLocation(gear); }
        }
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        boolean hit = super.hurt(source, damage);
        if (hit && isAlive() && !level().isClientSide && source.getEntity() instanceof LivingEntity attacker)
            brain.attacked(attacker);
        return hit;
    }

    @Override public void die(DamageSource source) {
        if (!level().isClientSide && !dead) {
            jobs.dropCargo(this); dropGear();
            provisions.removeAllItems().forEach(this::spawnAtLocation);
            BandService.died(this);
        }
        super.die(source);
    }

    @Override protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recent) {
        super.dropCustomDeathLoot(source, looting, recent);
        if (random.nextBoolean()) spawnAtLocation(Items.EMERALD);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("nameIndex",entityData.get(NAME)); tag.putString("profession",profession().name());
        tag.putString("theme",theme.name()); if (commander != null) tag.putUUID("commander",commander);
        tag.putInt("loyalty",loyalty); tag.putInt("hunger",hunger);
        tag.put("Provisions", provisions.createTag()); brain.save(tag); jobs.save(tag); trades.save(tag);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(NAME, Mth.clamp(tag.getInt("nameIndex"),0,23));
        try { setProfession(Profession.valueOf(tag.getString("profession"))); } catch (IllegalArgumentException ignored) {}
        try { setTheme(TradeTheme.valueOf(tag.getString("theme"))); } catch (IllegalArgumentException ignored) {}
        commander = tag.hasUUID("commander") ? tag.getUUID("commander") : null;
        loyalty = Mth.clamp(tag.getInt("loyalty"),0,100); setHunger(tag.getInt("hunger"));
        provisions.fromTag(tag.getList("Provisions",Tag.TAG_COMPOUND)); brain.load(tag); jobs.load(tag); trades.load(tag);
        restoreMembership = true;
    }
}
