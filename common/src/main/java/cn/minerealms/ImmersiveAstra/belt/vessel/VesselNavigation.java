package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.expedition.BeltKinematics;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselFlightProfile.*;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** Navigation acts on the ledger and disposable projection; the interior stays in its original dimension. */
final class VesselNavigation {
    enum Action { DOCK, BELT, RETURN, PAUSE, RESUME, BRAKE }
    enum Stage { FREE, LOCKED, PREFLIGHT, UNLATCH, DEPART, TURN, ASCEND_LOW, ASCEND_HIGH, HANDOFF,
        DESCEND_HIGH, DESCEND_LOW, QUEUE, ALIGN, APPROACH, CAPTURE }
    private enum Course { NONE, LOCAL, OUTBOUND, INBOUND }
    record Status(Stage stage, String reason, UUID trip, boolean paused, int elapsed, int duration,
                  int cruiseTicksRemaining, long returnReserve, int driveTier, boolean returningToDeparture) {}

    private static final int RESERVATION_TIMEOUT=120;
    private static final int SAVE_INTERVAL=20;
    private static final int BELT_COLUMNS=5;
    private static final double EDGE=1e-4;
    private static final long LOCAL_COST=25_000;
    private static final double MAX_ANGLE=Math.toRadians(.85);
    private static final TicketType<UUID> TICKET=TicketType.create("ia_vessel_navigation",UUID::compareTo,80);
    private static final Map<MinecraftServer,Map<UUID,Corridor>> CORRIDORS=new WeakHashMap<>();

    private record Lease(ServerLevel level,ChunkPos center,int radius) {
        void add(UUID ship){level.getChunkSource().addRegionTicket(TICKET,center,radius,ship);}
        void close(UUID ship){level.getChunkSource().removeRegionTicket(TICKET,center,radius,ship);}
    }

    private record Corridor(UUID trip,UUID ship,ServerLevel level,AABB area,int until) {}

    static final class Nav {
        private Stage stage=Stage.FREE;
        private Course course=Course.NONE;
        private UUID trip,actor;
        private boolean paused,rollback,prepaid;
        private int age,duration,tier,site,shape,waitTicks;
        private long reserve;
        private double beginY,endY;
        private Vec3 departure,arrival;
        private String reason="";
        private final Set<Lease> leases=new HashSet<>();
        private long measuredRevision=Long.MIN_VALUE;
        private double hullRadius;
        private int hullShape;

        void lockHome(){end(Stage.LOCKED);}

        private void end(Stage at){
            stage=at;course=Course.NONE;trip=null;actor=null;paused=false;rollback=false;prepaid=false;
            age=0;duration=0;tier=0;site=0;shape=0;waitTicks=0;departure=null;arrival=null;reason="";
        }

        CompoundTag write(){
            var tag=new CompoundTag();
            tag.putString("Stage",stage.name());tag.putString("Course",course.name());
            tag.putLong("Reserve",reserve);
            if(trip==null)return tag;
            tag.putUUID("Trip",trip);tag.putUUID("Actor",actor);
            tag.putBoolean("Paused",paused);tag.putBoolean("Rollback",rollback);tag.putBoolean("Prepaid",prepaid);
            tag.putInt("Age",age);tag.putInt("Duration",duration);tag.putInt("Tier",tier);
            tag.putInt("Site",site);tag.putInt("Shape",shape);
            tag.putDouble("BeginY",beginY);tag.putDouble("EndY",endY);
            position(tag,"Departure",departure);position(tag,"Arrival",arrival);
            return tag;
        }

        void read(CompoundTag tag){
            if(!tag.contains("Stage"))return;
            stage=Stage.valueOf(tag.getString("Stage"));
            course=Course.valueOf(tag.getString("Course"));
            reserve=tag.getLong("Reserve");
            if(reserve<0||reserve>flightCost(5))throw new IllegalArgumentException("Invalid vessel reserve");
            if(!running(stage)){
                end(stage);
                return;
            }
            trip=tag.getUUID("Trip");actor=tag.getUUID("Actor");
            paused=tag.getBoolean("Paused");rollback=tag.getBoolean("Rollback");prepaid=tag.getBoolean("Prepaid");
            age=tag.getInt("Age");duration=tag.getInt("Duration");tier=tag.getInt("Tier");
            site=tag.getInt("Site");shape=tag.getInt("Shape");
            beginY=tag.getDouble("BeginY");endY=tag.getDouble("EndY");
            departure=position(tag,"Departure");arrival=position(tag,"Arrival");
            if(course==Course.NONE||tier<1||tier>5||age<0||duration<0||age>Math.max(duration,HARD_LOCK_TICKS)
                    ||site<0||site>=BELT_COLUMNS||!Double.isFinite(beginY+endY)
                    || departure==null || arrival==null || vertical(stage)&&duration==0
                    ||stage!=Stage.PREFLIGHT&&!prepaid)
                throw new IllegalArgumentException("Invalid vessel navigation state");
            reason=paused?"paused":"";
        }

        private static void position(CompoundTag tag,String key,Vec3 at){
            if(at==null)return;
            var point=new CompoundTag();
            point.putDouble("X",at.x);point.putDouble("Y",at.y);point.putDouble("Z",at.z);
            tag.put(key,point);
        }

