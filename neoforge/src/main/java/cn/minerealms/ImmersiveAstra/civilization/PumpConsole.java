package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

public final class PumpConsole extends SiteConsole {
    public static final BooleanProperty VENTED = BooleanProperty.create("vented");

    public PumpConsole() {
        super(true);
        registerDefaultState(defaultBlockState().setValue(VENTED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(VENTED);
    }

    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(BlockStateProperties.LIT) || state.getValue(VENTED) || random.nextInt(4) != 0) return;
        BlockPos drain = pos.relative(state.getValue(FACING).getOpposite());
        if (!level.getBlockState(drain).is(Blocks.CAULDRON)) return;
        level.addParticle(ParticleTypes.SPLASH, drain.getX() + 0.5, drain.getY() + 0.85, drain.getZ() + 0.5, 0, 0.06, 0);
        if (random.nextInt(4) == 0) level.playLocalSound(drain.getX() + 0.5, drain.getY(), drain.getZ() + 0.5,
                SoundEvents.SILVERFISH_STEP, SoundSource.BLOCKS, 0.6f, 0.65f, false);
    }

    @Override protected String operate(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand) {
        boolean armed = !state.getValue(BlockStateProperties.LIT) && !state.getValue(VENTED);
        if (armed && player.getItemInHand(hand).isEmpty() && aligned(state, level, pos)) {
            if (!player.isShiftKeyDown()) return "brine_warning";
            level.setBlockAndUpdate(pos, state.setValue(VENTED, true));
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.45f, 1.5f);
            return "brine_vented";
        }
        String result = super.operate(state, level, pos, player, hand);
        if (armed && level instanceof ServerLevel server && level.getBlockState(pos).getValue(BlockStateProperties.LIT)
                && server.getDifficulty() != Difficulty.PEACEFUL && server.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) {
            var drain = pos.relative(state.getValue(FACING).getOpposite());
            if (level.getBlockState(drain).is(Blocks.WATER_CAULDRON) && release(server, drain, player)) return "brine_startled";
        }
        return result;
    }

    private boolean release(ServerLevel level, BlockPos drain, Player player) {
        int count = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos feet = drain.relative(side);
            if (!level.hasChunkAt(feet) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) continue;
            var swarm = Civilization.SALT_SWARM.get().create(level);
            if (swarm == null) continue;
            swarm.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, level.random.nextFloat() * 360, 0);
            if (!level.noCollision(swarm)) continue;
            swarm.disturb(player);
            if (level.addFreshEntity(swarm) && ++count == 3) break;
        }
        return count > 0;
    }
}
