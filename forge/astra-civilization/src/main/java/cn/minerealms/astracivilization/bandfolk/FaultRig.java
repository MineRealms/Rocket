package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.common.block.FluidPipeBlock;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** The fixture, never the courier, operates the external supply and valve. */
final class FaultRig {
    private final GameTestHelper t;
    private final SimpleTieredMachine unit;
    private final FluidPipeBlockEntity valve;
    private final CompoundTag book;
    private ItemStack held=ItemStack.EMPTY;
    private int step;

    FaultRig(GameTestHelper t,ServerPlayer player,BandData.Band band,BlockPos at,SimpleTieredMachine unit) {
        this.t=t;
        this.unit=unit;
        var level=t.getLevel();
        book=band.workOrder;
        for (int i=2;i<=32;i++) {
            var pos=at.offset((i-1)%8-4,3,(i-1)/8-2);
            level.setBlockAndUpdate(pos,GTMachines.WIREMILL[1].defaultBlockState());
            CrewOrders.bind(book,"机器"+i,level,pos,Direction.UP);
        }
        book.getCompound("机器31").putUUID("Issuer",UUID.randomUUID());
        String page=CommissionGT.command(player,band,new String[]{"联检","全厂","8"});
        t.assertTrue(page.contains("机器32 ") && page.contains("机器31 未加载、未授权")
                && !page.contains("机器28 ") && page.contains("电源不足"),page);
        unit.energyContainer.setEnergyStored(0);
        var pipe=ForgeRegistries.BLOCKS.getValues().stream().filter(b->b instanceof FluidPipeBlock).findFirst().orElseThrow();
        for (int distance=1;distance<=2;distance++) {
            var pos=at.west().north(distance-1);
            level.setBlockAndUpdate(pos,pipe.defaultBlockState());
            var current=(FluidPipeBlockEntity)level.getBlockEntity(pos);
            current.setConnection(distance==1?Direction.EAST:Direction.SOUTH,true,false);
            if (distance==1) current.setConnection(Direction.NORTH,true,false);
        }
        valve=(FluidPipeBlockEntity)level.getBlockEntity(at.west().north());
        valve.setBlocked(Direction.SOUTH,true);
        String audit=CommissionGT.command(player,band,new String[]{"联检","机器"});
        t.assertTrue(audit.contains("流体管封闭 "+valve.getBlockPos().toShortString()) && audit.contains("电源不足"),audit);
    }

    boolean step(CompoundTag job,Container side) {
        var rows=job.getCompound("PlantChecks");
        var power=rows.getCompound("Power");
        var buffer=rows.getCompound("Buffer");
        var pipe=rows.getCompound("Pipe");
        if (step<3) t.assertTrue(valve.isBlocked(Direction.SOUTH),"Courier altered a sealed face");
        if (step==0 && power.contains("Open") && buffer.contains("Open") && pipe.contains("Open")) {
            unit.energyContainer.setEnergyStored(unit.energyContainer.getEnergyCapacity());
            step++;
        } else if (step==1 && power.contains("Cleared")) {
            t.assertTrue(buffer.contains("Open") && pipe.contains("Open"),"Power cleared unrelated evidence");
            side.clearContent();
            step++;
        } else if (step==2 && buffer.contains("Cleared")) {
            t.assertTrue(pipe.contains("Open"),"Buffer cleared the valve");
            valve.setBlocked(Direction.SOUTH,false);
            step++;
        }
        var lot=job.getCompound("Industrial").getCompound("Lot");
        if (step==3 && !lot.hasUUID("Ticket") && lot.getList("Rows",10).getCompound(0).getBoolean("Loaded")) {
            valve.setBlocked(Direction.SOUTH,true);
            step++;
        } else if (step==4 && pipe.contains("Open")) {
            t.assertTrue(!lot.hasUUID("Ticket") && valve.isBlocked(Direction.SOUTH),"Committed through a reclosed valve");
            valve.setBlocked(Direction.SOUTH,false);
            book.putBoolean("AirFirst",true);
            step++;
        }
        if (step==5) {
            // Inject the watch output only. The real incident and oxygen readings have their own ResponseChecks.
            var level=t.getLevel();
            var hand=(HandEntity)level.getEntity(book.getUUID("First"));
            var actual=hand.jobs.freight.getItem(1);
            if (held.isEmpty()) held=actual.copy();
            t.assertTrue(!lot.hasUUID("Ticket") && CrewOrder.same(held,actual) && held.getCount()==actual.getCount(),
                    "Unauthorized submission or lost freight during oxygen alarm");
            StationWatch.hold(book,level,unit.getPos(),level.getGameTime());
            if (job.getCompound("A").getString("LastAlert").contains("供氧告急")) step++;
        }
        return step>=3;
    }

