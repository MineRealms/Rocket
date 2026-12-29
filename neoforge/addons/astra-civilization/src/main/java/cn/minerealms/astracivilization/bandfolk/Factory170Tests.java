package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Factory170Tests {
    @GameTest(template="job_yard",batch="neo_factory170_paths")
    public static void sharedReservationsAndIndependentRecovery(GameTestHelper t) {
        int[] stock={3};
        var quote=new FactoryOutlook.Quote(1,600,2,0,0,0);
        var first=new FactoryScenario(quote,1,900,100,stock,new int[]{1});
        var other=new FactoryScenario(quote,1,900,100,stock,new int[]{1});
        var separate=new FactoryScenario(quote,2,900,100,stock,new int[]{2});
        separate.include(other);
        first.include(other);
        t.assertTrue(first.gap()==300 && first.missing(stock)==1 && separate.gap()==0 && separate.missing(stock)==0
                && separate.penalty(stock,2)<first.penalty(stock,2) && separate.penalty(stock,1)>separate.penalty(stock,2),
                "Double-counted power, stock or batch budget");
        var wet=new FactoryScenario(new FactoryOutlook.Quote(10,4000,10,1000,0,0),1,4000,100,new int[]{1},new int[]{0});
        wet.singleReagent(100,0,0,1000);
        t.assertTrue(wet.missing(new int[]{1})==0 && wet.describe(new int[]{1},10).contains("注液 1000 mB"),
                "One bucket was charged once per cycle");
        var j=new CompoundTag();
        FactoryScenario.inspect(j,1,"开关","停机",5);
        FactoryScenario.inspect(j,1,"电源","缺电",5);
        var saved=j.copy();
        FactoryScenario.inspect(saved,2,"电源","",10);
        FactoryScenario.inspect(saved,1,"开关","",15);
        var evidence=FactoryScenario.report(saved);
        t.assertTrue(evidence.contains("10 刻后复查通过") && evidence.contains("缺电 → 待复查"),evidence);
        for (int i=0;i<80;i++) FactoryScenario.inspect(saved,i,"开关","停机",20);
        t.assertTrue(saved.getList("PlantChecks",10).size()==12,"Evidence unbounded");
        t.succeed();
    }

    @GameTest(template="job_yard",batch="neo_factory170_bath",timeoutTicks=2400)
    public static void twoBathsReuseActualWaterAfterOutage(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.run(t);
    }

    private static final class Machines {
        static void run(GameTestHelper t) {
            var s=new Factory160Tests.Site(t,294);
            var level=s.l;
            var stock=s.box;
            var team=s.team;
            var a=s.pad.east(2);
            var b=a.south();
            var def=com.gregtechceu.gtceu.data.machine.GTMachines.CHEMICAL_BATH[1];
            level.setBlockAndUpdate(a,def.defaultBlockState());
            level.setBlockAndUpdate(b,def.defaultBlockState());
            var one=(com.gregtechceu.gtceu.api.machine.SimpleTieredMachine)
                    com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,a);
            var two=(com.gregtechceu.gtceu.api.machine.SimpleTieredMachine)
                    com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,b);
            one.energyContainer.setEnergyStored(0);
            two.energyContainer.setEnergyStored(0);
            CrewOrders.bind(team.workOrder,"机器",level,a,Direction.UP);
            CrewOrders.bind(team.workOrder,"机器2",level,b,Direction.UP);
            team.workOrder.getCompound("机器").putUUID("Issuer",team.commander);
            team.workOrder.getCompound("机器2").putUUID("Issuer",team.commander);
            stock.setItem(0,new ItemStack(Items.SUGAR_CANE,2));
            stock.setItem(1,new ItemStack(Items.WATER_BUCKET));
            CrewOrders.submit(level,team,team.commander,new ItemStack(Items.PAPER),2,0,2);
            boolean[] seen={false,false,false};
            t.onEachTick(()->{
                var j=s.job();
                if (!seen[0] && FactoryScenario.report(j).contains("储能")) {
                    t.assertTrue(stock.countItem(Items.SUGAR_CANE)==2 && stock.countItem(Items.WATER_BUCKET)==1,
                            "Unpowered quote consumed stock");
                    one.energyContainer.setEnergyStored(one.energyContainer.getEnergyCapacity());
                    two.energyContainer.setEnergyStored(two.energyContainer.getEnergyCapacity());
                    seen[0]=true;
                }
                if (j.getString("Alternatives").contains("备选")) seen[1]=true;
                if (!seen[2] && j.hasUUID("Ticket")) {
                    s.reload();
                    seen[2]=true;
                }
            });
            t.succeedWhen(()->{
                var j=s.job();
                int mb=one.importFluids.getFluidInTank(0).getAmount()+two.importFluids.getFluidInTank(0).getAmount();
                t.assertTrue(seen[0] && seen[1] && seen[2] && !j.getBoolean("Active") && j.getInt("Cycles")==2
                        && FactoryScenario.report(j).contains("复查通过") && stock.countItem(Items.SUGAR_CANE)==0
                        && stock.countItem(Items.WATER_BUCKET)==0 && stock.countItem(Items.BUCKET)==1
                        && s.sink.countItem(Items.PAPER)==2 && mb==800,"Bath "+java.util.Arrays.toString(seen)+" "+mb+" "+j);
                var history=j.getList("SignedProcesses",10);
                var first=history.getCompound(0);
                var second=history.getCompound(1);
                t.assertTrue(history.size()==2 && first.getInt("Actual")==1 && second.getInt("Actual")==1
                        && first.getInt("Stored")==1 && second.getInt("Stored")==1
                        && first.getInt("Inject")==1000 && second.getInt("Inject")==0
                        && first.getInt("UsedMB")==100 && second.getInt("UsedMB")==100
                        && first.getInt("AfterMB")==900 && second.getInt("AfterMB")==800
                        && first.getCompound("Debit").equals(second.getCompound("Debit")),
                        "Tank refill, actual consumption or delivery was miscounted "+history);
                var player=new net.neoforged.neoforge.common.util.FakePlayer(level,
                        new com.mojang.authlib.GameProfile(team.commander,"BathCaptain"));
                player.moveTo(s.lead.getX(),s.lead.getY(),s.lead.getZ(),0,0);
                String[] command={"教学","签收"};
                var station=team.workOrder.getCompound(first.getString("Key"));
                station.putUUID("Issuer",java.util.UUID.randomUUID());
                t.assertTrue(!FieldTeaching.command(player,team,command).startsWith("已学会")
                        && !s.lead.getPersistentData().contains(SignedProcess.SKILL),"Revoked registration taught a lesson");
                station.putUUID("Issuer",team.commander);
                String lesson=FieldTeaching.command(player,team,command);
                t.assertTrue(lesson.startsWith("已学会") && lesson.contains("实耗 100 mB")
                        && !FieldTeaching.command(player,team,command).startsWith("已学会"),"Signed receipt reused "+lesson);
                var key=first.getString("Key");
                var source=key.equals("机器")?one:two;
                var other=source==one?two:one;
                var destination=source==one?"机器2":"机器";
                var recipe=FactoryGT.production(level,source,new ItemStack(Items.PAPER),null).stream()
                        .filter(r->r.id().equals(first.getString("Recipe"))).findFirst().orElseThrow();
                var next=j.copy();
                next.putUUID("Id",java.util.UUID.randomUUID());
                next.putBoolean("Active",true);
                next.remove("SignedProcesses");
                var work=new FactoryLine(level,s.lead,team,next);
                var empty=new net.minecraft.nbt.ListTag();
                double exact=SignedProcess.cost(work,key,source,recipe,empty,net.neoforged.neoforge.fluids.FluidStack.EMPTY);
                double transfer=SignedProcess.cost(work,destination,other,recipe,empty,net.neoforged.neoforge.fluids.FluidStack.EMPTY);
                t.assertTrue(exact<transfer && transfer<0,"Missing weaker transfer "+exact+" "+transfer);
                team.workOrder.getCompound(destination).putUUID("Issuer",java.util.UUID.randomUUID());
                t.assertTrue(SignedProcess.cost(work,destination,other,recipe,empty,net.neoforged.neoforge.fluids.FluidStack.EMPTY)==0,
                        "Transferred to a revoked machine");
                com.mojang.logging.LogUtils.getLogger().info("BAND170_BATH_OK version=neo paper=2 waterLeft={} emptyBucket=1 signed=2",mb);
                s.done();
            });
        }
    }
}