        private static Vec3 position(CompoundTag tag,String key){
            if(!tag.contains(key))return null;
            var point=tag.getCompound(key);
            var at=new Vec3(point.getDouble("X"),point.getDouble("Y"),point.getDouble("Z"));
            if(!Double.isFinite(at.lengthSqr())||Math.abs(at.x)>30_000_000||Math.abs(at.z)>30_000_000
                    ||Math.abs(at.y)>APEX)throw new IllegalArgumentException("Invalid navigation point");
            return at;
        }
    }

    static boolean engaged(Ship ship){return running(ship.nav.stage);}
    static boolean locked(Ship ship){
        return ship.nav.stage==Stage.LOCKED||ship.nav.stage==Stage.UNLATCH
                ||ship.nav.stage==Stage.PREFLIGHT&&ship.nav.course==Course.OUTBOUND;
    }
    static boolean blocksTransfer(Ship ship){return ship.portId!=null&&(engaged(ship)||locked(ship)||reserve(ship)>0);}
    static long reserve(Ship ship){return ship.nav.reserve;}
    static void settleRecovery(Ship ship){
        // The prepaid return budget belongs to this ship only. Consume it once,
        // after both inventories are durable and before retiring the ledger entry.
        ship.energy-=ship.nav.reserve;
        ship.nav.reserve=0;
    }

    static Status status(Ship ship){
        var nav=ship.nav;
        int remaining=switch(nav.stage){
            case ASCEND_LOW -> nav.duration-nav.age+highTicks(nav.tier,nav.duration)+BeltKinematics.duration(nav.tier)/2;
            case ASCEND_HIGH -> nav.duration-nav.age+BeltKinematics.duration(nav.tier)/2;
            case HANDOFF -> BeltKinematics.duration(nav.tier)/2;
            case DESCEND_HIGH -> nav.duration-nav.age+lowTicks(nav.endY,(nav.rollback?nav.departure:nav.arrival).y);
            case DESCEND_LOW -> nav.duration-nav.age;
            default -> 0;
        };
        return new Status(nav.stage,nav.reason,nav.trip,nav.paused,nav.age,nav.duration,remaining,nav.reserve,nav.tier,nav.rollback);
    }

    static String label(Ship ship){
        var nav=ship.nav;
        String stage=nav.stage.name().toLowerCase(java.util.Locale.ROOT);
        return nav.reason.isEmpty()?stage:stage+" ("+nav.reason+")";
    }

    static float coupling(Ship ship){
        if(ship.nav.stage==Stage.UNLATCH)return (float)(1-ease(ship.nav.age/(double)HARD_LOCK_TICKS));
        if(locked(ship))return 1;
        return ship.nav.stage==Stage.CAPTURE?(float)ease((ship.nav.age-CAPTURE_TICKS)/(double)(HARD_LOCK_TICKS-CAPTURE_TICKS)):0;
    }

    private static boolean running(Stage stage){return stage!=Stage.FREE&&stage!=Stage.LOCKED;}

    private static boolean vertical(Stage stage){
        return stage==Stage.ASCEND_LOW||stage==Stage.ASCEND_HIGH||stage==Stage.DESCEND_HIGH||stage==Stage.DESCEND_LOW;
    }

    private static long flightCost(int tier){return 500_000L*tier;}

    static boolean request(ServerPlayer player,Ship ship,Action action){
        if(ship==null||ship.portId==null||ship.phase!=Phase.LIVE||!ship.member(player.getUUID())
                ||!player.isAlive()||player.isSpectator())return false;
        if(ship.weather.disabled())return reject(ship,"hull_disabled");
        var server=player.server;
        var book=Vessels.log(server);
        var inner=Vessels.interior(server);
        var outside=Vessels.exterior(server,ship);
        var home=home(server,ship);
        if(book.offline||inner==null||outside==null||home==null)return false;
        boolean aboard=Vessels.aboard(player)==ship;
        boolean atPort=player.serverLevel()==home&&player.blockPosition().closerThan(ship.portPos,8)
                &&Vessels.navigationPort(home,ship,player.getUUID(),false)==null;
        if(!aboard&&!atPort)return false;
        var nav=ship.nav;
        if(action==Action.PAUSE||action==Action.RESUME||action==Action.BRAKE){
            if(!engaged(ship)||(!player.getUUID().equals(nav.actor)&&!ship.owner.equals(player.getUUID())))return false;
            if(action==Action.BRAKE&&stoppable(ship,outside)){
                finish(outside,book,ship,Stage.FREE);
                return !book.offline;
            }
            nav.paused=action!=Action.RESUME;
            nav.reason=nav.paused?(action==Action.BRAKE?"emergency_brake":"paused"):"";
            // A stopped approach must earn its soft capture again.
            if(nav.paused&&nav.stage==Stage.CAPTURE)nav.age=0;
            if(action==Action.RESUME){
                nav.actor=player.getUUID();
                if(vertical(nav.stage)){
                    boolean high=nav.stage==Stage.ASCEND_HIGH||nav.stage==Stage.DESCEND_HIGH;
                    int minimum=high?96:lowTicks(ship.origin.y,nav.endY);
                    nav.duration=Math.max(minimum,nav.duration-nav.age);
                    nav.age=0;nav.beginY=ship.origin.y;
                }
            }
            stop(ship);
            return book.write(ship);
        }
        boolean recall=!aboard && atPort && action==Action.RETURN
                && outside.dimension().equals(Expeditions.BELT) && nav.stage==Stage.FREE;
        if((!aboard&&!recall)||!ship.owner.equals(player.getUUID()))return false;
        if(engaged(ship))return false;
        if(recall){
            if(ship.view==null || ship.checkSource || !ship.pinned){
                ship.wake=200;
                return reject(ship,"recall_waking");
            }
            var area=ship.body.bounds(ship.origin,ship.body.attitude).inflate(1);
            if(inner.players().stream().anyMatch(person->ship.contains(person.blockPosition()))
                    || outside.players().stream().anyMatch(person->area.intersects(person.getBoundingBox()))
                    || !ship.view.getPassengers().isEmpty())return reject(ship,"recall_occupied");
        }else if(!ship.systems.helmNear(ship,player))return reject(ship,"captain_must_use_helm");
        return begin(server,ship,action);
    }

