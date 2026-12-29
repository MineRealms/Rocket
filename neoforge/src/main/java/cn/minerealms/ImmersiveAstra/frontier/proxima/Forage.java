package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.environment.industry.ServiceBlocks;
import cn.minerealms.ImmersiveAstra.fauna.RedlightSkimmer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.event.EventHooks;

public final class Forage extends BushBlock {
    @Override public com.mojang.serialization.MapCodec<Forage> codec() { return com.mojang.serialization.MapCodec.unit(this); }
    static final IntegerProperty AGE = BlockStateProperties.AGE_2;
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 12, 14);
    private final boolean fungus;

    Forage(boolean fungus) {
        super(Properties.of().mapColor(MapColor.PLANT).noCollission().instabreak().randomTicks().sound(SoundType.GRASS)
                .lightLevel(s -> fungus ? 1 + s.getValue(AGE) * 2 : 0));
        this.fungus = fungus;
        registerDefaultState(defaultBlockState().setValue(AGE, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AGE);
    }

    @Override protected boolean mayPlaceOn(BlockState state, BlockGetter reader, BlockPos pos) {
        return state.is(ProximaFrontier.SOIL) || super.mayPlaceOn(state, reader, pos);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override public boolean isRandomlyTicking(BlockState state) { return state.getValue(AGE) < 2; }

    @Override public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextInt(4) == 0 && state.getValue(AGE) < 2 && (!fungus || level.getRawBrightness(pos, 0) <= 10
                || level.getBlockState(pos.below()).is(ProximaFrontier.SOIL)))
            level.setBlock(pos, state.cycle(AGE), Block.UPDATE_CLIENTS);
    }

    @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        boolean restore = level.dimension().location().equals(ProximaFrontier.PLANET)
                && player.getMainHandItem().is(ServiceBlocks.COOLANT.get());
        if (hand != InteractionHand.MAIN_HAND || (state.getValue(AGE) < 2 && !restore)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level instanceof ServerLevel server) Habitat.harvest(server, pos, state, player, fungus);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Short local checks, staggered by entity id. Never request distant chunks or consume the plant itself. */
    public static void visit(Mob mob, boolean fungus) {
        if (!(mob.level() instanceof ServerLevel level) || (mob.tickCount + mob.getId()) % 100 != 0) return;
        boolean pollinating = mob instanceof RedlightSkimmer;
        var plant = fungus ? ProximaFrontier.FUNGUS.get() : ProximaFrontier.SHRUB.get();
        var here = mob.blockPosition();
        for (var pos : BlockPos.betweenClosed(here.offset(-1, pollinating ? -3 : -1, -1), here.offset(1, 0, 1))) {
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (!state.is(plant)) continue;
            int age = state.getValue(AGE);
            if (pollinating ? age == 2 : age < 2 || mob.getHealth() >= mob.getMaxHealth()) continue;
            if (!EventHooks.canEntityGrief(level, mob)) return;
            if (!level.setBlock(pos, state.setValue(AGE, pollinating ? age + 1 : 0), Block.UPDATE_CLIENTS)) return;
            Habitat.visit(level, pos, pollinating);
            if (!pollinating) mob.heal(3);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX()+.5, pos.getY()+.7, pos.getZ()+.5, 3, .25, .1, .25, .01);
            return;
        }
    }
}
