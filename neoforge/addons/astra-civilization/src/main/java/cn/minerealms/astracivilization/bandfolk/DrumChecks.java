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
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.*;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.minecraft.core.registries.BuiltInRegistries;

final class DrumChecks {
    static void powerEvidence(GameTestHelper t) {
        var job=new net.minecraft.nbt.CompoundTag();
        var pos=t.absolutePos(new BlockPos(1,1,1));
        job.putString("TraceReason","old");
        job.putString("Reason","old");
        job.putLong("TraceAt",pos.asLong());
        job.putLong("TraceNeed",7);
        PowerInquiry.recheck(job,pos.east(),2048);
        PowerInquiry.recheck(job,pos,4);
        t.assertTrue(job.getString("Reason").equals("old"),"Unrelated reading cleared outage");
        var other=job.copy();
        other.putString("Reason","later");
        PowerInquiry.recheck(other,pos,20);
        PowerInquiry.recheck(job,pos,20);
        t.assertTrue(other.getString("Reason").equals("later") && !job.contains("TraceAt")
                && job.getString("Reason").contains("20 EU"),"Stale or overwritten power diagnosis");
    }

    private static Fluid diesel() { return BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:diesel")); }
    private static FakePlayer owner(ServerLevel l,BandData.Band b) {
        return new FakePlayer(l,new GameProfile(b.commander,"FuelKeeper"));
    }
    private static void base(ServerLevel l,BandData.Band b,BlockPos pos) {
        l.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        var office=b.workOrder.getCompound("Office");
        var bases=office.getCompound("Bases");
        String dim=l.dimension().location().toString();
        var base=bases.getCompound(dim);
        CrewOrders.bind(base,"仓库",l,pos,Direction.UP);
        base.getCompound("仓库").putUUID("Issuer",b.commander);
        bases.put(dim,base);
        office.put("Bases",bases);
        b.workOrder.put("Office",office);
    }
    private static String bind(ServerLevel l,BandData.Band b,String name,BlockPos pos,String value) {
        var user=owner(l,b);
        user.moveTo(Vec3.atCenterOf(pos).add(0,2,0));
        return PlanetSupply.register(user,b,new String[]{"基地",name,value},
                new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
    }
    private static IFluidHandler drum(GameTestHelper t,BandData.Band b,String name,BlockPos pos,Fluid type,int qty) {
        var l=t.getLevel();
        l.setBlockAndUpdate(pos,GTMachines.BRONZE_DRUM.defaultBlockState());
        var tank=FluidUtil.getFluidHandler(l,pos,Direction.UP).orElseThrow(IllegalStateException::new);
        t.assertTrue(tank.fill(new FluidStack(type,qty),IFluidHandler.FluidAction.EXECUTE)==qty,"Cannot stock "+name);
        var result=bind(l,b,name,pos,"1000");
        t.assertTrue(result.contains("基地已登记"),result);
        return tank;
    }

    record Reservoirs(IFluidHandler first,IFluidHandler second) {
        void moveSurplus(GameTestHelper t) {
            t.assertTrue(FluidUtil.tryFluidTransfer(second,first,new FluidStack(diesel(),1000),true).getAmount()==1000,
                    "Could not move reserve between pickup and filling");
        }
        boolean kept() {
            return first.getFluidInTank(0).getAmount()==1000 && second.getFluidInTank(0).getAmount()==1000;
        }
    }
    static Reservoirs install(GameTestHelper t,BandData.Band b,BlockPos at) {
        base(t.getLevel(),b,at.west(4).north());
        return new Reservoirs(drum(t,b,"储液桶",at.east(2).south(),diesel(),2000),
                drum(t,b,"储液桶2",at.east(2).north(),diesel(),1000));
    }

    static void revoke(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(233);
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        try {
            var tanks=install(t,b,at);
            var plan=EmergencyDrum.inspect(l,b,"储液桶",s->true);
            t.assertTrue(plan.usable() && !EmergencyDrum.inspect(l,b,"储液桶2",s->true).usable()
                    && !EmergencyDrum.inspect(l,b,"储液桶",s->s.is(Items.WATER_BUCKET)).usable(),"Wrong product or reserve "+plan);
            var restored=BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(b.commander);
            t.assertTrue(EmergencyDrum.inspect(l,restored,"储液桶",s->true).remaining()==0
                    && !EmergencyDrum.inspect(l,restored,"储液桶2",s->true).usable(),"Reserve lost on reload");
            var kit=new CompoundTag();
            kit.put("Supply",new ItemStack(Items.BUCKET).save(NeoCivilCompat.REGISTRIES));
            String off=bind(l,b,"储液桶",plan.pos(),"关");
            t.assertTrue(off.contains("已停用") && !EmergencyDrum.draw(l,b,"储液桶",plan,kit,s->true)
                    && NeoCivilCompat.item(kit.getCompound("Supply")).is(Items.BUCKET)
                    && tanks.first.getFluidInTank(0).getAmount()==2000,"Revoked draw lost authorization or bucket "+off);
        } finally {
            data.removeEmptyBand(b);
            for (var p:List.of(at.west(4).north(),at.east(2).south(),at.east(2).north()))
                l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        }
        t.succeed();
    }

    private static CompoundTag equip(GameTestHelper t,BandData.Band b,PathfinderMob actor,Item item) {
        var user=owner(t.getLevel(),b);
        user.moveTo(actor.position());
        user.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item));
        var result=Response.enlist(user,b,actor,true);
        t.assertTrue(user.getMainHandItem().isEmpty(),result);
        return actor.getPersistentData().getCompound(Response.KEY);
    }