    /** Same route, escrow and collision checks as a manual return. Never carry an unsuspecting visitor. */
    static boolean returnFromShift(ServerLevel inner,ServerLevel outside,Ship ship) {
        if(!VesselShift.authorized(inner, outside, ship) || !ship.pinned || ship.view==null
                || !ship.view.getPassengers().isEmpty()) return false;
        var area=ship.body.bounds(ship.origin,ship.body.attitude).inflate(1);
        if(outside.players().stream().anyMatch(p->area.intersects(p.getBoundingBox()))) return false;
        var server=inner.getServer();
        // Belt-local berths use their normal 96-block approach, never a cross-world flight.
        return begin(server,ship,home(server,ship)==outside?Action.DOCK:Action.RETURN);
    }

    private static boolean begin(MinecraftServer server, Ship ship, Action action) {
        var book=Vessels.log(server);
        var outside=Vessels.exterior(server,ship);
        var inner=Vessels.interior(server);
        var home=home(server,ship);
        var nav=ship.nav;
        if(book.offline || inner==null || outside==null || home==null) return false;
        if(ship.view==null||ship.checkSource)return reject(ship,"projection_unavailable");
        if(!ship.connected)return reject(ship,"disconnected_hull");
        if(!stationary(ship))return reject(ship,"ship_must_be_stationary");
        var belt=server.getLevel(Expeditions.BELT);
        boolean inbound=action==Action.RETURN;
        boolean outbound=action==Action.BELT;
        if(inbound&&(outside!=belt||home==belt||locked(ship))||outbound&&(outside!=home||!locked(ship)||belt==null||home==belt)
                ||action==Action.DOCK&&(outside!=home||locked(ship)||ship.origin.distanceTo(homePoint(ship))>96))
            return reject(ship,"route_unavailable_here");
        if(outbound&&(ship.origin.distanceTo(homePoint(ship))>.015
                ||angle(ship.body.attitude,dockAttitude(ship))>Math.toRadians(.2)))return reject(ship,"dock_pose_invalid");
        // Facing and the working volume come only from the bound station and actual hull.
        int tier=Math.min(ship.tier,Vessels.navigationDrive(inner,ship));
        if(tier<1||tier>5)return reject(ship,"drive_unavailable");
        if(!manifestAllowed(inner,ship))return reject(ship,"occupant_not_authorized");
        long cost=inbound||outbound?flightCost(tier):LOCAL_COST;
        if(ship.energy<cost+(outbound?cost:0))return reject(ship,"insufficient_energy");
        var start=outbound?homePoint(ship):ship.origin;
        var goal=inbound?hold(ship):outbound?beltPoint(ship,0):homePoint(ship);
        if(!occupiesWorld(outside,ship,ship.body.bounds(ship.origin,ship.body.attitude)))return reject(ship,"station_boundary");
        nav.stage=Stage.PREFLIGHT;
        nav.course=inbound?Course.INBOUND:outbound?Course.OUTBOUND:Course.LOCAL;
        nav.tier=tier;nav.actor=ship.owner;nav.trip=UUID.randomUUID();
        ship.shiftUntil=0;
        nav.departure=start;nav.arrival=goal;nav.shape=shape(ship);nav.reason="";
        stop(ship);
        if(!book.write(ship)){
            nav.end(outbound?Stage.LOCKED:Stage.FREE);
            return false;
        }
        maintain(server,ship);
        return true;
    }

    static void clearHullWarning(Ship ship){
        if("hull_disabled".equals(ship.nav.reason))ship.nav.reason="";
    }

    private static boolean reject(Ship ship,String reason){
        ship.nav.reason=reason;
        return false;
    }

    private static boolean stationary(Ship ship){
        return ship.body.velocity.lengthSqr()<1e-8&&ship.body.spin.lengthSquared()<1e-8;
    }

    private static boolean stoppable(Ship ship,ServerLevel level){
        var nav=ship.nav;
        var bounds=ship.body.bounds(ship.origin,ship.body.attitude);
        return nav.stage!=Stage.DEPART&&nav.stage!=Stage.UNLATCH&&nav.stage!=Stage.APPROACH&&nav.stage!=Stage.CAPTURE
                &&!(nav.stage==Stage.PREFLIGHT&&nav.course==Course.OUTBOUND)
                &&bounds.maxY<=level.getMaxBuildHeight()&&bounds.minY>=level.getMinBuildHeight()
                &&(level.dimension().equals(Expeditions.BELT)||ship.origin.distanceTo(hold(ship))<1
                   ||ship.origin.distanceTo(homePoint(ship))>holdDistance(radius(ship)));
    }

