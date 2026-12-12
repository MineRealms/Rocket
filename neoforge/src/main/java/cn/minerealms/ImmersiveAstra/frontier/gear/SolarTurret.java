package cn.minerealms.ImmersiveAstra.frontier.gear;

import java.util.Comparator;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class SolarTurret extends BlockEntity {
    private static final int AMMO_CAPACITY = 64;
    private static final int RANGE = 18;
    private final int phase;
    private int charge;
    private int powder;
    private UUID owner;

    SolarTurret(BlockPos pos, BlockState state) {
        super(FrontierGear.TURRET_ENTITY.get(), pos, state);
        phase = Math.floorMod(Mth.getSeed(pos.getX(), pos.getY(), pos.getZ()), 48);
    }

    static void tick(Level level, BlockPos pos, BlockState state, SolarTurret turret) {
        if (!(level instanceof ServerLevel server)) return;
        long time = level.getGameTime() + turret.phase;
        if (time % SolarBeam.CHARGE_INTERVAL == 0 && turret.charge < SolarBeam.CAPACITY && SolarBeam.sunny(level, pos.above())) {
            turret.charge++;
            turret.setChanged();
        }
        if (time % 16 == 0 && turret.charge > 0 && turret.powder > 0 && level.getDifficulty() != Difficulty.PEACEFUL)
            turret.defend(server, pos);
    }

    private void defend(ServerLevel level, BlockPos pos) {
        var player = owner == null ? null : level.getPlayerByUUID(owner);
        var from = Vec3.atBottomCenterOf(pos).add(0, 1.12, 0);
        var candidates = level.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(RANGE),
                mob -> hostile(mob, player) && from.distanceToSqr(mob.position()) <= RANGE * RANGE);
        candidates.sort(Comparator.comparingDouble(mob -> from.distanceToSqr(mob.position())));
        for (var mob : candidates.stream().limit(4).toList()) {
            var hit = SolarBeam.trace(level, null, from, mob.getBoundingBox().getCenter());
            if (!(hit.target() instanceof Mob target) || !hostile(target, player)) continue;
            powder--;
            charge--;
            setChanged();
            SolarBeam.fire(level, from, hit, player == null ? level.damageSources().magic()
                    : level.damageSources().playerAttack(player), player);
            break;
        }
    }

    private static boolean hostile(Mob mob, @Nullable Player owner) {
        return mob instanceof Enemy && mob.isAlive() && !mob.isSpectator()
                && (owner == null || !owner.isAlliedTo(mob))
                && (!(mob instanceof NeutralMob neutral) || owner != null && neutral.isAngryAt(owner));
    }

    void setOwner(LivingEntity entity) {
        if (entity instanceof Player player) {
            owner = player.getUUID();
            setChanged();
        }
    }

    void loadPowder(Player player, ItemStack stack) {
        int added = Math.min(AMMO_CAPACITY - powder, stack.getCount());
        if (added == 0) return;
        powder += added;
        if (!player.getAbilities().instabuild) stack.shrink(added);
        setChanged();
    }

    void dropPowder() {
        if (level == null || powder == 0) return;
        Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), new ItemStack(Items.GUNPOWDER, powder));
        powder = 0;
        setChanged();
    }

    @Override protected void saveAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.saveAdditional(data, registries);
        data.putInt("Charge", charge);
        data.putInt("Powder", powder);
        if (owner != null) data.putUUID("Owner", owner);
    }

    @Override public void loadAdditional(CompoundTag data, HolderLookup.Provider registries) {
        super.loadAdditional(data, registries);
        charge = Mth.clamp(data.getInt("Charge"), 0, SolarBeam.CAPACITY);
        powder = Mth.clamp(data.getInt("Powder"), 0, AMMO_CAPACITY);
        owner = data.hasUUID("Owner") ? data.getUUID("Owner") : null;
    }

    static final class TurretBlock extends BaseEntityBlock {
    @Override public com.mojang.serialization.MapCodec<TurretBlock> codec() { return com.mojang.serialization.MapCodec.unit(this); }
        TurretBlock(Properties properties) { super(properties); }

        @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SolarTurret(pos, state); }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide ? null : createTickerHelper(type, FrontierGear.TURRET_ENTITY.get(), SolarTurret::tick);
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
            if (level.getBlockEntity(pos) instanceof SolarTurret turret) turret.setOwner(placer);
        }

        @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (player.isSpectator()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            var stack = player.getItemInHand(hand);
            if (!stack.is(Items.GUNPOWDER) && hand != InteractionHand.MAIN_HAND) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof SolarTurret turret) {
                if (stack.is(Items.GUNPOWDER)) turret.loadPowder(player, stack);
                else if (player.isShiftKeyDown() && stack.isEmpty()) turret.dropPowder();
                player.displayClientMessage(Component.translatable("gear.immersiveastra.turret_status",
                        turret.charge, SolarBeam.CAPACITY, turret.powder, AMMO_CAPACITY), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof SolarTurret turret)
                turret.dropPowder();
            super.onRemove(state, level, pos, next, moving);
        }
    }
}
