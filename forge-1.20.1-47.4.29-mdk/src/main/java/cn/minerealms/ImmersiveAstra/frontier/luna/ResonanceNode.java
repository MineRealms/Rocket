package cn.minerealms.ImmersiveAstra.frontier.luna;

import static cn.minerealms.ImmersiveAstra.frontier.luna.LunarResonance.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.registries.ForgeRegistries;

/** All fixed instruments expose their completion status to the field journal via LIT. */
class ResonanceNode extends Block {
    private static final int RADIUS = 7;
    private static final Direction[] ARMS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    ResonanceNode() {
        super(Properties.copy(Blocks.DEEPSLATE).strength(6f, 1200f).noLootTable()
                .pushReaction(PushReaction.BLOCK).lightLevel(s -> s.getValue(LIT) ? 15 : 2));
        registerDefaultState(defaultBlockState().setValue(LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                            InteractionHand hand, BlockHitResult hit) {
        if (level instanceof ServerLevel server && !player.isSpectator()) {
            var held = player.getItemInHand(hand);
            Component status;
            if (state.is(RELAY.get())) {
                if (!state.getValue(LIT)) server.setBlockAndUpdate(pos, state.setValue(LIT, true));
                play(server, pos, 2);
                status = message("relay");
            } else if (state.is(ATLAS.get())) {
                status = survey(server, pos, player, state);
            } else if (state.is(BENCH.get())) {
                status = study(server, pos, player, state, held);
            } else {
                status = operate(server, pos, player, WHISTLE.equals(ForgeRegistries.ITEMS.getKey(held.getItem())));
            }
            player.displayClientMessage(status, true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static Component survey(ServerLevel level, BlockPos pos, Player player, BlockState atlas) {
        if (atlas.getValue(LIT)) return message("city_ready");
        int connected = 0;
        for (int x : new int[]{-12,12}) for (int z : new int[]{-12,12}) {
            var relay = pos.offset(x, 0, z);
            if (!level.hasChunkAt(relay)) continue;
            var state = level.getBlockState(relay);
            if (state.is(RELAY.get()) && state.getValue(LIT)) connected++;
        }
        if (connected < 4) return message("district", connected);
        if (!level.setBlockAndUpdate(pos, atlas.setValue(LIT, true))) return message("broken");
        play(level, pos, 3);
        give(player, new ItemStack(ForgeRegistries.ITEMS.getValue(WHISTLE)));
        return message("city_ready");
    }

    static final class Bench extends ResonanceNode {
        static final BooleanProperty ROOT = BooleanProperty.create("root");

        Bench() {
            registerDefaultState(defaultBlockState().setValue(ROOT, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(ROOT);
        }
    }

    private static Component study(ServerLevel level, BlockPos pos, Player player, BlockState bench, ItemStack held) {
        if (bench.getValue(LIT)) return message("studied");
        boolean root = bench.getValue(Bench.ROOT);
        if (!id(root ? "silvermoss" : "dustroot").equals(ForgeRegistries.ITEMS.getKey(held.getItem()))) {
            return message(root ? "moss" : "root");
        }
        if (!level.setBlockAndUpdate(pos, bench.setValue(root ? LIT : Bench.ROOT, true))) return message("broken");
        if (!player.getAbilities().instabuild) held.shrink(1);
        play(level, pos, root ? 3 : 1);
        if (!root) return message("moss");
        give(player, new ItemStack(ForgeRegistries.ITEMS.getValue(id("silvermoss_spores")), 2));
        give(player, new ItemStack(ForgeRegistries.ITEMS.getValue(id("dustroot_seeds")), 2));
        return message("studied");
    }

    // The forks occupy the four diagonal crypts, seven blocks along each axis from the table.
    private static BlockPos diagonal(BlockPos from, Direction arm) {
        return from.relative(arm, RADIUS).relative(arm.getClockWise(), RADIUS);
    }

    private static Component operate(ServerLevel level, BlockPos pos, Player player, boolean solo) {
        BlockPos center = pos;
        if (level.getBlockState(pos).is(FORK.get())) {
            for (Direction dir : ARMS) {
                BlockPos candidate = diagonal(pos, dir);
                if (level.hasChunkAt(candidate) && level.getBlockState(candidate).is(HEART.get())) {
                    center = candidate;
                    break;
                }
            }
        }
        var table = level.getBlockState(center);
        if (!table.is(HEART.get())) return message("broken");
        var forks = new BlockPos[4];
        int struck = -1;
        for (int i = 0; i < forks.length; i++) {
            forks[i] = diagonal(center, ARMS[i]);
            if (!level.hasChunkAt(forks[i]) || !level.getBlockState(forks[i]).is(FORK.get())) return message("broken");
            if (forks[i].equals(pos)) struck = i;
        }

        if (table.getValue(LIT)) {
            for (int i = 0; i < forks.length; i++) if (struck < 0 || struck == i) play(level, forks[i], i);
            return message("record");
        }
        int active = 0;
        for (int i = 0; i < forks.length; i++) {
            var state = level.getBlockState(forks[i]);
            // Leave the opposite arm untouched. A village whistle isolates the struck fork.
            if (struck >= 0 && (solo ? i == struck : i != (struck+2)%4)) {
                state = state.cycle(LIT);
                level.setBlockAndUpdate(forks[i], state);
                if (state.getValue(LIT)) play(level, forks[i], i);
            }
            if (state.getValue(LIT)) active++;
        }
        if (active < 4) return message(solo && struck >= 0 ? "solo" : "progress", active);
        if (struck >= 0) return message("ready");
        if (!level.setBlockAndUpdate(center, table.setValue(LIT, true))) return message("broken");
        for (int i = 0; i < forks.length; i++) play(level, forks[i], i);
        give(player, new ItemStack(CHIME.get(), 4));
        give(player, new ItemStack(ForgeRegistries.ITEMS.getValue(SHARD)));
        return message("complete");
    }

    private static void give(Player player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }
}
