package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.docking.gt.DockMachines;
import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;
import java.util.*;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

public final class VesselDocks {
    private VesselDocks(){}
    static ServerLevel home(MinecraftServer server,Ship s){
        return server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(s.homeWorld)));
    }
    static boolean occupied(ServerLevel l,BlockPos ctrl){
        if(l.dimension().equals(Vessels.WORLD))return false;
        for(var s:Vessels.log(l.getServer()).ships.values())
            if(s.paired()&&ctrl.equals(s.portPos)&&s.homeWorld.equals(l.dimension().location().toString()))return true;
        return false;
    }
    public static boolean blocksTransfer(MinecraftServer server,UUID station){
        for(var s:Vessels.log(server).ships.values())
            if(s.paired()&&s.stationId.equals(station)&&VesselNavigation.blocksTransfer(s))return true;
        return false;
    }
    static boolean protectedAt(Ship s,BlockPos pos){
        if(!s.paired())return pos.equals(s.plot);
        if(VesselNavigation.engaged(s))return true;
        var part=DockLayout.hull().get(pos.subtract(s.plot));
        return part!=null&&!part.equals("glass")&&!part.equals("helm")&&!part.equals("base")&&!part.equals("rcs");
    }
    public static boolean gridEnabled(ServerLevel inner,BlockPos controller,UUID serial){
        if(serial==null||!inner.dimension().equals(Vessels.WORLD))return false;
        var book=Vessels.log(inner.getServer());
        var ship=book.at(controller);
        return !book.offline&&ship!=null&&!ship.checkSource&&!ship.weather.distress()
                &&serial.equals(ship.coreId)&&controller.equals(ship.plot.offset(DockLayout.CORE));
    }
    static boolean hasCore(ServerLevel level,Ship s){
        if(!s.paired())return level.getBlockState(s.plot).is(Blocks.LODESTONE);
        return s.coreId.equals(DockMachines.coreSerial(level,s.plot))&&net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(s.plot.offset(DockLayout.CORE)).getBlock()).getPath().endsWith("vessel_core_mk"+s.tier);
    }
    static boolean lockedBlock(ServerLevel level,BlockPos at,BlockState st){
        var path=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
        // Legacy creative selections may never lift a docking kit, including a spent core.
        // Neighbouring builds, even within the same berth, are independent of its serial.
        return path.startsWith("vessel_");
    }
    static String verify(ServerLevel l,Ship s,UUID actor,boolean power){
        if(l==null||!l.dimension().location().toString().equals(s.homeWorld)||!l.hasChunkAt(s.portPos))return "port_offline";
        if(!s.portId.equals(DockMachines.serial(l,s.portPos))||s.forward!=DockMachines.forward(l,s.portPos))return "port_identity";
        if(!s.sandbox&&!s.stationId.equals(VesselHooks.station(l,s.portPos,actor,false,false)))return "station_access";
        if(!DockMachines.ready(l,s.portPos,s.tier))return "port_unformed";
        if(power&&!DockMachines.portPowered(l,s.portPos,s.tier))return "port_unpowered";
        return null;
    }
    private static Ship find(ServerLevel l,BlockPos at){
        for(var s:Vessels.log(l.getServer()).plots.values())
            if(s.paired()&&s.portPos.equals(at)&&s.homeWorld.equals(l.dimension().location().toString())
                    &&s.portId.equals(DockMachines.serial(l,at)))return s;
        return null;
    }
    static boolean fail(ServerPlayer p,String key){return fail(p,Component.translatable(key),key);}
    private static boolean fail(ServerPlayer p,Component message,String reason){
        com.mojang.logging.LogUtils.getLogger().debug("Dock rejected {} {}",p.getUUID(),reason);
        p.sendSystemMessage(message);return false;
    }
    private static boolean fail(ServerPlayer p,Component message){
        com.mojang.logging.LogUtils.getLogger().debug("Dock rejected {} {}",p.getUUID(),message.getString());
        p.sendSystemMessage(message);return false;
    }
    static boolean close(ServerPlayer p,BlockPos pos){return p.distanceToSqr(Vec3.atCenterOf(pos))<=64&&p.isAlive()&&!p.isSpectator();}
    public static boolean initialize(ServerPlayer p,BlockPos ctrl,int tier){
        var l=p.serverLevel();var book=Vessels.log(p.server);var inner=Vessels.interior(p.server);
        if(book.offline||inner==null||tier<1||tier>5||l==inner||!close(p,ctrl)||!p.mayBuild())return false;
        boolean demo=p.isCreative()&&l.dimension().equals(Expeditions.BELT);
        var site=VesselHooks.station(l,ctrl,p.getUUID(),true,true);
        if(site==null&&!demo)return fail(p,"ia.docking.error.station_access");
        if(!DockMachines.ready(l,ctrl,tier))return fail(p,"ia.docking.error.port_unformed");
        var serial=DockMachines.serial(l,ctrl);
        if(serial==null||occupied(l,ctrl)||book.plots.values().stream().anyMatch(ship->serial.equals(ship.portId)))
            return fail(p,"ia.docking.error.pairing_used");
        var forward=DockMachines.forward(l,ctrl);
        var center=DockLayout.origin(ctrl,forward);
        var area=new AABB(center).inflate(5,5,5).expandTowards(-2*forward.getStepX(),0,-2*forward.getStepZ());
        if(!SalvagePlatform.flightArea(l,center,area,p.getUUID()))return fail(p,"ia.docking.error.station_bounds");
        if(!l.getEntities((Entity)null,area,e->!e.isSpectator()&&e.isAlive()).isEmpty()
                ||l.players().stream().anyMatch(q->area.intersects(q.getBoundingBox())))return fail(p,"ia.docking.error.clear_hull_area");
        for(int x=-4;x<=4;x++)for(int y=-4;y<=4;y++)for(int z=-7;z<=4;z++){
            var at=center.offset(DockLayout.rotate(new BlockPos(x,y,z),forward));
            if(!Vessels.build(p,at)||!l.getBlockState(at).isAir()
                    ||cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids.material(l,at)!=0)
                return fail(p,Component.translatable("ia.docking.error.hull_cell_blocked",at.toShortString()));
        }
        if(!DockMachines.consumeKit(l,ctrl,tier,p,true))return fail(p,"ia.docking.error.kit_or_power");
        var s=new Ship(UUID.randomUUID(),p.getUUID(),l.dimension().location().toString(),center,book.allocate());
        s.homeWorld=s.world;s.portId=serial;s.coreId=UUID.randomUUID();s.portPos=ctrl.immutable();s.forward=forward;s.tier=tier;
        s.display="IA-"+s.id.toString().substring(0,6);s.stationId=demo?serial:site;s.sandbox=demo;
        s.body.attitude.rotationY((float)Math.atan2(forward.getStepX(),forward.getStepZ()));
        s.nav.lockHome();s.energy=p.isCreative()?s.capacity():0;
        Vessels.pin(inner,s);
        var plan=new LinkedHashMap<BlockPos,BlockState>();
        try{
            for(var part:DockLayout.hull().entrySet()){
                var local=part.getKey();var kind=part.getValue();
                var st=DockMachines.shipBlock(inner,local,kind,tier);
                if(st==null||st.isAir()||!inner.getBlockState(s.plot.offset(local)).isAir())throw new IllegalStateException("Invalid initial cell "+part);
                if(st.hasProperty(BlockStateProperties.FACING)&&!st.hasBlockEntity())
                    st=st.setValue(BlockStateProperties.FACING,DockLayout.jets().getOrDefault(local,Direction.NORTH));
                if(st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)&&!st.hasBlockEntity())
                    st=st.setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH);
                plan.put(local,st);
            }
            if(!book.write(s)){Vessels.retireView(inner,s);return false;}
            for(int phase=0;phase<3;phase++)for(var part:plan.entrySet()){
                var st=part.getValue();var at=s.plot.offset(part.getKey());
                if((part.getKey().equals(DockLayout.CORE)?2:st.hasBlockEntity()?1:0)!=phase)continue;
                if(!inner.setBlock(at,st,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE))throw new IllegalStateException("Cannot place "+at);
            }
            for(var local:plan.keySet()){
                var at=s.plot.offset(local);
                var st=inner.getBlockState(at);
                if(DockLayout.hull().get(local).equals("glass"))inner.setBlock(at,Block.updateFromNeighbourShapes(st,inner,at),Block.UPDATE_CLIENTS);
                if(st.hasBlockEntity())VesselMachines.afterPlacement(inner.getBlockEntity(at));
                inner.updateNeighborsAt(at,st.getBlock());
            }
            if(!DockMachines.bindCore(inner,s.plot,s.coreId))throw new IllegalStateException("Already paired vessel core");
            if(!hasCore(inner,s)||!DockMachines.shipReady(inner,s.plot,tier)||!Vessels.show(l,s,Vessels.read(inner,s)))throw new IllegalStateException("Missing hull");
            // Nobody can enter a LIFTING ship. Validate its cells, core and exterior before
            // debiting the live inventories in this same server tick.
            var payment=VesselPayment.take(p,ctrl,tier,s.id,entries->{
                var journal=s.data();
                journal.put("Kit",entries);
                return book.intent(s,journal);
            });
            if(!DockMachines.bindPort(l,ctrl,s.portId))throw new IllegalStateException("Already paired dock");
            Vessels.flushHandoff(l,inner);
            payment.persist(p);
            s.phase=Phase.LIVE;s.wake=250;
            if(!book.write(s))throw new IllegalStateException("Cannot commit ship record");
            book.clearIntent(s);
            p.sendSystemMessage(Component.translatable("ia.docking.message.bound",s.display,s.coreId.toString().substring(0,8)));return true;
        }catch(Exception e){
            Vessels.conflict(book,inner,s,e);
            return fail(p,Component.translatable("ia.docking.error.initialization_quarantined",s.id.toString()));
        }
    }
    // The manipulator is fixed to the port. It never rides away on the departing ship.
    static void updateGantry(MinecraftServer server,Ship s,int tick){
        if(s.gantry==null&&tick%10!=0)return;
        var dock=home(server,s);
        if(dock==null||!dock.hasChunkAt(s.portPos)||dock.players().stream().noneMatch(p->p.distanceToSqr(Vec3.atCenterOf(s.portPos))<96*96)
                ||!s.portId.equals(DockMachines.serial(dock,s.portPos))){
            removeGantry(s);return;
        }
        if(s.gantry==null||s.gantry.isRemoved()){
            var render=VesselViews.create(dock);render.noPhysics=true;
            render.mechanism(s.tier,VesselNavigation.coupling(s),false,true);
            render.project(Vec3.atCenterOf(s.source),dockRotation(s),Map.of(),1);
            if(dock.addFreshEntity(render))s.gantry=render;
            else render.discard();
        }else s.gantry.mechanism(s.tier,VesselNavigation.coupling(s),false,true);
    }
    static Quaternionf dockRotation(Ship s){
        return new Quaternionf().rotationY((float)Math.atan2(s.forward.getStepX(),s.forward.getStepZ()));
    }
    static void removeGantry(Ship s){
        if(s.gantry!=null)s.gantry.discard();
        s.gantry=null;
    }
    static void service(ServerLevel inner,ServerLevel outside,Ship s,int tick){
        s.systems.refresh(inner,s,tick);
        boolean locked=VesselNavigation.locked(s)&&!VesselNavigation.engaged(s);
        if(locked&&tick%5==0&&s.systems.ready&&verify(outside,s,s.owner,true)==null
                &&(s.sandbox||VesselHooks.station(outside,s.portPos,s.owner,false,true)!=null)){
            s.systems.transferring=true;
            try{
                int amount=DockMachines.service(outside,s.portPos,inner,s.plot,s.tier,(int)Math.min(s.capacity()-s.energy,40960L<<(2*(s.tier-1))),s.systems.cargo);
                if(amount>0){s.energy=Math.min(s.capacity(),s.energy+amount);s.dirty=true;}
            }finally{s.systems.transferring=false;}
        }
        if(s.view!=null)s.view.mechanism(s.tier,0,s.systems.working,false);
        if(locked||!VesselNavigation.engaged(s)&&!s.weather.disabled())s.passage.tick(inner,outside,s,tick);
        else s.passage.clear();
    }
    static boolean disembark(ServerPlayer p,Ship s){
        var l=home(p.server,s);
        if(l==null||verify(l,s,p.getUUID(),false)!=null)return false;
        var pos=s.source.relative(s.forward.getOpposite(),10).below();
        if(!SalvagePlatform.canExit(l,s.source,pos,p))return false;
        var feet=Vessels.safe(l,pos);return feet!=null&&DockPassage.transfer(p,l,feet,s.forward,false);
    }
    static boolean retire(ServerPlayer p,Ship s){
        return retire(p,s,false);
    }
    static boolean vacant(ServerLevel inner,Ship s){
        var cabin=new AABB(Vec3.atLowerCornerOf(s.min()),Vec3.atLowerCornerOf(s.max().offset(1,1,1))).inflate(1);
        return !CabinCargo.occupied(s)&&inner.players().stream().noneMatch(q->cabin.intersects(q.getBoundingBox()))
                &&inner.getEntities((Entity)null,cabin,e->!(e instanceof VesselView)&&e.isAlive()).isEmpty();
    }
    static boolean retire(ServerPlayer p,Ship s,boolean salvage){
        var l=p.serverLevel();var inner=Vessels.interior(p.server);var log=Vessels.log(p.server);
        if(inner==null||s==null||s.phase!=Phase.LIVE&&!(salvage&&s.phase==Phase.WRECK)||!s.paired()||!s.owner.equals(p.getUUID())||
                !close(p,s.portPos)||verify(l,s,p.getUUID(),false)!=null||!log.clearForRecovery(s)||
                VesselNavigation.engaged(s)||s.systems.transferring||
                !s.sandbox&&!s.stationId.equals(VesselHooks.station(l,s.portPos,p.getUUID(),true,true)))return false;
        if(s.patches!=(s.phase==Phase.WRECK?VesselRescue.FEE:0)){
            p.sendSystemMessage(Component.translatable("ia.hull.fee",s.phase==Phase.WRECK?VesselRescue.FEE:0,s.patches));
            return false;
        }
        if(salvage){
            if(!VesselRescue.recoverable(p,s))return false;
            // A dormant wreck has no tickets. Load this plot only, without waking its flight.
            Vessels.read(inner,s);
        }else if(s.weather.disabled()||!VesselNavigation.locked(s)||s.view==null)return false;
        if(!hasCore(inner,s)||!vacant(inner,s))return fail(p,"ia.docking.error.vessel_not_empty");
        var job=VesselTransfer.scan(inner,p,s.plot,s.min(),s.max(),false);
        if(job==null)return fail(p,"ia.docking.error.unsupported_vessel_blocks");
        var previous=s.landing;
        s.landing=s.source;job.orient(s.forward);
        if(!Vessels.transfer(log,s,job,l,p,false)){
            if(s.phase==Phase.LIVE||s.phase==Phase.WRECK)s.landing=previous;
            return fail(p,"ia.docking.error.retirement_area_blocked");
        }
        removeGantry(s);Vessels.retireView(inner,s);
        p.sendSystemMessage(Component.translatable("ia.docking.message.retired"));
        return true;
    }
    static boolean interact(ServerPlayer p,BlockPos pos){
        if(!p.level().dimension().equals(Vessels.WORLD))return false;
        var s=Vessels.aboard(p);
        if(s==null||!s.paired()||!VesselEquipment.id(p.level().getBlockState(pos)).equals("vessel_helm"))return false;
        if(close(p,pos))display(p,pos,s.tier,s);
        return true;
    }
    public static void openPort(ServerPlayer p,BlockPos pos,int tier){
        if(!close(p,pos)||p.level().dimension().equals(Vessels.WORLD))return;
        var current=find(p.serverLevel(),pos);
        if(!portAccess(p,pos,current)){fail(p,"ia.docking.error.no_access");return;}
        display(p,pos,tier,null);
    }
    private static boolean portAccess(ServerPlayer p,BlockPos pos,Ship ship){
        if(ship!=null&&!ship.member(p.getUUID()))return false;
        if(p.serverLevel().dimension().equals(Expeditions.BELT))return p.isCreative();
        var allowed=VesselHooks.station(p.serverLevel(),pos,p.getUUID(),ship==null,ship==null);
        return allowed!=null&&(ship==null||allowed.equals(ship.stationId));
    }
    private static Component navigationLabel(Ship ship){
        var nav=VesselNavigation.status(ship);
        var stage=Component.translatable("ia.docking.stage."+nav.stage().name().toLowerCase(Locale.ROOT));
        return nav.reason().isEmpty()?stage:Component.translatable("ia.docking.stage_reason",stage,
                Component.translatable("ia.docking.reason."+nav.reason()));
    }
    private static final Map<ServerPlayer, Panel> PANELS=new WeakHashMap<>();
    private static void display(ServerPlayer p,BlockPos pos,int tier,Ship aboard){
        if(p.containerMenu!=p.inventoryMenu)return;
        var old=PANELS.remove(p);
        if(old!=null)old.stop();
        var panel=new Panel(p,pos,tier,aboard);
        if(!panel.valid(p))return;
        PANELS.put(p,panel);
        panel.send(p,true);
    }

    static void logout(ServerPlayer p){
        CabinCargo.disconnect(p);
        var panel=PANELS.remove(p);
        if(panel!=null)panel.stop();
    }
    static void tickPanels(MinecraftServer server){
        if(PANELS.isEmpty())return;
        int tick=server.getTickCount();
        for(var p:List.copyOf(PANELS.keySet())){
            if(p.server!=server)continue;
            var panel=PANELS.get(p);
            if(panel==null)continue;
            if(p.isRemoved()||tick-panel.heartbeat>60||!panel.valid(p)){
                panel.close(p);continue;
            }
            if(panel.piloting && (tick-panel.input>10||!panel.canFly(p))){
                panel.stop();panel.send(p,false);
            }else if(tick%6==0)panel.send(p,false);
        }
    }
    static void handle(ServerPlayer p,UUID token,int action,int mask){
        var panel=PANELS.get(p);
        if(panel==null||!panel.token.equals(token))return;
        if(action==-1||!panel.valid(p)){panel.close(p);return;}
        int tick=p.server.getTickCount();
        panel.heartbeat=tick;
        if(action==0)return;
        if(action==1){
            if(!panel.piloting)return;
            var keys=new FlightKeys(mask);
            if(!keys.valid()||!panel.canFly(p)){panel.stop();panel.send(p,false);return;}
            if(panel.input==tick&&!keys.brake())return;
            var thrust=new Vec3(keys.x(),keys.y(),keys.z()).scale(keys.gain());
            var torque=new Vec3(keys.pitch(),keys.yaw(),keys.roll()).scale(keys.gain());
            if(!Vessels.control(p,panel.s.id,thrust,torque,keys.brake())){
                panel.stop();panel.send(p,false);return;
            }
            panel.input=tick;
            // The ship also has its own dead-man timer, independent of session cleanup.
            if(!keys.brake())panel.s.turnTicks=11;
            return;
        }
        if(action==2){panel.stop();panel.send(p,false);return;}
        if(panel.piloting||panel.lastAction==tick)return;
        panel.lastAction=tick;
        panel.click(p,action);
    }

    private static final class Panel {
        final Ship s;
        final BlockPos at;
        final int tier;
        final UUID serial,token=UUID.randomUUID();
        final boolean port;
        final ResourceKey<Level> world;
        final net.minecraft.nbt.CompoundTag kit=new net.minecraft.nbt.CompoundTag();
        int moduleIndex;
        int confirmUntil,heartbeat,input=-1,lastAction=-1;
        boolean piloting;
        Panel(ServerPlayer p,BlockPos pos,int tier,Ship aboard){
            at=pos.immutable();this.tier=tier;port=aboard==null;world=p.level().dimension();
            s=port?find(p.serverLevel(),at):aboard;
            serial=port?DockMachines.serial(p.serverLevel(),at):s.portId;
            heartbeat=p.server.getTickCount();
            if(s==null){
                var parts=new LinkedHashMap<Item,Integer>();
                DockLayout.hull().forEach((local,type)->parts.merge(DockMachines.shipBlock(p.serverLevel(),local,type,tier)
                        .getBlock().asItem(),1,Integer::sum));
                parts.put(cn.minerealms.ImmersiveAstra.docking.DockContent.item("vessel_small_engine_mk"+tier),1);
                parts.forEach((item,count)->kit.putInt(item.getDescriptionId(),count));
            }
        }
        boolean valid(ServerPlayer p){
            if(!world.equals(p.level().dimension())||!VesselDocks.close(p,at)||serial==null||p.containerMenu!=p.inventoryMenu)return false;
            return port?serial.equals(DockMachines.serial(p.serverLevel(),at))&&portAccess(p,at,s)&&find(p.serverLevel(),at)==s:
                Vessels.aboard(p)==s&&s.member(p.getUUID())&&s.contains(at)&&serial.equals(s.portId)
                    &&VesselEquipment.id(p.level().getBlockState(at)).equals("vessel_helm");
        }
        boolean canFly(ServerPlayer p){
            return !port&&s.phase==Phase.LIVE&&s.owner.equals(p.getUUID())&&s.connected&&!s.weather.disabled()
                    &&!VesselNavigation.engaged(s)&&!VesselNavigation.locked(s)
                    &&s.systems.helmNear(s,p)&&s.view!=null&&!s.checkSource&&Vessels.exterior(p.server,s)!=null
                    &&s.energy>VesselNavigation.reserve(s)&&s.systems.grade(s)>0;
        }
        void stop(){
            if(piloting)s.halt();
            piloting=false;
        }
        void close(ServerPlayer p){
            stop();PANELS.remove(p);
            if(!p.isRemoved()){
                var tag=new net.minecraft.nbt.CompoundTag();
                tag.putUUID("id",token);tag.putBoolean("close",true);
                ConsoleLink.send(p,tag);
            }
        }
        void send(ServerPlayer p,boolean open){
            var tag=new net.minecraft.nbt.CompoundTag();
            tag.putUUID("id",token);tag.putBoolean("open",open);tag.putBoolean("port",port);
            tag.putInt("tier",tier);tag.putBoolean("manual",piloting);
            if(s==null)tag.put("kit",kit.copy());
            else{
                var nav=VesselNavigation.status(s);
                tag.putString("phase",s.phase.name().toLowerCase(Locale.ROOT));
                tag.putBoolean("owner",s.owner.equals(p.getUUID()));
                tag.putString("name",s.display);
                tag.putString("stage",nav.stage().name().toLowerCase(Locale.ROOT));
                tag.putString("reason",nav.reason());tag.putBoolean("paused",nav.paused());
                tag.putBoolean("canFly",canFly(p));
                tag.putBoolean("home",s.world.equals(s.homeWorld));
                tag.putLong("energy",s.energy);tag.putLong("capacity",s.capacity());
                tag.putLong("reserve",nav.returnReserve());
                tag.putString("pos",BlockPos.containing(s.origin).toShortString());
                tag.putDouble("speed",s.body.velocity.length()*20);
                tag.putDouble("spin",Math.toDegrees(s.body.spin.length()*20));
                tag.putInt("blocks",s.cells.size());tag.putInt("limit",s.limit());
                tag.putLong("mass",Math.round(s.body.mass));tag.putInt("budget",s.systems.budget(s));
                tag.putInt("jets",s.systems.nozzles);tag.putInt("engines",s.systems.engines);
                tag.putInt("grade",s.systems.grade(s));tag.putInt("cargo",s.systems.cargo);
                tag.putBoolean("sealed",s.systems.sealed);tag.putBoolean("ready",s.systems.ready);
                tag.putBoolean("linked",s.connected);
                if(!port && !s.systems.modules.isEmpty() && s.member(p.getUUID())){
                    moduleIndex%=s.systems.modules.size();
                    tag.putInt("modules",s.systems.modules.size());
                    tag.putInt("moduleIndex",moduleIndex+1);
                    var local=s.systems.modules.get(moduleIndex);
                    var laser=VesselLasers.read(p.serverLevel(),s,local,p.getUUID());
                    // All eight cells fit in an int (maximum ship capacity is 200M EU).
                    tag.putIntArray("laser",new int[]{local.getX(),local.getY(),local.getZ(),
                            laser==null?0:laser.modes(),laser==null?-1:laser.state(),
                            laser==null?0:(int)laser.available(),laser==null?0:laser.last(),laser==null?-1:laser.age()});
                }
                tag.putInt("confirm",Math.max(0,confirmUntil-p.server.getTickCount()));
            }
            ConsoleLink.send(p,tag);
        }
        void click(ServerPlayer p,int slot){
            if(s==null){
                if(port&&slot==13){close(p);initialize(p,at,tier);}
                return;
            }
            if(s.phase!=Phase.LIVE||!s.member(p.getUUID()))return;
            if(port&&slot==34&&s.owner.equals(p.getUUID())){
                int now=p.server.getTickCount();
                if(confirmUntil==0||now>=confirmUntil){
                    confirmUntil=now+150;send(p,false);return;
                }
                if(now>=confirmUntil-110){close(p);retire(p,s);}return;
            }
            if(slot==22&&port){close(p);Vessels.enter(p,s.id);return;}
            if(!port&&slot==25){close(p);Vessels.exit(p);return;}
            if(!port && !piloting && slot==27 && !s.systems.modules.isEmpty()){
                moduleIndex=(moduleIndex+1)%s.systems.modules.size();send(p,false);return;
            }
            if(!p.getUUID().equals(s.owner))return;
            if(!port && !piloting && slot==26 && moduleIndex<s.systems.modules.size()){
                var mount=s.plot.offset(s.systems.modules.get(moduleIndex));
                if(VesselWork.manageV1(p,mount) && p.level().getBlockEntity(mount) instanceof net.minecraft.world.MenuProvider menu){
                    close(p);
                    p.openMenu(menu);
                }
                return;
            }
            if(!port&&slot==22){
                if(canFly(p)){
                    s.halt();piloting=true;input=p.server.getTickCount();send(p,false);
                }else fail(p,"ia.docking.error.check_helm_propulsion_docking");
                return;
            }
            if(!port&&slot==23&&!VesselNavigation.engaged(s)){
                Vessels.control(p,s.id,Vec3.ZERO,Vec3.ZERO,true);send(p,false);return;
            }
            var action=switch(slot){
                case 19 -> port?null:VesselNavigation.Action.BELT;
                case 20 -> port?null:VesselNavigation.Action.DOCK;
                case 21 -> VesselNavigation.Action.RETURN;
                case 23 -> port?null:VesselNavigation.Action.BRAKE;
                case 29 -> VesselNavigation.Action.PAUSE;
                case 30 -> VesselNavigation.Action.RESUME;
                default -> null;
            };
            if(action!=null){
                if(!VesselNavigation.request(p,s,action))
                    fail(p,Component.translatable("ia.docking.error.navigation_rejected",navigationLabel(s)));
                send(p,false);
            }
        }
    }
}
