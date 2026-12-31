package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.core.registries.BuiltInRegistries;

final class PowerChecks {
    private static void enlist(GameTestHelper t,ServerLevel level,BandData.Band team,PathfinderMob actor,ItemStack gift) {
        var owner=new FakePlayer(level,new GameProfile(team.commander,"Reserve"));
        owner.moveTo(actor.position());
        owner.setItemInHand(InteractionHand.MAIN_HAND,gift);
        var result=Response.enlist(owner,team,actor,true);
        t.assertTrue(owner.getMainHandItem().isEmpty() && actor.getPersistentData().contains(Response.KEY),result);
    }

    private static CompoundTag order(ServerLevel l,BandData.Band team,BlockPos mill) {
        l.setBlockAndUpdate(mill,GTMachines.WIREMILL[1].defaultBlockState());
        var consumer=(SimpleTieredMachine)MetaMachine.getMachine(l,mill);
        consumer.setFrontFacing(Direction.EAST);
        consumer.energyContainer.setEnergyStored(0);
        var source=mill.south();
        l.setBlockAndUpdate(source,GTMachines.COMBUSTION[1].defaultBlockState());
        ((SimpleGeneratorMachine)MetaMachine.getMachine(l,source)).setFrontFacing(Direction.NORTH);
        var book=team.workOrder;
        CrewOrders.bind(book,"机器",l,mill,Direction.UP);
        CrewOrders.bind(book,"发电机",l,source,Direction.UP);
        for (var name:List.of("机器","发电机")) book.getCompound(name).putUUID("Issuer",team.commander);
        var job=new CompoundTag();
        job.putUUID("Id",UUID.randomUUID());
        job.putUUID("Issuer",team.commander);
        job.putBoolean("Active",true);
        job.putString("Inspecting","机器");
        job.putString("Stage","巡检");
        job.putInt("Need",1);
        book.put("Job",job);
        return job;
    }

