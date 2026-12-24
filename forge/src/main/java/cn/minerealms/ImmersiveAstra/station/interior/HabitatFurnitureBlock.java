package cn.minerealms.ImmersiveAstra.station.interior;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

class HabitatFurnitureBlock extends HabitatFurniture {
    HabitatFurnitureBlock(Kind kind) { super(kind); }

    static Block create(Kind kind) {
        return switch (kind) {
            case LOCKER, CRATE -> new HabitatStorage.Unit(kind);
            case PLANTER -> new Planter();
            case SWITCH -> new Switch();
            default -> new HabitatFurnitureBlock(kind);
        };
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        return interact(state, level, pos, player, player.getItemInHand(hand));
    }

    private static final class Planter extends HabitatFurnitureBlock {
        Planter() { super(Kind.PLANTER); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STAGE);
        }
    }

    private static final class Switch extends HabitatFurnitureBlock {
        Switch() { super(Kind.SWITCH); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(POWERED);
        }
    }
}
