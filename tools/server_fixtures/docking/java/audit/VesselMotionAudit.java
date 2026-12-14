package audit;

import cn.minerealms.ImmersiveAstra.belt.vessel.VesselDynamics;
import cn.minerealms.ImmersiveAstra.belt.vessel.VesselViews;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import java.util.*;

/** Dedicated Forge fixture. No journals or permanent tickets. All test geometry is above the relay. */
public final class VesselMotionAudit {
    private static final BlockPos PAD=new BlockPos(0,210,0);
    private static final Vec3 AT=Vec3.atCenterOf(PAD);
    private static final Vec3 FWD=new Vec3(0,0,1);
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError("VESSEL_MOTION "+label);
        System.out.println("VESSEL_MOTION PASS "+label);
    }
    private static VesselDynamics body(Map<BlockPos,BlockState> cells){
        var b=new VesselDynamics();b.rebuild(cells);return b;
    }
    private static Vec3 tick(ServerLevel l,VesselDynamics b,Vec3 pos){
        return b.step(l,null,pos,0,Vec3.ZERO,Vec3.ZERO,false);
    }
    public static void run(ServerLevel l,ServerPlayer p,ServerPlayer q) {
        var beforeP=p.position();var beforeQ=q.position();
        var modeP=p.gameMode.getGameModeForPlayer();var modeQ=q.gameMode.getGameModeForPlayer();
        // The pad straddles the four chunks at the origin. Preload only the test pad.
        for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++)l.getChunk(x,z);
        var original=l.getBlockState(PAD);
        var forced=l.getForcedChunks().size();
        var stone=Blocks.STONE.defaultBlockState();
        var one=Map.of(BlockPos.ZERO,stone);
        var away=AT.add(0,-16,0);
        check(original.isAir() && p.level()==l && q.level()==l,"clean belt pad");
        var foreign=VesselViews.create(l);
        try {
            p.setGameMode(GameType.CREATIVE);q.setGameMode(GameType.CREATIVE);
            p.setPos(away.add(2,0,0));q.setPos(away);
            var single=body(one);
            var coast=single.step(l,null,AT,0,FWD,FWD,false);
            check(coast.equals(AT)&&single.velocity.lengthSqr()==0&&single.spin.lengthSquared()==0,
                    "no thrust or torque on an unpowered hull");
            single.velocity=new Vec3(-.25,0,0);
            coast=single.step(l,null,AT,0,FWD,FWD,true);
            check(coast.distanceTo(AT.add(-.25,0,0))<1e-6,"no unpowered braking in vacuum");
            var b=body(Map.of(BlockPos.ZERO,stone,new BlockPos(2,0,0),stone));
            check(b.mass==2*single.mass && b.center.distanceTo(new Vec3(1,0,0))<1e-9,"mass-weighted dry center");
            var pos=b.step(l,null,AT,1,FWD,Vec3.ZERO,false);
            var shift=b.attitude.transform(new Vector3d(1,0,0));
            check(b.spin.y>0 && b.velocity.z>0 && pos.add(shift.x,shift.y,shift.z)
                    .distanceTo(AT.add(b.center).add(b.velocity))<1e-5,"eccentric burn rotates about center of mass");
            var turned=body(one);
            turned.attitude.rotateY((float)Math.PI/2);
            turned.step(l,null,AT,1,FWD,Vec3.ZERO,false);
            check(turned.velocity.x>.01&&Math.abs(turned.velocity.z)<1e-5,"local thrust follows rotated axes");
            var twist=body(one);
            twist.step(l,null,AT,2,Vec3.ZERO,new Vec3(.3,-.4,.6),false);
            check(twist.spin.x>0&&twist.spin.y<0&&twist.spin.z>0,"three simultaneous torque axes");
            twist.velocity=new Vec3(.13,.12,-.14);
            for(int i=0;i<8;i++)twist.step(l,null,AT,2,Vec3.ZERO,Vec3.ZERO,true);
            check(twist.velocity.lengthSqr()==0&&twist.spin.lengthSquared()==0,"powered braking reaches rest");

            l.setBlock(PAD,Blocks.IRON_TRAPDOOR.defaultBlockState(),2);
            b=body(one);b.velocity=new Vec3(0,-3.6,0);
            pos=tick(l,b,AT.add(0,2,0));
            check(Math.abs(pos.y-(PAD.getY()+.1875+.5))<.001&&b.velocity.lengthSqr()==0
                    &&l.getBlockState(PAD).is(Blocks.IRON_TRAPDOOR),"3.6 blocks/tick cannot cross 3/16 trapdoor");
            l.setBlock(PAD,Blocks.CHEST.defaultBlockState(),2);
            var chest=(ChestBlockEntity)l.getBlockEntity(PAD);
            chest.setItem(3,new ItemStack(Items.COPPER_INGOT,7));
            b=body(one);b.velocity=new Vec3(3.6,0,0);
            pos=tick(l,b,AT.add(-2,0,0));
            check(pos.x<0 && b.velocity.lengthSqr()==0 && l.getBlockEntity(PAD)==chest &&
                    chest.getItem(3).getCount()==7,"foreign chest and contents remain intact");
            chest.clearContent();l.setBlock(PAD,original,2);

            var feet=AT.add(0,-.5,0);
            q.setPos(feet);float health=q.getHealth();
            b=body(one);b.velocity=new Vec3(3.6,0,0);
            pos=tick(l,b,AT.add(-2,0,0));
            System.out.println("VESSEL_MOTION CONTACT pos="+pos+" velocity="+b.velocity+" player="+q.position()+
                    " hitbox="+q.getBoundingBox()+" health="+health+"->"+q.getHealth()+
                    " inPlayers="+l.players().contains(q)+" ticking="+l.isPositionEntityTicking(PAD)+" indexed="+l.getEntities((net.minecraft.world.entity.Entity)null,q.getBoundingBox().inflate(2),e->e==q).size());
            check(pos.x<=q.getBoundingBox().minX-.5+1e-6 && b.velocity.lengthSqr()==0 && q.position().distanceTo(feet)<1e-6
                    && q.getHealth()==health,"other player stops craft without damage or displacement");
            var gate=body(Map.of(new BlockPos(-1,0,0),stone,new BlockPos(1,0,0),stone,new BlockPos(0,2,0),stone));
            gate.velocity=new Vec3(0,0,3.6);
            pos=tick(l,gate,AT.add(0,0,-2));
            check(pos.distanceTo(AT.add(0,0,1.6))<1e-6 && q.position().distanceTo(feet)<1e-6,
                    "open frame passes around a player inside the broad-phase box");
            // The two tips' x extrema peak at atan(.5/7.5), between two clear yaw values.
            var rotor=body(Map.of(new BlockPos(-7,0,0),stone,new BlockPos(7,0,0),stone));
            var peak=(float)Math.atan(.5/7.5);
            q.setPos(feet.add(7.512+q.getBbWidth()*.5,0,0));
            rotor.attitude.rotateY(peak-.05f);
            check(rotor.free(l,null,AT,rotor.attitude) && rotor.free(l,null,AT,new Quaternionf().rotateY(peak+.05f))
                    && !rotor.free(l,null,AT,new Quaternionf().rotateY(peak)),"rotation-only contact occurs between clear endpoints");
            check(!rotor.clearPath(l,null,AT,AT,new Quaternionf().rotateY(peak+.05f)),
                    "docking rotation rejects contact even with both endpoints clear");
            rotor.spin.y=.1f;
            tick(l,rotor,AT);
            check(rotor.spin.lengthSquared()==0 && rotor.free(l,null,AT,rotor.attitude) && q.getHealth()==health,
                    "swept rotating tip brakes before touching the player");
            q.setPos(away);
            foreign.project(AT,new Quaternionf().rotateY(.42f),one,1);
            check(l.addFreshEntity(foreign),"second real exterior spawned");
            b=body(one);b.velocity=new Vec3(3.6,0,0);
            pos=tick(l,b,AT.add(-2,0,0));
            check(pos.x<-.5 && b.velocity.lengthSqr()==0 && !foreign.isRemoved()
                    && foreign.position().equals(AT),"stationary rotated vessel retained after approach");
            check(b.free(l,foreign,AT,new Quaternionf()),"self projection excluded");
            foreign.discard();
            var remote=new BlockPos(24896,210,24896);
            b=body(one);b.velocity=FWD;
            check(!l.hasChunkAt(remote) && tick(l,b,Vec3.atCenterOf(remote)).equals(Vec3.atCenterOf(remote))
                    && b.velocity.lengthSqr()==0 && !l.hasChunkAt(remote),"unloaded space stops without generation");
            var dense=new HashMap<BlockPos,BlockState>();
            for(int x=-7;x<=7;x++)for(int y=-3;y<=2;y++)for(int z=-7;z<=7;z++)
                dense.put(new BlockPos(x,y,z),stone);
            b=body(dense);
            b.step(l,null,AT,1,FWD,Vec3.ZERO,false);
            check(b.mass==1350*single.mass && b.velocity.z>0 && b.velocity.z<turned.velocity.x,
                    "1350 cells reduce acceleration");
            long[] samples=new long[250];
            for(int i=-80;i<samples.length;i++){
                long start=System.nanoTime();
                b.velocity=FWD;b.spin.set(.01f,.02f,-.01f);
                tick(l,b,AT);
                if(i>=0)samples[i]=System.nanoTime()-start;
            }
            Arrays.sort(samples);
            check(b.velocity.lengthSqr()>.99 && Math.abs(b.attitude.lengthSquared()-1)<1e-5,
                    "rotational integration remains normalized");
            System.out.printf(Locale.ROOT,"VESSEL_MOTION BENCH open-air 1350 cells p50=%.3fms p95=%.3fms%n",
                    samples[124]/1e6,samples[237]/1e6);
        } finally {
            if(!foreign.isRemoved())foreign.discard();
            if(l.getBlockEntity(PAD) instanceof ChestBlockEntity chest)chest.clearContent();
            if(!l.getBlockState(PAD).equals(original))l.setBlock(PAD,original,2);
            p.setPos(beforeP);q.setPos(beforeQ);
            p.setGameMode(modeP);q.setGameMode(modeQ);
        }
        check(l.getForcedChunks().size()==forced && l.getBlockState(PAD).equals(original)
                && foreign.isRemoved(),"cleanup restores pad and forced tickets");
    }
}