    static void oxygen(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(253);
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        var aid=CrewOrderTests.hand(l,b,at,BandData.Profession.WARDEN);
        try {
            var kit=equip(t,b,aid,Items.BUCKET);
            base(l,b,at.west(3));
            var fuel=drum(t,b,"储液桶",at.east(),diesel(),2000);
            var water=drum(t,b,"储液桶2",at.west(),Fluids.WATER,2000);
            l.setBlockAndUpdate(at.north(),GTMachines.COMBUSTION[1].defaultBlockState());
            ((SimpleGeneratorMachine)MetaMachine.getMachine(l,at.north())).setFrontFacing(Direction.NORTH);
            l.setBlockAndUpdate(at.north(2),GTMachines.WIREMILL[1].defaultBlockState());
            ((SimpleTieredMachine)MetaMachine.getMachine(l,at.north(2))).setFrontFacing(Direction.EAST);
            var device=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:habitat_regulator"));
            l.setBlockAndUpdate(at.south(),device.defaultBlockState());
            var controller=l.getBlockEntity(at.south());
            var tag=controller.saveWithoutMetadata(NeoCivilCompat.REGISTRIES);
            tag.putUUID("Owner",b.commander);
            tag.putBoolean("Electrolysis",true);
            tag.putInt("Energy",1_000_000);
            controller.loadWithComponents(tag, NeoCivilCompat.REGISTRIES);
            var book=b.workOrder;
            CrewOrders.bind(book,"值守站",l,at.south(),Direction.UP);
            CrewOrders.bind(book,"机器",l,at.north(2),Direction.UP);
            CrewOrders.bind(book,"发电机",l,at.north(),Direction.UP);
            for (var name:List.of("值守站","机器","发电机")) book.getCompound(name).putUUID("Issuer",b.commander);
            var job=new CompoundTag();
            job.putUUID("Id",UUID.randomUUID());
            job.putUUID("Issuer",b.commander);
            job.putBoolean("Active",true);
            job.putString("Inspecting","机器");
            job.putInt("Need",1);
            book.put("Job",job);
            var log=new CompoundTag();
            var status=new StringJoiner(" ");
            Runnable tick=()->new Watch(l,b,log,new ArrayList<>(List.of(aid)),status).run();
            tick.run();
            t.assertTrue(NeoCivilCompat.item(kit.getCompound("Supply")).is(Items.WATER_BUCKET)
                    && fuel.getFluidInTank(0).getAmount()==2000,"Water did not take precedence "+status+" "+kit);
            tick.run();
            t.assertTrue(log.getInt("Fluid")==1000 && water.getFluidInTank(0).getAmount()==1000
                    && NeoCivilCompat.item(kit.getCompound("Supply")).is(Items.BUCKET),"Water not delivered "+status+" "+kit);
            tick.run();
            t.assertTrue(log.getLong("DrumMB")==2000 && fuel.getFluidInTank(0).getAmount()==1000
                    && NeoCivilCompat.item(kit.getCompound("Supply")).is(diesel().getBucket()),"Bucket not reused "+status+" "+job);
            com.mojang.logging.LogUtils.getLogger().info("BAND130_WATER_OK first=1000 then=diesel buckets=1");
        } finally {
            aid.discard();
            data.removeHand(b,aid.getUUID());
            data.removeEmptyBand(b);
            for (var p:List.of(at.west(3),at.south(),at.east(),at.west(),at.north(),at.north(2)))
                l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        }
        t.succeed();
    }

    static void relay(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(234);
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        var sender=CrewOrderTests.hand(l,b,at,BandData.Profession.WARDEN);
        var receiver=(PathfinderMob)BuiltInRegistries.ENTITY_TYPE.get(
                ResourceLocation.parse("immersiveastra:lunar_villager")).create(l);
        receiver.moveTo(at.east(),0,0);
        receiver.restrictTo(at.east(),5);
        l.addFreshEntity(receiver);
        try {
            var source=equip(t,b,sender,diesel().getBucket());
            var dest=equip(t,b,receiver,Items.BUCKET);
            var move=new ReliefRoute.Move(sender,receiver,0);
            t.assertTrue(ReliefRoute.pass(l,b,move,"Supply","补充燃料",at.south(),s->s.is(diesel().getBucket()))
                    && !ReliefRoute.pass(l,b,move,"Supply","补充燃料",at.south(),s->true)
                    && NeoCivilCompat.item(source.getCompound("Supply")).is(Items.BUCKET)
                    && NeoCivilCompat.item(dest.getCompound("Supply")).is(diesel().getBucket()),"Handoff failed "+source+" "+dest);
        } finally {
            sender.discard();
            receiver.discard();
            data.removeHand(b,sender.getUUID());
            data.removeEmptyBand(b);
        }
        t.succeed();
    }
}
