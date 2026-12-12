package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

public class SiteConsole extends DialBlock {
    private final boolean pump;

    public SiteConsole(boolean pump) {
        super(pump ? net.minecraft.world.level.material.PushReaction.NORMAL : net.minecraft.world.level.material.PushReaction.BLOCK);
        this.pump = pump;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false).setValue(FieldSite.ANNEX, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.LIT, FieldSite.ANNEX);
    }

    @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        String message = operate(state, level, pos, player, hand);
        player.displayClientMessage(Component.translatable("site.immersiveastra." + message), true);
        return ItemInteractionResult.CONSUME;
    }

    protected String operate(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand) {
        if (state.getValue(BlockStateProperties.LIT)) {
            if (!pump && !state.getValue(FieldSite.ANNEX) && level instanceof ServerLevel server)
                return ArchiveGuardian.activate(server, pos, state, player, player.getItemInHand(hand));
            if (pump) fillBasin(level, pos, state);
            return pump ? "water_running" : "archive_read";
        }
        if (!aligned(state, level, pos)) return pump ? "align_valves" : "align_mirrors";
        ItemStack held = player.getItemInHand(hand);
        if (pump && !held.is(Items.COPPER_INGOT)) return "need_copper";
        if (!level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, true))) return "retry";
        if (pump) {
            if (!player.getAbilities().instabuild) held.shrink(1);
            fillBasin(level, pos, state);
        }
        ItemStack reward = new ItemStack(pump ? Civilization.MEMBRANE.get() : Civilization.STANDARD.get());
        if (!player.getInventory().add(reward)) player.drop(reward, false);
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.3f);
        return pump ? "restored" : "decoded";
    }

    private static void fillBasin(Level level, BlockPos pos, BlockState state) {
        BlockPos outlet = pos.relative(state.getValue(FACING).getOpposite());
        BlockState basin = level.getBlockState(outlet);
        if (basin.is(Blocks.CAULDRON) || (basin.is(Blocks.WATER_CAULDRON) && basin.getValue(LayeredCauldronBlock.LEVEL) < 3)) {
            level.setBlockAndUpdate(outlet, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        }
    }

    protected boolean aligned(BlockState state, Level level, BlockPos pos) {
        Direction side = state.getValue(FACING).getClockWise();
        Block control = pump ? Civilization.VALVE.get() : Civilization.MIRROR.get();
        for (Direction outward : new Direction[]{side, side.getOpposite()}) {
            BlockState dial = level.getBlockState(pos.relative(outward, 3));
            if (!dial.is(control) || dial.getValue(FACING) != outward.getOpposite()) return false;
        }
        return true;
    }
}
