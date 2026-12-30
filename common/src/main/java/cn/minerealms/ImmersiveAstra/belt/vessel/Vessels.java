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
    public static List<Vec3> occupiedOrigins(ServerLevel outside){
        return List.copyOf(new LinkedHashSet<>(crewViews(outside).values()));
    }
    public static Map<ServerPlayer,Vec3> crewViews(ServerLevel outside){
        var book=LOGS.get(outside.getServer());
        var inner=interior(outside.getServer());
        if(book==null||inner==null||inner.players().isEmpty())return Map.of();
        var result=new HashMap<ServerPlayer,Vec3>();
        for(var s:book.ships.values()){
            if(s.phase!=Phase.LIVE||!s.world.equals(outside.dimension().location().toString()))continue;
            for(var p:inner.players())if(p.isAlive()&&!p.isSpectator()&&s.member(p.getUUID())&&s.contains(p.blockPosition()))
                result.put(p,s.origin);
        }
        return result;
    }
    public static ServerLevel interior(MinecraftServer s){return s.getLevel(WORLD);}
    static ServerLevel exterior(MinecraftServer server,Ship s){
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
    static boolean canUse(ServerPlayer p,Ship s){
        return s!=null&&s.phase==Phase.LIVE&&!log(p.server).offline&&s.member(p.getUUID())&&p.isAlive()&&!p.isSpectator();
    }
    static Ship aboard(ServerPlayer p){
        if(!p.level().dimension().equals(WORLD))return null;
        var s=log(p.server).at(p.blockPosition());
        return canUse(p,s)&&s.contains(p.blockPosition())?s:null;
    }
    public static boolean allowed(ServerPlayer p,BlockPos pos,boolean edit){
        if(!p.level().dimension().equals(WORLD))return true;
        var s=aboard(p);
        if(s==null||!s.contains(pos)||CabinCargo.busy(s,pos))return false;
        if(!edit)return true;
        if(!p.getUUID().equals(s.owner)||VesselDocks.protectedAt(s,pos))return false;
        s.editDelay=1;
        return true;
    }
    public static boolean validEdit(ServerLevel l,BlockPos pos){
        var s=log(l.getServer()).at(pos);
        if(s==null||!s.contains(pos)||VesselDocks.protectedAt(s,pos))return false;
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
        if(cells.size()>s.limit()||s.paired()&&!s.systems.allowBuild(s,cells,at.subtract(s.plot)))return false;
        var body=new VesselDynamics();
        body.rebuild(cells);
        return body.free(outside,s.view,s.origin,s.body.attitude);
    }
    static Map<BlockPos,BlockState> read(ServerLevel l,Ship s){
        var result=new LinkedHashMap<BlockPos,BlockState>();
        var min=s.min();var max=s.max();
        // The interior is ticketed. Skip empty sections, including unused expansion space.
        for(int cx=min.getX()>>4;cx<=max.getX()>>4;cx++)for(int cz=min.getZ()>>4;cz<=max.getZ()>>4;cz++){
            var chunk=l.getChunk(cx,cz);
            int lx=Math.max(min.getX(),cx<<4),hx=Math.min(max.getX(),(cx<<4)+15);
            int lz=Math.max(min.getZ(),cz<<4),hz=Math.min(max.getZ(),(cz<<4)+15);
            for(int cy=min.getY()>>4;cy<=max.getY()>>4;cy++){
                var section=chunk.getSection(l.getSectionIndex(cy<<4));
                if(section.hasOnlyAir())continue;
                int ly=Math.max(min.getY(),cy<<4),hy=Math.min(max.getY(),(cy<<4)+15);
                for(int y=ly;y<=hy;y++)for(int z=lz;z<=hz;z++)for(int x=lx;x<=hx;x++){
                    var st=section.getBlockState(x&15,y&15,z&15);
                    if(!st.isAir())result.put(new BlockPos(x-s.plot.getX(),y-s.plot.getY(),z-s.plot.getZ()),st);
                }
            }
        }
        return result;
    }
    static void pin(ServerLevel l,Ship s){
        var at=new ChunkPos(s.plot);
        l.getChunkSource().addRegionTicket(TICKET,at,s.ticketRadius(),s.id);
        if(!s.pinned)l.getChunk(at.x,at.z);
        s.pinned=true;
        l.resetEmptyTime();
    }
    static void retireView(ServerLevel cabin,Ship s){
        BeltMeteor.clear(s);
        if(s.paired())VesselNavigation.release(cabin.getServer(),s);
        s.windows.close();
        if(s.view!=null&&!s.view.isRemoved())s.view.discard();
        s.view=null;
        if(s.pinned)cabin.getChunkSource().removeRegionTicket(TICKET,new ChunkPos(s.plot),s.ticketRadius(),s.id);
        s.pinned=false;
        if(s.outerPin!=null){
            var l=exterior(cabin.getServer(),s);
            if(l!=null)l.getChunkSource().removeRegionTicket(TICKET,s.outerPin,s.paired()?5:3,s.id);
            s.outerPin=null;
        }
    }
    static boolean show(ServerLevel l,Ship s,Map<BlockPos,BlockState> cells){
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
    static void conflict(VesselLedger book,ServerLevel inner,Ship s,Exception why){
        if(inner!=null)retireView(inner,s);
        VesselDocks.removeGantry(s);
        s.phase=Phase.CONFLICT;s.halt();book.write(s);
        LogUtils.getLogger().error("Vessel {} frozen. Inspect {} and {} before recovery",s.id,s.source,s.plot,why);
    }
    // Persist the receiving inventory before persisting removal of its source.
    // If interrupted between flushes the interior stays quarantined. Never replace
    // a conflict with an empty source and an unsaved destination.
    static void flushHandoff(ServerLevel source,ServerLevel destination){
        destination.getChunkSource().save(true);
        if(source!=destination)source.getChunkSource().save(true);
    }
    static boolean transfer(VesselLedger book,Ship s,VesselTransfer job,ServerLevel dest,ServerPlayer p,boolean lift){
        var target=lift?s.plot:s.landing;
        var inner=interior(p.server);
        if(!job.clear(dest,target,p,s)||!lift&&!book.clearForRecovery(s))return false;
        var old=s.phase;
        s.phase=lift?Phase.LIFTING:Phase.LANDING;
        if(!book.intent(s,job.journal(s))||!book.write(s)){s.phase=old;return false;}
        try{
            if(!job.stage(dest,target,p)){
                s.phase=lift?Phase.RETIRED:old;
                if(book.write(s))book.clearIntent(s);
                return false;
            }
            if(!lift&&s.paired()&&s.weather.disabled()&&(!VesselRescue.recoverable(p,s)
                    ||!VesselDocks.hasCore(inner,s)||!VesselDocks.vacant(inner,s)
                    ||s.patches!=(old==Phase.WRECK?VesselRescue.FEE:0)))
                throw new IllegalStateException("Wreck recovery conditions changed during placement");
            job.move(dest,target);
            flushHandoff(job.source,dest);
            if(!lift&&s.paired()&&s.weather.distress()){
                VesselNavigation.settleRecovery(s);
                if(old==Phase.WRECK)s.patches-=VesselRescue.FEE;
            }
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
        // Survival construction is authorised at the owner's station. Wild belt debris uses /ia salvage.
        if(!p.isCreative())return null; // Legacy selection is restricted to creative sandboxes.
        if(book.ships.values().stream().anyMatch(x->!x.paired()&&x.owner.equals(p.getUUID())&&x.phase!=Phase.RETIRED&&x.phase!=Phase.CONFLICT)){
            tell(p,"busy");return null;
        }
        var area=new AABB(Vec3.atLowerCornerOf(min),Vec3.atLowerCornerOf(max.offset(1,1,1))).deflate(.0001);
        if(ExternalHulls.blocked(l,area)||cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids.intersects(l,area)
                ||!l.getEntities((Entity)null,area,e->e.isAlive()&&!e.isSpectator()).isEmpty()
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
    static boolean stopped(Ship s){return s.body.velocity.lengthSqr()<1e-8&&s.body.spin.lengthSquared()<1e-8;}
    public static boolean restore(ServerPlayer p,UUID id){
        var book=log(p.server);var s=book.ships.get(id);var l=p.serverLevel();var inner=interior(p.server);
        if(book.offline||!canUse(p,s)||s.paired()||CabinCargo.occupied(s)||!s.owner.equals(p.getUUID())||l!=exterior(p.server,s)||p.distanceToSqr(s.origin)>24*24
                ||!stopped(s)||Math.abs(s.body.attitude.w)<.999999||s.view==null||s.checkSource||!build(p,BlockPos.containing(s.origin)))return false;
        var cabin=new AABB(s.plot).inflate(8);
        if(inner.players().stream().anyMatch(other->!other.isSpectator()&&cabin.intersects(other.getBoundingBox()))
                ||!inner.getEntities((Entity)null,cabin,e->!(e instanceof VesselView)&&e.isAlive()&&!e.isSpectator()).isEmpty())return false;
        var job=VesselTransfer.scan(inner,p,s.plot,s.min(),s.max(),false);
        if(job==null)return false;
        s.landing=BlockPos.containing(s.origin);
        if(!transfer(book,s,job,l,p,false))return false;
        if(s.drive!=null)OrbitalVessels.releaseHull(l,s.drive);
        retireView(inner,s);
        return true;
    }
    static Vec3 safe(ServerLevel l,BlockPos pos){
        return safe(l,Vec3.atBottomCenterOf(pos));
    }
    static Vec3 safe(ServerLevel l,Vec3 feet){
        var pos=BlockPos.containing(feet);
        var box=new AABB(feet.x-.31,feet.y,feet.z-.31,feet.x+.31,feet.y+1.85,feet.z+.31);
        if(!l.isInWorldBounds(pos.above())||!l.getWorldBorder().isWithinBounds(pos)||!l.hasChunkAt(pos)
            ||cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids.intersects(l,box)
            ||!l.noCollision(box)||l.containsAnyLiquid(box)||ExternalHulls.blocked(l,box))return null;
        for(var player:l.players())if(!player.isSpectator()&&player.getBoundingBox().intersects(box))return null;
        for(var e:l.getEntities((Entity)null,box,e->!e.isSpectator())){
            if(e instanceof VesselView v){if(v.intersects(box))return null;}
            else if(e.isPickable())return null;
        }
        return feet;
    }
    static boolean move(ServerPlayer p,ServerLevel l,Vec3 feet){
        return move(p,l,feet,p.getYRot(),Vec3.ZERO);
    }
    static boolean move(ServerPlayer p,ServerLevel l,Vec3 feet,float yaw,Vec3 velocity){
        return move(p,l,feet,yaw,p.getXRot(),velocity);
    }
    static boolean move(ServerPlayer p,ServerLevel l,Vec3 feet,float yaw,float pitch,Vec3 velocity){
        p.closeContainer();
        boolean crossing=p.level()!=l&&(l.dimension().equals(WORLD)||p.level().dimension().equals(WORLD));
        if(crossing)PassageScene.begin(p,l,feet);
        p.teleportTo(l,feet.x,feet.y,feet.z,yaw,pitch);
        if(p.level()!=l)return false;
        p.fallDistance=0;p.setDeltaMovement(velocity);p.hurtMarked=true;
        if(crossing)PassageScene.arrive(p,l,feet);
        return p.level()==l&&p.position().distanceToSqr(feet)<4;
    }
    public static boolean enter(ServerPlayer p,UUID id){
        var s=log(p.server).ships.get(id);var l=p.serverLevel();
        if(!canUse(p,s)||s.paired()&&(VesselNavigation.engaged(s)
                ||VesselNavigation.locked(s)&&VesselDocks.verify(l,s,p.getUUID(),false)!=null)||s.view==null||s.checkSource||s.view.level()!=l||p.isPassenger()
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
        if(!p.level().dimension().equals(WORLD)||s==null||p.isPassenger()||!stopped(s)
                ||s.paired()&&VesselNavigation.engaged(s))return false;
        if(s.paired()&&VesselNavigation.locked(s))return VesselDocks.disembark(p,s);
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
        if(!canUse(p,s)||s.paired()||!s.owner.equals(p.getUUID())||s.drive!=null||exterior(p.server,s)!=p.level()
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
        if(s.paired())return !s.weather.disabled()&&s.energy>VesselNavigation.reserve(s)?s.systems.grade(s):0;
        if(s.drive==null)return pilot!=null&&pilot.isCreative()?1:0;
        var v=OrbitalVessels.find(outside,s.drive);
        if(v==null||!v.owner().equals(s.owner)||v.phase()!=OrbitalVessels.Phase.CUSTOM||OrbitalVessels.bank(outside,s.drive)<=0)return 0;
        return OrbitalVessels.drive(outside,s.drive);
    }
    public static boolean control(ServerPlayer p,UUID id,Vec3 thrust,Vec3 torque,boolean brake){
        var s=aboard(p);
        if(s==null||!s.id.equals(id)||!p.getUUID().equals(s.owner)||!Double.isFinite(thrust.lengthSqr()+torque.lengthSqr()))return false;
        if(s.paired()&&(VesselNavigation.engaged(s)||VesselNavigation.locked(s)||!s.systems.helmNear(s,p)))return false;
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
        if(!canUse(p,s)||s.paired()||!p.getUUID().equals(s.owner)||s.view==null||!stopped(s)
                ||aboard(p)!=s&&(p.level()!=s.view.level()||p.distanceToSqr(s.origin)>24*24))return false;
        var outside=exterior(p.server,s);
        var target=Vec3.atCenterOf(BlockPos.containing(s.origin));
        var end=new Quaternionf();
        if(!s.body.clearPath(outside,s.view,s.origin,target,end))return false;
        s.halt();s.origin=target;s.body.attitude.identity();
        s.view.project(target,end,s.cells,s.revision);
        return log(p.server).write(s);
    }
    static void navigationReleaseExterior(ServerLevel old,Ship s){follow(old,s,false);}
    private static void follow(ServerLevel outside,Ship s,boolean onboard){
        var chunk=new ChunkPos(BlockPos.containing(s.origin));
        if(s.outerPin!=null&&(!onboard||!s.outerPin.equals(chunk))){
            outside.getChunkSource().removeRegionTicket(TICKET,s.outerPin,s.paired()?5:3,s.id);
            s.outerPin=null;
        }
        if(onboard&&(s.outerPin==null||outside.getGameTime()%20==0)){
            outside.getChunkSource().addRegionTicket(TICKET,chunk,s.paired()?5:3,s.id);
            s.outerPin=chunk;
        }
    }
    private static void updateWindows(ServerLevel outside,ServerLevel inner,Ship s,VesselLedger book,int tick){
        try{s.windows.update(outside,inner,s,book,tick);}
        catch(RuntimeException ex){
            s.windows.close();
            if(tick%200==0)LogUtils.getLogger().warn("Cabin view unavailable for {}",s.id,ex);
        }
    }
    private static void update(ServerLevel inner,ServerLevel outside,Ship s,VesselLedger book,int tick){
        boolean crew=inner.players().stream().anyMatch(p->s.member(p.getUUID())
                &&(s.contains(p.blockPosition())||s.passage.leaving(p,tick)));
        if(s.paired()){
            VesselNavigation.maintain(inner.getServer(),s);
            VesselDocks.updateGantry(inner.getServer(),s,tick);
        }
        boolean autopilot=s.paired()&&VesselNavigation.engaged(s);
        boolean shift=VesselShift.awake(inner,outside,s);
        follow(outside,s,crew||autopilot||shift||s.paired()&&s.wake>0);
        boolean active=crew||autopilot||shift||s.wake>0||outside.players().stream().anyMatch(p->p.distanceToSqr(s.origin)<144*144);
        if(s.wake>0)s.wake--;
        if(!active&&!s.pinned)return;
        if(!active){
            s.halt();s.body.velocity=Vec3.ZERO;s.body.spin.zero();
            if(s.dirty)book.write(s);
            retireView(inner,s);return;
        }
        if(!s.pinned||tick%20==0)pin(inner,s);
        if(s.checkSource){
            if(!VesselDocks.hasCore(inner,s)||!s.paired()&&outside.getBlockState(s.source).is(Blocks.LODESTONE))
                throw new IllegalStateException("Missing plot or duplicate source after restart");
            s.checkSource=false;
        }
        if(!outside.hasChunkAt(BlockPos.containing(s.origin)))return;
        if(s.view==null||s.view.isRemoved()||s.editDelay>0&&--s.editDelay==0||Math.floorMod(s.id.hashCode(),s.tier>2?30:10)==tick%(s.tier>2?30:10)){
            var next=read(inner,s);
            if(!VesselDocks.hasCore(inner,s)||next.size()>s.limit())throw new IllegalStateException("Interior outside hull limits");
            if(!show(outside,s,next))return;
        }
        if(Math.floorMod(s.id.hashCode(),3)==tick%3)s.view.sampleLids(inner,s.plot);
        if(s.paired()){
            VesselDocks.service(inner,outside,s,tick);
            if(s.meteor!=null)BeltWeather.fly(inner,outside,s,book);
            if(tick%20==0)BeltWeather.tick(inner,outside,s,book);
            if(s.phase!=Phase.LIVE||book.offline)return;
            if(Math.floorMod(s.id.hashCode(),20)==tick%20) {
                if(shift && !crew) VesselShift.service(inner,outside,s);
                else if(crew && !s.systems.drills.isEmpty()) VesselWork.drill(inner,outside,s);
                if(book.offline)return;
            }
            if(VesselNavigation.tick(inner,outside,s,book,tick)){
                if(s.dirty&&tick%40==0)book.write(s);
                if(crew&&s.view!=null&&s.view.level() instanceof ServerLevel current)updateWindows(current,inner,s,book,tick);
                else s.windows.close();
                return;
            }
        }
        if(crew)updateWindows(outside,inner,s,book,tick);
        else s.windows.close();
        var captain=inner.getPlayerByUUID(s.owner);
        var pilot=captain instanceof ServerPlayer player&&aboard(player)==s?player:null;
        if(pilot==null||!s.connected||s.paired()&&!s.systems.helmNear(s,pilot))s.halt();
        else if(s.turnTicks>0&&(--s.turnTicks==0||pilot.isShiftKeyDown()))s.halt();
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
        if(s.paired()&&!s.brake){
            long use=s.systems.draw(s);
            if(s.energy-VesselNavigation.reserve(s)<use)s.halt();
            else s.energy-=use;
        }
        var old=s.origin;var q=new Quaternionf(s.body.attitude);
        s.origin=s.body.step(outside,s.view,s.origin,engine,s.thrust,s.torque,s.brake);
        if(!SalvagePlatform.flightArea(outside,s.source,s.body.bounds(s.origin,s.body.attitude),s.owner)){
            s.origin=old;s.body.attitude.set(q);s.halt();s.body.velocity=Vec3.ZERO;s.body.spin.zero();
        }
        s.view.project(s.origin,s.body.attitude,s.cells,s.revision);
        s.dirty=true;
        if(pilot!=null&&tick%10==0&&outside.getGameTime()>s.weather.noticeUntil)tell(pilot,"speed",Math.round(s.body.velocity.length()*200)/10.0,BlockPos.containing(s.origin).toShortString(),engine);
        if(s.dirty&&tick%100==0)book.write(s);
    }
    public static void tick(MinecraftServer server){
        VesselDocks.tickPanels(server);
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
            var reserved=book.reserved(p.blockPosition());
            if(reserved!=null&&reserved.phase==Phase.WRECK&&reserved.member(p.getUUID())){
                if(tick%20==0)VesselRescue.evacuate(p,reserved);
                continue;
            }
            var s=book.at(p.blockPosition());
            if(s!=null&&s.member(p.getUUID())&&s.contains(p.blockPosition()))continue;
            if(s!=null&&s.member(p.getUUID())){
                if(boardAtDeck(p,inner,s))continue;
            }
            VesselRescue.spawn(p);
        }
    }
    public static void stop(MinecraftServer server){
        var book=LOGS.remove(server);
        if(book!=null)for(var s:book.ships.values()){
            if(s.paired())VesselNavigation.release(server,s);
            if(s.dirty)book.write(s);
        }
    }
    static int navigationDrive(ServerLevel inner,Ship s){return s.connected?s.systems.grade(s):0;}
    static boolean navigationDebit(ServerLevel inner,Ship s,long amount){
        if(amount<0||amount>s.energy)return false;
        s.energy-=amount;s.dirty=true;return true;
    }
    static String navigationPort(ServerLevel home,Ship s,UUID actor,boolean power){
        return VesselDocks.verify(home,s,actor,power);
    }
    static boolean navigationDisconnect(ServerLevel inner,Ship s){return s.systems.ready&&!s.systems.transferring;}
    public static void commands(CommandDispatcher<CommandSourceStack> d){VesselCommands.register(d);}
}
