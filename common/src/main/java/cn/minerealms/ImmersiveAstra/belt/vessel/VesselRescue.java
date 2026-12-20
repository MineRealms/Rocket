package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
        var s=book.at(p.blockPosition());
        if(s==null||!s.member(p.getUUID()))spawn(p);
        else if(s.weather.distress())evacuate(p,s);
    }

    static boolean evacuate(ServerPlayer p,Ship s){
        if(s==null||!s.paired()||!s.weather.disabled()||Vessels.aboard(p)!=s
                ||Vessels.log(p.server).offline||p.isPassenger()||VesselNavigation.engaged(s))return false;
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
        var choice=pending.remove(p);
        var book=Vessels.log(p.server);
        int now=p.server.getTickCount();
        Ship candidate=null;
        if(!book.offline)for(var ship:book.ships.values()){
            if(ship.phase!=Phase.LIVE||!recoverable(p,ship)||!book.clearForRecovery(ship))continue;
            if(candidate!=null){candidate=null;break;}
            candidate=ship;
        }
        if(candidate==null||confirm&&(choice==null||!choice.ship.equals(candidate.id)
                ||!choice.port.equals(candidate.portId)||now-choice.tick>600||now<choice.tick)){
            p.sendSystemMessage(Component.translatable("ia.hull.salvage_unavailable"));
            return 0;
        }
        if(!confirm){
            pending.put(p,new Confirmation(candidate.id,candidate.portId,now));
            p.sendSystemMessage(Component.translatable("ia.hull.salvage_confirm",candidate.display,
                    BlockPos.containing(candidate.origin).toShortString()));
            return 1;
        }
        return VesselDocks.retire(p,candidate,true)?1:0;
    }
}
