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
            case 4 -> {check(Vessels.exit(p)&&p.serverLevel()==l,"exit");at(p,a.north(3));}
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
