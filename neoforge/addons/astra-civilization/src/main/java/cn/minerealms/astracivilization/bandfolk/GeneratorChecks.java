package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

final class GeneratorChecks {
    static void run(GameTestHelper t) { run(t,false); }
    static void run(GameTestHelper t,boolean relay) { run(t,relay,false); }
    static void run(GameTestHelper t,boolean relay,boolean resupply) {
        run(t,relay,resupply,false);
    }

    static void run(GameTestHelper t,boolean relay,boolean resupply,boolean failover) {
        run(t,relay,resupply,failover,false,false);
    }
    static void drumOrder(GameTestHelper t) { run(t,false,true,true,true,false); }
    static void powerLoad(GameTestHelper t) { run(t,false,false,false,false,true); }

    private static void run(GameTestHelper t,boolean relay,boolean resupply,boolean failover,boolean drums,boolean load) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(load?264:drums?251:failover?237:resupply?222:relay?192:207);
        var data=BandData.get(l);
        var b=new BandData.Band(UUID.randomUUID());
        data.add(b);
        var chunks=new HashSet<ChunkPos>();
        for (var p:BlockPos.betweenClosed(at.offset(-5,-1,-5),at.offset(5,-1,5))) {
            var chunk=new ChunkPos(p);
            if (l.setChunkForced(chunk.x,chunk.z,true)) chunks.add(chunk);
            l.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        }
        var wire=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire")));
        var sink=box(l,b,"交付箱",at.west(2),wire.copyWithCount(4));
        var stock=box(l,b,"仓库",at.east(2),wire.copyWithCount(6));
        var raw=box(l,b,"原料箱",at.north(2),new ItemStack(Items.COPPER_INGOT,3));
        var mill=at.south(2);
        var source=mill.east();
        l.setBlockAndUpdate(mill,GTMachines.WIREMILL[1].defaultBlockState());
        var machine=(SimpleTieredMachine)MetaMachine.getMachine(l,mill);
        machine.setFrontFacing(Direction.NORTH);
        machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        machine.energyContainer.setEnergyStored(0);
        l.setBlockAndUpdate(source,GTMachines.COMBUSTION[1].defaultBlockState());
        var gen=(SimpleGeneratorMachine)MetaMachine.getMachine(l,source);
        gen.setFrontFacing(Direction.EAST);
        var worker=hand(l,b,at,BandData.Profession.TRADER);
        var aid=hand(l,b,at.east().south(),BandData.Profession.WARDEN);
        var book=b.workOrder;
        CrewOrders.bind(book,"机器",l,mill,Direction.UP);
        CrewOrders.bind(book,"发电机",l,source,Direction.UP);
        book.getCompound("发电机").putUUID("Issuer",b.commander);
        var backup=mill.west();
        if (failover) {
            l.setBlockAndUpdate(backup,GTMachines.COMBUSTION[1].defaultBlockState());
            var alternative=(SimpleGeneratorMachine)MetaMachine.getMachine(l,backup);
            alternative.setFrontFacing(Direction.EAST);
            CrewOrders.bind(book,"发电机2",l,backup,Direction.UP);
            book.getCompound("发电机2").putUUID("Issuer",b.commander);
        }
        var responders=new CompoundTag();
        responders.putUUID(aid.getStringUUID(),aid.getUUID());
        book.put("Responders",responders);
        var kit=new CompoundTag();
        kit.putUUID("Team",b.commander);
        kit.putUUID("Issuer",b.commander);
        var diesel=BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:diesel"));
        var bucket=new ItemStack(diesel.getBucket());
        t.assertTrue(!bucket.isEmpty(),"Missing GT fuel");
        var depot=resupply?box(l,b,"应急箱",at.east().north(),new ItemStack(Items.WATER_BUCKET)):null;
        if (resupply) {
            var base=new CompoundTag();
            var mark=book.getCompound("应急箱");
            mark.putUUID("Issuer",b.commander);
            base.put("应急箱",mark.copy());
            book.remove("应急箱");
            var bases=new CompoundTag();
            bases.put(l.dimension().location().toString(),base);
            var office=new CompoundTag();
            office.put("Bases",bases);
            book.put("Office",office);
        } else kit.put("Supply",bucket.save(NeoCivilCompat.REGISTRIES));
        var reservoirs=drums?DrumChecks.install(t,b,at):null;
        aid.getPersistentData().put(Response.KEY,kit);
        var helper=relay?hand(l,b,at.south(),BandData.Profession.TRADER):null;
        if (relay) {
            var reserve=new CompoundTag();
            reserve.putUUID("Issuer",b.commander);
            reserve.putUUID("Team",b.commander);
            responders.putUUID(helper.getStringUUID(),helper.getUUID());
            helper.getPersistentData().put(Response.KEY,reserve);
        }
        CrewOrders.start(b,b.commander,worker,null,wire,16);
        var job=book.getCompound("Job");
        job.putBoolean("Process",true);
        job.putInt("Batches",6);
        var id=job.getUUID("Id");
        boolean[] observed=new boolean[7];
        long[] removed={0};
        BlockPos booth=at.west(4).south();
        var window=booth.east().above();
        int[] blocked={0};
        t.onEachTick(()->{
            if (!observed[0] && job.getBoolean("Blackout")) {
                t.assertTrue(sink.countItem(wire.getItem())==10 && raw.countItem(Items.COPPER_INGOT)==3,"Premature debit");
                t.assertTrue(GeneratorCare.diagnose(l,mill,source,Direction.UP,b.commander).state()==GeneratorCare.State.UNPROVEN
                                && GeneratorCare.dry(l,mill,source,Direction.UP,b.commander)==null,"Disconnected generator accepted");
                if (relay) {
                    for (var p:BlockPos.betweenClosed(booth.offset(-1,0,-1),booth.offset(1,2,1)))
                        if (!p.equals(booth) && !p.equals(booth.above())) l.setBlockAndUpdate(p,Blocks.GLASS.defaultBlockState());
                    aid.moveTo(booth,0,0);
                    helper.moveTo(at.east(3).south(),0,0);
                }
                if (load) kit.put("Cell",ResponseChecks.cell().save(NeoCivilCompat.REGISTRIES));
                gen.setFrontFacing(Direction.WEST);
                observed[0]=true;
            }
            if (load && observed[0] && book.getCompound("ResponseLog").getLong("FuelMB")==0) {
                // A load draws every accepted packet. Keep the machine and its
                // port intact and let the responder discover this at the meter.
                long stored=machine.energyContainer.getEnergyStored();
                if (stored>0) {
                    observed[6]=true;
                    removed[0]+=stored;
                    machine.energyContainer.setEnergyStored(0);
                }
            }
            if (resupply && observed[0] && !observed[3] && job.getString("SupplyChain").contains(drums?"缺可用空桶":"无适配燃料")) {
                t.assertTrue(depot.getItem(0).is(Items.WATER_BUCKET) && !kit.contains("Supply")
                        && raw.countItem(Items.COPPER_INGOT)==3,"False fuel match or early production");
                depot.setItem(1,drums?new ItemStack(Items.BUCKET):bucket);
                depot.setChanged();
                observed[3]=true;
            }
            if (relay && observed[0] && !observed[3]) {
                t.assertTrue(kit.contains("Supply") && book.getCompound("ResponseLog").getInt("Relays")==0,
                    "Fuel passed through a sealed booth");
                if (WorkFault.waiting(kit,l,"补充燃料",source) && ++blocked[0]==25) {
                    l.setBlockAndUpdate(window,Blocks.AIR.defaultBlockState());
                    observed[3]=true;
                }
            }
            if (drums && !observed[5] && NeoCivilCompat.item(kit.getCompound("Supply")).is(Items.BUCKET)) {
                t.assertTrue(kit.getString("Task").equals(DrumRoute.TAKE) && raw.countItem(Items.COPPER_INGOT)==3,
                        "Took empty bucket without itinerary or debited before proven energy "+kit);
                reservoirs.moveSurplus(t);
                observed[5]=true;
            }
            if (failover && !observed[4] && Response.ready(kit,"Supply")) {
                t.assertTrue(NeoCivilCompat.item(kit.getCompound("Supply")).is(diesel.getBucket())
                        && job.getString("PowerPlan").contains("已选发电机 "+source.toShortString())
                        && book.getCompound("ResponseLog").getLong("FuelMB")==0,
                        "Wrong first choice or took extra supply "+job.getString("PowerPlan"));
                // After withdrawal the chosen feeder no longer serves this machine.
                // The original bucket, not a second one, must reach the standby unit.
                gen.setFrontFacing(Direction.EAST);
                observed[4]=true;
            }
            if (failover) {
                var alternative=(SimpleGeneratorMachine)MetaMachine.getMachine(l,backup);
                if (alternative.getRecipeLogic().isWorking()) observed[1]=true;
            } else if (gen.getRecipeLogic().isWorking()) observed[1]=true;
            if (machine.getRecipeLogic().isWorking()) observed[2]=true;
        });
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active") && sink.countItem(wire.getItem())==16,
                    Arrays.toString(observed)+" "+job.getString("Reason")+" "+job.getString("FuelReport")
                    +" "+book.getCompound("ResponseLog")+" "+job.getCompound("A").getString("Message"));
            t.assertTrue(job.getString("SupplyChain").contains("接线已确认"),"Missing live diagnosis "+job.getString("SupplyChain"));
            t.assertTrue(id.equals(job.getUUID("Id")) && observed[0] && observed[1] && observed[2]
                    && raw.isEmpty() && stock.isEmpty() && worker.jobs.freight.isEmpty(),"Invalid cycle "+Arrays.toString(observed));
            t.assertTrue(book.getCompound("ResponseLog").getLong("FuelMB")==1000
                    && NeoCivilCompat.item((relay?helper.getPersistentData().getCompound(Response.KEY):kit).getCompound("Supply")).is(Items.BUCKET),"Fuel not conserved");
            if (resupply) t.assertTrue(observed[3] && depot.getItem(1).isEmpty() && depot.getItem(0).is(Items.WATER_BUCKET)
                    && book.getCompound("ResponseLog").getInt(drums?"Buckets":"Refills")==1,"Reserve not conserved");
            if (load) {
                long eu=book.getCompound("ResponseLog").getLong("EU");
                long left=GridPower.available(NeoCivilCompat.item(kit.getCompound("Cell")));
                var proof=job.getCompound("PowerProof");
                t.assertTrue(observed[6] && removed[0]>0 && removed[0]<=eu && eu+left==40000 && eu<=32*10
                                && proof.getInt("Changes")>0 && proof.contains("Estimate") && proof.contains("Correction")
                                && FactoryReview.report(book).contains("供电核对"),
                        "Battery continued draining or evidence lost "+proof+" EU="+eu+" removed="+removed[0]);
                com.mojang.logging.LogUtils.getLogger().info("BAND140_LOAD_OK accepted={} removed={} reserve={} fuel=1000 wire=16",eu,removed[0],left);
            }
            if (drums) {
                t.assertTrue(observed[5] && reservoirs.kept() && book.getCompound("ResponseLog").getLong("DrumMB")==1000,
                        "Lost reserve or duplicate fill "+book.getCompound("ResponseLog"));
            }
            if (failover) {
                t.assertTrue(observed[4] && job.getString("PowerPlan").contains("已向发电机2 "+backup.toShortString())
                                && gen.energyContainer.getEnergyStored()==0,
                        "Original job did not switch to standby "+job.getString("PowerPlan"));
                if (drums) com.mojang.logging.LogUtils.getLogger().info("BAND130_DRUM_OK empty=1 draw=1000 reserve=2000 backup=true wire=16");
                com.mojang.logging.LogUtils.getLogger().info("BAND120_FAILOVER_OK pickup=1 fuel=1000 wire=16 ticket=unchanged");
            }
            if (relay) {
                t.assertTrue(observed[3] && l.getBlockState(booth.east()).is(Blocks.GLASS) && aid.blockPosition().equals(booth)
                        && !kit.contains("Supply") && book.getCompound("ResponseLog").getInt("Relays")==1,
                        "Failed handoff "+book.getCompound("ResponseLog"));
                helper.discard();
                data.removeHand(b,helper.getUUID());
            }
            com.mojang.logging.LogUtils.getLogger().info("BAND80_GRID_OK dry=true bucket=1 copper=3 wire=4+6+6 ticket=unchanged");
            for (var h:List.of(worker,aid)) {h.discard();data.removeHand(b,h.getUUID());}
            data.removeEmptyBand(b);
            for (var chunk:chunks) l.setChunkForced(chunk.x,chunk.z,false);
        });
    }

    static void authority(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(4,0,4)).atY(246);
        var data=BandData.get(l);
        var b=new BandData.Band(UUID.randomUUID());
        data.add(b);
        var aid=hand(l,b,at.north().west(),BandData.Profession.WARDEN);
        var lead=hand(l,b,at.north(2),BandData.Profession.TRADER);
        try {
            var book=b.workOrder;
            var source=at.west();
            var high=at.east();
            l.setBlockAndUpdate(at,GTMachines.WIREMILL[1].defaultBlockState());
            ((SimpleTieredMachine)MetaMachine.getMachine(l,at)).setFrontFacing(Direction.NORTH);
            l.setBlockAndUpdate(source,GTMachines.COMBUSTION[1].defaultBlockState());
            var gen=(SimpleGeneratorMachine)MetaMachine.getMachine(l,source);
            gen.setFrontFacing(Direction.EAST);
            l.setBlockAndUpdate(high,GTMachines.COMBUSTION[2].defaultBlockState());
            ((SimpleGeneratorMachine)MetaMachine.getMachine(l,high)).setFrontFacing(Direction.WEST);
            CrewOrders.bind(book,"机器",l,at,Direction.UP);
            CrewOrders.bind(book,"发电机2",l,source,Direction.UP);
            CrewOrders.bind(book,"发电机3",l,high,Direction.UP);
            book.getCompound("发电机2").putUUID("Issuer",UUID.randomUUID());
            book.getCompound("发电机3").putUUID("Issuer",b.commander);
            var diesel=BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:diesel"));
            var kit=new CompoundTag();
            kit.putUUID("Team",b.commander);
            kit.putUUID("Issuer",b.commander);
            kit.put("Supply",new ItemStack(diesel.getBucket()).save(NeoCivilCompat.REGISTRIES));
            aid.getPersistentData().put(Response.KEY,kit);
            CrewOrders.start(b,b.commander,lead,null,new ItemStack(Items.COPPER_INGOT),1);
            var job=book.getCompound("Job");
            job.putString("Inspecting","机器");
            job.putInt("Need",1);
            var log=new CompoundTag();
            t.assertTrue(GeneratorCare.diagnose(l,at,source,Direction.UP,b.commander).state()==GeneratorCare.State.DRY
                            && GeneratorCare.diagnose(l,at,high,Direction.UP,b.commander).state()==GeneratorCare.State.OVERLOAD,
                    "Missed voltage mismatch or failed to recognise the LV feeder");
            new Watch(l,b,log,new ArrayList<>(List.of(aid)),new StringJoiner(" ")).run();
            t.assertTrue(job.getString("SupplyChain").contains("授权失效") && job.getString("SupplyChain").contains("电压")
                            && log.getLong("FuelMB")==0 && NeoCivilCompat.item(kit.getCompound("Supply")).is(diesel.getBucket()),
                    "Revoked or unsafe generator received stock "+job.getString("SupplyChain"));
            gen.energyContainer.setEnergyStored(64);
            t.assertTrue(GeneratorCare.diagnose(l,at,high,Direction.UP,b.commander).state()==GeneratorCare.State.SUPPLIED,
                    "Did not check the live supply on another face");
        } finally {
            for (var h:List.of(aid,lead)) { h.discard(); data.removeHand(b,h.getUUID()); }
            data.removeEmptyBand(b);
            for (var p:List.of(at,at.east(),at.west())) l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        }
        t.succeed();
    }

    static void sharedOutage(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(235);
        var data=BandData.get(l);
        var b=new BandData.Band(UUID.randomUUID());
        data.add(b);
        var owner=new net.neoforged.neoforge.common.util.FakePlayer(l,new com.mojang.authlib.GameProfile(b.commander,"TeamOwner"));
        var issuer=new net.neoforged.neoforge.common.util.FakePlayer(l,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"DutyManager"));
        b.playerMembers.add(issuer.getUUID());
        b.administrators.add(issuer.getUUID());
        var one=hand(l,b,at.north(3),BandData.Profession.WARDEN);
        var two=hand(l,b,at.north(3).east(),BandData.Profession.TRADER);
        var depot=at.north(2);
        try {
            var book=b.workOrder;
            for (var dir:List.of(Direction.NORTH,Direction.SOUTH)) {
                var machine=at.relative(dir);
                l.setBlockAndUpdate(machine,GTMachines.WIREMILL[1].defaultBlockState());
                ((SimpleTieredMachine)MetaMachine.getMachine(l,machine)).setFrontFacing(Direction.EAST);
                CrewOrders.bind(book,dir==Direction.NORTH?"机器":"机器2",l,machine,Direction.UP);
            }
            for (var dir:List.of(Direction.WEST,Direction.EAST)) {
                var pos=at.relative(dir);
                l.setBlockAndUpdate(pos,GTMachines.COMBUSTION[1].defaultBlockState());
                ((SimpleGeneratorMachine)MetaMachine.getMachine(l,pos)).setFrontFacing(dir.getOpposite());
                String name=dir==Direction.WEST?"发电机":"发电机2";
                CrewOrders.bind(book,name,l,pos,Direction.UP);
                book.getCompound(name).putUUID("Issuer",issuer.getUUID());
                if (dir==Direction.WEST) {
                    var old=BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(b.commander).workOrder;
                    t.assertTrue(!old.contains("发电机2") && old.getCompound(name).equals(book.getCompound(name)),
                            "Legacy single-generator binding changed on load");
                }
            }
            var wire=new LinePlan.Cell(at,LinePlan.resolve("gtceu:tin_double_cable"),Direction.NORTH,Direction.SOUTH,false,-1,0);
            l.setBlockAndUpdate(at,wire.state());
            for (var dir:List.of(Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST))
                t.assertTrue(LineGT.connect(l,wire,dir),"Missing cable port "+dir);
            var cable=(com.gregtechceu.gtceu.common.blockentity.CableBlockEntity)l.getBlockEntity(at);
            cable.setConnection(Direction.EAST,false,false);
            t.assertTrue(PowerInquiry.survey(l,b.commander,at.north()).dry().equals(Set.of(at.west())),
                    "Disconnected feeder still counted");
            t.assertTrue(LineGT.connect(l,wire,Direction.EAST)
                            && PowerInquiry.survey(l,b.commander,at.south()).dry().equals(Set.of(at.west(),at.east())),
                    "Reconnected feeder missing");
            for (var actor:List.of(one,two)) {
                issuer.moveTo(actor.position());
                Response.enlist(issuer,b,actor,true);
                t.assertTrue(actor.getPersistentData().contains(Response.KEY),"Mutual aid enrollment rejected");
            }
            var diesel=BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:diesel")).getBucket();
            var stock=box(l,b,"应急箱",depot,new ItemStack(diesel));
            stock.setItem(1,new ItemStack(diesel));
            var local=new CompoundTag();
            local.put("应急箱",book.getCompound("应急箱"));
            local.getCompound("应急箱").putUUID("Issuer",b.commander);
            book.remove("应急箱");
            var bases=new CompoundTag();
            bases.put(l.dimension().location().toString(),local);
            var office=new CompoundTag();
            office.put("Bases",bases);
            book.put("Office",office);
            var board=new CompoundTag();
            var lanes=new net.minecraft.nbt.ListTag();
            for (int i=0;i<2;i++) {
                var lane=new CompoundTag();
                lane.putUUID("Id",UUID.randomUUID());
                lane.putUUID("Issuer",b.commander);
                lane.putBoolean("Active",true);
                lane.putString("Mill",i==0?"机器":"机器2");
                lane.putString("Inspecting",lane.getString("Mill"));
                lane.putInt("Need",1);
                lanes.add(lane);
            }
            board.put("Lanes",lanes);
            book.put("Job",board);
            var log=new CompoundTag();
            new Watch(l,b,log,new ArrayList<>(List.of(one,two)),new StringJoiner(" ")).run();
            t.assertTrue(log.getInt("Refills")==1 && stock.countItem(diesel)==1
                            && lanes.stream().filter(v->((CompoundTag)v).getString("PowerPlan").contains("同网")).count()==1,
                    "Double booking or no reservation "+board+" "+log);
            var carrier=Response.ready(one.getPersistentData().getCompound(Response.KEY),"Supply")?one:two;
            b.administrators.remove(issuer.getUUID());
            issuer.moveTo(carrier.position());
            Response.enlist(issuer,b,carrier,false);
            t.assertTrue(issuer.getInventory().countItem(diesel)==0 && Response.ready(
                    carrier.saveWithoutId(new CompoundTag()).getCompound("ForgeData").getCompound(Response.KEY),"Supply"),
                    "Former administrator withdrew cargo or cargo missing on save");
            owner.moveTo(carrier.position());
            Response.enlist(owner,b,carrier,false);
            Response.enlist(owner,b,carrier,false);
            t.assertTrue(owner.getInventory().countItem(diesel)==1 && !carrier.getPersistentData().contains(Response.KEY)
                    && stock.countItem(diesel)==1 && log.getLong("FuelMB")==0,"Cargo lost or returned twice");
            com.mojang.logging.LogUtils.getLogger().info("BAND120_SHARED_OK lanes=2 withdrawal=1 revoked=0 returned=1");
        } finally {
            for (var h:List.of(one,two)) { h.discard(); data.removeHand(b,h.getUUID()); }
            data.removeEmptyBand(b);
            if (l.getBlockEntity(depot) instanceof net.minecraft.world.Container box) box.clearContent();
            for (var p:List.of(at,at.east(),at.west(),at.north(),at.south(),depot)) l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        }
        t.succeed();
    }
}