    static void recheck(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(266);
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        for (var p:BlockPos.betweenClosed(at.offset(-2,-1,-2),at.offset(2,-1,2)))
            l.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        var kitUser=(PathfinderMob)BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.parse("immersiveastra:lunar_villager")).create(l);
        kitUser.moveTo(at.east(),0,0);
        kitUser.restrictTo(at.east(),3);
        l.addFreshEntity(kitUser);
        var job=order(l,b,at);
        var mill=(SimpleTieredMachine)MetaMachine.getMachine(l,at);
        var stats=new CompoundTag();
        b.workOrder.put("ResponseLog",stats);
        var status=new StringJoiner(" ");
        Runnable decision=()->{
            job.putBoolean("Active",true);
            new Watch(l,b,stats,new ArrayList<>(List.of(kitUser)),status).run();
            // Keep the ordinary server scheduler from inserting another decision
            // into the measured interval. The real machine continues ticking.
            job.putBoolean("Active",false);
        };
        enlist(t,l,b,kitUser,ItemStack.EMPTY);
        decision.run();
        t.assertTrue(job.getBoolean("Blackout") && job.contains("PowerProof"),"Initial observation missing "+job);
        var diesel=BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:diesel")).getBucket();
        enlist(t,l,b,kitUser,new ItemStack(diesel));
        var kit=kitUser.getPersistentData().getCompound(Response.KEY);
        t.runAfterDelay(5,()->{
            // External equipment adds power. No input or output lines are moved.
            mill.energyContainer.setEnergyStored(256);
            job.remove("FuelProbe");
            decision.run();
            t.assertTrue(job.getCompound("PowerProof").getBoolean("WatchGrid") && stats.getLong("FuelMB")==0
                    && NeoCivilCompat.item(kit.getCompound("Supply")).is(diesel),"Premature fuel dispatch "+job);
        });
        t.runAfterDelay(10,()->{
            try {
                kitUser.moveTo(at.east(),0,0);
                decision.run();
                t.assertTrue(stats.getLong("FuelMB")==1000 && NeoCivilCompat.item(kit.getCompound("Supply")).is(Items.BUCKET)
                        && job.getCompound("PowerProof").getInt("Changes")==1 && FactoryReview.report(b.workOrder).contains("回电低于预期"),
                        "Grid stopped improving, volunteer did not replan "+status+" "+job);
                com.mojang.logging.LogUtils.getLogger().info("BAND140_METER_OK lunar=true rise=256 initial=0 after=1000");
            } finally {
                kitUser.discard();
                data.removeEmptyBand(b);
                l.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
                l.setBlockAndUpdate(at.south(),Blocks.AIR.defaultBlockState());
            }
            t.succeed();
        });
    }

    static void interruptions(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(268);
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        var job=order(l,b,at);
        var battery=ResponseChecks.cell();
        var machine=(SimpleTieredMachine)MetaMachine.getMachine(l,at);
        long now=l.getGameTime();
        PowerProof.observe(l,job,at,GridPlan.stored(l,at),now);
        long preview=GridPower.preview(l,at,Direction.UP,battery);
        t.assertTrue(preview==32 && GridPower.available(battery)==40000 && GridPlan.stored(l,at)==0
                && PowerProof.ticks(job,1024,preview,40000)==32 && PowerProof.ticks(job,1024,preview,1023)<0,
                "Invalid packet estimate or simulation spent charge "+preview);
        long n=GridPower.deliver(l,at,Direction.UP,battery);
        t.assertTrue(n==preview && GridPower.available(battery)+n==40000,"Real packet did not match forecast");
        PowerProof.charged(job,l,at,n);
        machine.energyContainer.setEnergyStored(0);
        var resumed=BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(b.commander).workOrder.getCompound("Job");
        PowerProof.observe(l,resumed,at,GridPlan.stored(l,at),now+200);
        t.assertTrue(!PowerProof.pauseCell(resumed,now+200) && !PowerProof.waitForGrid(resumed)
                && !resumed.getCompound("PowerProof").contains("Correction"),"Offline interval treated as measured load");
        // A valid loaded interval with the same readings must stop the drain.
        PowerProof.observe(l,job,at,GridPlan.stored(l,at),now+5);
        t.assertTrue(PowerProof.pauseCell(job,now+5) && !PowerProof.pauseCell(job,now+46),"No retry boundary");
        PowerProof.observe(l,job,at,GridPlan.stored(l,at),now+5);
        t.assertTrue(job.getCompound("PowerProof").getInt("Changes")==1,"Same reading counted twice");
        for (int dt=10;dt<=45;dt+=5) PowerProof.observe(l,job,at,GridPlan.stored(l,at),now+dt);
        // A real LV input accepts only its rated amperage per server tick.
        // Wait for the same port to reset, without replacing the machine.
        t.runAfterDelay(45,()->{
            try {
                long retry=GridPower.deliver(l,at,Direction.UP,battery);
                t.assertTrue(retry==preview && GridPower.available(battery)+n+retry==40000,
                        "Retry packet was not accepted or debit was repeated");
                PowerProof.charged(job,l,at,retry);
                machine.energyContainer.setEnergyStored(0);
                PowerProof.observe(l,job,at,GridPlan.stored(l,at),now+50);
                t.assertTrue(PowerProof.pauseCell(job,now+95) && !PowerProof.pauseCell(job,now+130),
                        "Repeated losses did not extend backoff");
                machine.energyContainer.setEnergyStored(240);
                PowerProof.observe(l,job,at,GridPlan.stored(l,at),now+55);
                t.assertTrue(!PowerProof.pauseCell(job,now+55) && PowerProof.waitForGrid(job),
                        "Measured recovery did not reset backoff");
            } finally {
                data.removeEmptyBand(b);
                l.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
                l.setBlockAndUpdate(at.south(),Blocks.AIR.defaultBlockState());
            }
            t.succeed();
        });
    }

    static void lastCharge(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(274);
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        var carrier=CrewOrderTests.hand(l,b,at.east().south(),BandData.Profession.WARDEN);
        try {
            var job=order(l,b,at);
            var battery=ResponseChecks.cell();
            var cap=battery.getCapability(com.gregtechceu.gtceu.api.capability.GTCapability.CAPABILITY_ELECTRIC_ITEM);
            if (cap == null) throw new IllegalStateException("Battery has no electric capability");
            long use=40000-1024;
            t.assertTrue(cap.discharge(use,cap.getTier(),true,true,false)==use,"Unable to prepare short reserve");
            enlist(t,l,b,carrier,battery);
            var diesel=BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:diesel")).getBucket();
            enlist(t,l,b,carrier,new ItemStack(diesel));
            var stats=new CompoundTag();
            new Watch(l,b,stats,new ArrayList<>(List.of(carrier)),new StringJoiner(" ")).run();
            var kit=carrier.getPersistentData().getCompound(Response.KEY);
            t.assertTrue(GridPower.available(NeoCivilCompat.item(kit.getCompound("Cell")))==1024
                    && NeoCivilCompat.item(kit.getCompound("Supply")).is(Items.BUCKET)
                    && stats.getLong("FuelMB")==1000 && stats.getLong("EU")==0
                    && PowerProof.report(job).contains("余电偏少"),"Last charge was spent first "+stats+" "+job);
            com.mojang.logging.LogUtils.getLogger().info("BAND140_RESERVE_OK short=1024 saved=1024 fuel=1000");
        } finally {
            carrier.discard();
            data.removeHand(b,carrier.getUUID());
            data.removeEmptyBand(b);
            l.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(at.south(),Blocks.AIR.defaultBlockState());
        }
        t.succeed();
    }

    static void coverage(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(270);
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        var mobile=CrewOrderTests.hand(l,b,at,BandData.Profession.TRADER);
        var local=CrewOrderTests.hand(l,b,at.east(),BandData.Profession.WARDEN);
        var spare=CrewOrderTests.hand(l,b,at.south(),BandData.Profession.TRADER);
        var pool=new ArrayList<PathfinderMob>(List.of(mobile,local,spare));
        try {
            for (var actor:pool) enlist(t,l,b,actor,ResponseChecks.cell());
            local.restrictTo(at.east(),4);
            spare.restrictTo(at.east(),4);
            var job=order(l,b,at.north());
            var brain=new CrewBrain(job,l.getGameTime());
            brain.reserveCell(at.east(),s->GridPower.available(s)>0);
            brain.reserveCell(at.west(12),s->GridPower.available(s)>0);
            t.assertTrue(brain.reserved(mobile,pool) && !brain.reserved(local,pool) && !brain.reserved(spare,pool)
                    && !brain.saveSpare(pool),"Three cells counted as interchangeable despite work radius");
            pool.remove(local);
            t.assertTrue(brain.reserved(spare,pool) && brain.reserved(mobile,pool),"Interruption did not change assignment");
            pool.remove(mobile);
            t.assertTrue(brain.saveSpare(pool) && brain.reserved(spare,pool),"Last reserve released");
            t.assertTrue(CrewBrain.cover(new int[]{3,1,6},0)==3 && CrewBrain.cover(new int[]{3,1,6},1)==2,
                    "Overlapping duties need a reassignment");
        } finally {
            for (var actor:List.of(mobile,local,spare)) {
                actor.discard();
                data.removeHand(b,actor.getUUID());
            }
            data.removeEmptyBand(b);
            l.setBlockAndUpdate(at.north(),Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
        }
        t.succeed();
    }
}