    static void maintain(MinecraftServer server,Ship ship){
        if(!engaged(ship)){
            if(!ship.nav.leases.isEmpty())release(server,ship);
            return;
        }
        var nav=ship.nav;
        var current=Vessels.exterior(server,ship);
        var needed=new HashSet<Lease>();
        lease(needed,current,ship.origin,radius(ship));
        if(!nav.paused){
            if(nav.course==Course.LOCAL||nav.course==Course.OUTBOUND&&(nav.stage==Stage.PREFLIGHT
                    ||nav.stage==Stage.UNLATCH||nav.stage==Stage.DEPART)
                    ||nav.course==Course.INBOUND&&(nav.stage==Stage.QUEUE||nav.stage==Stage.ALIGN
                        ||nav.stage==Stage.APPROACH||nav.stage==Stage.CAPTURE)){
                lease(needed,home(server,ship),hold(ship),radius(ship));
                lease(needed,home(server,ship),homePoint(ship),radius(ship));
            }
            if(nav.course==Course.LOCAL&&nav.stage==Stage.PREFLIGHT)
                lease(needed,current,ship.origin.lerp(hold(ship),.5),radius(ship));
            if(destinationNeeded(nav))lease(needed,destination(server,ship),nav.arrival,radius(ship));
        }
        for(var lease:nav.leases)if(!needed.contains(lease))lease.close(ship.id);
        for(var lease:needed)if(!nav.leases.contains(lease)||server.getTickCount()%20==0)lease.add(ship.id);
        nav.leases.clear();nav.leases.addAll(needed);
    }

    private static boolean destinationNeeded(Nav nav){
        return !nav.rollback&&nav.course!=Course.LOCAL&&(nav.stage==Stage.PREFLIGHT&&nav.waitTicks<LOADING_LIMIT
                ||nav.stage==Stage.HANDOFF||nav.stage==Stage.ASCEND_HIGH&&nav.duration-nav.age<=LOADING_LEAD);
    }

    private static void lease(Set<Lease> leases,ServerLevel level,Vec3 at,double radius){
        if(level!=null&&at!=null)leases.add(new Lease(level,new ChunkPos(BlockPos.containing(at)),
                3+(int)Math.ceil(radius/16)));
    }

    static void release(MinecraftServer server,Ship ship){
        for(var lease:ship.nav.leases)lease.close(ship.id);
        ship.nav.leases.clear();
        var entries=CORRIDORS.get(server);
        if(entries!=null)entries.values().removeIf(c->c.ship.equals(ship.id));
    }

