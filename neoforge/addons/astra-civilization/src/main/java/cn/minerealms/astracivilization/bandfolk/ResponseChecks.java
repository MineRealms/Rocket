package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.GTCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

/** Disposable GameTest and dedicated-server fixture. No technical error is repaired by the fixture. */
public final class ResponseChecks {
    private final ServerLevel ground,moon;
    private final Band band=new Band(UUID.randomUUID());
    private final CompoundTag book=band.workOrder;
    private final List<PathfinderMob> actors=new ArrayList<>();
    private final Map<ServerLevel,Set<ChunkPos>> chunks=new HashMap<>();
    private final SimpleTieredMachine first,second;
    private final Container store,dest;
    private final Item wire;
    private final PathfinderMob victim,medical,electric,pump,backup,evacuee;
    private final BlockPos base;
    private boolean outage,closed;
    private long cutoff;

    public ResponseChecks(ServerLevel ground) {
        this.ground=ground;
        moon=java.util.stream.StreamSupport.stream(ground.getServer().getAllLevels().spliterator(),false)
                .filter(CrewSpace::moon).findFirst().orElseThrow();
        var pad=new BlockPos(408,221,408);
        base=new BlockPos(808,moon.getMaxBuildHeight()-45,808);
        area(ground,pad);
        area(moon,base);
        BandData.get(ground).add(band);
        var product=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire")));
        wire=product.getItem();
        store=box(ground,band,"仓库",pad.west(4),product.copyWithCount(6));
        store.setItem(1,new ItemStack(Items.COPPER_INGOT,2));
        dest=box(ground,band,"交付箱",pad.east(5),product.copyWithCount(4));
        first=mill(pad.north(3),"机器",0);
        second=mill(pad,"机器2",12000);
        var lead=hire(ground,pad.west(2));
        book.putUUID("First",lead.getUUID());
        backup=visitor(ground,pad.south(4),"lunar_villager");
        equip(backup,cell());
        var donor=new FakePlayer(ground,new GameProfile(band.commander,"Supervisor"));
        donor.moveTo(backup.position());
        donor.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.COPPER_INGOT,1));
        Response.enlist(donor,band,backup,true,1);
        if (!donor.getMainHandItem().isEmpty()) throw new IllegalStateException("Donation rejected");
        var device=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:habitat_regulator"));
        for (var p:BlockPos.betweenClosed(base.offset(0,0,-2),base.offset(5,3,2)))
            if (p.getY()==base.getY()+3 || p.getX()==base.getX() || p.getX()==base.getX()+5
                    || Math.abs(p.getZ()-base.getZ())==2) moon.setBlockAndUpdate(p,Blocks.GLASS.defaultBlockState());
        moon.setBlockAndUpdate(base,device.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,Direction.EAST));
        var controller=moon.getBlockEntity(base);
        var tag=controller.saveWithoutMetadata(NeoCivilCompat.REGISTRIES);
        tag.putUUID("Owner",band.commander);
        tag.putBoolean("Electrolysis",true);
        tag.putInt("Energy",0);
        controller.loadWithComponents(tag, NeoCivilCompat.REGISTRIES);
        CrewOrders.bind(book,"值守站",moon,base,Direction.WEST);
        victim=hire(moon,base.west(7));
        var low=MoonOrderCheck.suit();
        low.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().putInt("UsedSeconds",1788);
        victim.setItemSlot(EquipmentSlot.CHEST,low);
        equip(victim,ItemStack.EMPTY);
        medical=hire(moon,base.west(6));
        equip(medical,MoonOrderCheck.suit());
        pump=visitor(moon,base.west(3).north(2),"pump_engineer");
        equip(pump,new ItemStack(Items.WATER_BUCKET));
        electric=hire(moon,base.west(2).south());
        equip(electric,cell());
        evacuee=shelterCheck();
        var order=Demand.configure(band,band.commander,new String[]{"常备","格雷","8","16"},product);
        if (!book.contains("StockRules")) throw new IllegalStateException(order);
    }

    private PathfinderMob shelterCheck() {
        // The evacuee starts in vacuum, outside a separate, powered field. No doors or teleport.
        var field=base.south(70);
        var edge=field.east(24).south(2);
        area(moon,edge);
        for (var side:Direction.Plane.HORIZONTAL) {
            var at=field.relative(side,22);
            for (var p:List.of(field,at)) {
                var chunk=new ChunkPos(p);
                if (moon.setChunkForced(chunk.x,chunk.z,true)) chunks.get(moon).add(chunk);
            }
            moon.setBlockAndUpdate(at,BuiltInRegistries.BLOCK.get(
                    ResourceLocation.parse("immersiveastra:habitat_field_pylon")).defaultBlockState());
        }
        moon.setBlockAndUpdate(field,BuiltInRegistries.BLOCK.get(
                ResourceLocation.parse("immersiveastra:habitat_oasis")).defaultBlockState());
        var controller=moon.getBlockEntity(field);
        var tag=controller.saveWithoutMetadata(NeoCivilCompat.REGISTRIES);
        tag.putUUID("Owner",band.commander);
        tag.putInt("Pressure",95);
        tag.putInt("Temperature",21);
        tag.putBoolean("Electrolysis",true);
        tag.putInt("Energy",2000000);
        tag.put("Water",new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,30000)
                .save(NeoCivilCompat.REGISTRIES));
        controller.loadWithComponents(tag, NeoCivilCompat.REGISTRIES);
        var target=edge.west(4).below();
        CrewOrders.bind(book,"避难点",moon,target,Direction.UP);
        var traveler=hire(moon,edge.east(4));
        equip(traveler,ItemStack.EMPTY);
        traveler.setItemSlot(EquipmentSlot.CHEST,ItemStack.EMPTY);
        if (Response.safe(moon,traveler.blockPosition(),traveler)) throw new IllegalStateException("Expected vacuum");
        return traveler;
    }

    private void area(ServerLevel level,BlockPos pad) {
        var forced=chunks.computeIfAbsent(level,k->new HashSet<>());
        for (var p:BlockPos.betweenClosed(pad.offset(-10,-1,-8),pad.offset(9,-1,8))) {
            var chunk=new ChunkPos(p);
            if (level.setChunkForced(chunk.x,chunk.z,true)) forced.add(chunk);
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            for (int dy=1;dy<=5;dy++) level.setBlockAndUpdate(p.above(dy),Blocks.AIR.defaultBlockState());
        }
        level.setDayTime(3000);
    }

    private PathfinderMob hire(ServerLevel level,BlockPos pos) {
        var npc=hand(level,band,pos,Profession.FARMHAND);
        actors.add(npc);
        return npc;
    }

    private PathfinderMob visitor(ServerLevel level,BlockPos pos,String id) {
        var npc=(PathfinderMob)BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("immersiveastra:"+id)).create(level);
        npc.moveTo(pos,0,0);
        npc.restrictTo(pos,5);
        level.addFreshEntity(npc);
        actors.add(npc);
        return npc;
    }

    private void equip(PathfinderMob actor,ItemStack item) {
        var player=new FakePlayer((ServerLevel)actor.level(),new GameProfile(band.commander,"Supervisor"));
        player.moveTo(actor.position());
        if (actor.level()==moon && actor!=victim) actor.setItemSlot(EquipmentSlot.CHEST,MoonOrderCheck.suit());
        player.setItemInHand(InteractionHand.MAIN_HAND,item);
        String result=Response.enlist(player,band,actor,true);
        if (!actor.getPersistentData().contains(Response.KEY) || !player.getMainHandItem().isEmpty())
            throw new IllegalStateException(actor.getType()+" "+result);
    }

    static ItemStack cell() {
        var stack=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:battery_mv_lithium")));
        var cap=stack.getCapability(GTCapability.CAPABILITY_ELECTRIC_ITEM);
        if (cap == null) throw new IllegalStateException("GT battery capability missing");
        if (cap.charge(40000,cap.getTier(),true,false)!=40000) throw new IllegalStateException("Cell not charged");
        return stack;
    }

    private SimpleTieredMachine mill(BlockPos pos,String key,long energy) {
        ground.setBlockAndUpdate(pos,GTMachines.WIREMILL[1].defaultBlockState());
        var m=(SimpleTieredMachine)MetaMachine.getMachine(ground,pos);
        m.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        m.energyContainer.setEnergyStored(energy);
        CrewOrders.bind(book,key,ground,pos,Direction.UP);
        return m;
    }

    private static ItemStack carried(PathfinderMob mob,String key) {
        return NeoCivilCompat.item(mob.getPersistentData().getCompound(Response.KEY).getCompound(key));
    }

    public String status() {
        return CrewOrders.summary(book)+Response.report(book)+" power="+second.energyContainer.getEnergyStored()
                +" cells="+GridPower.available(carried(electric,"Cell"))+"/"+GridPower.available(carried(backup,"Cell"))
                +" primary="+first.energyContainer.getEnergyStored()+" patient="+CrewSpace.air((HandEntity)victim)
                +" raw="+store.countItem(Items.COPPER_INGOT)+" evac="+kitEvacuated()+" life="+evacuee.getHealth()
                +" engineer="+Response.willing(moon,pump,band)+" supply="+carried(pump,"Supply")
                +" target="+dest.countItem(wire)+" responders="+actors.stream().map(a->a.blockPosition().toShortString()).toList();
    }

    private boolean kitEvacuated() {
        return evacuee.getPersistentData().getCompound(Response.KEY).getString("Task").equals("撤离");
    }

    public boolean finished() {
        var job=book.getCompound("Job");
        if (!outage && job.getInt("Pending")>0) {
            if (!job.getString("Mill").equals("机器2")) throw new IllegalStateException("Offline primary chosen");
            second.energyContainer.setEnergyStored(0);
            outage=true;
            cutoff=ground.getGameTime();
            book.remove("StockRules");
        }
        var log=book.getCompound("ResponseLog");
        if (!outage || job.getBoolean("Active") || log.getInt("Restored")<1 || !evacuee.isAlive()
                || !Response.safe(moon,evacuee.blockPosition(),evacuee)
                || !kitEvacuated()) return false;
        var state=CrewSpace.call("read",moon,base,null,band.commander);
        long factory=40000-GridPower.available(carried(backup,"Cell"));
        long air=40000-GridPower.available(carried(electric,"Cell"));
        if (factory<=0 || air<=0 || log.getLong("EU")!=factory+air || log.getInt("Rescued")!=1
                || !carried(pump,"Supply").is(Items.BUCKET) || log.getInt("Fluid")!=1000
                || carried(medical,"Suit").getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getInt("UsedSeconds")<1788
                || CrewSpace.air((HandEntity)victim)<500 || !state.getBoolean("Active") || !state.getBoolean("Breathable")
                || job.getInt("Cycles")!=3 || dest.countItem(wire)!=16 || store.countItem(Items.COPPER_INGOT)!=0
                || !carried(backup,"Stock").isEmpty() || log.getInt("Produced")!=1
                || first.energyContainer.getEnergyStored()!=0) throw new IllegalStateException(status());
        com.mojang.logging.LogUtils.getLogger().info(
                "RESPONSE_OK factoryEU={} habitatEU={} wire=16 cycles=3 jointBatch=1 water=1000 rescue=1 evacuated=1 pressure={} ticksAfterCut={}",
                factory,air,state.getInt("Pressure"),ground.getGameTime()-cutoff);
        return true;
    }

    void unattended(net.minecraft.gametest.framework.GameTestHelper t) {
        var loc=book.getCompound("值守站");
        loc.putUUID("Issuer",band.commander);
        book.putBoolean("AirFirst",true);
        var map=new HashMap<ServerLevel,List<PathfinderMob>>();
        AirIncident.unmanned(ground,band,map);
        t.assertTrue(map.containsKey(moon) && map.get(moon).isEmpty(),"Missing passive watch");
        var status=new StringJoiner(" ");
        var log=new CompoundTag();
        new Watch(moon,band,log,map.get(moon),status).run();
        t.assertTrue(book.contains("Outage") && status.toString().contains("无可出勤人员")
                && !StationWatch.pause(book,moon,moon.getGameTime()).isEmpty(),"Missing warning "+status);
        map.clear();
        loc.putUUID("Issuer",UUID.randomUUID());
        AirIncident.unmanned(ground,band,map);
        t.assertFalse(map.containsKey(moon),"Watched after revocation");
    }

    void twoStations(net.minecraft.gametest.framework.GameTestHelper t) {
        var lessUrgent=moon.getBlockEntity(base);
        var first=lessUrgent.saveWithoutMetadata(NeoCivilCompat.REGISTRIES);
        first.putInt("Pressure",75);
        first.putInt("Energy",0);
        lessUrgent.loadWithComponents(first, moon.registryAccess());
        var second=base.south(3);
        moon.setBlockAndUpdate(second,moon.getBlockState(base));
        var critical=moon.getBlockEntity(second);
        var other=first.copy();
        other.putInt("Pressure",6);
        critical.loadWithComponents(other, moon.registryAccess());
        CrewOrders.bind(book,"值守站2",moon,second,Direction.WEST);
        book.putBoolean("AirFirst",true);
        electric.moveTo(second.west().north().getX()+.5,second.getY(),second.getZ()-.5);
        var status=new StringJoiner(" ");
        var log=new CompoundTag();
        long before=GridPower.available(carried(electric,"Cell"));
        new Watch(moon,band,log,new ArrayList<>(List.of(electric)),status).run();
        int got=CrewSpace.call("read",moon,second,null,band.commander).getInt("Power");
        int low=CrewSpace.call("read",moon,base,null,band.commander).getInt("Power");
        t.assertTrue(got>0 && low==0 && before>GridPower.available(carried(electric,"Cell")),
                "First station stole the only battery or failed transfer "+got+" "+low+" "+status);
        t.assertTrue(log.getInt("Incidents")==2 && book.getCompound("值守站2").contains("Outage")
                && book.contains("Outage"),"Outage histories mixed");
        t.assertTrue(!StationWatch.pause(book,moon,moon.getGameTime()).isEmpty()
                && StationWatch.pause(book,ground,ground.getGameTime()).isEmpty(),"Wrong industrial safety scope");
        var trend=new CompoundTag();
        trend.putLong("Sample",20);
        trend.putInt("Pressure",90);
        t.assertTrue(StationWatch.deadline(trend,60,1,8,40)<StationWatch.deadline(new CompoundTag(),35,1,8,40),
                "Rapid decompression overlooked");
        moon.setBlockAndUpdate(second,Blocks.AIR.defaultBlockState());
        com.mojang.logging.LogUtils.getLogger().info("DUAL_WATCH_OK criticalFE={} secondaryFE={} status={}",got,low,status);
    }

    public void close() {
        if (closed) return;
        closed=true;
        var data=BandData.get(ground);
        for (var npc:actors) {
            if (npc instanceof HandEntity) data.removeHand(band,npc.getUUID());
            npc.discard();
        }
        data.removeEmptyBand(band);
        chunks.forEach((level,set)->set.forEach(c->level.setChunkForced(c.x,c.z,false)));
    }
}
