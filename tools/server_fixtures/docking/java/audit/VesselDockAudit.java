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
        check(++age<220,"timeout "+state);
        var l=server.getLevel(Expeditions.BELT);var inside=Vessels.interior(server);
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
            }
            default -> {return age>90;}
        }
        age=0;state++;return false;
    }
}
