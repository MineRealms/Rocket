package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** The distress beacon is the ship record. No cargo snapshot, item drops or substitute ship. */
final class VesselRescue {
    private VesselRescue() {}
    private record Confirmation(UUID ship, UUID port, int tick) {}
    private static final Map<ServerPlayer,Confirmation> pending=new WeakHashMap<>();
    private static final Map<ServerPlayer,Confirmation> warnings=new WeakHashMap<>();
    static final int FEE=4;
    private static final Map<ServerPlayer,Integer> blocked=new WeakHashMap<>();

    private static boolean land(ServerPlayer p,ServerLevel level,BlockPos pos){
        var ground=pos.below();
        var state=level.getBlockState(ground);
        if(!state.isFaceSturdy(level,ground,Direction.UP)||!state.getFluidState().isEmpty()
                ||state.is(Blocks.MAGMA_BLOCK)||state.is(Blocks.CAMPFIRE)||state.is(Blocks.SOUL_CAMPFIRE)
                ||state.is(Blocks.CACTUS)||state.is(Blocks.POWDER_SNOW)
                ||!level.getBlockState(pos).isAir()||!level.getBlockState(pos.above()).isAir())return false;
        var feet=Vessels.safe(level,pos);
        return feet!=null&&Vessels.move(p,level,feet);
    }

