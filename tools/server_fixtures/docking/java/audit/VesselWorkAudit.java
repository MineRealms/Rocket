package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.asteroid.*;
import cn.minerealms.ImmersiveAstra.belt.salvage.SalvageAudit;
import cn.minerealms.ImmersiveAstra.expedition.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;

public final class VesselWorkAudit {
    private static void check(boolean condition,String what) {
        if(!condition)throw new AssertionError("module "+what);
    }

    private static DebrisWork.Chip sample(ServerLevel belt) {
        for(var r:BeltRegions.nearby(belt,12000,12000,3000)){
            if(r.site()!=0||r.r()>20||r.type()>1)continue;
            for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++)
                belt.getChunk((r.x()>>4)+i,(r.z()>>4)+j);
            for(int dx:new int[]{-24,24})for(int dz:new int[]{-24,24})
                for(var c:DebrisWork.nearby(belt,new Vec3(r.x()+dx,r.y(),r.z()+dz),32)){
                    if(c.radius()!=3 || c.center().getY()>490)continue;
                    var a=c.center();
                    for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)belt.getChunk((a.getX()>>4)+x,(a.getZ()>>4)+z);
                    if(Asteroids.material(belt,a)==0 || Asteroids.intersects(belt,new AABB(a.above(4)).expandTowards(0,8,0)))continue;
                    int cells=0;
                    for(var p:BlockPos.betweenClosed(a.offset(-4,-4,-4),a.offset(4,4,4)))
                        if(Asteroids.material(belt,p)!=0)cells++;
                    if(cells==81)return c;
                }
        }
        throw new AssertionError("no isolated fragment");
    }

    public static void checkRock(ServerLevel belt,BlockPos pos){
        check(Vessels.safe(belt,pos)==null,"virtual asteroid was accepted as an EVA exit");
        System.out.println("ASTEROID_AUDIT PASS unsafe EVA exit blocked");
    }

    public static void drill(ServerLevel belt,BlockPos small,CompoundTag checkpoint) {
        var surface=Asteroids.raycast(belt,Vec3.atCenterOf(small.above(60)),Vec3.atCenterOf(small));
        check(surface!=null,"drill sample");
        var inner=Vessels.interior(belt.getServer());
        var book=Vessels.log(belt.getServer());
        var owner=SalvageAudit.make(inner,"DrillTester");
        var plot=book.allocate();
        inner.getChunkAt(plot);
        owner.setPos(Vec3.atCenterOf(plot).add(0,0,2));
        var state=Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING,
                net.minecraft.core.Direction.DOWN);
        var cargo=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:vessel_cargo_module_mk1")).defaultBlockState();
        inner.setBlockAndUpdate(plot,state);
        inner.setBlockAndUpdate(plot.above(),cargo);
        var ship=new VesselLedger.Ship(UUID.randomUUID(),owner.getUUID(),belt.dimension().location().toString(),surface,plot);
        ship.phase=VesselLedger.Phase.LIVE;
        ship.portId=UUID.randomUUID();
        ship.tier=1;
        ship.connected=true;
        ship.energy=500000;
        ship.origin=Vec3.atCenterOf(surface.above(6));
        ship.cells=Map.of(BlockPos.ZERO,state,BlockPos.ZERO.above(),cargo);
        ship.view=VesselViews.create(belt);
        ship.view.project(ship.origin,ship.body.attitude,ship.cells,1);
        book.plots.put(plot.asLong(),ship);
        try {
            book.ships.put(ship.id,ship);
            try {
                AsteroidMeshAudit.passage(belt,owner,small);
            } finally {
                book.ships.remove(ship.id);
            }
            ship.systems.refresh(inner,ship,1);
            var box=(net.minecraft.world.Container)inner.getBlockEntity(plot);
            box.setItem(0,new ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE));
            check(ship.systems.drills.size()==1 && !VesselWork.drill(inner,belt,ship),"mount and off switch");
            inner.setBlockAndUpdate(plot.east(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            check(!VesselWork.drill(inner,belt,ship),"return reserve");
            ship.energy=1000000;
            for(int i=1;i<box.getContainerSize();i++)box.setItem(i,new ItemStack(Blocks.DIRT,64));
            check(!VesselWork.drill(inner,belt,ship) && Asteroids.material(belt,surface)!=0,"full hold");
            box.setItem(1,ItemStack.EMPTY);
            ship.brake=false;
            check(!VesselWork.drill(inner,belt,ship),"flight lock");
            ship.brake=true;
            belt.setBlockAndUpdate(surface.above(2),Blocks.GLASS.defaultBlockState());
            try {
                check(!VesselWork.drill(inner,belt,ship) && ship.energy==1000000 && box.getItem(0).getDamageValue()==0,"occlusion");
            } finally {belt.removeBlock(surface.above(2),false);}
            check(VesselWork.drill(inner,belt,ship),"cut");
            check(Asteroids.material(belt,surface)==0 && box.getItem(1).getCount()==1
                    && box.getItem(0).getDamageValue()==1 && ship.energy==991808,"debit and inventory");
            check(!VesselWork.drill(inner,belt,ship) && ship.energy==991808,"same tick replay");
            checkpoint.putLong("DrillCut",surface.asLong());
            ship.sandbox=true;
            ship.stationId=UUID.randomUUID();
            ship.coreId=UUID.randomUUID();
            ship.homeWorld=belt.getServer().overworld().dimension().location().toString();
            ship.portPos=new BlockPos(1000000,110,1000000);
            ship.shiftUntil=belt.getGameTime()+1200;
            check(VesselLedger.Ship.from(ship.data()).shiftUntil==ship.shiftUntil,"shift deadline survives reload");
            check(!VesselShift.authorized(inner,belt,ship),"crew blocks remote operation");
            owner.setPos(Vec3.atCenterOf(plot).add(0,0,50));
            check(VesselShift.authorized(inner,belt,ship),"empty ship shift");
            ship.sandbox=false;
            check(!VesselShift.authorized(inner,belt,ship),"revoked home access stops work");
            ship.sandbox=true;
            ship.nextModuleWork=0;
            box.setItem(2,ItemStack.EMPTY);
            var operator=VesselHooks.shiftOperator(belt,ship.id);
            operator.setPos(ship.origin);
            check(!operator.getUUID().equals(ship.owner),"machine identity");
            ship.shiftUntil=belt.getGameTime();
            check(!VesselWork.drill(inner,belt,ship,operator,true),"expired shift");
            ship.shiftUntil=belt.getGameTime()+1200;
            VesselShift.service(inner,belt,ship);
            check(ship.energy==983616 && box.getItem(0).getDamageValue()==2
                    && box.getItem(1).getCount()+box.getItem(2).getCount()==2,"uncrewed cut, wear and energy");
            VesselShift.service(inner,belt,ship);
            check(ship.energy==983616,"no duplicate automated work");
            System.out.println("ASTEROID_AUDIT PASS unattended shift, deadline, occupancy, ACL, identity, debit");
            System.out.println("ASTEROID_AUDIT PASS ship drill power, brake, occlusion, full, debit, wear, dedup");
        } finally {
            book.plots.remove(plot.asLong());ship.view.discard();
            inner.removeBlock(plot.east(),false);inner.removeBlock(plot.above(),false);
            ((net.minecraft.world.Container)inner.getBlockEntity(plot)).clearContent();
            inner.removeBlock(plot,false);owner.discard();
        }
    }

    public static void run(ServerLevel belt,CompoundTag checkpoint,boolean resume) {
        var key=ResourceLocation.parse("mrarmory:laser_cannon");
        if(!BuiltInRegistries.BLOCK.containsKey(key))return;
        if(resume){
            check(checkpoint.contains("ModuleChip"),"missing checkpoint");
            var pos=BlockPos.of(checkpoint.getLong("ModuleChip"));
            belt.getChunkAt(pos);
            check(Asteroids.material(belt,pos)==0 && !Asteroids.intersects(belt,new AABB(pos).inflate(3)),"restored hole");
            check(Asteroids.material(belt,BlockPos.of(checkpoint.getLong("ModuleParent")))!=0,"parent retained");
            System.out.println("MODULE_AUDIT RESTORED");
            return;
        }
        var chip=sample(belt);
        var center=chip.center();
        var parent=chip.body().rock();
        var core=new BlockPos(parent.x(),parent.y(),parent.z());
        check(Asteroids.material(belt,core)!=0,"parent before");
        var inner=Vessels.interior(belt.getServer());
        var book=Vessels.log(belt.getServer());
        var owner=SalvageAudit.make(inner,"ModuleTester");
        var plot=book.allocate();
        inner.getChunkAt(plot);
        owner.setPos(Vec3.atCenterOf(plot).add(0,0,2));
        var module=BuiltInRegistries.BLOCK.get(key);
        var state=module.defaultBlockState();
        BlockPos mount=plot;
        for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++) {
            var p=plot.offset(x,0,z);
            if(Math.floorMod(inner.getGameTime()+p.hashCode(),20)==0)mount=p;
        }
        inner.setBlockAndUpdate(mount,state);
        module.setPlacedBy(inner,mount,state,owner,new ItemStack(module));
        var ship=new VesselLedger.Ship(UUID.randomUUID(),owner.getUUID(),belt.dimension().location().toString(),center,plot);
        ship.phase=VesselLedger.Phase.LIVE;
        ship.portId=UUID.randomUUID();
        ship.tier=1;
        ship.connected=true;
        ship.energy=500000;
        ship.origin=chip.point().add(0,11,0).subtract(Vec3.atLowerCornerOf(mount.subtract(plot)));
        ship.cells=Map.of(mount.subtract(plot),state);
        ship.view=VesselViews.create(belt);
        ship.view.project(ship.origin,ship.body.attitude,ship.cells,1);
        var local=mount.subtract(plot);
        ship.pinned=true;
        ship.systems.modules.add(local);
        book.ships.put(ship.id,ship);
        book.plots.put(plot.asLong(),ship);
        try {
            BlockEntity tile=Objects.requireNonNull(inner.getBlockEntity(mount));
            var ticker=Objects.requireNonNull(state.getTicker(inner,tile.getType()));
            final BlockPos at=mount;
            @SuppressWarnings("unchecked")
            var tick=(net.minecraft.world.level.block.entity.BlockEntityTicker<BlockEntity>)(Object)ticker;
            Runnable work=()->tick.tick(inner,at,state,tile);
            ship.body.velocity=new Vec3(0,-.1,0);
            work.run();
            check(ship.energy==500000 && Asteroids.material(belt,center)>0,"reserve");
            var low=VesselLasers.read(inner,ship,local,owner.getUUID());
            check(low!=null && low.state()==3 && low.available()==0 && low.age()==-1,"low power snapshot");
            check(!low.id().equals(VesselLasers.identity(UUID.randomUUID(),local))
                    && !low.id().equals(VesselLasers.identity(ship.id,local.above())),"distinct ship/mount identities");
            ship.energy=900000;
            ship.body.velocity=Vec3.ZERO;
            work.run();
            check(ship.energy==900000,"stationary route");
            ship.body.velocity=new Vec3(0,-.1,0);
            var obstacle=center.east(4);
            belt.setBlockAndUpdate(obstacle,Blocks.STONE.defaultBlockState());
            work.run();
            check(ship.energy==900000 && belt.getBlockState(obstacle).is(Blocks.STONE),"construction");
            check(VesselLasers.read(inner,ship,local,owner.getUUID()).state()==8,"obstruction snapshot");
            belt.removeBlock(obstacle,false);
            work.run();
            if (ship.energy==900000) {
                int code=VesselWork.serviceV1(inner,at,owner.getUUID(),1,(a,b)->false,(l,points)->{})[0];
                throw new AssertionError("module ticker did not commit, bridge status "+code+
                        " ticks="+Math.floorMod(inner.getGameTime()+at.hashCode(),20)+
                        " active="+(inner.getPlayerByUUID(owner.getUUID())!=null));
            }
            check(ship.energy==900000-81*512 && Asteroids.material(belt,center)==0,"live tick and EU balance "+ship.energy);
            var cleared=VesselLasers.read(inner,ship,local,owner.getUUID());
            check(cleared.id().equals(low.id()) && cleared.status().equals("cleared")
                    && cleared.metric("laser_state")==5 && cleared.metric("laser_eu")==400000-81*512
                    && cleared.metric("laser_route")==1 && cleared.metric("laser_area")==0
                    && cleared.metric("laser_guard")==0 && cleared.metric("laser_last")==5
                    && cleared.metric("laser_age")==0 && cleared.metric("energy")==null,"laser channels");
            check(!DebrisWork.clear(belt,owner,chip,()->true),"duplicate blocked");
            check(!Asteroids.intersects(belt,chip.bounds()) && Asteroids.material(belt,core)!=0,"parent and collision");
            // Exercise the IA side of the optional PvE callback without a compile dependency on the addon.
            var crew=SalvageAudit.make(belt,"ModuleCrew");
            var mob=net.minecraft.world.entity.EntityType.CREEPER.create(belt);
            try {
                crew.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                crew.setPos(chip.point().add(2,11,4));
                mob.setPos(chip.point().add(0,11,4));
                check(belt.addFreshEntity(mob),"test mob");
                mob.setTarget(crew);
                long before=ship.energy;
                java.util.function.IntSupplier defend=()->VesselWork.serviceV1(inner,at,owner.getUUID(),4,
                        (source,target)->source==owner && target==mob,(world,points)->{})[0];
                check(defend.getAsInt()==2 && ship.energy==before,"shared work queue");
                var busy=VesselLasers.read(inner,ship,local,owner.getUUID());
                check(busy.last()==5 && busy.state()==2 && busy.metric("laser_guard")==1,"last success retained");
                java.util.function.BiPredicate<UUID,UUID> visible=(author,reader)->VesselLasers.readings(
                        belt.getServer(),owner.getUUID()::equals,author,reader).stream().anyMatch(r->r.id().equals(low.id()));
                check(!visible.test(owner.getUUID(),crew.getUUID()) && !visible.test(crew.getUUID(),owner.getUUID()),
                        "author and viewer ACL");
                ship.nextModuleWork=0;
                ship.body.velocity=Vec3.ZERO;
                check(defend.getAsInt()==1 && ship.energy==before,"outsider");
                ship.crew.add(crew.getUUID());
                mob.setTarget(null);
                check(defend.getAsInt()==1 && ship.energy==before,"idle monster");
                mob.setTarget(crew);
                mob.getPersistentData().putLong("immersiveastra:mind_control_until",belt.getGameTime()+1);
                check(defend.getAsInt()==1 && ship.energy==before,"controlled attacker");
                mob.getPersistentData().remove("immersiveastra:mind_control_until");
                check(defend.getAsInt()==6 && ship.energy==before-4096,"stationary crew assistance");
                check(visible.test(owner.getUUID(),crew.getUUID()) && ship.energy==before-4096,"read-only crew sample");
                check(VesselLasers.readings(belt.getServer(),id->false,owner.getUUID(),crew.getUUID()).isEmpty(),
                        "center must share ship");
                ship.crew.remove(crew.getUUID());
                check(!visible.test(owner.getUUID(),crew.getUUID()),"crew revocation");
                var sample=ship.systems.laserSamples.get(local);
                ship.systems.laserSamples.put(local,new VesselLasers.Sample(sample.id(),sample.source(),
                        inner.getGameTime()-41,sample.modes(),sample.state(),sample.last(),sample.lastTick()));
                check(!visible.test(owner.getUUID(),owner.getUUID()),"expired sample");
                ship.systems.laserSamples.put(local,sample);
                inner.removeBlock(at,false);
                inner.setBlockAndUpdate(at,state);
                check(!visible.test(owner.getUUID(),owner.getUUID()),"replacement must not inherit last operation");
                System.out.println("MODULE_AUDIT READINGS PASS identity, modes, status, EU, history, ACL, expiry, replacement");
                System.out.println("MODULE_AUDIT GUARD PASS shared queue, unauthorized crew, idle, controlled, stationary hostile callback");
            } finally {
                mob.discard();
                crew.discard();
            }
            checkpoint.putLong("ModuleChip",center.asLong());
            checkpoint.putLong("ModuleParent",core.asLong());
            System.out.println("MODULE_AUDIT PASS real addon ticker, interior owner, reserve, stationary, construction, 81 cells, debit, duplicate, parent");
        } finally {
            book.ships.remove(ship.id,ship);
            book.plots.remove(plot.asLong());
            ship.view.discard();
            inner.removeBlock(mount,false);
            owner.discard();
        }
    }
}
