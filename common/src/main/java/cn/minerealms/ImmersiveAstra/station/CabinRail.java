package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/** The first collar drive walks around the solar wings to a finished reinforcing ring.
 * All positions are local and derived from the sealed plan. Never store absolute targets. */
final class CabinRail {
    private CabinRail(){}

    static List<BlockPos> path(StationAnnex wing) {
        var axis=wing.parent().outward();
        var side=axis.getAxis().isVertical()?Direction.EAST:axis.getClockWise();
        var spec=wing.design;
        var p=wing.parent().lower().relative(axis,2).relative(side,2);
        var steps=new ArrayList<BlockPos>();
        steps.add(p);
        if(spec.depth()<=22)return List.copyOf(steps);
        // Rings occupy z=6,10,14,18,... from the socket. Reserve the solar plane.
        int dock=Math.abs(4+spec.depth()/2-18)<=1?22:18;
        for(int i=2;i<spec.radius()+4;i++)steps.add(p=p.relative(side));
        for(int i=2;i<dock;i++)steps.add(p=p.relative(axis));
        for(int i=0;i<3;i++)steps.add(p=p.relative(side.getOpposite()));
        return List.copyOf(steps);
    }

    /** The world and the station ledger can be saved in either order. Never infer
     * a paid movement from a different position, or recreate a missing arm. */
    static boolean consistent(CabinPlatform site,CabinYard.Job job) {
        var level=site.level;
        var motor=CabinPlatform.block('M');
        int expected=job.cursor==0?-1:job.step;
        if(job.railConflict || job.step<0 || job.step>=job.rail.size() || job.step!=0 && (!job.relocating || job.cursor<job.arms)){
            job.status=Component.translatable("ia.ui.yard.rail_invalid");return false;
        }
        for(int i=0;i<job.rail.size();i++){
            var pos=site.root.offset(job.rail.get(i));
            if(!level.hasChunkAt(pos)){job.status=Component.translatable("ia.ui.yard.rail_chunk");return false;}
            var state=level.getBlockState(pos);
            if(state.is(motor)!=(i==expected) || i==expected && !state.getValue(BlockStateProperties.EXTENDED)){
                job.status=Component.translatable("ia.ui.yard.arm_conflict", pos.toShortString());return false;
            }
        }
        return true;
    }

    static boolean authorized(CabinPlatform site,ServerPlayer worker,CabinYard.Job job,int revision){
        return site.yard.job==job && job.revision==revision && !job.paused && job.supplied()
                && worker.isAlive() && !worker.isSpectator() && worker.mayBuild()
                && worker.serverLevel()==site.level && job.builder.equals(worker.getUUID())
                && site.s.canBuild(worker.getUUID()) && site.ready() && site.energy()>=job.eu()+5000;
    }

    static boolean clear(CabinPlatform site,AABB area){
        return site.level.getEntities((Entity)null,area,e->!e.isSpectator()).isEmpty();
    }

    // A place callback may replace our block. Only undo the exact state we staged.
    static void rollback(CabinPlatform site,BlockPos at,BlockState staged,BlockState original){
        if(site.level.hasChunkAt(at) && site.level.getBlockState(at)==staged
                && site.level.getBlockEntity(at)==null)
            site.level.setBlock(at,original,2);
    }

    static boolean move(CabinPlatform site,ServerPlayer worker,CabinYard.Job job,boolean home) {
        int to=home?0:job.rail.size()-1;
        if(job.step==to)return true;
        var root=site.root;
        int next=job.step+Integer.signum(to-job.step);
        var from=root.offset(job.rail.get(job.step));
        var at=root.offset(job.rail.get(next));
        var level=site.level;
        var area=new AABB(from).minmax(new AABB(at)).inflate(.15);
        int revision=job.revision;
        if(!level.hasChunkAt(from) || !level.hasChunkAt(at) || !level.isEmptyBlock(at) || !clear(site,area)){
            job.status=Component.translatable("ia.ui.yard.arm_blocked", at.toShortString());return false;
        }
        var arm=level.getBlockState(from);
        if(!arm.is(CabinPlatform.block('M')) || !arm.getValue(BlockStateProperties.EXTENDED)){
            job.status=Component.translatable("ia.ui.yard.arm_missing");return false;
        }
        if(site.energy()<job.eu()+5000){job.status=Component.translatable("ia.ui.yard.rail_power");return false;}
        if(!site.mayMoveArm(worker,from) || !authorized(site,worker,job,revision)
                || !level.hasChunkAt(from) || !level.hasChunkAt(at) || level.getBlockState(from)!=arm
                || !level.isEmptyBlock(at) || !clear(site,area)){
            job.status=Component.translatable("ia.ui.yard.arm_protected", at.toShortString());return false;
        }
        var air=level.getBlockState(at);
        // Stage a folded drive so a callback replacing it with an active arm is
        // distinguishable. Preserve any replacement and stop on ambiguous state.
        var staged=arm.setValue(BlockStateProperties.EXTENDED,false);
        if(!site.place(worker,at,staged)){
            job.status=Component.translatable("ia.ui.yard.arm_protected", at.toShortString());return false;
        }
        if(!authorized(site,worker,job,revision) || !level.hasChunkAt(from) || !level.hasChunkAt(at)
                || level.getBlockState(from)!=arm || level.getBlockState(at)!=staged || !clear(site,area)
                || !level.mayInteract(worker,from) || !level.mayInteract(worker,at)
                || !level.setBlock(from,Blocks.AIR.defaultBlockState(),2)){
            rollback(site,at,staged,air);
            job.status=Component.translatable("ia.ui.yard.arm_check");return false;
        }
        if(level.getBlockState(at)!=staged || !level.setBlock(at,arm,2)){
            job.status=Component.translatable("ia.ui.yard.arm_check");return false;
        }
        site.pay(job.eu());job.step=next;site.dirty();
        job.status=home?Component.translatable("ia.ui.yard.arm_home"):Component.translatable("ia.ui.yard.arm_rib");
        return false; // advance at most one grid position per simulation step
    }
}
