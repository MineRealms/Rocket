package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.chunk.LevelChunk;

/** The four neighbours in the face plane select its CTM tile. The axial neighbour hides the face. */
final class StationWindow extends Block {
    StationWindow(BlockBehaviour.Properties properties) {
        super(properties);
        var initial=stateDefinition.any();
        for(var direction:Direction.values()) initial=initial.setValue(link(direction),false);
        registerDefaultState(initial);
    }
    private static BooleanProperty link(Direction d){return PipeBlock.PROPERTY_BY_DIRECTION.get(d);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        for(var d:Direction.values())builder.add(link(d));
    }
    @Override public boolean skipRendering(BlockState state,BlockState other,Direction face){
        return other.is(this) || super.skipRendering(state,other,face);
    }
    @Override public float getShadeBrightness(BlockState state,BlockGetter level,BlockPos pos){return 1f;}
    @Override public boolean propagatesSkylightDown(BlockState state,BlockGetter level,BlockPos pos){return true;}
    @Override public BlockState updateShape(BlockState state,Direction face,BlockState neighbor,
                                            LevelAccessor level,BlockPos pos,BlockPos other){
        return state.setValue(link(face),neighbor.is(this));
    }
    private BlockState joined(BlockState state,Level level,BlockPos pos){
        for(var d:Direction.values()){
            var next=pos.relative(d);
            if(level.hasChunkAt(next))state=state.setValue(link(d),level.getBlockState(next).is(this));
        }
        return state;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        return joined(defaultBlockState(),c.getLevel(),c.getClickedPos());
    }
    @Override public void onPlace(BlockState state,Level level,BlockPos pos,BlockState before,boolean moving){
        if(!before.is(this) && !level.isClientSide)level.scheduleTick(pos,this,1);
    }
    @Override public void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean moving){
        super.onRemove(state,level,pos,next,moving);
        if(next.is(this) || level.isClientSide)return;
        for(var d:Direction.values()){
            var n=pos.relative(d);
            if(level.hasChunkAt(n)&&level.getBlockState(n).is(this))level.scheduleTick(n,this,1);
        }
    }
    @Override public void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){
        // Bulk world placement uses UPDATE_CLIENTS. Reconcile both ends without loading adjacent chunks.
        var current=joined(state,level,pos);
        if(current!=state)level.setBlock(pos,current,Block.UPDATE_CLIENTS);
        for(var d:Direction.values()){
            var next=pos.relative(d);
            if(!level.hasChunkAt(next))continue;
            var n=level.getBlockState(next);
            if(n.is(this)&&!n.getValue(link(d.getOpposite())))
                level.setBlock(next,n.setValue(link(d.getOpposite()),true),Block.UPDATE_CLIENTS);
        }
    }
    // Rebuild the links of legacy windows once when a populated chunk becomes available.
    static void loaded(ServerLevel level,LevelChunk chunk){
        for(int i=0;i<chunk.getSections().length;i++){
            var section=chunk.getSection(i);
            if(section.hasOnlyAir()||!section.maybeHas(s->s.getBlock() instanceof StationWindow))continue;
            int y0=chunk.getSectionYFromSectionIndex(i)*16;
            var start=chunk.getPos().getBlockAt(0,y0,0);
            var server=level.getServer();
            server.tell(new TickTask(server.getTickCount(),()->{
                if(level.getChunkSource().getChunkNow(chunk.getPos().x,chunk.getPos().z)!=chunk)return;
                for(int x=0;x<16;x++)for(int y=0;y<16;y++)for(int z=0;z<16;z++)
                    if(section.getBlockState(x,y,z).getBlock() instanceof StationWindow glass)
                        level.scheduleTick(start.offset(x,y,z),glass,2);
            }));
        }
    }
}