    // Also handles stale login positions in retired or quarantined plots. Never place
    // somebody in a solid block or over the void when the designated spawn is blocked.
    static boolean spawn(ServerPlayer p){
        int now=p.server.getTickCount();
        if(!p.isAlive()||now<blocked.getOrDefault(p,-1))return false;
        var level=p.server.overworld();
        var center=level.getSharedSpawnPos();
        for(int r=0;r<=8;r++)for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
            var base=center.offset(x,0,z);
            if(!level.getWorldBorder().isWithinBounds(base))continue;
            var top=level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,base);
            if(land(p,level,base)||!top.equals(base)&&land(p,level,top)){
                blocked.remove(p);
                return true;
            }
        }
        blocked.put(p,now+20);
        p.sendSystemMessage(Component.translatable("ia.hull.no_landing"));
        return false;
    }

    static void rejoin(ServerPlayer p){
        if(!p.level().dimension().equals(Vessels.WORLD))return;
        var book=Vessels.log(p.server);
        if(book.offline)return;
        var s=book.reserved(p.blockPosition());
        if(s!=null&&s.phase!=Phase.LIVE&&s.phase!=Phase.WRECK)s=null;
        if(s==null||!s.member(p.getUUID()))spawn(p);
        else if(s.weather.distress())evacuate(p,s);
    }

    static boolean evacuate(ServerPlayer p,Ship s){
        if(s==null||!s.paired()||!s.weather.disabled()||!p.level().dimension().equals(Vessels.WORLD)
                ||!s.member(p.getUUID())||!p.isAlive()||p.isPassenger()||VesselNavigation.engaged(s))return false;
        var book=Vessels.log(p.server);
        if(book.offline||book.reserved(p.blockPosition())!=s||s.phase!=Phase.LIVE&&s.phase!=Phase.WRECK)return false;
        var home=VesselDocks.home(p.server,s);
        if(home!=null&&home!=p.level()){
            home.getChunkAt(s.portPos);
            var at=s.source.relative(s.forward.getOpposite(),10).below();
            if(VesselDocks.verify(home,s,p.getUUID(),false)==null&&SalvagePlatform.canExit(home,s.source,at,p)
                    &&land(p,home,at)){
                p.sendSystemMessage(Component.translatable("ia.hull.saved_port"));
                return true;
            }
        }
        if(!spawn(p))return false;
        p.sendSystemMessage(Component.translatable("ia.hull.saved_spawn"));
        return true;
    }

    static int arm(ServerPlayer p,boolean confirm,boolean cancel){
        var prior=warnings.remove(p);
        var s=Vessels.aboard(p);
        var book=Vessels.log(p.server);
        if(s==null||!s.paired()||!s.owner.equals(p.getUUID())||!book.clearForRecovery(s)
                ||s.weather.disabled()||VesselNavigation.engaged(s)||p.isPassenger())return 0;
        int now=p.server.getTickCount();
        if(!cancel&&!confirm){
            warnings.put(p,new Confirmation(s.id,s.portId,now));
            p.sendSystemMessage(Component.translatable("ia.hull.breakup_warn",FEE));
            return 1;
        }
        if(!cancel&&!matches(prior,s,now))return 0;
        s.breakup=!cancel;
        if(!book.write(s))return 0;
        p.sendSystemMessage(Component.translatable(cancel?"ia.hull.breakup_off":"ia.hull.breakup_enabled"));
        return 1;
    }

    private static boolean matches(Confirmation prior,Ship s,int now){
        return prior!=null&&prior.ship.equals(s.id)&&prior.port.equals(s.portId)
                &&now>=prior.tick&&now-prior.tick<=600;
    }

    static void breakup(ServerLevel outside,Ship s,VesselLedger book,List<ServerPlayer> crew){
        var inner=Vessels.interior(outside.getServer());
        if(s.phase!=Phase.LIVE||!s.breakup||!s.weather.distress()||!book.clearForRecovery(s))
            throw new IllegalStateException("Unconfirmed wreck transition");
        // The plot remains the sole inventory. A blocked evacuation leaves the
        // player there and is retried by the interior tick and the login hook.
        s.halt();
        s.phase=Phase.WRECK;
        s.weather.shield=false;
        s.passage.clear();
        if(!book.write(s))throw new IllegalStateException("Cannot persist wreck");
        for(var p:crew){
            p.sendSystemMessage(Component.translatable("ia.hull.wreck",s.display,BlockPos.containing(s.origin).toShortString()));
            if(p.level()==inner)evacuate(p,s);
        }
        VesselDocks.removeGantry(s);
        Vessels.retireView(inner,s);
        for(int z=-4;z<=4;z+=4){
            var fragment=s.body.attitude.transform(new org.joml.Vector3f(0,0,z));
            outside.sendParticles(ParticleTypes.FLASH,s.origin.x+fragment.x,s.origin.y+fragment.y,
                    s.origin.z+fragment.z,1,0,0,0,0);
        }
    }

    // Check the same serial and station again after placement callbacks. The LIVE
    // check and absent journal apply only before a transfer starts.
    static boolean recoverable(ServerPlayer p,Ship s){
        return s.paired()&&s.weather.distress()&&s.owner.equals(p.getUUID())&&!p.isPassenger()
                &&p.mayBuild()&&(!s.sandbox||p.isCreative())&&VesselDocks.close(p,s.portPos)
                &&s.source.equals(DockLayout.origin(s.portPos,s.forward))
                &&s.world.equals(Expeditions.BELT.location().toString())
                &&VesselNavigation.status(s).stage()==VesselNavigation.Stage.FREE
                &&VesselNavigation.reserve(s)<=s.energy&&!s.systems.transferring&&s.drive==null
                &&VesselDocks.verify(p.serverLevel(),s,p.getUUID(),false)==null
                &&(s.sandbox||s.stationId.equals(VesselHooks.station(p.serverLevel(),s.portPos,p.getUUID(),true,true)));
    }

    static int salvage(ServerPlayer p,boolean confirm){
        return salvage(p,confirm,false);
    }
    static int salvage(ServerPlayer p,boolean confirm,boolean commission){
        var choice=pending.remove(p);
        var book=Vessels.log(p.server);
        int now=p.server.getTickCount();
        Ship candidate=null;
        if(!book.offline)for(var ship:book.ships.values()){
            if(ship.phase!=(commission?Phase.WRECK:Phase.LIVE)||!recoverable(p,ship)||!book.clearForRecovery(ship))continue;
            if(candidate!=null){candidate=null;break;}
            candidate=ship;
        }
        if(candidate==null||confirm&&!matches(choice,candidate,now)){
            p.sendSystemMessage(Component.translatable("ia.hull.salvage_unavailable"));
            return 0;
        }
        if(candidate.patches!=(commission?FEE:0)){
            p.sendSystemMessage(Component.translatable("ia.hull.fee",commission?FEE:0,candidate.patches));
            return 0;
        }
        if(!confirm){
            pending.put(p,new Confirmation(candidate.id,candidate.portId,now));
            p.sendSystemMessage(Component.translatable(commission?"ia.hull.commission_confirm":"ia.hull.salvage_confirm",
                    candidate.display,BlockPos.containing(candidate.origin).toShortString(),FEE));
            return 1;
        }
        return VesselDocks.retire(p,candidate,true)?1:0;
    }
}
