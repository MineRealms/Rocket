package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.freight.FreightFilter;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.*;
import java.util.UUID;

@GameTestHolder("iacabin")
@PrefixGameTestTemplate(false)
public final class CabinGameTests {
    @GameTest(template="shell", timeoutTicks=400)
    public static void glazing(GameTestHelper t){
        var origin=t.absolutePos(new BlockPos(3,3,3));
        var level=t.getLevel();
        var glass=StationBlocks.WINDOW.get();
        for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)
            level.setBlock(origin.offset(x,y,0),glass.defaultBlockState(),2);
        t.runAfterDelay(4,()->{
            var mid=level.getBlockState(origin);
            for(var dir:Direction.values()){
                boolean joined=dir.getAxis()!=Direction.Axis.Z;
                t.assertTrue(mid.getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(dir))==joined,"join "+dir);
                if(joined)t.assertTrue(mid.skipRendering(level.getBlockState(origin.relative(dir)),dir),"internal face");
            }
            level.setBlock(origin.east(),Blocks.AIR.defaultBlockState(),2);
        });
        t.runAfterDelay(10,()->{
            t.assertTrue(!level.getBlockState(origin).getValue(net.minecraft.world.level.block.PipeBlock.EAST),"edge restoration");
            var old=new CabinDesign(4,13,false,0,0,1);
            var port=new StationTopology.Port(origin,Direction.UP);
            var modern=new CabinDesign(4,13,false,0,0);
            t.assertTrue(old.generate(port,0).walls().values().stream().filter(c->c=='W').count()==1,"legacy");
            t.assertTrue(modern.generate(port,0).walls().values().stream().filter(c->c=='W').count()==9,"viewport");
            System.out.println("CABIN_CTM_PASS 3x3 interior culling / edge restoration / legacy seal");
            t.succeed();
        });
    }

    @GameTest(template="shell", timeoutTicks=400)
    public static void sizes(GameTestHelper t){
        var bill=StationTemplate.bill();
        t.assertTrue(!bill.containsKey(StationBlocks.FLOOR_ITEM.get()) && bill.containsKey(StationBlocks.RIB_ITEM.get()),"composite starter kit");
        var old=new StationData.Station();
        old.compositeShell=false;
        t.assertTrue(StationTemplate.bill(old).containsKey(StationBlocks.FLOOR_ITEM.get()),"part delivered legacy kit");
        // Compare material generations with the same solar layout. New builds replace the panel fields.
        var composite=new StationData.Station();
        composite.solarPedestals=false;
        t.assertTrue(StationTemplate.cells(old).stream().map(StationTemplate.Cell::local).toList().equals(
                StationTemplate.cells(composite).stream().map(StationTemplate.Cell::local).toList()),"legacy construction order");
        var bases=StationTemplate.cells().stream().filter(c->c.state().is(StationBlocks.SOLAR_BASE.get()))
                .map(StationTemplate.Cell::local).toList();
        t.assertTrue(bases.size()==2 && bases.contains(StationTemplate.solarRoot(false))
                && bases.contains(StationTemplate.solarRoot(true)),"two aligned solar bases");
        var port=new StationTopology.Port(BlockPos.ZERO,Direction.NORTH);
        var v2=new CabinDesign(4,13,false,1,0,2).generate(port,0);
        var v3=new CabinDesign(4,13,false,1,0).generate(port,0);
        t.assertTrue(v2.walls().containsValue('u') && v2.walls().containsValue('R'),"sealed v2 materials");
        t.assertTrue(v3.walls().values().containsAll(java.util.List.of('B','T','Z')) && !v3.walls().containsValue('u'),"composite rings");
        t.assertTrue(v2.walls().keySet().equals(v3.walls().keySet()),"no geometry drift");
        for(boolean box:new boolean[]{false,true})for(int r=3;r<=8;r++)for(int d=7;d<=31;d++){
            var spec=new CabinDesign(r,d,box,0,0);
            var count=spec.count();
            if(d>7)t.assertTrue(count.total()>new CabinDesign(r,d-1,box,0,0).count().total(),"length");
            if(r>3)t.assertTrue(count.total()>new CabinDesign(r-1,d,box,0,0).count().total(),"width");
            for(var dir:Direction.values())for(int roll=0;roll<4;roll++){
                var g=spec.generate(new StationTopology.Port(BlockPos.ZERO,dir),roll);
                boolean vertical=dir.getAxis().isVertical();
                t.assertTrue(g.walls().size()==count.total()+(vertical?24:30),"hull bill");
                t.assertTrue(g.rooms().size()==count.clear()+(vertical?3:6),"clearance");
                t.assertTrue(!g.walls().containsValue('D')&&!g.walls().containsValue('J'),"floor or ladder");
                for(int z=1;z<d-1;z++)t.assertTrue(g.rooms().contains(g.entrance().lower().relative(dir,z)),"axis");
            }
        }
        for (var dir:Direction.values()) for (int roll=0;roll<4;roll++) {
            var parent=new StationTopology.Port(BlockPos.ZERO,dir);
            for (int kind:new int[]{CabinDesign.SERVICE,CabinDesign.THROUGH,CabinDesign.FACTORY}) {
                var spec=new CabinDesign(3,7,false,1,kind,4,true);
                var shape=spec.generate(parent,roll);
                t.assertTrue(CabinDesign.read(spec.save()).equals(spec),"v4 through setting");
                t.assertTrue(shape.exits().size()==1,"one through exit");
                for(int z=1;z<=3;z++) {
                    var center=parent.lower().relative(dir,z);
                    t.assertTrue(shape.rooms().contains(center) && !shape.walls().containsKey(center),"clear neck");
                    var frame=CabinDesign.aperture(center,dir.getAxis(),false);
                    t.assertTrue(frame.size()==8 && shape.walls().entrySet().containsAll(frame.entrySet()),"complete collar");
                }
                for(int z=1;z<spec.depth()-1;z++){
                    var center=shape.entrance().lower().relative(dir,z);
                    t.assertTrue(shape.rooms().contains(center) && !shape.walls().containsKey(center),"unobstructed v4 axis");
                }
                for(var end:java.util.List.of(shape.entrance(),shape.exits().get(0))) {
                    var frame=CabinDesign.aperture(end.lower(),dir.getAxis(),true);
                    t.assertTrue(frame.size()==9 && shape.walls().entrySet().containsAll(frame.entrySet()),"3x3 bulkhead");
                }
            }
        }
        System.out.println("CABIN_THROUGH_PASS 72");
        System.out.println("CABIN_SIZES_PASS 7200");
        t.succeed();
    }
    @GameTest(template="shell",timeoutTicks=400)
    public static void interiors(GameTestHelper t){
        int designs=0,pieces=0,least=99;
        for(int gen=1;gen<=4;gen++)for(int radius=3;radius<=8;radius++)for(int depth=7;depth<=31;depth+=4)
            for(boolean box:new boolean[]{true,false})for(var axis:Direction.values()){
                var design=new CabinDesign(radius,depth,box,0,CabinDesign.SERVICE,gen);
                var wing=StationAnnex.custom(new StationTopology.Port(BlockPos.ZERO,axis,false),design,0,UUID.randomUUID());
                var rooms=wing.cabinShape().rooms();
                var doors=CabinYard.doors(wing);
                var plan=cn.minerealms.ImmersiveAstra.station.interior.CabinInterior.plan(rooms,doors);
                String name=design+" "+axis+" "+plan;
                var at=new java.util.HashMap<BlockPos,String>();
                for(var piece:plan){
                    t.assertTrue(rooms.contains(piece.pos()) && at.put(piece.pos(),piece.block())==null,"outside or stacked "+name);
                    if(piece.block().equals("hab_meal"))t.assertTrue("hab_table".equals(at.get(piece.pos().below())),"meal in the air "+name);
                    else if(piece.block().equals("hab_lamp"))t.assertTrue("hab_locker".equals(at.get(piece.pos().below())),"lamp in the air "+name);
                    else t.assertTrue(!rooms.contains(piece.pos().below()),"floating "+name);
                    for(var door:doors)t.assertTrue(door.distManhattan(piece.pos())>2,"blocks a door "+name);
                }
                designs++; pieces+=plan.size(); least=Math.min(least,plan.size());
                if(radius>=4)t.assertTrue(at.containsValue("hab_table") && at.containsValue("hab_locker") && at.containsValue("hab_galley"),"bare "+name);
            }
        System.out.println("IA_INTERIOR_PLANS designs="+designs+" average="+pieces/designs+" least="+least);

        var level=t.getLevel();
        var anchor=t.absolutePos(new BlockPos(3,3,3)).atY(230);
        var wing=StationAnnex.custom(new StationTopology.Port(BlockPos.ZERO,Direction.EAST,false),new CabinDesign(4,11,true,0,CabinDesign.SERVICE,3),0,UUID.randomUUID());
        var shape=wing.cabinShape();
        for(var cell:shape.rooms())level.getChunkAt(anchor.offset(cell));
        for(var cell:shape.walls().keySet())level.setBlockAndUpdate(anchor.offset(cell),Blocks.STONE.defaultBlockState());
        for(var cell:shape.rooms())level.setBlockAndUpdate(anchor.offset(cell),Blocks.AIR.defaultBlockState());
        var plan=cn.minerealms.ImmersiveAstra.station.interior.CabinInterior.plan(shape.rooms(),CabinYard.doors(wing));
        for(int twice=0;twice<2;twice++)
            cn.minerealms.ImmersiveAstra.station.interior.CabinInterior.furnish(level,anchor,shape.rooms(),CabinYard.doors(wing));
        for(var piece:plan){
            var pos=anchor.offset(piece.pos());
            var state=level.getBlockState(pos);
            level.updateNeighborsAt(pos,state.getBlock());
            t.assertTrue(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().equals(piece.block())
                    && state.canSurvive(level,pos),"missing "+piece+", found "+state);
        }
        t.succeed();
    }

    @GameTest(template="shell",timeoutTicks=400)
    public static void order(GameTestHelper t){
        var level=t.getLevel();
        var owner=UUID.randomUUID();
        var player=new FakePlayer(level,new GameProfile(owner,"CabinTech"));
        player.setGameMode(GameType.SURVIVAL);
        var s=new StationData().reserve(owner,"星港");
        s.completeRefit(2);
        s.status=StationData.Status.READY;
        s.energy=2000000;
        var site=new CabinPlatform(level,s);
        var root=site.root;
        player.setPos(root.getX(),root.getY(),root.getZ());
        var port=site.ports().stream().filter(p->p.outward()==Direction.UP).findFirst().orElseThrow();
        var d=new CabinDesign(4,13,false,0,0);
        var shape=d.generate(port,0);
        for(var c:shape.walls().keySet())level.getChunkAt(root.offset(c));
        var fittings=d.fittings(port,0,1);
        for(var c:fittings.keySet())level.getChunkAt(root.offset(c));
        for(var c:port.panels())level.setBlock(root.offset(c),StationBulkhead.panel(Direction.Axis.Y),2);
        var core=CabinYard.issue(level,d);
        var extra=CabinYard.issue(level,new CabinDesign(3,9,true,1,1));
        var saved=ItemStack.of(core.save(new CompoundTag()));
        var id=CabinPlatform.data(saved).getUUID("coreId");
        var filter=FreightFilter.parse("core:"+id);
        t.assertTrue(filter.matches(saved)&&!filter.matches(extra)&&FreightFilter.parse(filter.toString()).matches(saved),"manifest");
        var batch=FreightFilter.parse(CabinYard.specKey(saved));
        var sibling=CabinYard.issue(level,d);
        t.assertTrue(batch!=null && batch.matches(saved) && batch.matches(sibling) && !batch.matches(extra)
                && !filter.matches(sibling) && FreightFilter.parse(batch.toString()).matches(saved),"design vs serial filter");
        var tampered=saved.copy();
        tampered.getTag().getCompound(CabinDesign.KEY).putInt("depth",12);
        t.assertTrue(!CabinYard.matches(level,tampered),"tampering");
        player.getInventory().add(saved);
        var request=new CompoundTag();
        request.putLong("Port",port.lower().asLong());request.putUUID("coreId",id);request.putString("Do","Start");
        var obstruction=root.offset(shape.entrance().lower()).above(2);
        level.setBlock(obstruction,Blocks.STONE.defaultBlockState(),2);
        s.cabins.apply(player,site,request);
        t.assertTrue(s.cabins.job==null && CabinYard.matches(level,core),"blocked volume");
        level.removeBlock(obstruction,false);
        String result=s.cabins.apply(player,site,request).getString();
        t.assertTrue(s.cabins.job!=null,result);
        t.assertTrue(!CabinYard.matches(level,core)&&!s.cabins.job.supplied(),"serial replay or free resources");
        for(var e:s.cabins.job.missing.entrySet()){
            int left=e.getValue();
            while(left>0){
                var stack=new ItemStack(e.getKey());
                int n=Math.min(left,stack.getMaxStackSize());stack.setCount(n);
                t.assertTrue(player.getInventory().add(stack),"inventory");
                left-=n;
            }
        }
        s.cabins.fund(player);
        t.assertTrue(s.cabins.job.supplied(),"missing parts");
        var arm=root.offset(s.cabins.job.rail.get(0));
        java.util.function.Consumer<net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent> revoke=event->{
            if(event.getEntity()==player && event.getPos().equals(arm))player.getAbilities().mayBuild=false;
        };
        var bus=net.minecraftforge.common.MinecraftForge.EVENT_BUS;
        bus.addListener(revoke);
        try{
            s.cabins.advance(site,player,1);
            t.assertTrue(!player.mayBuild() && s.cabins.job.cursor==0 && level.isEmptyBlock(arm)
                    && s.energy==2000000,"placement revocation must roll back without charge");
        }finally{
            bus.unregister(revoke);
            player.getAbilities().mayBuild=true;
        }
        s.cabins.advance(site,player,24);
        t.assertTrue(s.cabins.job.cursor==24,s.cabins.job.status.getString());
        s=StationData.Station.load(s.save());
        site=new CabinPlatform(level,s);
        t.assertTrue(s.cabins.job.cursor==24&&s.cabins.job.supplied(),"restart");
        var savedArm=level.getBlockState(arm);
        level.removeBlock(arm,false);
        var beforeEnergy=s.energy;
        s.cabins.advance(site,player,1);
        t.assertTrue(s.cabins.job.cursor==24 && s.energy==beforeEnergy && level.isEmptyBlock(arm),
                "missing arm cannot be recreated");
        level.setBlock(arm,savedArm,2);
        var damaged=s.save();
        damaged.getCompound("CabinJob").putInt("Rail",99);
        var invalid=StationData.Station.load(damaged);
        invalid.cabins.advance(new CabinPlatform(level,invalid),player,1);
        t.assertTrue(invalid.cabins.job.cursor==24 && invalid.cabins.job.railConflict
                && invalid.energy==beforeEnergy,"invalid rail index cannot be silently clamped");
        s.cabins.advance(site,player,1000);
        t.assertTrue(s.cabins.job==null,s.cabins.job==null?"":s.cabins.job.status.getString());
        s.cabins.tick(site,true);
        t.assertTrue(s.cabins.solar==18,"exposed solar");
        t.assertTrue(s.capacity()==12000000 && s.energy==2000000-(514+fittings.size())*128,"storage and EU");
        t.assertTrue(!site.ports().contains(port),"occupied socket");
        int furniture=0;
        for(var pos:shape.rooms())if(!fittings.containsKey(pos) && !level.isEmptyBlock(root.offset(pos))){
            t.assertTrue(level.getBlockState(root.offset(pos)).getBlock() instanceof cn.minerealms.ImmersiveAstra.station.interior.HabitatFurniture,"obstructed "+pos);
            furniture++;
        }
        t.assertTrue(furniture>=5,"service cabin delivered with "+furniture+" fittings");
        var again=StationData.Station.load(s.save());
        t.assertTrue(again.annexes.get(0).design.equals(d),"immutable design");
        var longWing=StationAnnex.custom(port,new CabinDesign(4,25,false,0,0),0,UUID.randomUUID());
        var moving=new CabinYard.Job(owner,longWing,1);
        for(var pos:moving.rail)level.getChunkAt(root.offset(pos));
        moving.cursor=1;
        moving.relocating=true;
        var second=root.offset(moving.rail.get(1));
        var original=level.getBlockState(arm);
        level.setBlock(arm,savedArm,2);
        level.setBlock(second,savedArm,2);
        try{
            t.assertTrue(!CabinRail.consistent(site,moving),"duplicate arm after interrupted move");
            level.removeBlock(arm,false);
            t.assertTrue(!CabinRail.consistent(site,moving),"single arm at uncommitted position");
            moving.step=1;
            t.assertTrue(CabinRail.consistent(site,moving),"one arm at saved position");
        }finally{
            level.removeBlock(second,false);
            level.setBlock(arm,original,2);
        }
        var starter=CabinYard.STARTER.get(0);
        for(var socket:CabinYard.STARTER){
            var pos=socket.lower();
            t.assertTrue(StationTemplate.symbol(pos.getX(),pos.getY(),pos.getZ(),StationLayout.PHASED)=='W',"starter window");
        }
        var west=StationAnnex.custom(starter,new CabinDesign(3,9,true,0,1),2,UUID.randomUUID());
        var order=new CabinYard.Job(owner,west,1);
        for(var part:order.work)level.getChunkAt(root.offset(part.getKey()));
        level.setBlock(root.offset(starter.lower()),StationBlocks.WINDOW.get().defaultBlockState(),2);
        var reason=CabinYard.validate(site,order);
        t.assertTrue(reason==null,reason==null?"":reason.getString());
        s.cabins.job=order;
        player.setGameMode(GameType.CREATIVE);
        s.cabins.fund(player);
        s.cabins.advance(site,player,1000);
        t.assertTrue(s.cabins.job==null && level.getBlockState(root.offset(starter.lower())).is(StationBlocks.BULKHEAD.get()),"adapter");
        t.assertTrue(site.ports().contains(west.exits().get(0)) && !site.ports().contains(starter),"through port");
        System.out.println("CABIN_STARTER_PASS adapter through");
        StationService.keep(level.getServer(),s,false);
        System.out.println("CABIN_ORDER_PASS core freight air escrow restart energy 514");
        t.succeed();
    }
}