    void verify(CompoundTag job) {
        var rows=job.getCompound("PlantChecks");
        for (var key:List.of("Power","Buffer","Pipe")) {
            var fault=rows.getCompound(key);
            t.assertTrue(!fault.contains("Open") && fault.getLong("Wait")>0 && fault.contains("Cleared"),key+" unresolved "+rows);
        }
        t.assertTrue(step==6 && StationWatch.pause(book,t.getLevel(),t.getLevel().getGameTime()).isEmpty()
                && rows.getCompound("Buffer").getInt("Incidents")==1
                && rows.getCompound("Pipe").getInt("Incidents")==2 && job.getCompound("Trial").getBoolean("Verified"),
                "Repeated or premature receipt "+job);
        com.mojang.logging.LogUtils.getLogger().info("PLANT_RECOVERY_OK machines=32 page=8 dose=1 noDuplicate=1 airHold=1 evidence={}",rows);
    }

    private static CompoundTag task(CrewOrder w,String key,String id) {
        var lot=new CompoundTag();
        lot.putLong("At",w.book.getCompound(key).getLong("At"));
        lot.putString("Key",key);
        lot.putString("Recipe",id);
        MethodTrial.start(w,lot);
        return lot;
    }

    static void teachers(GameTestHelper t) {
        var level=t.getLevel();
        var data=BandData.get(level);
        var first=UUID.randomUUID();
        var second=UUID.randomUUID();
        var band=new BandData.Band(first);
        band.playerMembers.add(second);
        band.administrators.add(second);
        data.add(band);
        var base=t.absolutePos(new BlockPos(2,0,2)).atY(225);
        for (var p:BlockPos.betweenClosed(base.offset(-3,-1,-3),base.offset(3,-1,3)))
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        var hand=CrewOrderTests.hand(level,band,base.south(),BandData.Profession.FARMHAND);
        for (int i=1;i<=3;i++) {
            var at=base.east(i-1);
            level.setBlockAndUpdate(at,GTMachines.WIREMILL[i==3?2:1].defaultBlockState());
            var machine=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
            machine.energyContainer.setEnergyStored(1024);
            machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.of(1).getItems()[0].copy());
            CrewOrders.bind(band.workOrder,FactoryFleet.site("机器",i),level,at,Direction.UP);
        }
        var w=new CrewOrder(level,hand,band);
        var copper=LineDesignGT.product("铜线",ItemStack.EMPTY);
        var gold=LineDesignGT.product("金线",ItemStack.EMPTY);
        var id=FactoryGT.line(level,base,Direction.UP,copper).batch().id();
        var other=FactoryGT.line(level,base,Direction.UP,gold).batch().id();
        var skills=new CompoundTag();
        skills.putUUID("Team",first);
        var methods=new CompoundTag();
        skills.put("Methods",methods);
        hand.getPersistentData().put(FieldTeaching.SKILLS,skills);
        methods.putUUID(id,first);
        MethodTrial.teach(level,band,skills,id,base,copper);
        var port=IndustryPort.open(w,"机器2");
        double original=MethodTrial.preference(w,port,other);
        t.assertTrue(original<0,"Could not transfer a taught procedure to a new material and site");
        for (var cause:List.of(TeachingEvidence.Cause.POWER,TeachingEvidence.Cause.ACCESS,
                TeachingEvidence.Cause.PATH,TeachingEvidence.Cause.STOCK,TeachingEvidence.Cause.CHANCE)) {
            var request=task(w,"机器2",other);
            MethodTrial.result(w,request,cause);
            MethodTrial.result(w,request,TeachingEvidence.Cause.METHOD);
            t.assertTrue(MethodTrial.preference(w,port,other)==original,"External failure blamed on teacher "+cause);
        }
        for (int i=0;i<3;i++) TeachingEvidence.note(w,first,TeachingEvidence.ROUTE,TeachingEvidence.Cause.PASS,20,"已签收");
        MethodTrial.result(w,task(w,"机器2",other),TeachingEvidence.Cause.METHOD);
        t.assertTrue(MethodTrial.preference(w,port,other)==0 && TeachingEvidence.cost(w,first,TeachingEvidence.ROUTE)<0
                && TeachingEvidence.cost(w,first,TeachingEvidence.MACHINE)>0,"Contaminated domains or missed counterexample");
        methods.putUUID(id,second);
        MethodTrial.teach(level,band,skills,id,base,copper);
        var clean=task(w,"机器2",other);
        t.assertTrue(second.equals(clean.getUUID("Instructor")),"Ignored alternative teacher");
        MethodTrial.result(w,clean,true);
        MethodTrial.result(w,task(w,"机器2",other),true);
        t.assertTrue(MethodTrial.preference(w,port,other)<original,"Repeated verified success did not improve ranking");
        t.assertTrue(MethodTrial.preference(w,IndustryPort.open(w,"机器3"),other)==0,"New voltage inherited procedure");
        var face=band.workOrder.getCompound("机器2");
        face.putInt("Face",Direction.DOWN.get3DDataValue());
        t.assertTrue(MethodTrial.preference(w,port,other)==0,"Reversed inlet reused lesson");
        face.putInt("Face",Direction.UP.get3DDataValue());
        t.assertTrue(MethodTrial.preference(w,port,other)<0,"Corrected inlet not reconsidered");
        var model=(SimpleTieredMachine)MetaMachine.getMachine(level,base);
        var rotated=(SimpleTieredMachine)MetaMachine.getMachine(level,base.east());
        var front=model.getFrontFacing();
        var out=model.getOutputFacingItems();
        var drain=model.getOutputFacingFluids();
        rotated.setFrontFacing(front.getClockWise());
        rotated.setOutputFacingItems(out.getAxis().isVertical()?out:out.getClockWise());
        if (drain!=null) rotated.setOutputFacingFluids(drain.getAxis().isVertical()?drain:drain.getClockWise());
        double turned=MethodTrial.preference(w,port,other);
        t.assertTrue(turned<0,"Turning the whole line discarded the lesson");
        rotated.setOutputFacingItems(rotated.getFrontFacing().getClockWise());
        t.assertTrue(MethodTrial.preference(w,port,other)==0,"Output alone rotated, lesson still trusted");
        rotated.setFrontFacing(front);
        rotated.setOutputFacingItems(out);
        if (drain!=null) rotated.setOutputFacingFluids(drain);
        band.administrators.remove(second);
        band.playerMembers.remove(second);
        t.assertTrue(MethodTrial.preference(w,port,other)==0 && MethodTrial.preference(w,port,id)<0,"Revoked authority or wrong scope");
        String report=TeachingEvidence.report(hand,band);
        t.assertTrue(report.contains("调机") && report.contains("搬运") && report.contains("外因 5"),report);
        com.mojang.logging.LogUtils.getLogger().info("PLANT_TEACHERS_OK profiles=2 external=5 wire=gold counterexample=1 voltage=checked revoked=1");
        hand.discard();
        data.removeHand(band,hand.getUUID());
        data.removeEmptyBand(band);
        t.succeed();
    }
}
