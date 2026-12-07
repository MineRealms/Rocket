package com.example.examplemod.rocket;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.OptionalDouble;

final class CapsuleSafety {
    private static final double RADIUS=4;
    private static final double MAX_EXIT_DROP=1.5;
    private static final double EPSILON=1.0e-5;

    private CapsuleSafety() {}

    static OptionalDouble landingSurface(ServerLevel level,double x,double z){
        AABB footprint=new AABB(x-RADIUS,level.getMinBuildHeight(),z-RADIUS,x+RADIUS,level.getMaxBuildHeight(),z+RADIUS);
        if(!insideWorld(level,footprint)||!loaded(level,footprint))return OptionalDouble.empty();
        BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        double highest=Double.NEGATIVE_INFINITY;
        for(int bx=Mth.floor(footprint.minX);bx<=Mth.floor(footprint.maxX-EPSILON);bx++){
            for(int bz=Mth.floor(footprint.minZ);bz<=Mth.floor(footprint.maxZ-EPSILON);bz++){
                if(!intersectsDisk(bx,bz,bx+1,bz+1,x,z))continue;
                LevelChunk chunk=level.getChunkSource().getChunkNow(bx>>4,bz>>4);
                int top=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx,bz);
                double column=Double.NEGATIVE_INFINITY;
                for(int by=Math.min(top,level.getMaxBuildHeight()-1);by>=level.getMinBuildHeight();by--){
                    pos.set(bx,by,bz);
                    BlockState state=chunk.getBlockState(pos);
                    for(AABB shape:state.getCollisionShape(level,pos,CollisionContext.empty()).toAabbs()){
                        if(intersectsDisk(bx+shape.minX,bz+shape.minZ,bx+shape.maxX,bz+shape.maxZ,x,z))column=Math.max(column,by+shape.maxY);
                    }
                    var fluid=state.getFluidState();
                    if(!fluid.isEmpty())column=Math.max(column,by+fluid.getHeight(level,pos));
                    if(Double.isFinite(column))break;
                }
                highest=Math.max(highest,column);
            }
        }
        return Double.isFinite(highest)?OptionalDouble.of(highest):OptionalDouble.empty();
    }

    static boolean safeExit(ServerLevel level,Player player,Vec3 exit){
        if(!finite(exit))return false;
        var standing=player.getDimensions(Pose.STANDING);
        double width=Math.max(standing.width,player.getBbWidth());
        double height=Math.max(standing.height,player.getBbHeight());
        // The authored hatch opening is narrower than the full cabin.
        if(!Double.isFinite(width)||!Double.isFinite(height)||width<=0||height<=0||width>1.5||height>2.8)return false;
        AABB body=new AABB(exit.x-width*.5,exit.y,exit.z-width*.5,exit.x+width*.5,exit.y+height,exit.z+width*.5);
        AABB area=body.expandTowards(0,-MAX_EXIT_DROP,0).inflate(EPSILON);
        if(!insideWorld(level,area)||!loaded(level,area.inflate(1,0,1)))return false;
        if(!level.noCollision(player,body))return false;
        if(!level.getFluidState(BlockPos.containing(exit.x,body.maxY-.1,exit.z)).isEmpty())return false;
        for(BlockPos pos:BlockPos.betweenClosed(Mth.floor(area.minX),Mth.floor(area.minY),Mth.floor(area.minZ),Mth.floor(area.maxX),Mth.floor(area.maxY),Mth.floor(area.maxZ))){
            if(hazard(level.getBlockState(pos)))return false;
        }
        double inset=width*.3;
        return supported(level,player,exit.x,exit.z,exit.y)
                &&supported(level,player,exit.x-inset,exit.z-inset,exit.y)
                &&supported(level,player,exit.x-inset,exit.z+inset,exit.y)
                &&supported(level,player,exit.x+inset,exit.z-inset,exit.y)
                &&supported(level,player,exit.x+inset,exit.z+inset,exit.y);
    }

    private static boolean supported(ServerLevel level,Player player,double x,double z,double feet){
        BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        int bx=Mth.floor(x),bz=Mth.floor(z);
        for(int y=Mth.floor(feet-EPSILON);y>=Mth.floor(feet-MAX_EXIT_DROP);y--){
            pos.set(bx,y,bz);
            BlockState state=level.getBlockState(pos);
            if(hazard(state))return false;
            for(AABB shape:state.getCollisionShape(level,pos,CollisionContext.of(player)).toAabbs()){
                double top=y+shape.maxY;
                if(x>bx+shape.minX-EPSILON&&x<bx+shape.maxX+EPSILON&&z>bz+shape.minZ-EPSILON&&z<bz+shape.maxZ+EPSILON
                        &&top<=feet+EPSILON&&top>=feet-MAX_EXIT_DROP)return true;
            }
            var fluid=state.getFluidState();
            if(fluid.is(FluidTags.WATER)){
                double top=y+fluid.getHeight(level,pos);
                if(top<=feet+EPSILON&&top>=feet-MAX_EXIT_DROP)return true;
            }
        }
        return false;
    }

    private static boolean hazard(BlockState state){
        return state.getFluidState().is(FluidTags.LAVA)||state.is(Blocks.FIRE)||state.is(Blocks.SOUL_FIRE)
                ||state.is(Blocks.CACTUS)||state.is(Blocks.MAGMA_BLOCK)||state.is(Blocks.SWEET_BERRY_BUSH)
                ||state.is(Blocks.WITHER_ROSE)||state.is(Blocks.POWDER_SNOW)
                ||((state.is(Blocks.CAMPFIRE)||state.is(Blocks.SOUL_CAMPFIRE))&&state.getValue(BlockStateProperties.LIT));
    }

    private static boolean loaded(ServerLevel level,AABB box){
        for(int x=Mth.floor(box.minX)>>4;x<=(Mth.floor(box.maxX-EPSILON)>>4);x++){
            for(int z=Mth.floor(box.minZ)>>4;z<=(Mth.floor(box.maxZ-EPSILON)>>4);z++){
                if(level.getChunkSource().getChunkNow(x,z)==null)return false;
            }
        }
        return true;
    }

    private static boolean insideWorld(ServerLevel level,AABB box){
        var border=level.getWorldBorder();
        return Double.isFinite(box.minX)&&Double.isFinite(box.maxX)&&Double.isFinite(box.minY)&&Double.isFinite(box.maxY)
                &&Double.isFinite(box.minZ)&&Double.isFinite(box.maxZ)&&box.minY>=level.getMinBuildHeight()&&box.maxY<=level.getMaxBuildHeight()
                &&box.minX>=Math.max(-29_999_984,border.getMinX())&&box.maxX<=Math.min(29_999_984,border.getMaxX())
                &&box.minZ>=Math.max(-29_999_984,border.getMinZ())&&box.maxZ<=Math.min(29_999_984,border.getMaxZ());
    }

    private static boolean intersectsDisk(double minX,double minZ,double maxX,double maxZ,double x,double z){
        double dx=Math.max(minX,Math.min(x,maxX))-x,dz=Math.max(minZ,Math.min(z,maxZ))-z;
        return dx*dx+dz*dz<RADIUS*RADIUS-EPSILON;
    }

    private static boolean finite(Vec3 point){return Double.isFinite(point.x)&&Double.isFinite(point.y)&&Double.isFinite(point.z);}
}
