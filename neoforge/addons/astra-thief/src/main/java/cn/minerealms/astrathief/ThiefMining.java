package cn.minerealms.astrathief;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Shared by escape, tunnelling and lid clearing. Tools never replace the displayed loot. */
final class ThiefMining {
    private static final float TNT_POWER = 4.0F;

    private ThiefMining() {}

    static boolean breakable(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0 || ThiefStorage.protectedBlock(state)
                || ThiefStorage.protectedLand(level, pos)) return false;
        // Vanilla Explosion.explode's strongest initial ray, before any distance loss.
        // Only query the contextual Forge resistance. Never run an explosion.
        var context = new Explosion(level, null, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5,
                TNT_POWER, false, Explosion.BlockInteraction.DESTROY);
        float resistance = state.getExplosionResistance(level, pos, context);
        return (resistance + .3F) * .3F < TNT_POWER * 1.3F;
    }

    @Nullable static BlockPos tanglingWeb(ServerLevel level, BlockPos feet) {
        if (level.getBlockState(feet).is(Blocks.COBWEB)) return feet;
        return level.getBlockState(feet.above()).is(Blocks.COBWEB) ? feet.above() : null;
    }

    static ItemStack tool(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.hasBlockEntity() || state.is(BlockTags.WOODEN_DOORS) || !state.getFluidState().isEmpty()
                || !breakable(level, pos, state)) return ItemStack.EMPTY;
        var shears = Items.SHEARS.getDefaultInstance();
        var item = shears.getDestroySpeed(state) > 1 || shears.isCorrectToolForDrops(state) ? Items.SHEARS
                : state.is(BlockTags.MINEABLE_WITH_AXE) ? Items.IRON_AXE
                : state.is(BlockTags.MINEABLE_WITH_SHOVEL) ? Items.IRON_SHOVEL
                : state.is(BlockTags.MINEABLE_WITH_HOE) ? Items.IRON_HOE : Items.IRON_PICKAXE;
        // As for a player, a harvest-level requirement affects speed and drops, not removal.
        return new ItemStack(item);
    }

    static int ticks(ServerLevel level, BlockPos pos, BlockState state, ItemStack tool) {
        int effort = harvestable(state, tool) ? 24 : 80;
        return Math.max(10, (int)Math.ceil(effort * state.getDestroySpeed(level, pos) / tool.getDestroySpeed(state)));
    }

    static boolean harvestable(BlockState state, ItemStack tool) {
        return !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
    }
}
