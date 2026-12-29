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
            ship.energy=900000;
            ship.body.velocity=Vec3.ZERO;
            work.run();
            check(ship.energy==900000,"stationary route");
            ship.body.velocity=new Vec3(0,-.1,0);
            var obstacle=center.east(4);
            belt.setBlockAndUpdate(obstacle,Blocks.STONE.defaultBlockState());
            work.run();
            check(ship.energy==900000 && belt.getBlockState(obstacle).is(Blocks.STONE),"construction");
            belt.removeBlock(obstacle,false);
            work.run();
            if (ship.energy==900000) {
                int code=VesselWork.serviceV1(inner,at,owner.getUUID(),1,(a,b)->false,(l,points)->{})[0];
                throw new AssertionError("module ticker did not commit, bridge status "+code+
                        " ticks="+Math.floorMod(inner.getGameTime()+at.hashCode(),20)+
                        " active="+(inner.getPlayerByUUID(owner.getUUID())!=null));
            }
            check(ship.energy==900000-81*512 && Asteroids.material(belt,center)==0,"live tick and EU balance "+ship.energy);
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
                System.out.println("MODULE_AUDIT GUARD PASS shared queue, unauthorized crew, idle, controlled, stationary hostile callback");
            } finally {
                mob.discard();
                crew.discard();
            }
            checkpoint.putLong("ModuleChip",center.asLong());
            checkpoint.putLong("ModuleParent",core.asLong());
            System.out.println("MODULE_AUDIT PASS real addon ticker, interior owner, reserve, stationary, construction, 81 cells, debit, duplicate, parent");
        } finally {
            book.plots.remove(plot.asLong());
            ship.view.discard();
            inner.removeBlock(mount,false);
            owner.discard();
        }
    }
}
