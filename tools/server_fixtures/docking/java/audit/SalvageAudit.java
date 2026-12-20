package cn.minerealms.ImmersiveAstra.belt.salvage;

import audit.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.core.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import cn.minerealms.ImmersiveAstra.expedition.*;
import cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout;
import static cn.minerealms.ImmersiveAstra.belt.salvage.SalvageBook.*;

@Mod.EventBusSubscriber(modid="immersiveastra")
public final class SalvageAudit {
    static void check(boolean ok,String text){
        if(!ok)throw new AssertionError(text);
        System.out.println("BELT_HULL PASS "+text);
    }
    public static ServerPlayer make(ServerLevel l,String name){
        var p=new ServerPlayer(l.getServer(),l,new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)),name));
        p.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(l.getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),p);
        p.setPos(.5,124,.5);
        l.addNewPlayer(p);
        return p;
    }
    static void aim(ServerPlayer p,Vec3 at){
        p.setPos(at.add(0,0,4.5));p.setXRot((float)Math.toDegrees(Math.atan2(p.getEyeY()-at.y-1.5,4.5)));p.setYRot(180);p.setOldPosAndRot();
    }
    static void cargo(ServerPlayer p,int count){
        check(Salvage.act(p,"cargo"),"open mobile barrel");
        if(count==64)p.containerMenu.getSlot(0).set(new ItemStack(Items.COPPER_INGOT,64));
        else {
            check(p.containerMenu.getSlot(0).getItem().getCount()==64,"mobile stock after restart = 64");
            p.containerMenu.getSlot(0).remove(17);
        }
        p.containerMenu.broadcastChanges();
        p.closeContainer();
    }
    static void start(ServerLevel l,ServerPlayer p,ServerPlayer q,BlockPos anchor) throws Exception {
        var b=of(l);
        var origin=Vec3.atBottomCenterOf(anchor);
        aim(p,origin);q.setPos(origin.add(9,0,0));
        check(l.getBlockState(anchor).is(SalvagePlatform.CLAMP.get()),"worldgen placed pallet "+anchor);
        check(l.getBlockEntity(anchor.above()) instanceof BarrelBlockEntity,"generated cargo barrel");
        q.setPos(origin.add(1,1,0));
        check(!Salvage.act(p,"cut"),"do not lift occupied deck");
        q.setPos(origin.add(10,0,0));
        check(Salvage.act(p,"cut"),"cut generated pallet under live permission callbacks");
        var r=b.tow(p.getUUID());
        check(r!=null&&r.view!=null&&r.hull.cells.size()==52&&l.getBlockState(anchor.above()).isAir(),"one live entity, 52 blocks and no source barrel");
        check(Salvage.act(p,"hold"),"stop");
        aim(q,origin);
        check(!Salvage.act(q,"tow")&&!Salvage.act(q,"turn")&&!Salvage.act(q,"cargo")&&!Salvage.act(q,"place"),"second player cannot steal, rotate, open, or land");
        q.setPos(origin.add(10,0,0));
        cargo(p,64);
        r.view.tick();
        Vec3 falling=new Vec3(0,-4,0);
        var probe=new AABB(origin.x+.8,origin.y+2,origin.z+.05,origin.x+1.25,origin.y+3.8,origin.z+.45);
        var clipped=Entity.collideBoundingBox(q,falling,probe,l,List.of());
        check(Math.abs(clipped.y+1)<1e-4,"actual collision mixin stops fall through deck "+clipped);
        q.setPos(origin.add(3,0,0));
        var east=new Vec3(.46,0,0);
        check(!SalvageMotion.move(l,r,east)&&q.position().distanceToSqr(origin.add(3,0,0))<.001,"another player blocks without impact or displacement");
        q.setPos(origin.add(1,1,0));
        var wall=anchor.offset(2,2,0);
        var prior=l.getBlockState(wall);
        l.setBlockAndUpdate(wall,Blocks.OBSIDIAN.defaultBlockState());
        check(!SalvageMotion.move(l,r,east)&&l.getBlockState(wall).is(Blocks.OBSIDIAN),"rider clearance prevents crushing");
        l.setBlockAndUpdate(wall,prior);
        check(SalvageMotion.move(l,r,east)&&Math.abs(q.getX()-origin.x-1.46)<.001,"deck motion carries rider");
        check(!Salvage.land(p,r,false),"no reassembly through rider");
        q.setPos(origin.add(10,0,0));
        check(SalvageMotion.move(l,r,east.scale(-1)),"back to grid");
        var other=new Row(UUID.randomUUID(),l,origin.add(-5,0,0),q.getUUID(),r.hull);
        check(Salvage.spawn(l,other)&&!SalvageMotion.move(l,r,east.scale(-1))
                &&!SalvageMotion.move(l,other,east)&&r.pos.equals(origin)&&other.pos.equals(origin.add(-5,0,0)),
                "opposing player modules stop before interpenetration");
        other.hide();
        check(Salvage.mechanicalConflict(l,anchor)&&!Salvage.mechanicalConflict(l,anchor.offset(1,1,0)),
                "mechanical guard uses occupied cells only");
        var block=anchor.offset(-3,1,2);
        l.setBlockAndUpdate(block,Blocks.CHEST.defaultBlockState());
        check(!SalvageMotion.move(l,r,east.scale(-1))&&l.getBlockState(block).is(Blocks.CHEST),"foreign chest blocks motion without breaking");
        l.removeBlock(block,false);
        var intrusion=anchor.offset(-1,0,1);
        l.setBlockAndUpdate(intrusion,Blocks.STONE.defaultBlockState());
        check(!Salvage.land(p,r,false)&&l.getBlockState(intrusion).is(Blocks.STONE)&&r.active(),"late block insertion refuses entire landing");
        l.removeBlock(intrusion,false);
        var original=r.hull.encode();
        var turned=r.hull;
        for(int i=0;i<400;i++)turned=turned.turn();
        check(turned.encode().equals(original),"100 four-way rotation cycles preserve block states");
        check(Hull.decode(original).encode().equals(original),"public palette roundtrip");
        check(!original.contains("Items")&&!original.contains("Barrel"),"cargo absent from public packet");
        check(Salvage.act(p,"turn"),"quarter turn");
        long nanos=System.nanoTime();
        int hits=0;
        for(int i=0;i<20000;i++)if(r.hull.intersects(r.pos,new AABB(anchor.offset(i%5-2,0,i%5-2))))hits++;
        long elapsed=System.nanoTime()-nanos;
        System.out.println("BELT_PERF hull="+r.hull.cells.size()+" shapes="+r.hull.boxes.size()+" hits="+hits+" intersects_ns="+elapsed/20000);
        check(hits==20000,"no holes in merged dynamic deck");
        check(Salvage.act(p,"tow")&&Salvage.packTow(p)&&r.state==State.STOWED&&r.view==null,"pack removes live view, keeps manifest");
        for(int i=0;i<4;i++){
            var pos=new BlockPos(-25+i*10,193,0);
            var row=new Row(UUID.nameUUIDFromBytes(("recovery"+i).getBytes()),l,Vec3.atBottomCenterOf(pos),null,r.hull);
            row.state=i==0?State.CUT:i==3?State.DRIFT:State.PLACE;
            if(i==3){row.source=pos;row.sourceWorld=dim(l);}
            if(i!=0)for(var cell:row.hull.cells){
                if(i!=2||cell.pos().equals(row.hull.pivot))l.setBlock(pos.offset(cell.pos()),cell.state(),2);
            }
            check(b.commit(row),"persist journal interruption "+i);
        }
        System.out.println("BELT_HULL CHECKPOINT");
    }
    static void resume(ServerLevel l,ServerPlayer p,ServerPlayer q,BlockPos anchor) throws Exception {
        var b=of(l);var r=b.tow(p.getUUID());
        check(r!=null&&r.state==State.STOWED&&l.getBlockState(anchor.above()).isAir(),"disk recovery has one sealed manifest");
        p.setPos(Vec3.atBottomCenterOf(anchor).add(0,8,12));q.setPos(p.position().add(0,10,0));
        var old=p.position();p.setPos(old.add(100,0,0));
        check(!Salvage.act(p,"unload")&&r.state==State.STOWED,"manual unload outside release area refused");
        p.setPos(old);
        Salvage.unloadTow(p);
        check(r.active()&&r.view!=null,"unseal once");
        var saved=r.view;
        Salvage.unloadTow(p);
        check(r.view==saved,"duplicate unload cannot spawn another hull");
        aim(p,r.pos);
        cargo(p,47);
        p.setPos(r.pos.add(2,0,4.5));p.setYRot(180);
        check(Salvage.act(p,"strip"),"remove one outer plate");
        aim(p,r.pos);
        check(Salvage.land(p,r,true)&&Salvage.land(p,r,false),"preview and restore");
        var barrel=(BarrelBlockEntity)l.getBlockEntity(r.anchor().above());
        check(barrel!=null&&barrel.getItem(0).getCount()==47&&barrel.getItem(0).is(Items.COPPER_INGOT),"47 copper after withdrawal");
        check(r.view==null&&r.state==State.LANDED&&r.hull.cells.size()==51,"damage persisted and view retired");
        check(!Salvage.land(p,r,false),"cannot land twice");
        check(!Salvage.mayBreak(q,r.anchor()),"non-owner cannot dismantle restored structure");
        check(!Salvage.act(p,"cut"),"cannot recut through a rotated hull wall");
        p.setPos(r.pos.add(-4.5,0,0));p.setYRot(-90);p.setOldPosAndRot();
        check(Salvage.act(p,"cut")&&l.getBlockState(r.anchor().above()).isAir(),"recut restored barrel without scattering drops");
        var active=b.tow(p.getUUID());
        if(active!=null&&!active.cargo.equals(r.cargo))
            System.out.println("BELT recut difference: expected="+r.cargo+" actual="+active.cargo);
        check(active!=null&&active.hull.cells.size()==51&&active.cargo.equals(r.cargo),"recut preserved edited state");
        check(Salvage.act(p,"hold")&&Salvage.land(p,active,false),"set down for dispatch");
        var bus=cn.minerealms.ImmersiveAstra.freight.FreightBlocks.SEND.get();
        var pos=active.anchor().above().south();
        l.setBlock(pos,bus.defaultBlockState(),3);
        bus.setPlacedBy(l,pos,l.getBlockState(pos),p,new ItemStack(bus));
        check(!Salvage.act(p,"cut"),"attached machinery prevents recut");
        q.setPos(p.position());q.setYRot(p.getYRot());q.setXRot(p.getXRot());
        check(!Salvage.act(q,"dispatch"),"other pilot cannot force a dispatch");
        q.setPos(p.position().add(0,10,0));
        check(Salvage.act(p,"dispatch")&&!Salvage.act(p,"dispatch"),"dispatch once; second request cannot duplicate");
        var tile=l.getBlockEntity(pos);
        var method=tile.getClass().getDeclaredMethod("port");method.setAccessible(true);
        var port=method.invoke(tile);
        var field=port.getClass().getDeclaredField("stock");field.setAccessible(true);
        var stock=field.get(port);
        var item=(ItemStack)stock.getClass().getSuperclass().getMethod("getStackInSlot",int.class).invoke(stock,0);
        check(item.is(Items.COPPER_INGOT)&&item.getCount()==47&&((BarrelBlockEntity)l.getBlockEntity(active.anchor().above())).isEmpty(),
                "47 copper in physical freight bus and zero in barrel");
        for(int i=0;i<4;i++){
            var row=b.rows.get(UUID.nameUUIDFromBytes(("recovery"+i).getBytes()));
            if(row.state==State.CUT||row.state==State.PLACE)Salvage.recover(b,l,row);
            if(i==3&&row.active())Salvage.spawn(l,row);
            check(row.state==(i==0?State.DRIFT:i==1?State.LANDED:State.CONFLICT),"interrupted journal recovery "+i+" -> "+row.state);
        }
        System.out.println("BELT_HULL RESTORED");
    }
    static void run(MinecraftServer server,String mode) throws Exception {
        System.out.println("BELT_OPTIONAL loaded="+List.of("create","aeronautics","simulated","sable","valkyrienskies")
                .stream().filter(SalvagePlatform::loaded).toList());
        if(mode.equals("beltFlight")||mode.equals("beltSuite")){
            try{Class.forName("audit.BeltFlightAudit").getMethod("run",MinecraftServer.class).invoke(null,server);}
            catch(Throwable t){System.out.println("BELT_FLIGHT FAIL "+t);t.printStackTrace();}
            if(mode.equals("beltFlight"))return;
        }
        var l=Objects.requireNonNull(server.getLevel(Expeditions.BELT));
        if (mode.equals("beltNatural") || mode.equals("beltNaturalResume")) {
            var owner = make(l, "FragmentPilot");
            if (mode.equals("beltNaturalResume")) NaturalFragmentAudit.resume(l, owner);
            else NaturalFragmentAudit.start(l, owner, make(l, "FragmentGuest"));
            return;
        }
        var rock=BeltField.rock(l.getSeed(),0,0);
        var anchor=new BlockPos(RuinLayout.palletX(rock,-1),rock.y()+RuinLayout.PALLET_Y,RuinLayout.palletZ(rock));
        for(int x=-3;x<=2;x++)for(int z=-2;z<=6;z++)l.getChunk(x,z);
        var p=make(l,"BeltPilot");var q=make(l,"BeltGuest");
        if(mode.equals("beltResume")){resume(l,p,q,anchor);return;}
        if(mode.equals("beltRuin")){BeltRuinAudit.run(l,p,q);return;}
        if(mode.equals("beltLife")){BeltLifeAudit.run(l,p,q);return;}
        if(mode.equals("beltAll")||mode.equals("beltSuite")){
            try{BeltRuinAudit.run(l,p,q);}catch(Throwable e){System.out.println("BELT_RUIN FAIL "+e);e.printStackTrace();}
            try{BeltLifeAudit.run(l,p,q);}catch(Throwable e){System.out.println("BELT_LIFE FAIL "+e);e.printStackTrace();}
        }
        if(mode.equals("beltSuite"))SalvageStress.run(l,p);
        start(l,p,q,anchor);
    }
    @SubscribeEvent public static void ready(TickEvent.ServerTickEvent e){
        var mode=System.getProperty("astra.audit.mode","");
        if (mode.equals("ae2") || mode.equals("ae2Resume")) {
            if (e.phase == TickEvent.Phase.END) cn.minerealms.ImmersiveAstra.freight.FreightGridAudit.run(e.getServer(), mode);
            return;
        }
        if (mode.equals("recoveryCrash") || mode.equals("recoveryResume")) {
            if (e.phase == TickEvent.Phase.END) cn.minerealms.ImmersiveAstra.belt.vessel.RecoveryAudit.run(e.getServer(), mode);
            return;
        }
        if (mode.equals("beltLoad")) {
            if (e.phase == TickEvent.Phase.END) BeltLoadAudit.tick(e.getServer());
            return;
        }
        if (mode.equals("terrain")) {
            if (e.phase == TickEvent.Phase.END) cn.minerealms.ImmersiveAstra.terrain.TerrainAudit.run(e.getServer());
            return;
        }
        if (mode.equals("lunarLegacy") || mode.equals("lunarLocal")) {
            if (e.phase == TickEvent.Phase.END) LunarAudit.tick(e.getServer(), mode.equals("lunarLocal"));
            return;
        }
        if (mode.equals("catalog")) {
            if (e.phase == TickEvent.Phase.END) CatalogAudit.run(e.getServer(), false, net.minecraftforge.fml.ModList.get()::isLoaded);
            return;
        }
        if(mode.startsWith("vessel")||mode.equals("dockTrip")){
            if(e.phase!=TickEvent.Phase.END)return;
            var server=e.getServer();
            if(server.getTickCount()<24||server.isStopped())return;
            try{
                if(mode.equals("vesselMotion")){
                    if(!cn.minerealms.ImmersiveAstra.belt.vessel.VesselCrewAudit.tick(server))return;
                }else if(mode.equals("vesselDock")){
                    if(!cn.minerealms.ImmersiveAstra.belt.vessel.VesselDockAudit.tick(server,server.getTickCount(),mode))return;
                }else if(mode.equals("dockTrip")||mode.equals("vesselProcessing")){
                    if(!cn.minerealms.ImmersiveAstra.belt.vessel.DockTripAudit.tick(server,server.getTickCount(),mode))return;
                }else if(!cn.minerealms.ImmersiveAstra.belt.vessel.VesselAudit.tick(server,server.getTickCount(),mode))return;
                System.out.println("VESSEL_AUDIT COMPLETE "+mode);
            }catch(Throwable t){t.printStackTrace();System.out.println("VESSEL_AUDIT FAIL "+t);}
            server.halt(false);return;
        }
        if(!mode.startsWith("belt")||e.phase!=TickEvent.Phase.END||e.getServer().getTickCount()!=24)return;
        try{run(e.getServer(),mode);System.out.println("BELT_AUDIT COMPLETE "+mode);}
        catch(Throwable ex){ex.printStackTrace();System.out.println("BELT_AUDIT FAIL "+ex);}
        finally{e.getServer().halt(false);}
    }
}
