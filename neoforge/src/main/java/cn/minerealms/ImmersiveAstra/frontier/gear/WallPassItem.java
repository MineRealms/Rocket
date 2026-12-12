package cn.minerealms.ImmersiveAstra.frontier.gear;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

final class WallPassItem extends Item {
    private static final int MAX_THICKNESS = 4;

    WallPassItem() { super(new Properties().durability(64)); }

    @Override public boolean isValidRepairItem(ItemStack stack, ItemStack repair) {
        return repair.is(Items.ENDER_PEARL);
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var level = context.getLevel();
        if (context.getClickedFace().getAxis().isVertical()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(context.getPlayer() instanceof ServerPlayer player) || player.isPassenger()
                || player.getCooldowns().isOnCooldown(this)) return InteractionResult.FAIL;
        var spot = findExit(level, player, context.getClickedPos(), context.getClickedFace());
        if (spot == null) {
            player.displayClientMessage(Component.translatable("gear.immersiveastra.wall_no_exit"), true);
            return InteractionResult.FAIL;
        }
        level.playSound(null, player.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, .75f, 1);
        player.teleportTo(spot.x, spot.y, spot.z);
        player.resetFallDistance();
        context.getItemInHand().hurtAndBreak(1, player, LivingEntity.getSlotForHand(context.getHand()));
        player.getCooldowns().addCooldown(this, 25);
        level.playSound(null, player.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, .75f, 1.1f);
        return InteractionResult.CONSUME;
    }

    @Nullable static Vec3 findExit(Level level, Player player, BlockPos clicked, Direction face) {
        if (face.getAxis().isVertical() || !level.hasChunkAt(clicked)
                || level.getBlockState(clicked).getCollisionShape(level, clicked).isEmpty()) return null;
        int feetY = player.getBlockY();
        if (Math.abs(clicked.getY() - feetY) > 1) return null;
        var wall = new BlockPos(clicked.getX(), feetY, clicked.getZ());
        for (int depth = 1; depth <= MAX_THICKNESS; depth++) {
            var feet = wall.relative(face.getOpposite(), depth);
            if (!level.hasChunkAt(feet) || !level.getWorldBorder().isWithinBounds(feet)) return null;
            var target = Vec3.atBottomCenterOf(feet);
            var body = player.getBoundingBox().move(target.subtract(player.position()));
            if (level.getBlockCollisions(player, body).iterator().hasNext()) continue;
            var floor = feet.below();
            var floorState = level.getBlockState(floor);
            if (!level.noCollision(player, body) || !level.getFluidState(feet).isEmpty()
                    || !level.getFluidState(feet.above()).isEmpty() || !level.getFluidState(floor).isEmpty()
                    || level.getBlockState(feet).is(BlockTags.FIRE) || level.getBlockState(feet.above()).is(BlockTags.FIRE)
                    || floorState.is(Blocks.MAGMA_BLOCK) || floorState.is(Blocks.CACTUS)
                    || !floorState.isFaceSturdy(level, floor, Direction.UP)) return null;
            return target;
        }
        return null;
    }
}
