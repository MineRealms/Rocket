package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Exterior manipulator fitted to a collar. The drive is supplied as a tiered GT robot arm. */
final class CabinArm extends Block {
    CabinArm(){
        super(Properties.of().strength(4,10).sound(SoundType.METAL).noOcclusion().noLootTable()
                .lightLevel(s->s.getValue(BlockStateProperties.EXTENDED)?10:3));
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.EXTENDED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        b.add(BlockStateProperties.EXTENDED);
    }
}