    static ServerLevel home(MinecraftServer server,Ship ship){
        return server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(ship.homeWorld)));
    }

    private static ServerLevel destination(MinecraftServer server,Ship ship){
        return ship.nav.course==Course.OUTBOUND?server.getLevel(Expeditions.BELT):home(server,ship);
    }

    private static Vec3 homePoint(Ship ship){return Vec3.atCenterOf(ship.source);}

    private static Vec3 hold(Ship ship){
        return homePoint(ship).add(ship.forward.getStepX()*holdDistance(radius(ship)),0,
                ship.forward.getStepZ()*holdDistance(radius(ship)));
    }

    private static Vec3 atY(Vec3 point,double y){return new Vec3(point.x,y,point.z);}

    static Vec3 beltVista(Ship ship,boolean inBelt){
        if(inBelt)return ship.origin;
        return ship.nav.course==Course.OUTBOUND?ship.nav.arrival:
                ship.nav.course==Course.INBOUND?ship.nav.departure:null;
    }
    private static Vec3 beltPoint(Ship ship,int candidate){
        int slot=Math.floorMod(ship.id.hashCode()+candidate*8191,16384);
        return new Vec3(128*(slot%128)+.5,176,128*(slot/128)+.5);
    }

    private static Quaternionf dockAttitude(Ship ship){
        return new Quaternionf().rotationY((float)Math.atan2(ship.forward.getStepX(),ship.forward.getStepZ()));
    }

    private static int shape(Ship ship){
        measure(ship);
        return ship.nav.hullShape;
    }

    private static void measure(Ship ship){
        var nav=ship.nav;
        if(nav.measuredRevision==ship.revision)return;
        int hash=0;
        double maximum=0;
        for(var entry:ship.cells.entrySet()){
            var pos=entry.getKey();
            hash+=Integer.rotateLeft(pos.hashCode(),13)^BuiltInRegistries.BLOCK.getKey(entry.getValue().getBlock()).hashCode();
            double x=Math.abs(pos.getX())+.5,y=Math.abs(pos.getY())+.5,z=Math.abs(pos.getZ())+.5;
            maximum=Math.max(maximum,x*x+y*y+z*z);
        }
        nav.hullShape=hash;
        nav.hullRadius=Math.sqrt(maximum);
        nav.measuredRevision=ship.revision;
    }

    private static double radius(Ship ship){
        if(ship.cells.isEmpty())return new double[]{14,19,25,32,39}[Math.max(0,Math.min(4,ship.tier-1))];
        measure(ship);
        return ship.nav.hullRadius;
    }

    private static boolean manifestAllowed(ServerLevel inner,Ship ship){
        for(var rider:inner.players()){
            if(ship.contains(rider.blockPosition())&&!rider.isSpectator()&&!ship.member(rider.getUUID()))return false;
        }
        return ship.view==null||ship.view.getPassengers().isEmpty();
    }

    private static boolean occupy(ServerLevel level,AABB area){
        return area.minX>=level.getWorldBorder().getMinX()&&area.maxX<=level.getWorldBorder().getMaxX()
                &&area.minZ>=level.getWorldBorder().getMinZ()&&area.maxZ<=level.getWorldBorder().getMaxZ();
    }

    private static boolean occupiesWorld(ServerLevel level,Ship ship,AABB area){
        return occupy(level,area)&&SalvagePlatform.flightArea(level,ship.source,area,ship.owner);
    }

    private static boolean corridor(ServerLevel home,Ship ship,int tick){
        var leases=CORRIDORS.computeIfAbsent(home.getServer(),server->new HashMap<>());
        leases.values().removeIf(c->tick-c.until>=0);
        var local=ship.body.bounds(homePoint(ship),dockAttitude(ship));
        var queue=new AABB(hold(ship),hold(ship)).inflate(radius(ship));
        var area=local.minmax(queue);
        if(!occupiesWorld(home,ship,area))return false;
        boolean free=leases.values().stream().noneMatch(c->c.level==home&&!c.trip.equals(ship.nav.trip)&&c.area.intersects(area));
        if(free)leases.put(ship.nav.trip,new Corridor(ship.nav.trip,ship.id,home,area,tick+RESERVATION_TIMEOUT));
        return free;
    }

    private static boolean ready(ServerLevel level,Ship ship,Vec3 at){
        if(level==null||at==null)return false;
        var area=ship.body.bounds(at,dockAttitude(ship)).inflate(16);
        int y=Math.max(level.getMinBuildHeight(),Math.min(level.getMaxBuildHeight()-1,BlockPos.containing(at).getY()));
        for(int x=BlockPos.containing(area.minX,0,0).getX()>>4;x<=BlockPos.containing(area.maxX,0,0).getX()>>4;x++){
            for(int z=BlockPos.containing(0,0,area.minZ).getZ()>>4;z<=BlockPos.containing(0,0,area.maxZ).getZ()>>4;z++){
                var chunk=level.getChunkSource().getChunkNow(x,z);
                if(chunk==null||!chunk.isLightCorrect()||!level.isPositionEntityTicking(new BlockPos(x<<4,y,z<<4)))return false;
            }
        }
        return true;
    }

    static boolean tick(ServerLevel inner,ServerLevel outside,Ship ship,VesselLedger book,int tick){
        var nav=ship.nav;
        if(!engaged(ship)){
            if(!locked(ship))return false;
            stop(ship);
            return true;
        }
        if(nav.paused){stop(ship);return true;}
        if(!ship.member(nav.actor)||!manifestAllowed(inner,ship)){
            blocked(ship,"access_revoked");
            return true;
        }
        if(nav.shape!=shape(ship)||!ship.connected){
            blocked(ship,"hull_changed");
            return true;
        }
        if(Vessels.navigationDrive(inner,ship)<nav.tier){
            blocked(ship,"drive_unavailable");
            return true;
        }
        switch(nav.stage){
            case PREFLIGHT -> preflight(inner,outside,ship,book,tick);
            case UNLATCH -> unlatch(outside,ship,book,tick);
            case DEPART -> depart(outside,ship,book,tick);
            case TURN -> {
                if(turn(outside,ship,book,dockAttitude(ship)))ascent(outside,ship,book);
            }
            case ASCEND_LOW,ASCEND_HIGH,DESCEND_HIGH,DESCEND_LOW -> vertical(outside,ship,book);
            case HANDOFF -> handoff(outside,ship,book);
            case QUEUE -> queue(outside,ship,book,tick);
            case ALIGN -> {
                if(dockingClear(outside,ship,tick)&&turn(outside,ship,book,dockAttitude(ship)))
                    advance(ship,book,Stage.APPROACH);
            }
            case APPROACH -> approach(outside,ship,book,tick);
            case CAPTURE -> capture(outside,ship,book,tick);
            default -> throw new IllegalStateException("Invalid automatic flight stage "+nav.stage);
        }
        if(ship.dirty&&tick%SAVE_INTERVAL==0)book.write(ship);
        return true;
    }

    private static void preflight(ServerLevel inner,ServerLevel outside,Ship ship,VesselLedger book,int tick){
        var nav=ship.nav;
        var q=dockAttitude(ship);
        boolean outbound=nav.course==Course.OUTBOUND;
        if(nav.course==Course.LOCAL){
            if(!dockingClear(outside,ship,tick)){preflightWait(outside,ship,book,nav.reason);return;}
            if(!clear(outside,ship,book,ship.origin,hold(ship),ship.body.attitude,ship.body.attitude)){
                preflightWait(outside,ship,book,"queue_obstructed");return;
            }
        }else{
            var start=outbound?hold(ship):ship.origin;
            if(outbound&&(!dockingClear(outside,ship,tick)||!ready(outside,ship,start))){
                preflightWait(outside,ship,book,nav.reason.isEmpty()?"origin_loading":nav.reason);return;
            }
            if(outbound&&!clear(outside,ship,book,ship.origin,start,q,q)
                    ||!outbound&&!clear(outside,ship,book,start,start,ship.body.attitude,q)
                    ||!column(outside,ship,book,start,q)){
                preflightWait(outside,ship,book,"departure_obstructed");return;
            }
            var target=destination(outside.getServer(),ship);
            if(!ready(target,ship,nav.arrival)){
                preflightWait(outside,ship,book,"destination_loading");return;
            }
            if(!column(target,ship,book,nav.arrival,q)){
                if(outbound&&nav.site+1<BELT_COLUMNS){
                    nav.arrival=beltPoint(ship,++nav.site);
                    nav.waitTicks=0;ship.dirty=true;
                }
                preflightWait(outside,ship,book,"destination_obstructed");return;
            }
            if(outbound&&!Vessels.navigationDisconnect(inner,ship)){
                preflightWait(outside,ship,book,"shore_transfer_pending");return;
            }
            nav.departure=start;
        }
        long cost=nav.course==Course.LOCAL?LOCAL_COST:flightCost(nav.tier);
        long newReserve=outbound?cost:nav.course==Course.INBOUND?0:nav.reserve;
        long energy=ship.energy;
        long reserve=nav.reserve;
        if(energy<cost+newReserve||!Vessels.navigationDebit(inner,ship,cost)){
            preflightWait(outside,ship,book,"insufficient_energy");return;
        }
        nav.prepaid=true;nav.reserve=newReserve;
        var next=outbound?Stage.UNLATCH:nav.course==Course.INBOUND?Stage.TURN:Stage.QUEUE;
        if(!advance(ship,book,next)){
            ship.energy=energy;nav.reserve=reserve;nav.prepaid=false;nav.stage=Stage.PREFLIGHT;
        }
    }

    private static void preflightWait(ServerLevel level,Ship ship,VesselLedger book,String reason){
        blocked(ship,reason);
        if(++ship.nav.waitTicks>=LOADING_LIMIT){
            var at=ship.nav.course==Course.OUTBOUND?Stage.LOCKED:Stage.FREE;
            finish(level,book,ship,at);
            ship.nav.reason=reason;
        }
    }

    private static boolean dockingClear(ServerLevel home,Ship ship,int tick){
        var reason=Vessels.navigationPort(home,ship,ship.nav.actor,true);
        if(reason!=null){blocked(ship,reason);return false;}
        if(!corridor(home,ship,tick)){blocked(ship,"corridor_waiting");return false;}
        return true;
    }

    private static void unlatch(ServerLevel outside,Ship ship,VesselLedger book,int tick){
        if(!dockingClear(outside,ship,tick))return;
        if(!captureVolumeClear(outside,ship)){blocked(ship,"collar_occupied");return;}
        ship.nav.reason="";
        if(++ship.nav.age>=HARD_LOCK_TICKS)advance(ship,book,Stage.DEPART);
        else ship.dirty=true;
    }

    private static void depart(ServerLevel outside,Ship ship,VesselLedger book,int tick){
        if(!dockingClear(outside,ship,tick)){
            if(ship.origin.equals(homePoint(ship))){
                ship.energy=Math.min(ship.capacity(),ship.energy+flightCost(ship.nav.tier));
                ship.nav.reserve=0;
                var reason=ship.nav.reason;
                finish(outside,book,ship,Stage.LOCKED);
                ship.nav.reason=reason;
            }
            return;
        }
        if(!captureVolumeClear(outside,ship)){blocked(ship,"collar_occupied");return;}
        if(waypoint(outside,ship,book,hold(ship),dockAttitude(ship),.23))ascent(outside,ship,book);
    }

    private static void ascent(ServerLevel level,Ship ship,VesselLedger book){
        // Release the approaches once the hull clears the port, while retaining the column leases.
        var entries=CORRIDORS.get(level.getServer());
        if(entries!=null)entries.remove(ship.nav.trip);
        double transition=transition(level,ship);
        leg(ship,book,Stage.ASCEND_LOW,transition,lowTicks(ship.origin.y,transition));
    }

    private static double transition(ServerLevel level,Ship ship){
        return Math.max(TRANSITION,level.getMaxBuildHeight()+radius(ship)+2);
    }

    private static boolean column(ServerLevel level,Ship ship,VesselLedger book,Vec3 at,Quaternionf q){
        if(level==null||at==null)return false;
        var area=ship.body.bounds(at,q);
        double transition=transition(level,ship);
        return area.minY>level.getMinBuildHeight()&&area.maxY<level.getMaxBuildHeight()&&transition<APEX
                &&clear(level,ship,book,at,atY(at,transition),q,q);
    }

    private static void vertical(ServerLevel level,Ship ship,VesselLedger book){
        var nav=ship.nav;
        var q=dockAttitude(ship);
        int age=nav.age+1;
        var next=atY(ship.origin,altitude(nav.beginY,nav.endY,age,nav.duration));
        if(nav.stage==Stage.ASCEND_LOW||nav.stage==Stage.DESCEND_LOW){
            double delta=next.y-ship.origin.y;
            double maximumBraking=Math.max(.025,5.774*Math.abs(nav.endY-nav.beginY)/(nav.duration*(double)nav.duration));
            double clearance=Math.min(Math.abs(nav.endY-ship.origin.y),BeltKinematics.brakingDistance(Math.abs(delta),maximumBraking));
            var limit=atY(ship.origin,ship.origin.y+Math.copySign(clearance,delta));
            if(!clear(level,ship,book,ship.origin,limit,q,q)){
                blocked(ship,"path_obstructed");
                return;
            }
        }
        if(!move(level,ship,book,next,q))return;
        nav.age=age;ship.dirty=true;
        if(age<nav.duration)return;
        switch(nav.stage){
            case ASCEND_LOW -> leg(ship,book,Stage.ASCEND_HIGH,APEX,highTicks(nav.tier,nav.duration));
            case ASCEND_HIGH -> advance(ship,book,Stage.HANDOFF);
            case DESCEND_HIGH -> {
                double destination=(nav.rollback?nav.departure:nav.arrival).y;
                leg(ship,book,Stage.DESCEND_LOW,destination,lowTicks(ship.origin.y,destination));
            }
            case DESCEND_LOW -> {
                stop(ship);
                if(level.dimension().equals(Expeditions.BELT))finish(level,book,ship,Stage.FREE);
                else advance(ship,book,Stage.QUEUE);
            }
            default -> throw new IllegalStateException("Invalid vertical phase "+nav.stage);
        }
    }

    private static void handoff(ServerLevel outside,Ship ship,VesselLedger book){
        var nav=ship.nav;
        var target=destination(outside.getServer(),ship);
        var q=dockAttitude(ship);
        boolean loaded=ready(target,ship,nav.arrival);
        if(loaded&&column(target,ship,book,nav.arrival,q)){
            var end=atY(nav.arrival,APEX);
            if(clear(target,ship,book,end,end,q,q)&&transfer(outside,target,ship,book,end,q))return;
        }else if(loaded&&nav.course==Course.OUTBOUND&&nav.site+1<BELT_COLUMNS){
            nav.arrival=beltPoint(ship,++nav.site);
            nav.waitTicks=0;ship.dirty=true;
        }
        blocked(ship,loaded?"arrival_obstructed":"arrival_loading");
        if(book.offline||++nav.waitTicks<LOADING_LIMIT)return;
        if(!column(outside,ship,book,nav.departure,q)){
            nav.reason="departure_and_arrival_obstructed";
            return;
        }
        nav.rollback=true;
        if(nav.course==Course.OUTBOUND)nav.reserve=0;
        descent(outside,ship,book,nav.departure);
    }

    /** Stage the new exterior before the atomic ledger rename. Nobody aboard moves levels. */
    private static boolean transfer(ServerLevel outside,ServerLevel target,Ship ship,VesselLedger book,Vec3 origin,Quaternionf q){
        var candidate=VesselViews.create(target);
        candidate.setUUID(ship.id);
        candidate.noPhysics=true;
        candidate.project(origin,q,ship.cells,ship.revision);
        if(!target.addFreshEntity(candidate)||candidate.isRemoved()||candidate.isVehicle()
                ||!ship.body.clearNavigationPath(target,candidate,origin,origin,q,q)){
            candidate.discard();
            return false;
        }
        var source=ship.view;
        var old=ship.origin;
        var world=ship.world;
        ship.world=target.dimension().location().toString();
        ship.origin=origin;
        stop(ship);
        if(!descent(target,ship,book,ship.nav.arrival)){
            candidate.discard();
            ship.world=world;ship.origin=old;ship.nav.stage=Stage.HANDOFF;
            return false;
        }
        ship.view=candidate;
        candidate.noPhysics=false;
        if(source!=null)source.discard();
        ship.windows.closeNear();
        Vessels.navigationReleaseExterior(outside,ship);
        maintain(target.getServer(),ship);
        return true;
    }

    private static boolean descent(ServerLevel level,Ship ship,VesselLedger book,Vec3 at){
        double transition=transition(level,ship);
        return leg(ship,book,Stage.DESCEND_HIGH,transition,highTicks(ship.nav.tier,lowTicks(transition,at.y)));
    }

    private static void queue(ServerLevel outside,Ship ship,VesselLedger book,int tick){
        // The return comes down over the holding point even if its assigned berth is unavailable.
        if(!dockingClear(outside,ship,tick))return;
        if(waypoint(outside,ship,book,hold(ship),ship.body.attitude,.30))advance(ship,book,Stage.ALIGN);
    }

    private static void approach(ServerLevel outside,Ship ship,VesselLedger book,int tick){
        if(!dockingClear(outside,ship,tick))return;
        var target=homePoint(ship);
        var q=dockAttitude(ship);
        double distance=ship.origin.distanceTo(target);
        if(distance<=8&&!captureVolumeClear(outside,ship)){blocked(ship,"collar_occupied");return;}
        // Validate the reserved lane from the stopped pose before reapplying thrust. A
        // shorter first step after braking must not let the ship creep into a blocked lane.
        if(!clear(outside,ship,book,ship.origin,target,ship.body.attitude,q)){
            blocked(ship,"path_obstructed");
            return;
        }
        if(waypoint(outside,ship,book,target,q,approachLimit(distance)))
            advance(ship,book,Stage.CAPTURE);
    }

    private static void capture(ServerLevel outside,Ship ship,VesselLedger book,int tick){
        var nav=ship.nav;
        var origin=homePoint(ship);
        var q=dockAttitude(ship);
        double angle=angle(ship.body.attitude,q);
        if(!dockingClear(outside,ship,tick)||!captureVolumeClear(outside,ship)
                ||!clear(outside,ship,book,ship.origin,origin,ship.body.attitude,q)){
            nav.age=0;
            if(nav.reason.isEmpty())blocked(ship,"collar_occupied");
            return;
        }
        if(ship.origin.distanceTo(origin)>.12||angle>Math.toRadians(1.5)
                ||ship.body.velocity.lengthSqr()>.025*.025||ship.body.spin.lengthSquared()>Math.pow(Math.toRadians(.15),2)){
            advance(ship,book,Stage.ALIGN);
            return;
        }
        nav.reason="";
        stop(ship);
        if(++nav.age<HARD_LOCK_TICKS)return;
        if(ship.origin.distanceTo(origin)>.015||angle>Math.toRadians(.2)){
            advance(ship,book,Stage.ALIGN);
            return;
        }
        ship.origin=origin;ship.body.attitude.set(q);
        ship.view.project(origin,q,ship.cells,ship.revision);
        finish(outside,book,ship,Stage.LOCKED);
    }

    private static boolean captureVolumeClear(ServerLevel level,Ship ship){
        var first=DockLayout.rotate(new BlockPos(-6,-3,-9),ship.forward);
        var last=DockLayout.rotate(new BlockPos(6,3,-3),ship.forward);
        var zone=new AABB(homePoint(ship).add(first.getX(),first.getY(),first.getZ()),
                homePoint(ship).add(last.getX(),last.getY(),last.getZ())).inflate(.5);
        return level.players().stream().noneMatch(p->!p.isSpectator()&&p.getBoundingBox().intersects(zone))
                &&level.getEntities(ship.view,zone,e->!e.isSpectator()&&
                    (e instanceof net.minecraft.world.entity.LivingEntity||e.isPickable()||e.isVehicle())).isEmpty();
    }

    private static boolean waypoint(ServerLevel level,Ship ship,VesselLedger book,Vec3 target,Quaternionf q,double limit){
        var delta=target.subtract(ship.origin);
        double remaining=delta.length();
        double acceleration=.025;
        double speed=Math.min(brakingLimit(limit,remaining,acceleration),ship.body.velocity.length()+acceleration);
        var next=remaining<=Math.max(EDGE,speed)?target:ship.origin.add(delta.scale(speed/remaining));
        return move(level,ship,book,next,q)&&next.equals(target);
    }

    private static double angle(Quaternionf start,Quaternionf end){
        double dot=(double)start.x*end.x+(double)start.y*end.y+(double)start.z*end.z+(double)start.w*end.w;
        return 2*Math.acos(Math.min(1,Math.abs(dot)/Math.sqrt(norm(start)*norm(end))));
    }

    private static double norm(Quaternionf q){
        return (double)q.x*q.x+(double)q.y*q.y+(double)q.z*q.z+(double)q.w*q.w;
    }

    private static boolean turn(ServerLevel level,Ship ship,VesselLedger book,Quaternionf end){
        double angle=angle(ship.body.attitude,end);
        var next=angle<=MAX_ANGLE?end:new Quaternionf(ship.body.attitude).slerp(end,(float)(MAX_ANGLE/angle)).normalize();
        return move(level,ship,book,ship.origin,next)&&next==end;
    }

    private static boolean clear(ServerLevel level,Ship ship,VesselLedger book,Vec3 from,Vec3 to,Quaternionf a,Quaternionf b){
        var area=ship.body.bounds(from,a).minmax(ship.body.bounds(to,b));
        if(angle(a,b)>1e-4)area=new AABB(from,to).inflate(radius(ship));
        if(!occupiesWorld(level,ship,area))return false;
        String world=level.dimension().location().toString();
        for(var other:book.ships.values()){
            if(other==ship||other.phase!=Phase.LIVE||!world.equals(other.world)||other.view!=null&&!other.view.isRemoved())continue;
            var parked=other.cells.isEmpty()?new AABB(other.origin,other.origin).inflate(radius(other)):
                    other.body.bounds(other.origin,other.body.attitude);
            if(area.intersects(parked))return false;
        }
        var view=ship.view!=null&&ship.view.level()==level?ship.view:null;
        return ship.body.clearNavigationPath(level,view,from,to,a,b);
    }

    private static boolean move(ServerLevel level,Ship ship,VesselLedger book,Vec3 next,Quaternionf q){
        if(!clear(level,ship,book,ship.origin,next,ship.body.attitude,q)){
            blocked(ship,"path_obstructed");
            return false;
        }
        var before=ship.body.attitude;
        var local=new Quaternionf(before).conjugate().mul(q);
        if(local.w<0)local.set(-local.x,-local.y,-local.z,-local.w);
        var difference=new Vector3f(local.x,local.y,local.z);
        var center=new Vector3f((float)ship.body.center.x,(float)ship.body.center.y,(float)ship.body.center.z);
        var offset=new Vector3f(center);
        q.transform(center);before.transform(offset);
        ship.body.velocity=next.subtract(ship.origin).add(center.x-offset.x,center.y-offset.y,center.z-offset.z);
        ship.body.spin.set(difference.mul(2));
        ship.origin=next;ship.body.attitude.set(q);
        ship.view.project(next,q,ship.cells,ship.revision);
        ship.nav.reason="";ship.dirty=true;
        return true;
    }

    private static void blocked(Ship ship,String reason){
        ship.nav.reason=reason;
        stop(ship);
    }

    private static void stop(Ship ship){
        ship.halt();
        ship.body.velocity=Vec3.ZERO;
        ship.body.spin.zero();
    }

    private static boolean advance(Ship ship,VesselLedger book,Stage stage){
        var nav=ship.nav;
        nav.stage=stage;nav.reason="";nav.age=0;nav.duration=0;nav.waitTicks=0;
        stop(ship);
        return book.write(ship);
    }

    private static boolean leg(Ship ship,VesselLedger book,Stage stage,double to,int duration){
        var nav=ship.nav;
        nav.stage=stage;nav.reason="";nav.age=0;nav.waitTicks=0;
        nav.duration=duration;nav.beginY=ship.origin.y;nav.endY=to;
        stop(ship);
        return book.write(ship);
    }

    private static void finish(ServerLevel level,VesselLedger book,Ship ship,Stage stage){
        ship.nav.end(stage);
        stop(ship);
        release(level.getServer(),ship);
        ship.wake=Math.max(ship.wake,200);
        book.write(ship);
    }
}
