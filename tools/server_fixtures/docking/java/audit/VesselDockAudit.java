package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.docking.DockContent;
import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.docking.gt.DockMachines;
import cn.minerealms.ImmersiveAstra.belt.salvage.SalvageAudit;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.core.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class VesselDockAudit {
    static ServerPlayer p,q;
    static final BlockPos a=new BlockPos(8,211,-4), b=a.east(36);
    static VesselLedger.Ship s,t;
    static int state,age;
    private static final long LEG_EU=2_500_000L;
    private static ServerLevel home;
    private static BlockPos port,shore;
    private static VesselLedger.Ship worker;
    private static long deadline,preReturnEU;
    private static int captured;
    private static boolean localApproach;
    private static final java.util.EnumSet<VesselNavigation.Stage> returning=
            java.util.EnumSet.noneOf(VesselNavigation.Stage.class);
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError("VESSEL DOCK "+msg);}
    static void at(ServerPlayer pilot,BlockPos pos){
        pilot.setPos(Vec3.atCenterOf(pos));pilot.setOldPosAndRot();pilot.getAbilities().flying=true;
    }
    // Use a detached record and an existing ship projection. Do not mutate the live
    // pilot roster or fast-forward the rest of the server to exercise storm timing.
    static void volley(ServerLevel l,VesselLedger.Ship sample,VesselLedger book,java.util.List<ServerPlayer> crew){
        long energyBefore=sample.energy;
        BeltWeather.advance(l,sample,book,crew);
        check(sample.meteor!=null&&sample.energy==energyBefore,"missing delayed fragment");
        var fragment=sample.meteor.view;
        for(int i=0;i<72&&sample.meteor!=null;i++)BeltWeather.flight(l,sample,crew);
        check(sample.meteor==null&&fragment.isRemoved(),"orphan fragment");
    }
    static void weather(ServerLevel l,ServerLevel inside){
        var book=Vessels.log(l.getServer());
        var sample=VesselLedger.Ship.from(s.data());
        var tag=sample.nav.write();tag.putString("Stage","FREE");sample.nav.read(tag);
        sample.view=s.view;
        sample.origin=new Vec3(8.5,221.5,8.5);
        sample.body.attitude.identity();
        sample.energy=1_000_000;
        var w=sample.weather;
        w.grace=0;w.trained=true;w.begin(8,221,8,Direction.UP.ordinal());w.left=45;
        w.lastSeen=l.getGameTime();
        BeltWeather.tick(inside,l,sample,book);
        check(w.left==45,"unattended ship changed");
        var crew=java.util.List.of(p);
        var roof=new BlockPos(8,234,8);
        var old=l.getBlockState(roof);
        try{
            l.setBlockAndUpdate(roof,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            volley(l,sample,book,crew);
            check(w.plates[1]==30&&w.left==44,"cover ignored");
        }finally{l.setBlockAndUpdate(roof,old);}
        var before=sample.origin;
        w.left=40;
        BeltWeather.advance(l,sample,book,crew);
        check(sample.meteor!=null,"missing incoming fragment");
        sample.origin=before.add(12,0,0);
        for(int i=0;i<72&&sample.meteor!=null;i++)BeltWeather.flight(l,sample,crew);
        check(sample.meteor==null&&w.plates[1]==30,"fragment tracked an evasive maneuver");
        sample.origin=before;
        w.left=40;w.shield=true;
        BeltWeather.advance(l,sample,book,crew);
        check(sample.meteor==null&&sample.energy==1_000_000,"repeated wave launched again");
        w.begin(8,221,8,Direction.UP.ordinal());w.left=40;
        volley(l,sample,book,crew);
        check(w.plates[1]==21&&sample.energy==976_000,"shield accounting "+w.plates[1]);
        w.left=35;w.aid=1;
        volley(l,sample,book,crew);
        check(w.plates[1]==21&&sample.energy==976_000&&w.aid==4,"aid reused shield");
        w.left=30;sample.body.attitude.rotateX((float)Math.PI);
        volley(l,sample,book,crew);
        check(w.plates[0]==21&&w.plates[1]==21,"rotated plate");
        var copy=VesselLedger.Ship.from(sample.data());
        check(java.util.Arrays.equals(w.save(),copy.weather.save()),"weather NBT lost");
        w.left=25;sample.origin=sample.origin.add(0,100,0);
        BeltWeather.advance(l,sample,book,crew);
        check(sample.energy==952_000&&w.plates[0]==21,"escape costs energy");
        check(!BeltWeather.support(q,"sunrise"),"outsider received aid");
        System.out.println("HULL_WEATHER PASS offline, cover, stationary impact, evade in flight, shield, aid, rotation, save, escape, guest");
    }
    static void passage(ServerLevel outside,ServerLevel inside,VesselLedger.Ship r){
        var center=Vec3.atCenterOf(r.plot);
        var door=new DockPassage();
        Vec3 fore=new Vec3(.37,-1.5,-5.63),aft=new Vec3(.37,-1.5,-6.05);
        Vec3 world=r.origin.add(DockPassage.rotate(aft,r.forward,false));
        Vec3 motion=new Vec3(.01,.02,-.23);
        p.setPos(center.add(aft));p.setYRot(31);p.setXRot(9);
        door.tick(inside,outside,r,10);
        door.tick(inside,outside,r,11);
        check(p.level()==inside,"lock ejected stationary passenger");
        p.setPos(center.add(fore));door.tick(inside,outside,r,12);
        q.setPos(world);
        p.setPos(center.add(aft));door.tick(inside,outside,r,13);
        check(p.level()==inside&&p.position().distanceToSqr(center.add(fore))<1e-6,"occupied exit");
        at(q,a.north(4));
        door.tick(inside,outside,r,14);
        p.setDeltaMovement(motion);
        p.setPos(center.add(aft));door.tick(inside,outside,r,15);
        check(p.level()==outside&&p.position().distanceToSqr(world)<1e-6,"walking out "+r.forward+" "+p.position());
        check(p.getDeltaMovement().distanceToSqr(DockPassage.rotate(motion,r.forward,false))<1e-6,"velocity");
        door.tick(inside,outside,r,16);
        check(p.level()==outside,"immediate bounce");
        p.setPos(r.origin.add(DockPassage.rotate(fore,r.forward,false)));
        door.tick(inside,outside,r,17);
        check(p.level()==inside&&p.position().distanceToSqr(center.add(fore))<1e-6,"walk in "+r.forward);
        check(Math.abs(p.getYRot()-31)<.01&&Math.abs(p.getXRot()-9)<.01,"view rotation");
        check(p.getDeltaMovement().distanceToSqr(motion)<1e-6,"roundtrip velocity");
        System.out.println("DOCK_PASSAGE PASS "+r.forward+" lock, occupied, offset, yaw, velocity, re-entry");
    }
    static void rollingPassage(ServerLevel outside,ServerLevel inside,VesselLedger.Ship r){
        var saved=r.nav.write();
        var rotation=new org.joml.Quaternionf(r.body.attitude);
        var spin=new org.joml.Vector3f(r.body.spin);
        var velocity=r.body.velocity;
        var center=Vec3.atCenterOf(r.plot);
        var door=new DockPassage();
        try{
            var free=saved.copy();free.putString("Stage","FREE");r.nav.read(free);
            r.body.attitude.rotateZ(.58f);
            r.body.spin.set(.003f,.01f,-.002f);
            r.body.velocity=new Vec3(.18,.02,-.05);
            r.view.project(r.origin,r.body.attitude,r.cells,r.revision);
            var fore=new Vec3(.05,-.9,-5.63);
            var aft=new Vec3(.05,-.9,-6.08);
            var motion=new Vec3(.03,.01,-.23);
            double half=p.getBbHeight()*.5;
            p.setYRot(25);p.setXRot(-14);
            p.setPos(center.add(fore));p.setDeltaMovement(motion);
            door.tick(inside,outside,r,30);
            p.setPos(center.add(aft));door.tick(inside,outside,r,31);
            var expected=r.origin.add(r.view.worldVector(aft.add(0,half,0))).subtract(0,half,0);
            check(p.serverLevel()==outside&&p.position().distanceToSqr(expected)<1e-6,"rolled airlock exit");
            check(p.getDeltaMovement().distanceToSqr(motion)>.001,"inherited momentum");
            door.tick(inside,outside,r,32);
            p.setPos(r.origin.add(r.view.worldVector(fore.add(0,half,0))).subtract(0,half,0));
            door.tick(inside,outside,r,33);
            check(p.serverLevel()==inside&&p.position().distanceToSqr(center.add(fore))<1e-6,"rolled entry");
            check(p.getDeltaMovement().distanceToSqr(motion)<1e-6,"velocity roundtrip "+p.getDeltaMovement());
            check(Math.abs(p.getYRot()-25)<.03&&Math.abs(p.getXRot()+14)<.03,
                    "yaw and pitch roundtrip "+p.getYRot()+" / "+p.getXRot());
            System.out.println("DOCK_PASSAGE PASS free roll, view and moving frame momentum");
        }finally{
            r.nav.read(saved);r.body.spin.set(spin);r.body.velocity=velocity;r.body.attitude.set(rotation);
            r.view.project(r.origin,r.body.attitude,r.cells,r.revision);
        }
    }
    static void survivalKit(ServerLevel level){
        p.setGameMode(GameType.SURVIVAL);
        var inv=p.getInventory();
        check(inv.isEmpty(),"unexpected inventory");
        for(var e:DockLayout.hull().entrySet()){
            var block=DockMachines.shipBlock(level,e.getKey(),e.getValue(),1).getBlock();
            check(inv.add(new net.minecraft.world.item.ItemStack(block)),"cannot load test kit "+block);
        }
        check(!DockMachines.consumeKit(level,a,1,p,false),"missing starter engine accepted");
        check(inv.add(new net.minecraft.world.item.ItemStack(DockContent.item("vessel_small_engine_mk1"))),"starter");
        check(DockMachines.consumeKit(level,a,1,p,true)&&DockMachines.consumeKit(level,a,1,p,false),"survival debit");
        check(inv.isEmpty(),"survival kit not fully consumed");
        System.out.println("VESSEL DOCK PASS IV survival debit: missing engine denied, 468 blocks + 1 starter");
        p.setGameMode(GameType.CREATIVE);
        at(p,a.north(3));
    }
    static VesselLedger.Ship make(ServerLevel level,BlockPos port,int tier){
        check(VesselDocks.initialize(p,port,tier),"initialize "+port);
        var ship=Vessels.log(p.server).ships.values().stream().filter(r->port.equals(r.portPos)).findFirst().orElseThrow();
        check(!VesselDocks.initialize(p,port,tier),"duplicate");
        check(ship.view!=null&&ship.cells.size()==468&&VesselNavigation.locked(ship),"initial geometry");
        var recovered=new java.util.HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
        for(var part:ship.view.geometry.split())recovered.putAll(VesselGeometry.decodeCells(VesselGeometry.encode(part)));
        check(recovered.equals(ship.cells),"section geometry roundtrip failed");
        return ship;
    }
    public static boolean tick(MinecraftServer server,int tick,String mode) throws Exception {
        if(tick<30)return false;
        check(++age<(state>=6?1600:220),"timeout "+state+(worker==null?"":" "+VesselNavigation.status(worker)));
        var l=server.getLevel(Expeditions.BELT);var inside=Vessels.interior(server);
        if(shore!=null&&com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(home,shore)
                instanceof com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine hatch)
            hatch.energyContainer.addEnergy(hatch.energyContainer.getEnergyCanBeInserted());
        switch(state){
            case 0 -> {
                for(int x=-1;x<=4;x++)for(int z=-2;z<=1;z++)l.getChunk(x,z);
                p=SalvageAudit.make(l,"DockPilot");q=SalvageAudit.make(l,"GuestPilot");
                for(var pilot:new ServerPlayer[]{p,q})pilot.setGameMode(GameType.CREATIVE);
                at(p,a.north(3));at(q,a.north(4));DockRig.build(l,a,1,Direction.SOUTH);DockRig.build(l,b,5,Direction.EAST);
            }
            case 1 -> {
                if(!DockMachines.ready(l,a,1)||!DockMachines.ready(l,b,5))return false;
                DockRig.verifyPairDrop(l,a,false);
                survivalKit(l);
                s=make(l,a,1);at(p,b.west(3));t=make(l,b,5);at(p,a.north(3));
                check(!s.plot.equals(t.plot)&&!s.portId.equals(t.portId)&&!s.coreId.equals(t.coreId),"cross pairing");
                for(var r:new VesselLedger.Ship[]{s,t}) {
                    check(r.coreId.equals(DockMachines.coreSerial(inside,r.plot)),"GT core did not persist its paired identity");
                    check(!DockMachines.bindCore(inside,r.plot,java.util.UUID.randomUUID()),"GT core allowed a second identity");
                }
                System.out.println("VESSEL DOCK PASS two independent GT ports IV/SOUTH UHV/EAST");
            }
            case 2 -> {
                if(age<32)return false;
                for(var r:new VesselLedger.Ship[]{s,t}){
                    var sys=r.systems;
                    check(sys.grade(r)>0&&sys.nozzles==12,"systems tier="+r.tier+" ready="+sys.ready+" sealed="+sys.sealed+" frame="+sys.frame+" mass="+r.body.mass+" jets="+sys.nozzles+" connected="+r.connected+" status="+VesselNavigation.status(r));
                    check(VesselDocks.protectedAt(r,r.plot.offset(DockLayout.CORE))&&!VesselDocks.protectedAt(r,r.plot.south(4)),"cockpit protection");
                }
                weather(l,inside);
                var furnace=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("gtceu:iv_electric_furnace"));
                check(inside.setBlockAndUpdate(s.plot.east(3),furnace.defaultBlockState()),"install IV frame load");
                for(var r:new VesselLedger.Ship[]{s,t}) {
                    check(inside.setBlockAndUpdate(r.plot.offset(0,-3,1),
                            DockContent.block("vessel_cargo_module_mk" + r.tier).defaultBlockState()), "install cargo module");
                    DockRig.prime(l, r.portPos, inside, r.plot, r.tier, r.forward);
                }
            }
            case 3 -> {
                // Direct world edits can miss the preceding 30 tick UHV rescan. Allow a full
                // refresh interval and two 5 tick logistics pulses before checking conservation.
                if(age<42)return false;
                for(var r:new VesselLedger.Ship[]{s,t}) {
                    check(r.systems.cargo==(1 << (r.tier - 1)), "cargo channels tier " + r.tier);
                    DockRig.verify(l, r.portPos, inside, r.plot, r.tier, r.forward);
                }
                var load=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(inside,s.plot.east(3));
                check(load instanceof com.gregtechceu.gtceu.api.machine.WorkableTieredMachine machine
                      &&machine.energyContainer.getEnergyStored()>0,"IV frame-fed GT machine remains empty");
                System.out.println("VESSEL DOCK PASS IV frame to GT furnace power");
                System.out.println("VESSEL DOCK PASS independent GT items, fluids and shore grids on IV and UHV");
                check(!Vessels.enter(q,s.id)&&!VesselDocks.retire(q,s),"foreign access");
                check(Vessels.enter(p,s.id)&&Vessels.aboard(p)==s,"board");
                System.out.println("VESSEL DOCK PASS systems, permissions and boarding");
            }
            case 4 -> {
                passage(l,inside,s);
                rollingPassage(l,inside,s);
                check(Vessels.exit(p)&&p.serverLevel()==l,"exit");
                at(p,b.west(3));
                check(Vessels.enter(p,t.id),"second ship");
                passage(l,inside,t);
                check(Vessels.exit(p)&&p.serverLevel()==l,"second exit");
                at(p,a.north(3));
            }
            case 5 -> {
                check(VesselDocks.retire(p,s)&&s.phase==VesselLedger.Phase.RETIRED,"retire");
                check(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(l.getBlockState(s.source.offset(DockLayout.CORE)).getBlock()).getPath().endsWith("vessel_core_mk1"),"core restored");
                check(!VesselDocks.initialize(p,a,1)&&t.phase==VesselLedger.Phase.LIVE,"reuse or side effect");
                DockRig.verifyPairDrop(l,s.portPos,true);
                DockRig.verifyPairDrop(l,s.source.offset(DockLayout.rotate(DockLayout.CORE,s.forward)),true);
                System.out.println("VESSEL DOCK PASS retired, scrap drops, rebind denied, neighbor live");
                for(var pilot:new ServerPlayer[]{p,q})l.removePlayerImmediately(pilot,Entity.RemovalReason.UNLOADED_WITH_PLAYER);
                // Seed a local job expiring next tick, 16 blocks in front of its berth.
                // From here only normal server ticks move the ship or engage the collar.
                var free=t.nav.write();free.putString("Stage","FREE");t.nav.read(free);
                t.origin=Vec3.atCenterOf(t.source.relative(t.forward,16));
                l.getChunkAt(BlockPos.containing(t.origin));
                t.view.project(t.origin,t.body.attitude,t.cells,t.revision);
                t.shiftUntil=l.getGameTime()+1;
                preReturnEU=t.energy;
                check(Vessels.log(server).write(t),"local shift seed");
            }
            case 6 -> {
                var stage=VesselNavigation.status(t).stage();
                check(t.view!=null&&t.view.level()==l,"local shift changed dimensions");
                if(stage==VesselNavigation.Stage.APPROACH)localApproach=true;
                if(stage!=VesselNavigation.Stage.LOCKED){
                    check(age<=21||VesselNavigation.engaged(t),"local shift cancelled "+VesselNavigation.label(t));
                    return false;
                }
                check(localApproach&&t.shiftUntil==0&&t.origin.equals(Vec3.atCenterOf(t.source))
                        &&t.energy==preReturnEU-25_000L&&VesselNavigation.reserve(t)==0,"local shift lock or debit");
                System.out.println("VESSEL SHIFT PASS local belt berth, approach, single debit and hard lock");
                // The previous two demonstration berths are in the belt. A return leg needs
                // a commissioned orbital station with its own ACL, shore power and approach.
                home=DockTripSite.level(server);
                p=SalvageAudit.make(home,"ShiftPilot");
                p.setGameMode(GameType.CREATIVE);
                port=DockTripSite.setup(home,p).east(96);
                for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)home.getChunkAt(port.offset(16*x,0,16*z));
                home.setChunkForced(port.getX()>>4,port.getZ()>>4,true);
                at(p,port.north(3));
                DockRig.build(home,port,5,Direction.SOUTH);
                shore=DockLayout.origin(port,Direction.SOUTH).offset(DockLayout.station().entrySet().stream()
                        .filter(e->e.getValue().equals("energy")).findFirst().orElseThrow().getKey());
            }
            case 7 -> {
                if(!DockMachines.ready(home,port,5)||VesselHooks.station(home,port,p.getUUID(),true,true)==null)return false;
                worker=make(home,port,5);
                check(!worker.sandbox&&worker.stationId!=null,"shift requires a real station");
                var storage=worker.plot.offset(0,-3,1);
                check(inside.setBlockAndUpdate(storage,DockContent.block("vessel_cargo_module_mk5").defaultBlockState())
                        &&inside.setBlockAndUpdate(storage.below(),net.minecraft.world.level.block.Blocks.BARREL
                        .defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING,Direction.DOWN)),
                        "install idle unpowered drill and cargo");
            }
            case 8 -> {
                if(worker.view==null||worker.systems.drills.isEmpty()||Vessels.navigationDrive(inside,worker)<5)return false;
                check(Vessels.enter(p,worker.id),"shift pilot boarding");
                p.setGameMode(GameType.SURVIVAL);
                p.setPos(Vec3.atBottomCenterOf(worker.plot.offset(0,0,2)));p.setOldPosAndRot();
                check(VesselShift.command(p,1)==0&&worker.shiftUntil==0,"accepted shift at dock");
                check(VesselNavigation.request(p,worker,VesselNavigation.Action.BELT),
                        "shift outbound "+VesselNavigation.label(worker));
            }
            case 9 -> {
                if(VesselNavigation.engaged(worker))return false;
                check(worker.view!=null&&worker.view.level()==l&&VesselNavigation.reserve(worker)==LEG_EU
                        &&Vessels.aboard(p)==worker,"shift outbound handoff "+VesselNavigation.label(worker));
                check(VesselShift.command(p,16)==0&&VesselShift.command(p,1)==1
                        &&worker.shiftUntil==inside.getGameTime()+1200,"shift duration or helm authorization");
                // Only shorten the unattended wait. Do not drive the navigation state machine
                // here or call service/return directly. The real server tick must dispatch it.
                worker.shiftUntil=deadline=l.getGameTime()+25;
                worker.wake=0;
                preReturnEU=worker.energy;
                check(Vessels.log(server).write(worker)&&VesselLedger.Ship.from(worker.data()).shiftUntil==deadline,
                        "shift deadline not saved");
                inside.removePlayerImmediately(p,Entity.RemovalReason.UNLOADED_WITH_PLAYER);
                System.out.println("VESSEL SHIFT armed in belt, pilot disconnected, deadline="+deadline);
            }
            case 10 -> {
                long now=l.getGameTime();
                check(worker.pinned&&worker.view!=null&&inside.players().stream().noneMatch(r->worker.contains(r.blockPosition())),
                        "unattended shift lost projection or carried crew");
                if(!VesselNavigation.engaged(worker)){
                    check(now-deadline<=20&&worker.shiftUntil==deadline&&worker.energy==preReturnEU
                            &&VesselNavigation.reserve(worker)==LEG_EU,"shift cancelled or overdue "+VesselNavigation.label(worker));
                    return false;
                }
                check(now>=deadline&&now-deadline<=20&&worker.shiftUntil==0
                        &&"INBOUND".equals(worker.nav.write().getString("Course")),"premature or wrong shift route");
                System.out.println("VESSEL SHIFT PASS automatic dispatch after "+(now-deadline)+" ticks without a pilot");
            }
            case 11 -> {
                var stage=VesselNavigation.status(worker).stage();
                returning.add(stage);
                check(worker.shiftUntil==0&&worker.view!=null&&worker.view.getUUID().equals(worker.id)
                        &&(l.getEntity(worker.id)!=null ^ home.getEntity(worker.id)!=null)
                        &&inside.players().stream().noneMatch(r->worker.contains(r.blockPosition())),
                        "shift restarted, lost or duplicated exterior, or carried crew");
                if(stage!=VesselNavigation.Stage.PREFLIGHT)
                    check(worker.energy==preReturnEU-LEG_EU&&VesselNavigation.reserve(worker)==0,
                            "shift return charged incorrectly "+worker.energy+" at "+stage);
                if(stage==VesselNavigation.Stage.CAPTURE)captured++;
                if(stage!=VesselNavigation.Stage.LOCKED){
                    check(VesselNavigation.engaged(worker),"discarded return "+VesselNavigation.label(worker));
                    return false;
                }
                check(returning.containsAll(java.util.List.of(VesselNavigation.Stage.ASCEND_LOW,VesselNavigation.Stage.HANDOFF,
                        VesselNavigation.Stage.DESCEND_LOW,VesselNavigation.Stage.QUEUE,VesselNavigation.Stage.APPROACH))
                        &&captured>=VesselFlightProfile.HARD_LOCK_TICKS,"skipped flight or capture "+returning+" ticks="+captured);
                check(home.getEntity(worker.id)==worker.view&&worker.origin.equals(Vec3.atCenterOf(worker.source))
                        &&worker.body.velocity.lengthSqr()==0&&VesselDocks.verify(home,worker,worker.owner,true)==null,
                        "wrong shift berth or pose");
                var saved=VesselLedger.Ship.from(worker.data());
                check(saved.id.equals(worker.id)&&saved.plot.equals(worker.plot)&&saved.portId.equals(worker.portId)
                        &&VesselNavigation.locked(saved)&&saved.shiftUntil==0,"shift lock not durable");
            }
            case 12 -> {
                check(worker.shiftUntil==0&&VesselNavigation.locked(worker)&&!VesselNavigation.engaged(worker),
                        "duplicate shift dispatch after docking");
                if(age<40)return false;
                check(worker.energy>preReturnEU-LEG_EU,"shore service failed to resume after hard lock");
                home.setChunkForced(port.getX()>>4,port.getZ()>>4,false);
                System.out.println("VESSEL SHIFT PASS unattended expiry, cross-dimension return, single debit, queue, hard lock and shore power");
                return true;
            }
            default -> {return age>90;}
        }
        age=0;state++;return false;
    }
}
