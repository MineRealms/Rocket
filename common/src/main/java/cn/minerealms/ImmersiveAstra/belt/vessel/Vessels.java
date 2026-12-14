package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.*;
import cn.minerealms.ImmersiveAstra.expedition.*;
import cn.minerealms.ImmersiveAstra.shipyard.*;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;
import java.util.*;

import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** A ship is a live volume in an ordinary ServerLevel. Its exterior is a disposable view. */
public final class Vessels {
    private Vessels(){}
    public static final ResourceKey<Level> WORLD=ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse("immersiveastra:vessel_interiors"));
    private static final Map<MinecraftServer,VesselLedger> LOGS=new WeakHashMap<>();
    private static final TicketType<UUID> TICKET=TicketType.create("ia_working_vessel",UUID::compareTo,80);
    static VesselLedger log(MinecraftServer s){return LOGS.computeIfAbsent(s,VesselLedger::new);}
    public static ServerLevel interior(MinecraftServer s){return s.getLevel(WORLD);}
    private static ServerLevel exterior(MinecraftServer server,Ship s){
        return server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(s.world)));
    }
    public static Vec3 position(MinecraftServer server,UUID id){var s=log(server).ships.get(id);return s==null?null:s.origin;}
    public static BlockPos plot(MinecraftServer server,UUID id){var s=log(server).ships.get(id);return s==null?null:s.plot;}
    public static VesselDynamics body(Entity view){
        if(!(view instanceof VesselView)||!(view.level() instanceof ServerLevel l))return null;
        var ship=log(l.getServer()).ships.get(view.getUUID());
        return ship!=null&&ship.view==view?ship.body:null;
    }
    static boolean build(ServerPlayer p,BlockPos pos){
        var l=p.serverLevel();
        return p.isAlive()&&!p.isSpectator()&&p.mayBuild()&&l.hasChunkAt(pos)&&l.isInWorldBounds(pos)
            &&l.getWorldBorder().isWithinBounds(pos)&&l.mayInteract(p,pos)&&SalvagePlatform.access(p,pos);
    }
    static void tell(ServerPlayer p,String key,Object... args){
        p.displayClientMessage(Component.translatable("ia.vessel."+key,args),true);
    }
    private static boolean canUse(ServerPlayer p,Ship s){
        return s!=null&&s.phase==Phase.LIVE&&s.member(p.getUUID())&&p.isAlive()&&!p.isSpectator();
    }
    static Ship aboard(ServerPlayer p){
        if(!p.level().dimension().equals(WORLD))return null;
        var s=log(p.server).at(p.blockPosition());
        return canUse(p,s)&&s.contains(p.blockPosition())?s:null;
    }
    public static boolean allowed(ServerPlayer p,BlockPos pos,boolean edit){
        if(!p.level().dimension().equals(WORLD))return true;
        var s=aboard(p);
        if(s==null||!s.contains(pos))return false;
        if(!edit)return true;
        if(!p.getUUID().equals(s.owner)||pos.equals(s.plot))return false;
        s.editDelay=1;
        return true;
    }
    public static boolean validEdit(ServerLevel l,BlockPos pos){
        var s=log(l.getServer()).at(pos);
        if(s==null||!s.contains(pos)||s.plot.equals(pos))return false;
        s.editDelay=1;return true;
    }
    public static boolean place(ServerLevel l,Entity actor,BlockPos at){
        if(!l.dimension().equals(WORLD)){
            var book=LOGS.get(l.getServer());
            if(book==null||book.ships.isEmpty())return true;
            var area=new AABB(at).deflate(1e-5);
            for(var s:book.ships.values())if(s.phase==Phase.LIVE&&s.view!=null&&s.view.level()==l&&s.view.intersects(area))return false;
            return true;
        }
        if(!(actor instanceof ServerPlayer p)||!allowed(p,at,true))return false;
        var s=aboard(p);
        if(s==null||!VesselTransfer.portable(l.getBlockState(at),l,at))return false;
        var outside=exterior(p.server,s);
        if(outside==null||s.view==null)return false;
        var cells=read(l,s);
        if(cells.size()>1536)return false;
        var body=new VesselDynamics();
        body.rebuild(cells);
        return body.free(outside,s.view,s.origin,s.body.attitude);
    }
    static Map<BlockPos,BlockState> read(ServerLevel l,Ship s){
        var result=new LinkedHashMap<BlockPos,BlockState>();
        for(var pos:BlockPos.betweenClosed(s.plot.offset(-7,-7,-7),s.plot.offset(7,7,7))){
            var st=l.getBlockState(pos);
            if(!st.isAir())result.put(pos.subtract(s.plot),st);
        }
        return result;
    }
    private static void pin(ServerLevel l,Ship s){
        var at=new ChunkPos(s.plot);
        l.getChunkSource().addRegionTicket(TICKET,at,2,s.id);
        if(!s.pinned)l.getChunk(at.x,at.z);
        s.pinned=true;
        l.resetEmptyTime();
    }
    private static void retireView(ServerLevel cabin,Ship s){
        s.windows.close();
        if(s.view!=null&&!s.view.isRemoved())s.view.discard();
        s.view=null;
        if(s.pinned)cabin.getChunkSource().removeRegionTicket(TICKET,new ChunkPos(s.plot),2,s.id);
        s.pinned=false;
        if(s.outerPin!=null){
            var l=exterior(cabin.getServer(),s);
            if(l!=null)l.getChunkSource().removeRegionTicket(TICKET,s.outerPin,3,s.id);
            s.outerPin=null;
        }
    }
    private static boolean show(ServerLevel l,Ship s,Map<BlockPos,BlockState> cells){
        boolean create=s.view==null||s.view.isRemoved();
        if(create){
            s.view=VesselViews.create(l);s.view.setUUID(s.id);
        }
        boolean changed=create||!cells.equals(s.cells);
        if(changed){s.cells=cells;s.connected=VesselTransfer.connected(cells.keySet());s.revision++;}
        s.view.project(s.origin,s.body.attitude,s.cells,s.revision);
        if(changed)s.body.rebuild(s.view.geometry);
        if(create&&!l.addFreshEntity(s.view)){s.view.discard();s.view=null;return false;}
        return true;
    }
    private static void conflict(VesselLedger book,ServerLevel inner,Ship s,Exception why){
        retireView(inner,s);
        s.phase=Phase.CONFLICT;s.halt();book.write(s);
        LogUtils.getLogger().error("Vessel {} frozen. Inspect {} and {} before recovery",s.id,s.source,s.plot,why);
    }
    private static boolean transfer(VesselLedger book,Ship s,VesselTransfer job,ServerLevel dest,ServerPlayer p,boolean lift){
        var target=lift?s.plot:s.landing;
        var inner=interior(p.server);
        if(!job.clear(dest,target,p,s))return false;
        var old=s.phase;
        s.phase=lift?Phase.LIFTING:Phase.LANDING;
        if(!book.intent(s,job.journal(s))||!book.write(s)){s.phase=old;return false;}
        try{
            if(!job.stage(dest,target,p)){
                s.phase=lift?Phase.RETIRED:Phase.LIVE;
                if(book.write(s))book.clearIntent(s);
                return false;
            }
            job.move(dest,target);
            s.phase=lift?Phase.LIVE:Phase.RETIRED;
            if(!book.write(s))throw new IllegalStateException("Could not commit relocation");
            book.clearIntent(s);
            return true;
        }catch(Exception e){conflict(book,inner,s,e);return false;}
    }
    public static UUID assemble(ServerPlayer p,BlockPos anchor,BlockPos min,BlockPos max){
        var l=p.serverLevel();var server=p.server;
        var book=log(server);var inner=interior(server);
        if(inner==null||book.offline||l==inner||p.isPassenger()||!SalvagePlatform.destination(p)
                ||!build(p,anchor)||!p.blockPosition().closerThan(anchor,7)||!VesselTransfer.within(anchor,min,max)
                ||!VesselTransfer.within(min,anchor.offset(-7,-7,-7),anchor)||!VesselTransfer.within(max,anchor,anchor.offset(7,7,7)))return null;
        // Survival construction is authorised at the owner's station. Wild belt debris uses /salvage.
        if(!p.isCreative()&&l.dimension().equals(Expeditions.BELT))return null;
        if(book.ships.values().stream().anyMatch(x->x.owner.equals(p.getUUID())&&x.phase!=Phase.RETIRED&&x.phase!=Phase.CONFLICT)){
            tell(p,"busy");return null;
        }
        var area=new AABB(Vec3.atLowerCornerOf(min),Vec3.atLowerCornerOf(max.offset(1,1,1))).deflate(.0001);
        if(ExternalHulls.blocked(l,area)||!l.getEntities((Entity)null,area,e->e.isAlive()&&!e.isSpectator()).isEmpty()
                ||l.players().stream().anyMatch(other->!other.isSpectator()&&other.getBoundingBox().intersects(area)))return null;
        var job=VesselTransfer.scan(l,p,anchor,min,max,true);
        if(job==null||job.cells.size()<2)return null;
        var s=new Ship(UUID.randomUUID(),p.getUUID(),l.dimension().location().toString(),anchor,book.allocate());
        pin(inner,s);
        if(!transfer(book,s,job,inner,p,true)){retireView(inner,s);return null;}
        s.wake=200;
        show(l,s,job.cells);
        return s.id;
    }
    private static boolean stopped(Ship s){return s.body.velocity.lengthSqr()<1e-8&&s.body.spin.lengthSquared()<1e-8;}
    public static boolean restore(ServerPlayer p,UUID id){
        var book=log(p.server);var s=book.ships.get(id);var l=p.serverLevel();var inner=interior(p.server);
        if(book.offline||!canUse(p,s)||!s.owner.equals(p.getUUID())||l!=exterior(p.server,s)||p.distanceToSqr(s.origin)>24*24
                ||!stopped(s)||Math.abs(s.body.attitude.w)<.999999||s.view==null||s.checkSource||!build(p,BlockPos.containing(s.origin)))return false;
        var cabin=new AABB(s.plot).inflate(8);
        if(inner.players().stream().anyMatch(other->!other.isSpectator()&&cabin.intersects(other.getBoundingBox()))
                ||!inner.getEntities((Entity)null,cabin,e->!(e instanceof VesselView)&&e.isAlive()&&!e.isSpectator()).isEmpty())return false;
        var job=VesselTransfer.scan(inner,p,s.plot,s.plot.offset(-7,-7,-7),s.plot.offset(7,7,7),false);
        if(job==null)return false;
        s.landing=BlockPos.containing(s.origin);
        if(!transfer(book,s,job,l,p,false))return false;
        if(s.drive!=null)OrbitalVessels.releaseHull(l,s.drive);
        retireView(inner,s);
        return true;
    }
    static Vec3 safe(ServerLevel l,BlockPos pos){
        var feet=Vec3.atBottomCenterOf(pos);
        var box=new AABB(feet.x-.31,feet.y,feet.z-.31,feet.x+.31,feet.y+1.85,feet.z+.31);
        if(!l.isInWorldBounds(pos.above())||!l.getWorldBorder().isWithinBounds(pos)||!l.hasChunkAt(pos)
            ||!l.noCollision(box)||l.containsAnyLiquid(box)||ExternalHulls.blocked(l,box))return null;
        for(var player:l.players())if(!player.isSpectator()&&player.getBoundingBox().intersects(box))return null;
        for(var e:l.getEntities((Entity)null,box,e->!e.isSpectator())){
            if(e instanceof VesselView v){if(v.intersects(box))return null;}
            else if(e.isPickable())return null;
        }
        return feet;
    }
    static boolean move(ServerPlayer p,ServerLevel l,Vec3 feet){
        p.closeContainer();
        p.teleportTo(l,feet.x,feet.y,feet.z,p.getYRot(),p.getXRot());
        p.fallDistance=0;p.setDeltaMovement(Vec3.ZERO);p.hurtMarked=true;
        return p.level()==l&&p.position().distanceToSqr(feet)<4;
    }
    public static boolean enter(ServerPlayer p,UUID id){
        var s=log(p.server).ships.get(id);var l=p.serverLevel();
        if(!canUse(p,s)||s.view==null||s.checkSource||s.view.level()!=l||p.isPassenger()
                ||p.distanceToSqr(s.origin)>24*24||!stopped(s)||!SalvagePlatform.destination(p))return false;
        var inner=interior(p.server);pin(inner,s);
        return boardAtDeck(p,inner,s);
    }
    private static boolean boardAtDeck(ServerPlayer p,ServerLevel inner,Ship s){
        for(int r=0;r<=7;r++)for(int y:new int[]{1,0,2,-1,3,-2,4,-3,5,-4,6,-5,-6})for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
            var at=s.plot.offset(x,y,z);
            if(!inner.getBlockState(at.below()).isFaceSturdy(inner,at.below(),Direction.UP))continue;
            var feet=safe(inner,at);
            if(feet!=null)return move(p,inner,feet);
        }
        tell(p,"blocked");return false;
    }
    public static boolean exit(ServerPlayer p){
        var s=log(p.server).at(p.blockPosition());
        if(!p.level().dimension().equals(WORLD)||s==null||p.isPassenger()||!stopped(s))return false;
        var outside=exterior(p.server,s);
        if(outside==null)return false;
        var base=BlockPos.containing(s.origin);
        outside.getChunkAt(base);
        for(int r=2;r<=15;r++)for(var side:Direction.Plane.HORIZONTAL)for(int y:new int[]{1,0,2,-1,3}){
            var pos=base.relative(side,r).above(y);
            var feet=safe(outside,pos);
            if(feet==null||s.view!=null&&s.view.intersects(new AABB(pos).expandTowards(0,1,0)))continue;
            if(!SalvagePlatform.canExit(outside,base,pos,p))continue;
            return move(p,outside,feet);
        }
        return false;
    }
    static boolean bind(ServerPlayer p,Ship s){
        if(!canUse(p,s)||!s.owner.equals(p.getUUID())||s.drive!=null||exterior(p.server,s)!=p.level()
                ||p.distanceToSqr(s.origin)>24*24||!build(p,BlockPos.containing(s.origin)))return false;
        var home=ExpeditionPlatform.station(p);
        if(home==null)return false;
        var l=p.serverLevel();
        var best=OrbitalVessels.inService(l).stream().filter(v->v.station().equals(home.id())&&v.owner().equals(s.owner)
                &&v.hull()==OrbitalShipyardTier.Hull.SHUTTLE&&OrbitalVessels.bank(l,v.id())>0)
                .max(Comparator.comparingInt(v->OrbitalVessels.drive(l,v.id()))).orElse(null);
        if(best==null||!OrbitalVessels.attachHull(l,best.id(),s.owner,home.id()))return false;
        s.drive=best.id();
        if(log(p.server).write(s))return true;
        OrbitalVessels.releaseHull(l,s.drive);s.drive=null;return false;
    }
    static int grade(ServerLevel outside,Ship s,ServerPlayer pilot){
        if(s.drive==null)return pilot!=null&&pilot.isCreative()?1:0;
        var v=OrbitalVessels.find(outside,s.drive);
        if(v==null||!v.owner().equals(s.owner)||v.phase()!=OrbitalVessels.Phase.CUSTOM||OrbitalVessels.bank(outside,s.drive)<=0)return 0;
        return OrbitalVessels.drive(outside,s.drive);
    }
    public static boolean control(ServerPlayer p,UUID id,Vec3 thrust,Vec3 torque,boolean brake){
        var s=aboard(p);
        if(s==null||!s.id.equals(id)||!p.getUUID().equals(s.owner)||!Double.isFinite(thrust.lengthSqr()+torque.lengthSqr()))return false;
        if(!brake&&grade(exterior(p.server,s),s,p)==0)return false;
        s.halt();
        if(!brake){
            s.brake=false;
            s.thrust=thrust.lengthSqr()>1?thrust.normalize():thrust;
            s.torque=torque.lengthSqr()>1?torque.normalize():torque;
        }
        return true;
    }
    public static boolean align(ServerPlayer p,UUID id){
        var s=log(p.server).ships.get(id);
        if(!canUse(p,s)||!p.getUUID().equals(s.owner)||s.view==null||!stopped(s)
                ||aboard(p)!=s&&(p.level()!=s.view.level()||p.distanceToSqr(s.origin)>24*24))return false;
        var outside=exterior(p.server,s);
        var target=Vec3.atCenterOf(BlockPos.containing(s.origin));
        var end=new Quaternionf();
        if(!s.body.clearPath(outside,s.view,s.origin,target,end))return false;
        s.halt();s.origin=target;s.body.attitude.identity();
        s.view.project(target,end,s.cells,s.revision);
        return log(p.server).write(s);
    }
    private static void follow(ServerLevel outside,Ship s,boolean onboard){
        var chunk=new ChunkPos(BlockPos.containing(s.origin));
        if(s.outerPin!=null&&(!onboard||!s.outerPin.equals(chunk))){
            outside.getChunkSource().removeRegionTicket(TICKET,s.outerPin,3,s.id);
            s.outerPin=null;
        }
        if(onboard&&(s.outerPin==null||outside.getGameTime()%20==0)){
            outside.getChunkSource().addRegionTicket(TICKET,chunk,3,s.id);
            s.outerPin=chunk;
        }
    }
    private static void update(ServerLevel inner,ServerLevel outside,Ship s,VesselLedger book,int tick){
        boolean crew=inner.players().stream().anyMatch(p->s.contains(p.blockPosition())&&s.member(p.getUUID()));
        follow(outside,s,crew);
        boolean active=crew||s.wake>0||outside.players().stream().anyMatch(p->p.distanceToSqr(s.origin)<144*144);
        if(s.wake>0)s.wake--;
        if(!active&&!s.pinned)return;
        if(!active){
            s.halt();s.body.velocity=Vec3.ZERO;s.body.spin.zero();
            if(s.dirty)book.write(s);
            retireView(inner,s);return;
        }
        if(!s.pinned||tick%20==0)pin(inner,s);
        if(s.checkSource){
            if(!inner.getBlockState(s.plot).is(Blocks.LODESTONE)||outside.getBlockState(s.source).is(Blocks.LODESTONE))
                throw new IllegalStateException("Missing plot or duplicate source after restart");
            s.checkSource=false;
        }
        if(!outside.hasChunkAt(BlockPos.containing(s.origin)))return;
        if(s.view==null||s.view.isRemoved()||s.editDelay>0&&--s.editDelay==0||Math.floorMod(s.id.hashCode(),10)==tick%10){
            var next=read(inner,s);
            if(!inner.getBlockState(s.plot).is(Blocks.LODESTONE)||next.size()>1536)throw new IllegalStateException("Interior outside hull limits");
            if(!show(outside,s,next))return;
        }
        if(crew){
            try{s.windows.update(outside,inner,s,book,tick);}
            catch(RuntimeException ex){
                s.windows.close();
                if(tick%200==0)LogUtils.getLogger().warn("Cabin view unavailable for {}",s.id,ex);
            }
        }else s.windows.close();
        var captain=inner.getPlayerByUUID(s.owner);
        var pilot=captain instanceof ServerPlayer player&&aboard(player)==s?player:null;
        if(pilot==null||!s.connected)s.halt();
        else if(s.helm){
            if(pilot.isShiftKeyDown()||pilot.containerMenu!=pilot.inventoryMenu)s.halt();
            else s.thrust=pilot.getLookAngle();
        }
        if(s.brake&&stopped(s)){
            if(s.dirty)book.write(s);
            return;
        }
        int engine=grade(outside,s,pilot);
        if(engine==0){s.halt();s.body.velocity=Vec3.ZERO;s.body.spin.zero();return;}
        if(!s.brake&&s.drive!=null&&tick%20==0&&!OrbitalVessels.debit(outside,s.drive,1)){s.halt();return;}
        var old=s.origin;var q=new Quaternionf(s.body.attitude);
        s.origin=s.body.step(outside,s.view,s.origin,engine,s.thrust,s.torque,s.brake);
        if(!SalvagePlatform.flightArea(outside,s.source,s.body.bounds(s.origin,s.body.attitude),s.owner)){
            s.origin=old;s.body.attitude.set(q);s.halt();s.body.velocity=Vec3.ZERO;s.body.spin.zero();
        }
        s.view.project(s.origin,s.body.attitude,s.cells,s.revision);
        s.dirty=true;
        if(pilot!=null&&tick%10==0)tell(pilot,"speed",Math.round(s.body.velocity.length()*200)/10.0,BlockPos.containing(s.origin).toShortString(),engine);
        if(s.dirty&&tick%100==0)book.write(s);
    }
    public static void tick(MinecraftServer server){
        var inner=interior(server);if(inner==null)return;
        var book=log(server);
        if(book.offline)return;
        int tick=server.getTickCount();
        for(var s:book.ships.values()){
            if(s.phase!=Phase.LIVE)continue;
            var outside=exterior(server,s);
            if(outside==null)continue;
            try{update(inner,outside,s,book,tick);}
            catch(Exception ex){conflict(book,inner,s,ex);}
        }
        for(var p:List.copyOf(inner.players())){
            var s=book.at(p.blockPosition());
            if(s!=null&&s.member(p.getUUID())&&s.contains(p.blockPosition()))continue;
            if(s!=null&&s.member(p.getUUID())){
                if(boardAtDeck(p,inner,s))continue;
            }
            var home=server.overworld();
            move(p,home,Vec3.atBottomCenterOf(home.getSharedSpawnPos().above()));
        }
    }
    public static void stop(MinecraftServer server){
        var book=LOGS.remove(server);
        if(book!=null)for(var s:book.ships.values())if(s.dirty)book.write(s);
    }
    public static void commands(CommandDispatcher<CommandSourceStack> d){VesselCommands.register(d);}
}
