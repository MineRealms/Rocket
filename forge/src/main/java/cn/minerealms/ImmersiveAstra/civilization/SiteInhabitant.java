package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class SiteInhabitant extends PathfinderMob implements ResidentBehavior.Resident {
    private static final ResourceLocation COBBLE = ResourceLocation.fromNamespaceAndPath("gcyr", "cobbled_martian_rock");

    private BlockPos workstation;
    private String workstationDimension;
    private long nextStationSearch;
    private final ResidentBehavior resident;

    public SiteInhabitant(EntityType<? extends SiteInhabitant> type, Level level) {
        super(type, level);
        if (isResident()) resident = new ResidentBehavior(this, ResidentBehavior.Community.MARTIAN, ResidentBehavior.Role.CIVILIAN);
        else if (type == Civilization.MENDER.get())
            resident = new ResidentBehavior(this, ResidentBehavior.Community.LUNAR, ResidentBehavior.Role.MACHINE);
        else if (type == Civilization.SENTRY.get())
            resident = new ResidentBehavior(this, ResidentBehavior.Community.LUNAR, ResidentBehavior.Role.GUARD);
        else resident = null;
        if (resident != null) resident.install(goalSelector, 3);
    }

    @Override public ResidentBehavior residentBehavior() { return resident; }

    @Override public void aiStep() {
        if (resident != null) updateSwingTime();
        super.aiStep();
    }

    static AttributeSupplier.Builder attributes(EntityType<?> type) {
        boolean sentry = type == Civilization.SENTRY.get();
        boolean lurker = type == Civilization.LURKER.get();
        return createMobAttributes().add(Attributes.MAX_HEALTH, sentry ? 30 : 18)
                .add(Attributes.MOVEMENT_SPEED, lurker ? 0.31 : 0.22)
                .add(Attributes.FOLLOW_RANGE, lurker ? 5 : 10)
                .add(Attributes.ATTACK_DAMAGE, sentry ? 4 : 3);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        if (getType() == Civilization.SENTRY.get() || getType() == Civilization.LURKER.get()) {
            targetSelector.addGoal(1, getType() == Civilization.SENTRY.get()
                    ? new ResidentBehavior.TallEnemyTargetGoal<>(this, Player.class, 10,
                            target -> level().getDifficulty() != Difficulty.PEACEFUL)
                    : new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                            target -> level().getDifficulty() != Difficulty.PEACEFUL));
            goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, false));
        } else {
            if (isResident()) goalSelector.addGoal(3, new MoveTowardsRestrictionGoal(this, 0.8));
            else goalSelector.addGoal(1, new PanicGoal(this, 1.25));
        }
        if (getType() != Civilization.LURKER.get()) goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.65));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 7));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (isResident() && (tickCount + getId()) % 40 == 0
                && (workstation!=null || level().getGameTime()>=nextStationSearch
                && cn.minerealms.ImmersiveAstra.storage.NpcLifeMap.survey(this))) resolveWorkstation();
        if ((tickCount+getId()) % 100 != 0 || getType() != Civilization.MENDER.get() || getTarget() != null || resident.busy()) return;
        if (!hasRestriction()) restrictTo(blockPosition(), 10);
        BlockPos origin = blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-5,-1,-5), origin.offset(5,1,5))) {
            if (!level().hasChunkAt(pos) || !level().getBlockState(pos).is(Civilization.MIRROR.get())) continue;
            if (pos.closerToCenterThan(position(), 2.5)) {
                ((ServerLevel)level()).sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        pos.getX()+0.5, pos.getY()+1.05, pos.getZ()+0.5, 4, 0.15, 0.05, 0.15, 0.02);
            } else getNavigation().moveTo(pos.getX()+0.5, pos.getY()+1, pos.getZ()+0.5, 0.85);
            break;
        }
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!isResident() || getTarget() != null || isSleeping()) return super.mobInteract(player, hand);
        if (level().isClientSide) return InteractionResult.SUCCESS;
        var station = resolveWorkstation();
        String reply = "worker_off_duty";
        if (station != null && workstation.closerToCenterThan(position(), 16)) {
            var payment = player.getItemInHand(hand);
            if (getType() == Civilization.ENGINEER.get() && hand == InteractionHand.MAIN_HAND
                    && (payment.is(Items.EMERALD) || player.isShiftKeyDown() && payment.isEmpty())) {
                reply = "collector_offer";
                if (payment.getCount() >= 24) {
                    exchange(player, payment, 24, FrontierGear.COLLECTOR.get(), 1);
                    reply = "collector_traded";
                }
            } else reply = isSpecialist() ? specialistReply(station, player, hand) : pumpReply(station, player, hand);
        }
        player.displayClientMessage(Component.translatable("site.immersiveastra." + reply), true);
        return InteractionResult.CONSUME;
    }

    private boolean isSpecialist() {
        return getType() == Civilization.ICE_FACTOR.get() || getType() == Civilization.VENT_MECHANIC.get();
    }

    private boolean isResident() {
        return isSpecialist() || getType() == Civilization.ENGINEER.get() || getType() == Civilization.PORTER.get();
    }

    private String specialistReply(BlockState station, Player player, InteractionHand hand) {
        boolean ice = getType() == Civilization.ICE_FACTOR.get();
        if (!station.getValue(BlockStateProperties.LIT)) {
            return ice ? "ice_sample_hint" : "vent_power_hint";
        }
        ItemStack payment = player.getItemInHand(hand);
        if (COBBLE.equals(ForgeRegistries.ITEMS.getKey(payment.getItem())) && payment.getCount() >= 4) {
            exchange(player, payment, 4, ice ? Items.BAKED_POTATO : Items.TORCH, ice ? 1 : 4);
            return ice ? "ice_supplied" : "vent_supplied";
        }
        return ice ? "ice_offer" : "vent_offer";
    }

    private String pumpReply(BlockState station, Player player, InteractionHand hand) {
        if (station.is(Civilization.HOOFPRINTS.get())) return "trail_porter";
        if (station.is(Civilization.MANIFEST.get())) return "cold_store_porter";
        boolean engineer = getType() == Civilization.ENGINEER.get();
        if (station.getValue(BlockStateProperties.LIT)) {
            if (engineer) return "water_running";
            ItemStack payment = player.getItemInHand(hand);
            if (payment.is(Items.CLAY_BALL) && payment.getCount() >= 3) {
                exchange(player, payment, 3, Items.BREAD, 1);
                return "traded";
            }
            return "trade_offer";
        }
        if (!engineer) return "porter";
        Direction left = station.getValue(DialBlock.FACING).getClockWise();
        BlockPos leftPos = workstation.relative(left, 3);
        BlockPos rightPos = workstation.relative(left.getOpposite(), 3);
        if (!level().hasChunkAt(leftPos) || !level().hasChunkAt(rightPos)) return "engineer";
        BlockState leftValve = level().getBlockState(leftPos);
        BlockState rightValve = level().getBlockState(rightPos);
        if (!leftValve.is(Civilization.VALVE.get()) || !rightValve.is(Civilization.VALVE.get())) return "engineer_missing_valve";
        boolean leftOK = leftValve.getValue(DialBlock.FACING) == left.getOpposite();
        boolean rightOK = rightValve.getValue(DialBlock.FACING) == left;
        if (leftOK && rightOK) return station.getValue(PumpConsole.VENTED) ? "need_copper" : "brine_warning";
        if (leftOK) return "engineer_turn_right";
        if (rightOK) return "engineer_turn_left";
        return "engineer";
    }

    private boolean acceptsWorkstation(BlockState state) {
        if (getType() == Civilization.ICE_FACTOR.get()) return state.is(Civilization.MANIFEST.get());
        if (getType() == Civilization.VENT_MECHANIC.get()) return state.is(Civilization.GOVERNOR.get());
        return state.is(Civilization.PUMP.get()) ||
                (getType() == Civilization.PORTER.get()
                        && (state.is(Civilization.MANIFEST.get()) || state.is(Civilization.HOOFPRINTS.get())));
    }

    // A sleeping chunk is not a missing workstation. Keep the binding without loading it.
    private BlockState resolveWorkstation() {
        String dimension = level().dimension().location().toString();
        if (workstation != null) {
            if (dimension.equals(workstationDimension)) {
                if (!level().hasChunkAt(workstation)) return null;
                BlockState state = level().getBlockState(workstation);
                if (acceptsWorkstation(state)) return state;
            }
            workstation = null;
            workstationDimension = null;
            clearRestriction();
        }
        long now = level().getGameTime();
        if (now < nextStationSearch) return null;
        nextStationSearch = now + 200 + Math.floorMod(getId(), 100);
        for (BlockPos pos : BlockPos.withinManhattan(blockPosition(), 14, 3, 14)) {
            if (!level().hasChunkAt(pos)) continue;
            var state = level().getBlockState(pos);
            if (!acceptsWorkstation(state)) continue;
            workstation = pos.immutable();
            workstationDimension = dimension;
            restrictTo(workstation, 6);
            return state;
        }
        return null;
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (workstation != null) {
            tag.putLong("AstraWorkstation", workstation.asLong());
            tag.putString("AstraWorkDimension", workstationDimension);
        }
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("AstraWorkstation", Tag.TAG_LONG) && tag.contains("AstraWorkDimension", Tag.TAG_STRING)) {
            workstation = BlockPos.of(tag.getLong("AstraWorkstation"));
            workstationDimension = tag.getString("AstraWorkDimension");
            if (workstationDimension.equals(level().dimension().location().toString())) restrictTo(workstation, 6);
        }
    }

    private static void exchange(Player player, ItemStack payment, int cost, Item supplies, int count) {
        if (!player.getAbilities().instabuild) payment.shrink(cost);
        ItemStack reward = new ItemStack(supplies, count);
        if (!player.getInventory().add(reward)) player.drop(reward, false);
    }
}
