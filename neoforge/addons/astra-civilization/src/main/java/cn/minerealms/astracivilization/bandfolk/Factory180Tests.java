package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Factory180Tests {
    @GameTest(template="job_yard",batch="neo_factory248_decisions")
    public static void compareRepairsAndRecheckMixedReceipts(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Factory210Checks.decisions(t);
    }

    @GameTest(template="job_yard",batch="neo_factory180_delay")
    public static void delayNeedsSameOrderAndReceipt(GameTestHelper t) {
        var job=new CompoundTag();
        job.putUUID("Id",UUID.randomUUID());
        var lot=new CompoundTag();
        lot.putLong("At",41);
        lot.putLong("EU",8);
        lot.putString("Recipe","test");
        var ticket=UUID.randomUUID();
        var trace=new CompoundTag();
        trace.putUUID("Order",job.getUUID("Id"));
        job.put("FactoryTrace",trace);
        FactoryTrace.resumed(job,lot,1);
        FactoryTrace.armed(job,lot,ticket);
        FactoryTrace.running(job,lot,ticket,10,0,false,false,12,"");
        FactoryTrace.running(job,lot,ticket,30,0,false,false,12,"");
        var restored=job.copy();
        FactoryTrace.running(restored,lot,ticket,301,20,true,false,12,"");
        FactoryTrace.received(restored,lot,UUID.randomUUID(),1,302);
        var check=restored.getCompound("StalledLot");
        t.assertTrue(!check.contains("Moved") && !check.contains("Finished") && lot.getLong("ObservedWait")==20
                && !restored.getCompound("FactoryTrace").contains("Verified"),
                "Gap, charged buffer or foreign ticket counted as production");
        FactoryTrace.running(restored,lot,ticket,310,20,true,true,13,"");
        FactoryTrace.received(restored,lot,ticket,1,320);
        t.assertTrue(check.contains("Moved") && check.getInt("Actual")==1
                && restored.getCompound("FactoryTrace").contains("Verified"),"Valid receipt not matched");
        var book=new CompoundTag();
        FactoryDelays.finish(book,"a",lot,ticket,320);
        t.assertTrue(FactoryDelays.risk(book,"a",41,"test",320)==20 && FactoryDelays.risk(book,"b",41,"test",320)==0
                && FactoryDelays.risk(book,"a",41,"other",320)==0 && FactoryDelays.risk(book,"a",41,"test",48320)==0,
                "Expired or unrelated history used");
        var source=new CompoundTag();
        source.putString("From","仓库");
        source.putInt("Qty",1);
        var rows=new ListTag();
        rows.add(source);
        var quote=FactoryOutlook.estimate(rows,2,1,10,10,250);
        var a=new FactoryScenario(quote,1,250,10,new int[]{2},new int[]{1});
        var b=new FactoryScenario(quote,2,250,10,new int[]{2},new int[]{1});
        var at=BlockPos.ZERO;
        double fast=a.transport("A",at,rows,k->at.east(),false,at.east(2),at.east(3),0);
        double slow=b.transport("B",at,rows,k->at.west(4),false,at.east(2),at.east(3),20);
        t.assertTrue(fast<slow && b.describe(new int[]{2},2).contains("停等估计 40 刻"),"Route or wait ignored");
        int[] privateView={3};
        a.accountFor(privateView);
        t.assertTrue(privateView[0]==1,"A sibling reused the same two items");
        b.accountFor(privateView);
        t.assertTrue(privateView[0]==0 && b.missing(new int[]{2})==0,"A bid mutated another branch");
        t.succeed();
    }

    @GameTest(template="job_yard",batch="neo_factory180_alloy",timeoutTicks=3500)
    public static void bronzeResumesWithVerifiedReceipt(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.run(t);
    }

    @GameTest(template="job_yard",batch="neo_factory210_grid")
    public static void traceTransformerFuelAndRecovery(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.grid(t);
    }

    @GameTest(template="job_yard",batch="neo_factory212_supply",timeoutTicks=1800)
    public static void compareStockWithLocalCompression(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.copper(t,8);
    }

    @GameTest(template="job_yard",batch="neo_factory222_supply",timeoutTicks=1800)
    public static void compareSecondDependencyWhenRareTinIsEssential(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.copper(t,1);
    }

    @GameTest(template="job_yard",batch="neo_factory223_route",timeoutTicks=2200)
    public static void redirectIntactBillBeforeTicketOnly(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.diversion(t);
    }

    @GameTest(template="job_yard",batch="neo_factory223_fixture",timeoutTicks=1800)
    public static void borrowConfiguredMillWithoutMovingCircuit(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.tool(t);
    }

    @GameTest(template="job_yard",batch="neo_factory234_recovery",timeoutTicks=2400)
    public static void resumePaidBatchThenSwitchDownstream(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.recovery(t);
    }

    @GameTest(template="job_yard",batch="neo_factory248_wash",timeoutTicks=2200)
    public static void washOneLotAfterPowerInterruption(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.wash(t);
    }

    @GameTest(template="job_yard",batch="neo_factory248_freezer",timeoutTicks=2600)
    public static void freezerRequiresBothBusesAndTheOriginalTicket(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.freezer(t);
    }

    @GameTest(template="job_yard",batch="neo_factory248_blend")
    public static void recheckEachPreloadedReagentAgainstItsBill(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.blend(t);
    }


    @GameTest(template="job_yard",batch="neo_factory251_checks")
    public static void retestOnlyMeasuredFaultsAndPriceTheNextCheck(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Factory258Checks.diagnosis(t);
    }

    @GameTest(template="job_yard",batch="neo_factory252_chain",timeoutTicks=2400)
    public static void finalAllowanceMustReachARealDelivery(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.budget(t);
    }

    @GameTest(template="job_yard",batch="neo_factory258_load",timeoutTicks=1400)
    public static void concurrentAlloyLoadsAcrossTwoRealGenerators(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.loads(t);
    }

    @GameTest(template="job_yard",batch="neo_factory258_air")
    public static void priceBothResupplyTripsAndElectrolysis(GameTestHelper t) {
        Factory258AirChecks.run(t);
    }

    @GameTest(template="job_yard",batch="neo_factory258_coolant",timeoutTicks=4500)
    public static void signPreloadedCoolantAndRecoveredGasOnTheSameTicket(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.coolant(t);
    }

    private static final class Machines {
        static void coolant(GameTestHelper t) {
            var s=new Factory160Tests.Site(t,274);
            var level=s.l;
            var team=s.team;
            var box=s.box;
            var at=s.pad.east(3).above();
            level.setBlockAndUpdate(at,com.gregtechceu.gtceu.data.machine.GTMultiMachines.VACUUM_FREEZER.defaultBlockState());
            var controller=(com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine)
                    MetaMachine.getMachine(level,at);
            controller.setFrontFacing(Direction.WEST);
            for (int x=0;x<=2;x++) for (int y=-1;y<=1;y++) for (int z=-1;z<=1;z++) {
                if (x<2 && y==0 && z==0) continue;
                level.setBlockAndUpdate(at.offset(x,y,z),
                        com.gregtechceu.gtceu.data.block.GTBlocks.CASING_ALUMINIUM_FROSTPROOF.get().defaultBlockState());
            }
            level.setBlockAndUpdate(at.south(),GTMachines.ITEM_IMPORT_BUS[2].defaultBlockState());
            level.setBlockAndUpdate(at.north(),GTMachines.ITEM_EXPORT_BUS[2].defaultBlockState());
            level.setBlockAndUpdate(at.below(),GTMachines.ENERGY_INPUT_HATCH[5].defaultBlockState());
            level.setBlockAndUpdate(at.above(),GTMachines.AUTO_MAINTENANCE_HATCH.defaultBlockState());
            level.setBlockAndUpdate(at.south().below(),GTMachines.FLUID_IMPORT_HATCH[2].defaultBlockState());
            level.setBlockAndUpdate(at.north().below(),GTMachines.FLUID_EXPORT_HATCH[2].defaultBlockState());
            for (var p:java.util.List.of(at.south(),at.north(),at.south().below(),at.north().below()))
                MetaMachine.getMachine(level,p).setFrontFacing(Direction.WEST);
            var supply=(com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine)
                    MetaMachine.getMachine(level,at.below());
            var in=(com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine)
                    MetaMachine.getMachine(level,at.south().below());
            var out=(com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine)
                    MetaMachine.getMachine(level,at.north().below());
            var helium=com.gregtechceu.gtceu.data.material.GTMaterials.Helium;
            var coolant=helium.getFluid(com.gregtechceu.gtceu.api.fluid.store.FluidStorageKeys.LIQUID,1000);
            in.tank.setFluidInTank(0,coolant.copy());
            supply.energyContainer.setEnergyStored(supply.energyContainer.getEnergyCapacity());
            var hot=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:hot_naquadah_alloy_ingot"));
            var cold=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:naquadah_alloy_ingot"));
            t.assertTrue(hot!=Items.AIR && cold!=Items.AIR,"Missing wet freezer material");
            box.setItem(0,new ItemStack(hot,2));
            CrewOrders.bind(team.workOrder,"机器",level,at,Direction.WEST);
            team.workOrder.getCompound("机器").putUUID("Issuer",team.commander);
            var logic=controller.getRecipeLogic();
            int[] phase={0};
            UUID[] ticket={null};
            long[] fuel={3_000_000};
            t.onEachTick(()->{
                if (!controller.isFormed()) return;
                if (phase[0]==0) {
                    in.setOwnerUUID(UUID.randomUUID());
                    CrewOrders.submit(level,team,team.commander,new ItemStack(cold),1,0,1);
                    phase[0]=1;
                }
                var j=s.job();
                var lot=j.getCompound("Lot");
                var receipt=j;
                if (phase[0]==1 && j.contains("FactoryTrace")) {
                    t.assertTrue(box.countItem(hot)==2 && !receipt.hasUUID("Ticket") && in.tank.getFluidInTank(0).getAmount()==1000,
                            "Drew from foreign hatch "+j);
                    in.setOwnerUUID(team.commander);
                    phase[0]=2;
                }
                if (phase[0]==2 && receipt.hasUUID("Ticket") && logic.getProgress()>=2) {
                    t.assertTrue(lot.getList("Hatches",10).size()==2 && in.tank.getFluidInTank(0).getAmount()==500
                            && out.tank.isEmpty(),"Expected two signed hatches "+lot);
                    ticket[0]=receipt.getUUID("Ticket");
                    logic.setWorkingEnabled(false);
                    phase[0]=3;
                }
                if (phase[0]==3 && j.getCompound("StalledLot").contains("Balance")) {
                    t.assertTrue(!j.getCompound("StalledLot").getBoolean("Conflict") && s.sink.isEmpty(),"False coolant imbalance "+j);
                    s.reload();
                    phase[0]=4;
                    return;
                }
                if (phase[0]==4) {
                    t.assertTrue(receipt.hasUUID("Ticket") && ticket[0].equals(receipt.getUUID("Ticket")),"Lost wet ticket");
                    logic.setWorkingEnabled(true);
                    phase[0]=5;
                }
                if (fuel[0]>0) fuel[0]-=supply.energyContainer.changeEnergy(Math.min(8192,fuel[0]));
            });
            t.succeedWhen(()->{
                var j=s.job();
                var gas=out.tank.getFluidInTank(0);
                t.assertTrue(phase[0]==5 && !j.getBoolean("Active") && j.getInt("Cycles")==1 && s.sink.countItem(cold)==1
                        && box.countItem(hot)==1 && in.tank.getFluidInTank(0).getAmount()==500
                        && gas.getAmount()==250 && gas.getFluid()==helium.getFluid(250).getFluid()
                        && j.getString("BatchEvidence").contains("逐仓实耗 500 mB，回收 250 mB"),
                        "Wet freezer phase="+phase[0]+" formed="+controller.isFormed()+" "+j);
                com.mojang.logging.LogUtils.getLogger().info("BAND258_COOLANT_OK version=neo liquid=500 gas=250 sold=1 reload=1 denied=1");
                s.done();
            });
        }

        static void loads(GameTestHelper t) {
            Factory258Checks.load(t,GTMachines.ALLOY_SMELTER[1].defaultBlockState(),GTMachines.COMBUSTION[1].defaultBlockState());
        }

        static void budget(GameTestHelper t) {
            var s=new Factory160Tests.Site(t,282);
            var level=s.l;
            var team=s.team;
            var box=s.box;
            var wire=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire")));
            var bits=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_nugget"));
            var press=s.pad.east(2).north();
            var mill=s.pad.east(2);
            level.setBlockAndUpdate(press,GTMachines.COMPRESSOR[1].defaultBlockState());
            level.setBlockAndUpdate(mill,GTMachines.WIREMILL[1].defaultBlockState());
            var first=(SimpleTieredMachine)MetaMachine.getMachine(level,press);
            var last=(SimpleTieredMachine)MetaMachine.getMachine(level,mill);
            last.getCircuitInventory().setStackInSlot(0,com.gregtechceu.gtceu.common.item.behavior.IntCircuitBehaviour.stack(1));
            for (var machine:java.util.List.of(first,last)) {
                var key=machine==last?"机器32":"机器";
                CrewOrders.bind(team.workOrder,key,level,machine.getPos(),Direction.UP);
                team.workOrder.getCompound(key).putUUID("Issuer",team.commander);
                machine.energyContainer.setEnergyStored(machine.energyContainer.getEnergyCapacity());
            }
            box.setItem(0,new ItemStack(bits,9));
            CrewOrders.submit(level,team,team.commander,wire,2,0,1);
            var id=s.job().getUUID("Id");
            boolean[] held={false};
            long[] charge={6400};
            t.onEachTick(()->{
                var j=s.job();
                if (!held[0] && j.getCompound("FactoryTrace").getCompound("Causes").getBoolean("Limit")) {
                    t.assertTrue(box.countItem(bits)==9 && first.importItems.isEmpty() && j.getInt("Cycles")==0
                            && !s.lead.getPersistentData().contains(CrewOrders.BAG),"Spent the final allowance upstream "+j);
                    held[0]=true;
                    s.reload();
                    box.setItem(1,new ItemStack(Items.COPPER_INGOT));
                }
                if (held[0] && charge[0]>0) charge[0]-=last.energyContainer.changeEnergy(Math.min(32,charge[0]));
            });
            t.succeedWhen(()->{
                var j=s.job();
                t.assertTrue(held[0] && !j.getBoolean("Active") && id.equals(j.getUUID("Id")) && j.getInt("Cycles")==1
                        && box.countItem(bits)==9 && box.countItem(Items.COPPER_INGOT)==0 && s.sink.countItem(wire.getItem())==2
                        && first.importItems.isEmpty() && first.exportItems.isEmpty(),"Reserve or delivery "+j);
                com.mojang.logging.LogUtils.getLogger().info("BAND252_CHAIN_OK version=neo mill=32 nuggets=9 ingot=1 wires=2 cycles=1");
                s.done();
            });
        }

        static void blend(GameTestHelper t) {
            var level=t.getLevel();
            var at=t.absolutePos(new BlockPos(4,1,4)).atY(285);
            try {
                level.setBlockAndUpdate(at,GTMachines.CHEMICAL_REACTOR[2].defaultBlockState());
                var m=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
                var tanks=m.importFluids;
                t.assertTrue(tanks.getTanks()>=2,"Chemical reactor requires two tanks");
                var water=new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,200);
                var lava=new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.LAVA,300);
                tanks.setFluidInTank(0,water.copyWithAmount(500));
                tanks.setFluidInTank(1,lava.copyWithAmount(800));
                var needs=java.util.List.of(net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient.of(water),
                        net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient.of(lava));
                var bill=FactoryLiquid.blend(level,m,needs);
                t.assertTrue(bill.size()==2 && FactoryLiquid.balance(level,m,bill,false)
                        && !FactoryLiquid.balance(level,m,bill,true) && FactoryReconcile.liquid(m,true)==1300,
                        "Unexpected debit before startup "+bill);
                tanks.setFluidInTank(0,water.copyWithAmount(300));
                tanks.setFluidInTank(1,lava.copyWithAmount(500));
                t.assertTrue(FactoryLiquid.balance(level,m,bill.copy(),true),"Exact remaining quantities rejected");
                tanks.setFluidInTank(0,water.copyWithAmount(500));
                tanks.setFluidInTank(1,lava.copyWithAmount(300));
                t.assertTrue(!FactoryLiquid.balance(level,m,bill,true) && FactoryReconcile.liquid(m,true)==800,
                        "Equal total volume masked a wrong component");
                com.mojang.logging.LogUtils.getLogger().info("BAND248_BLEND_OK tanks=2 before=1300 after=800 swap=denied");
            } finally {level.removeBlock(at,false);}
            t.succeed();
        }

        static void freezer(GameTestHelper t) {
            var s=new Factory160Tests.Site(t,268);
            var level=s.l;
            var at=s.pad.east(3).above();
            level.setBlockAndUpdate(at,com.gregtechceu.gtceu.data.machine.GTMultiMachines.VACUUM_FREEZER.defaultBlockState());
            var controller=(com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine)
                    MetaMachine.getMachine(level,at);
            controller.setFrontFacing(Direction.WEST);
            for (int x=0;x<=2;x++) for (int y=-1;y<=1;y++) for (int z=-1;z<=1;z++) {
                if (x<2 && y==0 && z==0) continue;
                level.setBlockAndUpdate(at.offset(x,y,z),
                        com.gregtechceu.gtceu.data.block.GTBlocks.CASING_ALUMINIUM_FROSTPROOF.get().defaultBlockState());
            }
            level.setBlockAndUpdate(at.south(),GTMachines.ITEM_IMPORT_BUS[2].defaultBlockState());
            level.setBlockAndUpdate(at.north(),GTMachines.ITEM_EXPORT_BUS[2].defaultBlockState());
            level.setBlockAndUpdate(at.below(),GTMachines.ENERGY_INPUT_HATCH[2].defaultBlockState());
            level.setBlockAndUpdate(at.above(),GTMachines.AUTO_MAINTENANCE_HATCH.defaultBlockState());
            var input=MetaMachine.getMachine(level,at.south());
            var output=MetaMachine.getMachine(level,at.north());
            input.setFrontFacing(Direction.WEST);
            output.setFrontFacing(Direction.WEST);
            var supply=(com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine)
                    MetaMachine.getMachine(level,at.below());
            supply.energyContainer.setEnergyStored(supply.energyContainer.getEnergyCapacity());
            var hot=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:hot_blue_steel_ingot"));
            var cold=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:blue_steel_ingot"));
            t.assertTrue(hot!=Items.AIR && cold!=Items.AIR,"Missing blue steel fixture");
            s.box.setItem(0,new ItemStack(hot,2));
            s.bind("机器",at);
            int[] phase={0};
            UUID[] ticket={null};
            var logic=controller.getRecipeLogic();
            t.onEachTick(()->{
                supply.energyContainer.changeEnergy(128);
                if (!controller.isFormed()) return;
                if (phase[0]==0) {
                    var line=FactoryMulti.open(level,at,s.team.commander);
                    t.assertTrue(line!=null && !line.recipes(new ItemStack(cold),null).isEmpty(),"No isolated freezer route");
                    var port=at.south();
                    for (var side:java.util.List.of(Direction.WEST,Direction.SOUTH))
                        for (int y=-1;y<=1;y++) level.setBlockAndUpdate(port.relative(side).above(y),
                                net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    t.assertTrue(HandStorage.workPath(level,s.lead,port)==null,"No reaching through sealed face");
                    for (var side:java.util.List.of(Direction.WEST,Direction.SOUTH))
                        for (int y=-1;y<=1;y++) level.setBlockAndUpdate(port.relative(side).above(y),
                                net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                    var access=HandStorage.workPath(level,s.lead,port);
                    t.assertTrue(access!=null && access.canReach(),"Open raised bus has no work position");
                    output.setOwnerUUID(UUID.randomUUID());
                    t.assertTrue(FactoryMulti.open(level,at,s.team.commander)==null,"Foreign output bus accepted");
                    CrewOrders.submit(level,s.team,s.team.commander,new ItemStack(cold),1,0,1);
                    phase[0]=1;
                }
                var j=s.job();
                var stall=j.getCompound("StalledLot");
                if (phase[0]==1 && j.contains("Retry")) {
                    t.assertTrue(s.box.countItem(hot)==2 && !j.hasUUID("Ticket"),"Unauthorized debit");
                    output.setOwnerUUID(s.team.commander);
                    phase[0]=2;
                }
                if (phase[0]==2 && j.hasUUID("Ticket") && logic.getProgress()>=2) {
                    ticket[0]=j.getUUID("Ticket");
                    logic.setWorkingEnabled(false);
                    phase[0]=3;
                }
                if (phase[0]==3 && stall.contains("Balance")) {
                    t.assertTrue(stall.getString("Balance").contains("多方块实投 1 件") && !stall.getBoolean("Conflict")
                            && s.box.countItem(hot)==1 && s.sink.isEmpty(),"Unexpected multi balance "+stall);
                    s.reload();
                    phase[0]=4;
                }
                if (phase[0]==4 && level.getGameTime()-stall.getLong("Since")>=45) {
                    t.assertTrue(j.hasUUID("Ticket") && ticket[0].equals(j.getUUID("Ticket")) && j.getInt("Cycles")==0,
                            "Reissued paid freezer ticket");
                    logic.setWorkingEnabled(true);
                    phase[0]=5;
                }
            });
            t.succeedWhen(()->{
                var j=s.job();
                t.assertTrue(phase[0]==5 && !j.getBoolean("Active") && j.getInt("Cycles")==1
                        && j.getCompound("StalledLot").getInt("Actual")==1 && FactoryGT.receipt(level,at).isEmpty()
                        && s.box.countItem(hot)==1 && s.sink.countItem(cold)==1 && !s.lead.getPersistentData().contains(CrewOrders.BAG),
                        "Freezer phase="+phase[0]+" formed="+controller.isFormed()+" "+j);
                com.mojang.logging.LogUtils.getLogger().info("BAND248_FREEZER_OK cycles=1 cold=1 hotLeft=1 denied=1 reload=1");
                s.done();
            });
        }

        static void wash(GameTestHelper t) {
            var slots=new net.neoforged.neoforge.items.ItemStackHandler(2);
            var one=new ItemStack(Items.COPPER_INGOT);
            var expected=java.util.List.of(one,one);
            slots.setStackInSlot(0,one.copy());
            t.assertTrue(!FactoryYield.accounts(slots,expected),"Counted one stack twice");
            slots.setStackInSlot(0,one.copyWithCount(2));
            t.assertTrue(FactoryYield.accounts(slots,expected) && slots.getStackInSlot(0).getCount()==2
                    && one.getCount()==1,"Merged physical stack was consumed or rejected");
            slots.setStackInSlot(0,one.copy());
            slots.setStackInSlot(1,one.copy());
            t.assertTrue(FactoryYield.accounts(slots,java.util.List.of(one.copyWithCount(2))),"Split stack was rejected");
            var s=new Factory160Tests.Site(t,281);
            var at=s.pad.east(2);
            s.l.setBlockAndUpdate(at,GTMachines.ORE_WASHER[1].defaultBlockState());
            s.bind("机器",at);
            var washer=(SimpleTieredMachine)MetaMachine.getMachine(s.l,at);
            washer.getCircuitInventory().setStackInSlot(0,com.gregtechceu.gtceu.common.item.behavior.IntCircuitBehaviour.stack(1));
            washer.energyContainer.setEnergyStored(washer.energyContainer.getEnergyCapacity());
            var raw=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:crushed_tin_ore"));
            var target=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:iron_dust"));
            var purified=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:purified_tin_ore"));
            var stone=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:stone_dust"));
            s.box.setItem(0,new ItemStack(raw,2));
            s.box.setItem(1,new ItemStack(Items.WATER_BUCKET));
            CrewOrders.submit(s.l,s.team,s.team.commander,new ItemStack(target),1,0,1);
            int[] step={0};
            UUID[] ticket={null};
            var logic=washer.getRecipeLogic();
            // The LV buffer holds 2048 EU. A full wash requires 6400 EU.
            // Simulate a real outage, followed by a finite 32 EU/t feeder.
            long[] supply={8192};
            t.onEachTick(()->{
                var j=s.job();
                if (step[0]==0 && logic.getProgress()>=2 && j.hasUUID("Ticket")) {
                    ticket[0]=j.getUUID("Ticket");
                    washer.energyContainer.setEnergyStored(0);
                    step[0]=1;
                }
                var stall=j.getCompound("StalledLot");
                if (step[0]==1 && stall.contains("Balance")) {
                    t.assertTrue(stall.getString("Balance").contains("1000 mB") && !stall.getBoolean("Conflict")
                            && j.getCompound("Lot").contains("Roll") && s.box.countItem(raw)==1,"Invalid wash balance "+j);
                    s.reload();
                    step[0]=2;
                }
                if (step[0]==2 && s.l.getGameTime()-stall.getLong("Since")>=30) {
                    t.assertTrue(ticket[0].equals(j.getUUID("Ticket")) && j.getInt("Cycles")==0,"Spent twice");
                    t.assertTrue(washer.energyContainer.getEnergyStored()==0,"Expected an empty washer buffer");
                    step[0]=3;
                }
                if (step[0]==3 && supply[0]>0)
                    supply[0]-=washer.energyContainer.changeEnergy(Math.min(32,supply[0]));
            });
            t.succeedWhen(()->{
                var j=s.job();
                t.assertTrue(step[0]==3 && supply[0]<8192 && j.getInt("Cycles")==1 && !j.hasUUID("Ticket") && s.box.countItem(raw)==1
                        && s.sink.countItem(target)+j.getInt("Misses")==1 && s.box.countItem(purified)==1
                        && s.box.countItem(stone)==1 && s.box.countItem(Items.BUCKET)==1 && !s.lead.getPersistentData().contains(CrewOrders.BAG)
                        && (!j.getBoolean("Active") || j.getString("Reason").contains("批次上限")),"Wash phase="+step[0]+" "+j);
                com.mojang.logging.LogUtils.getLogger().info("BAND248_WASH_OK cycles=1 water=1000 iron={} unspent=1 suppliedEU={}",s.sink.countItem(target),8192-supply[0]);
                s.done();
            });
        }

        static void recovery(GameTestHelper t) {
            var s=new Factory160Tests.Site(t,288);
            var level=s.l;
            var team=s.team;
            var box=s.box;
            var wire=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire")));
            var bits=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_nugget"));
            var machines=new SimpleTieredMachine[4];
            for (int i=0;i<machines.length;i++) {
                var at=s.pad.east(2).south(i-1);
                var type=i==0?GTMachines.COMPRESSOR[1]:GTMachines.WIREMILL[1];
                level.setBlockAndUpdate(at,type.defaultBlockState());
                var machine=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
                machines[i]=machine;
                if (i>0) machine.getCircuitInventory().setStackInSlot(0,
                        com.gregtechceu.gtceu.common.item.behavior.IntCircuitBehaviour.stack(1));
                machine.energyContainer.setEnergyStored(machine.energyContainer.getEnergyCapacity());
                machine.getRecipeLogic().setWorkingEnabled(i<2);
                String key=i==0?"机器":"机器"+(i+1);
                CrewOrders.bind(team.workOrder,key,level,at,Direction.UP);
                team.workOrder.getCompound(key).putUUID("Issuer",team.commander);
            }
            box.setItem(0,new ItemStack(bits,9));
            CrewOrders.submit(level,team,team.commander,wire,2,0,2);
            var order=s.job().getUUID("Id");
            var press=machines[0].getRecipeLogic();
            int[] phase={0};
            long[] charge={16000};
            t.onEachTick(()->{
                var j=s.job();
                var stall=j.getCompound("StalledLot");
                var lot=j.getCompound("Lot");
                if (phase[0]==0 && press.getProgress()>=3) {
                    press.setWorkingEnabled(false);
                    machines[1].getRecipeLogic().setWorkingEnabled(false);
                    machines[2].getRecipeLogic().setWorkingEnabled(true);
                    machines[3].getRecipeLogic().setWorkingEnabled(true);
                    machines[2].setOwnerUUID(UUID.randomUUID());
                    phase[0]=1;
                }
                if (phase[0]==1 && stall.contains("Balance")) {
                    t.assertTrue(stall.getString("Balance").contains("实投 9 件") && !stall.getBoolean("Conflict")
                            && box.isEmpty() && s.sink.isEmpty() && j.getInt("Cycles")==0,"Invalid paid balance "+stall);
                    phase[0]=2;
                    s.reload();
                    return;
                }
                if (phase[0]==2 && level.getGameTime()-stall.getLong("Since")>=45) {
                    t.assertTrue(stall.getUUID("Ticket").equals(j.getUUID("Ticket"))
                            && box.isEmpty() && s.sink.isEmpty(),"Paid material was reused");
                    press.setWorkingEnabled(true);
                    phase[0]=3;
                }
                if (phase[0]>=3 && charge[0]>0) {
                    var source=phase[0]==3?machines[0]:machines[3];
                    charge[0]-=source.energyContainer.changeEnergy(Math.min(32,charge[0]));
                }
                if (phase[0]==3 && stall.contains("Onward")) {
                    t.assertTrue(j.getInt("Cycles")==1 && lot.getLong("At")==machines[3].getPos().asLong()
                            && box.isEmpty() && s.sink.isEmpty() && stall.getInt("Actual")==1,
                            "Unsafe handoff "+stall+" "+lot);
                    phase[0]=4;
                    s.reload();
                }
            });
            t.succeedWhen(()->{
                var j=s.job();
                t.assertTrue(phase[0]==4 && !j.getBoolean("Active") && order.equals(j.getUUID("Id"))
                        && j.getInt("Cycles")==2 && s.sink.countItem(wire.getItem())==2 && box.isEmpty()
                        && machines[1].importItems.isEmpty() && machines[2].importItems.isEmpty(),
                        "Recovery phase "+phase[0]+" "+j.getString("Stage")+" "+j.getString("Reason"));
                com.mojang.logging.LogUtils.getLogger().info("BAND234_RECOVERY_OK neo inputs=9 intermediate=1 wire=2 cycles=2");
                s.done();
            });
        }

        static void tool(GameTestHelper t) {
            var s=new Factory160Tests.Site(t,276);
            var level=s.l;
            var team=s.team;
            var box=s.box;
            var wire=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire")));
            var mills=new SimpleTieredMachine[3];
            for (int i=0;i<mills.length;i++) {
                var at=s.pad.east(2).south(i-1);
                level.setBlockAndUpdate(at,GTMachines.WIREMILL[1].defaultBlockState());
                var m=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
                mills[i]=m;
                int n=i==2?2:1;
                m.getCircuitInventory().setStackInSlot(0,
                        com.gregtechceu.gtceu.common.item.behavior.IntCircuitBehaviour.stack(n));
                m.energyContainer.setEnergyStored(m.energyContainer.getEnergyCapacity());
                m.getRecipeLogic().setWorkingEnabled(i==0);
                String key=i==0?"机器":"机器"+(i+1);
                CrewOrders.bind(team.workOrder,key,level,at,Direction.UP);
                team.workOrder.getCompound(key).putUUID("Issuer",team.commander);
            }
            var fixture=mills[1].getCircuitInventory().getStackInSlot(0).copy();
            box.setItem(0,new ItemStack(Items.COPPER_INGOT,1));
            CrewOrders.submit(level,team,team.commander,wire,2,0,1);
            boolean[] removed={false};
            long[] remaining={4000};
            t.onEachTick(()->{
                var j=s.job();
                if (!removed[0] && j.getInt("Loaded")==1) {
                    mills[0].getCircuitInventory().setStackInSlot(0,ItemStack.EMPTY);
                    mills[1].getRecipeLogic().setWorkingEnabled(true);
                    mills[2].getRecipeLogic().setWorkingEnabled(true);
                    removed[0]=true;
                }
                if (remaining[0]>0) remaining[0]-=mills[1].energyContainer.changeEnergy(Math.min(32,remaining[0]));
            });
            t.succeedWhen(()->{
                var j=s.job();
                var moved=j.getCompound("Diversion");
                t.assertTrue(removed[0] && !j.getBoolean("Active") && j.getInt("Cycles")==1
                        && moved.getInt("Actual")==2 && moved.getInt("Options")==1
                        && moved.getLong("At")==mills[1].getPos().asLong() && box.isEmpty() && s.sink.countItem(wire.getItem())==2
                        && mills[0].getCircuitInventory().getStackInSlot(0).isEmpty()
                        && FactoryLine.same(fixture,mills[1].getCircuitInventory().getStackInSlot(0)),
                        "Missing fixture "+removed[0]+" "+j.getString("Stage")+" "+j.getString("Reason"));
                com.mojang.logging.LogUtils.getLogger().info("BAND223_FIXTURE_OK copper=1 wire=2 circuitIntact=true");
                s.done();
            });
        }


        static void diversion(GameTestHelper t) {
            var s=new Factory160Tests.Site(t,264);
            var level=s.l;
            var team=s.team;
            var box=s.box;
            var bronze=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:bronze_ingot")));
            var tin=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:tin_ingot"));
            var machines=new SimpleTieredMachine[4];
            for (int i=0;i<4;i++) {
                var at=s.pad.east(2).south(i-1);
                level.setBlockAndUpdate(at,GTMachines.ALLOY_SMELTER[1].defaultBlockState());
                var m=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
                machines[i]=m;
                m.energyContainer.setEnergyStored(i==0?m.energyContainer.getEnergyCapacity():0);
                if (i>0) m.getRecipeLogic().setWorkingEnabled(false);
                String key=i==0?"机器":"机器"+(i+1);
                CrewOrders.bind(team.workOrder,key,level,at,Direction.UP);
                team.workOrder.getCompound(key).putUUID("Issuer",team.commander);
            }
            box.setItem(0,new ItemStack(Items.COPPER_INGOT,3));
            box.setItem(1,new ItemStack(tin,1));
            CrewOrders.submit(level,team,team.commander,bronze,4,0,1);
            var id=s.job().getUUID("Id");
            int[] phase={0};
            UUID[] paid={null};
            long[] remaining={6400},stopped={0};
            t.onEachTick(()->{
                var j=s.job();
                var lot=j.getCompound("Lot");
                var moved=j.getCompound("Diversion");
                if (phase[0]==0 && lot.contains("Recipe") && j.getInt("Loaded")==2) {
                    t.assertTrue("机器".equals(lot.getString("Key")) && box.isEmpty() && !j.hasUUID("Ticket"),
                            "Unexpected pickup: lot "+lot+", box "+box.getItem(0)+" "+box.getItem(1));
                    machines[0].getRecipeLogic().setWorkingEnabled(false);
                    machines[0].energyContainer.setEnergyStored(0);
                    for (int i=1;i<4;i++) {
                        var m=machines[i];
                        m.getRecipeLogic().setWorkingEnabled(true);
                        m.energyContainer.setEnergyStored(i==1?lot.getLong("EU"):m.energyContainer.getEnergyCapacity());
                    }
                    machines[3].setOwnerUUID(UUID.randomUUID());
                    phase[0]=1;
                    return;
                }
                var chosen=machines[2];
                if (phase[0]==1 && !moved.isEmpty()) {
                    t.assertTrue(moved.getInt("Options")==2 && moved.getInt("Rows")==2
                                    && moved.getLong("From")==machines[0].getPos().asLong()
                                    && moved.getLong("At")==chosen.getPos().asLong() && box.isEmpty()
                                    && lot.getBoolean("Redirected") && !FactoryDetour.movable(j,lot),
                            "Invalid diversion "+moved+", box "+box.getItem(0)+" "+box.getItem(1)+", lot "+lot);
                    phase[0]=2;
                    s.reload();
                    return;
                }
                if (phase[0]<2) return;
                if (remaining[0]>0) remaining[0]-=chosen.energyContainer.changeEnergy(Math.min(32,remaining[0]));
                if (!j.hasUUID("Ticket")) return;
                var ticket=j.getUUID("Ticket");
                var logic=chosen.getRecipeLogic();
                if (phase[0]==2 && logic.getProgress()>=4) {
                    paid[0]=ticket;
                    machines[0].energyContainer.setEnergyStored(machines[0].energyContainer.getEnergyCapacity());
                    machines[0].getRecipeLogic().setWorkingEnabled(true);
                    logic.setWorkingEnabled(false);
                    phase[0]=3;
                }
                if (phase[0]==3 && j.getCompound("StalledLot").hasUUID("Ticket")) {
                    stopped[0]=level.getGameTime();
                    phase[0]=4;
                }
                if (phase[0]==4 && level.getGameTime()-stopped[0]>=45) {
                    t.assertTrue(ticket.equals(paid[0]) && box.isEmpty() && s.sink.isEmpty()
                            && moved.getLong("At")==chosen.getPos().asLong(),"Moved or refunded paid lot");
                    logic.setWorkingEnabled(true);
                    phase[0]=5;
                }
            });
            t.succeedWhen(()->{
                var j=s.job();
                var moved=j.getCompound("Diversion");
                t.assertTrue(phase[0]==5 && !j.getBoolean("Active") && id.equals(j.getUUID("Id")) && j.getInt("Cycles")==1
                        && moved.hasUUID("Ticket") && moved.getUUID("Ticket").equals(paid[0]) && moved.getInt("Actual")==4
                        && j.getCompound("StalledLot").getInt("Actual")==4 && box.isEmpty() && s.sink.countItem(bronze.getItem())==4,
                        "Diversion "+phase[0]+" "+j.getString("Stage")+" "+j.getString("Reason"));
                com.mojang.logging.LogUtils.getLogger().info("BAND223_DIVERSION_OK bronze=4 cycles=1 options=2 reload=1 paid=1");
                s.done();
            });
        }

        static void copper(GameTestHelper t,int tins) {
            var s=new Factory160Tests.Site(t,tins==1?272:284);
            var level=s.l;
            var team=s.team;
            var box=s.box;
            var bronze=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:bronze_ingot")));
            var tin=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:tin_ingot"));
            var bits=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_nugget"));
            var power=new SimpleTieredMachine[2];
            for (int i=0;i<2;i++) {
                var at=s.pad.east(2).south(i);
                level.setBlockAndUpdate(at,(i==0?GTMachines.COMPRESSOR[1]:GTMachines.ALLOY_SMELTER[1]).defaultBlockState());
                var m=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
                power[i]=m;
                m.energyContainer.setEnergyStored(m.energyContainer.getEnergyCapacity());
                String key=i==0?"机器":"机器2";
                CrewOrders.bind(team.workOrder,key,level,at,Direction.UP);
                team.workOrder.getCompound(key).putUUID("Issuer",team.commander);
            }
            box.setItem(0,new ItemStack(bits,27));
            box.setItem(1,new ItemStack(tin,tins));
            if (tins==1) {
                // One failed dependency, a second supplier and closure
                // of the entire first depot must be separate dry runs.
                var supply=new FactorySourcing(s.lead,key->s.pad);
                supply.record("仓库",new ItemStack(tin),1);
                supply.record("仓库",new ItemStack(Items.COPPER_INGOT),3);
                supply.record("仓库2",new ItemStack(bits),27);
                int[] available={1,3,27};
                var views=supply.alternatives(new long[]{1,3,0},available);
                t.assertTrue(views.size()==3 && views.get(0)[0]==0 && views.get(0)[1]==3 && views.get(1)[0]==1
                        && views.get(1)[1]==0 && views.get(2)[0]==0 && views.get(2)[1]==0 && views.get(2)[2]==27
                        && available[0]==1 && available[1]==3,"Shared stock mutated between dependency tests");
            }
            s.second.setItem(0,new ItemStack(Items.COPPER_INGOT,3));
            CrewOrders.submit(level,team,team.commander,bronze,4,0,4);
            long[] remaining={6400};
            t.onEachTick(()->{
                for (var m:power) if (remaining[0]>0)
                    remaining[0]-=m.energyContainer.changeEnergy(Math.min(32,remaining[0]));
            });
            t.succeedWhen(()->{
                var j=s.job();
                var bids=j.getString("Alternatives");
                t.assertTrue(!j.getBoolean("Active") && j.getInt("Cycles")==1 && s.sink.countItem(bronze.getItem())==4
                        && box.countItem(bits)==27 && box.countItem(tin)==tins-1 && s.second.isEmpty()
                        && bids.contains("备选") && bids.contains("仓库2") && bids.contains("机器 ") && bids.contains("×27"),
                        "Copper "+j.getString("Stage")+" cycles="+j.getInt("Cycles")+" "+bids.substring(0,Math.min(480,bids.length())));
                if (tins==1) {
                    t.assertTrue(bids.contains("原路退料约"),"Missing return cost");
                    com.mojang.logging.LogUtils.getLogger().info("BAND222_SUPPLY_OK tin=1 bronze=4 backupNuggets=27");
                } else {
                    inbound(t,s);
                    com.mojang.logging.LogUtils.getLogger().info("BAND212_COPPER_OK bronze=4 intactNuggets=27 plans={}",bids);
                }
                s.done();
            });
        }

        // Restore a hauler's ordinary entity-owned cargo, including its
        // destination. Changing the manifest alone must never add stock.
        static void inbound(GameTestHelper t,Factory160Tests.Site s) {
            var worker=s.next;
            var depot=CrewOrders.site(s.l,s.team,"仓库");
            var point=new CompoundTag();
            point.putString("Dimension",s.l.dimension().location().toString());
            point.putLong("Pos",depot.asLong());
            var delivery=new CompoundTag();
            delivery.put("HaulDestination",point);
            var kind=new ItemStack(Items.COPPER_INGOT,3);
            delivery.put("HeldStack",kind.save(s.l.registryAccess()));
            var original=new CompoundTag();
            worker.jobs.save(original,s.l.registryAccess());
            var member=s.team.hands.get(worker.getUUID());
            var before=member.profession;
            var old=s.team.strongbox;
            try {
                member.profession=BandData.Profession.HAULER;
                worker.jobs.load(delivery,s.l.registryAccess());
                var work=new FactoryLine(s.l,s.lead,s.team,s.job().copy());
                work.job.putBoolean("Active",true);
                var quote=new CompoundTag();
                quote.putString("Recipe","press");
                quote.put("Output",kind.copyWithCount(1).save(s.l.registryAccess()));
                quote.putInt("Required",3);
                quote.putLong("ExpectedEU",600);
                quote.putInt("BaseTime",300);
                t.assertTrue(!FactoryPlan.awaitMaterial(work,quote),"Unassigned hauler depot");
                s.team.strongbox=net.minecraft.core.GlobalPos.of(s.l.dimension(),depot);
                t.assertTrue(FactoryPlan.awaitMaterial(work,quote) && worker.jobs.incoming(worker,s.team,depot,kind)==3
                        && s.box.countItem(Items.COPPER_INGOT)==0,"Inbound cargo lost or miscounted");
                com.mojang.logging.LogUtils.getLogger().info("BAND212_INBOUND_OK neo carrier=3 unauthorised=false depot=0");
            } finally {
                s.team.strongbox=old;
                member.profession=before;
                worker.jobs.load(original,s.l.registryAccess());
            }
        }

        static void grid(GameTestHelper t) {
            Factory210Checks.run(t,GTMachines.WIREMILL[1].defaultBlockState(),GTMachines.TRANSFORMER[1].defaultBlockState(),
                    GTMachines.COMBUSTION[2].defaultBlockState(),GTMachines.COMPRESSOR[1].defaultBlockState(),
                    GTMachines.ALLOY_SMELTER[1].defaultBlockState());
        }

        static void checkSupply(GameTestHelper t,BlockPos at,UUID owner) {
            var level=t.getLevel();
            var source=at.west();
            level.setBlockAndUpdate(at,GTMachines.ALLOY_SMELTER[1].defaultBlockState());
            level.setBlockAndUpdate(source,GTMachines.COMBUSTION[1].defaultBlockState());
            var machine=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
            var generator=(SimpleGeneratorMachine)MetaMachine.getMachine(level,source);
            machine.setFrontFacing(Direction.NORTH);
            generator.setFrontFacing(Direction.WEST);
            var reversed=new FactoryPower(level,machine,owner,p->true);
            t.assertTrue(reversed.apply(32).contains("核对朝向"),"Reversed generator was overlooked");
            generator.setFrontFacing(Direction.EAST);
            var supply=new FactoryPower(level,machine,owner,p->true);
            t.assertTrue(supply.apply(128).contains("低于配方") && supply.apply(32).contains("储能为零"),
                    "Voltage and empty buffer were conflated");
            generator.energyContainer.setEnergyStored(128);
            var charged=new FactoryPower(level,machine,owner,p->true);
            t.assertTrue(charged.apply(32).contains("有储能") && generator.energyContainer.getEnergyStored()==128
                    && machine.energyContainer.getEnergyStored()==0,"Power inspection altered the circuit");
            generator.setOwnerUUID(UUID.randomUUID());
            String hidden=new FactoryPower(level,machine,owner,p->true).apply(32);
            t.assertTrue(hidden.contains("未核实") && !hidden.contains(source.toShortString()) && !hidden.contains("有储能"),
                    "Foreign generator was inspected");
            level.removeBlock(source,false);
            level.removeBlock(at,false);
        }

        static void run(GameTestHelper t) {
            var s=new Factory160Tests.Site(t,302);
            var level=s.l;
            var team=s.team;
            checkSupply(t,s.pad.east(4).south(3),team.commander);
            var box=s.box;
            var sample=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:bronze_ingot")));
            var nugget=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:tin_nugget"));
            var hint=FactoryAdvice.preview(level,sample,new String[]{"推演","4"});
            var tin=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:tin_ingot")));
            String press=FactoryAdvice.preview(level,tin,new String[]{"推演","1"});
            t.assertTrue(press.contains("压缩机") && press.contains("×9"),"No nine-nugget upstream recipe "+press);
            t.assertTrue(hint.contains("合金炉") && hint.contains("EU") && hint.contains("产 4") && sample.getCount()==1
                    && !team.workOrder.contains("Job"),"Preview consumed the sample or dispatched a job "+hint);
            var catalogue=FactoryAdvice.guide(level,java.util.List.of(
                    new FactoryGuide.Station<>(com.gregtechceu.gtceu.data.recipe.GTRecipeTypes.COMPRESSOR_RECIPES,
                            "press",32L,2048L,0L,ItemStack.EMPTY,java.util.Map.of()),
                    new FactoryGuide.Station<>(com.gregtechceu.gtceu.data.recipe.GTRecipeTypes.ALLOY_SMELTER_RECIPES,
                            "alloy",32L,0L,0L,ItemStack.EMPTY,java.util.Map.of())));
            var survey=new CompoundTag();
            survey.putUUID("Id",UUID.randomUUID());
            var bits=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_nugget")),27);
            new FactoryTrace(java.util.List.of(new FactoryTrace.Stock(bits,27),
                    new FactoryTrace.Stock(new ItemStack(nugget,9),9)),catalogue).diagnose(survey,sample,4,12,0,"");
            var report=survey.getCompound("FactoryTrace");
            var flags=report.getCompound("Causes");
            t.assertTrue(flags.getBoolean("Power") && !flags.getBoolean("Need") && !flags.getBoolean("Build")
                            && report.getString("Route").split("press",-1).length==3
                            && hint.contains("/copper_ingot_and_tin_ingot_into_bronze"),
                    "Stocked precursor route was missed "+report+" "+hint+" "+catalogue.options(sample).stream()
                            .map(s0->s0.rule().id()).toList());
            var machines=new SimpleTieredMachine[3];
            for (int i=0;i<3;i++) {
                var pos=s.pad.east(2).south(i-1);
                var def=i==0?com.gregtechceu.gtceu.data.machine.GTMachines.COMPRESSOR[1]
                        :com.gregtechceu.gtceu.data.machine.GTMachines.ALLOY_SMELTER[1];
                level.setBlockAndUpdate(pos,def.defaultBlockState());
                var m=(SimpleTieredMachine)MetaMachine.getMachine(level,pos);
                String key=i==0?"机器":"机器"+(i+1);
                CrewOrders.bind(team.workOrder,key,level,pos,Direction.UP);
                team.workOrder.getCompound(key).putUUID("Issuer",team.commander);
                m.energyContainer.setEnergyStored(i==0?m.energyContainer.getEnergyCapacity():0);
                if (i!=0) m.getRecipeLogic().setWorkingEnabled(false);
                machines[i]=m;
            }
            box.setItem(0,new ItemStack(Items.COPPER_INGOT,3));
            box.setItem(1,new ItemStack(nugget,8));
            CrewOrders.submit(level,team,team.commander,sample,4,0,2);
            var id=s.job().getUUID("Id");
            int[] phase={0};
            long[] source={24000},stopped={0};
            UUID[] paid={null};
            t.onEachTick(()->{
                var j=s.job();
                var trace=j.getCompound("FactoryTrace");
                var causes=trace.getCompound("Causes");
                var lot=j.getCompound("Lot");
                if (phase[0]==0 && !trace.isEmpty()) {
                    t.assertTrue(trace.getString("Advice").contains("邻面"),"Factory report missed supply diagnosis "+trace);
                    t.assertTrue(causes.getBoolean("Switch") && causes.getBoolean("Power") && causes.getBoolean("Need")
                            && trace.getString("Advice").contains("×1") && box.countItem(nugget)==8 && box.countItem(Items.COPPER_INGOT)==3
                            && lot.isEmpty(),"Missing independent causes or early withdrawal "+trace);
                    for (int i=1;i<3;i++) machines[i].getRecipeLogic().setWorkingEnabled(true);
                    phase[0]=1;
                    s.reload();
                }
                if (phase[0]>0) for (var m:machines)
                    if (source[0]>0) source[0]-=m.energyContainer.changeEnergy(Math.min(32,source[0]));
                if (phase[0]==1 && causes.getBoolean("Need") && !causes.getBoolean("Power") && !causes.getBoolean("Switch")) {
                    t.assertTrue(box.countItem(nugget)==8 && lot.isEmpty(),"Restarted without final nugget");
                    box.setItem(1,new ItemStack(nugget,9));
                    phase[0]=2;
                }
                if (phase[0]==2 && lot.contains("Recipe")) {
                    String summary=j.getString("Alternatives");
                    t.assertTrue("机器".equals(lot.getString("Key")) && summary.contains("备选") && summary.contains("搬运直线")
                            && summary.contains("分工序") && id.equals(j.getUUID("Id")),"Wrong first step or lost comparison "+j);
                    phase[0]=3;
                }
                if (phase[0]<3 || j.getInt("Cycles")!=1 || !j.hasUUID("Ticket")) return;
                var machine=machines["机器2".equals(lot.getString("Key"))?1:2];
                var logic=machine.getRecipeLogic();
                var ticket=j.getUUID("Ticket");
                if (phase[0]==3 && logic.getProgress()>=4) {
                    paid[0]=ticket;
                    logic.setWorkingEnabled(false);
                    phase[0]=4;
                }
                if (phase[0]==4 && j.getCompound("StalledLot").hasUUID("Ticket")) {
                    var stall=j.getCompound("StalledLot");
                    t.assertTrue(stall.getString("Balance").contains("实投 4 件") && !stall.getBoolean("Conflict")
                            && stall.getString("Response").contains("手动停机") && lot.getList("Rows",10).size()>=2,
                            "Missing multi-input reconciliation "+stall);
                    stopped[0]=level.getGameTime();
                    phase[0]=5;
                    s.reload();
                }
                if (phase[0]==5 && level.getGameTime()-stopped[0]>=65) {
                    t.assertTrue(ticket.equals(paid[0]) && s.sink.isEmpty() && box.isEmpty(),"Changed paid lot while stalled "+j);
                    logic.setWorkingEnabled(true);
                    phase[0]=6;
                }
            });
            t.succeedWhen(()->{
                var j=s.job();
                var rec=j.getCompound("StalledLot");
                t.assertTrue(phase[0]==6 && !j.getBoolean("Active") && id.equals(j.getUUID("Id")) && j.getInt("Cycles")==2
                        && rec.hasUUID("Ticket") && rec.getUUID("Ticket").equals(paid[0]) && rec.getInt("Actual")==4
                        && j.getCompound("FactoryTrace").contains("Verified")
                        && j.getCompound("FactoryTrace").getInt("PowerReceived")==4 && sample.getCount()==1
                        && box.isEmpty() && s.sink.countItem(sample.getItem())==4,"Bronze phase="+phase[0]+" "+j);
                com.mojang.logging.LogUtils.getLogger().info("BAND180_BRONZE_OK version=neo faults=3 orders=1 cycles=2 bronze=4");
                s.done();
            });
        }
    }
}
