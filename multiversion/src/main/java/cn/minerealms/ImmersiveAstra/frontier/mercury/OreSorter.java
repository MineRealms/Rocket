package cn.minerealms.ImmersiveAstra.frontier.mercury;

import static cn.minerealms.ImmersiveAstra.frontier.mercury.MercuryFrontier.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

/** Two lateral radiators flank a rigid sorting line. The front arrow points at the output barrel. */
final class OreSorter extends HorizontalDirectionalBlock {
    @Override public com.mojang.serialization.MapCodec<OreSorter> codec() { return com.mojang.serialization.MapCodec.unit(this); }
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    private final boolean fin;

    OreSorter(boolean fin) {
        super(Properties.of().mapColor(MapColor.METAL).strength(3.5f, 7).requiresCorrectToolForDrops()
                .sound(SoundType.METAL).lightLevel(s -> s.getValue(LIT) ? 10 : 0));
        this.fin = fin;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(level instanceof ServerLevel server)) return ItemInteractionResult.SUCCESS;
        if (fin) {
            boolean open = !state.getValue(LIT);
            level.setBlockAndUpdate(pos, state.setValue(LIT, open));
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, .6f, open ? 1.2f : .7f);
            DeltaMob.tell(player, open ? "vented" : "closed");
        } else {
            String reason = check(server, pos, state);
            var item = player.getItemInHand(hand);
            if (reason != null) DeltaMob.tell(player, reason);
            else if (state.getValue(LIT)) DeltaMob.tell(player, level.hasNeighborSignal(pos) ? "paused" : "working");
            else if (!item.is(FERRULE.get())) DeltaMob.tell(player, "ferrule");
            else if (server.setBlockAndUpdate(pos, state.setValue(LIT, true))) {
                if (!player.getAbilities().instabuild) item.shrink(1);
                resetDrives(server, pos);
                DeltaMob.tell(player, "working");
                server.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1, .7f);
                server.scheduleTick(pos, this, 100);
            }
        }
        return ItemInteractionResult.CONSUME;
    }

    static void resetDrives(ServerLevel server, BlockPos pos) {
        for (var drill : server.getEntities(DRILL.get(), new AABB(pos).inflate(12, 5, 12), DeltaMob::isAlive))
            drill.resetDrive(pos);
    }

    private static String check(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.dimension().equals(MERCURY)) return "wrong_planet";
        Direction face = state.getValue(FACING);
        for (var side : new Direction[]{face.getClockWise(), face.getCounterClockWise()}) {
            if (!level.hasChunkAt(pos.relative(side, 3))) return "fins";
            var radiator = level.getBlockState(pos.relative(side, 3));
            if (!radiator.is(FIN.get()) || !radiator.getValue(LIT)
                    || !level.getBlockState(pos.relative(side)).is(BUS.get())
                    || !level.getBlockState(pos.relative(side, 2)).is(BUS.get())) return "fins";
        }
        if (!level.hasChunkAt(pos.relative(face)) || !level.hasChunkAt(pos.relative(face.getOpposite()))
                || !(level.getBlockEntity(pos.relative(face)) instanceof BarrelBlockEntity)
                || !(level.getBlockEntity(pos.relative(face.getOpposite())) instanceof BarrelBlockEntity)) return "barrels";
        return null;
    }

    @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (fin || !state.getValue(LIT)) return;
        if (!level.hasNeighborSignal(pos) && check(level, pos, state) == null) {
            var face = state.getValue(FACING);
            var input = (BarrelBlockEntity) level.getBlockEntity(pos.relative(face.getOpposite()));
            var output = (BarrelBlockEntity) level.getBlockEntity(pos.relative(face));
            if (batch(input, output)) level.playSound(null, pos, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, .5f, .65f);
        }
        level.scheduleTick(pos, this, 100);
    }

    static boolean batch(BarrelBlockEntity input, BarrelBlockEntity output) {
        // Never discard feed when the receiving barrel is full.
        if (input == null || output == null || input == output)
            return false;
        var grit = new ItemStack(SAMPLE.get());
        for (int i = 0; i < input.getContainerSize(); i++) {
            var source = input.getItem(i);
            if (source.getCount() < 2 || !DeltaMob.isFeed(source)) continue;
            for (int j = 0; j < output.getContainerSize(); j++) {
                var stored = output.getItem(j);
                if (!stored.isEmpty() && (!ItemStack.isSameItemSameComponents(stored, grit)
                        || stored.getCount() >= stored.getMaxStackSize())) continue;
                input.removeItem(i, 2);
                grit.setCount(stored.getCount() + 1);
                output.setItem(j, grit);
                input.setChanged();
                output.setChanged();
                return true;
            }
            return false;
        }
        return false;
    }
}
