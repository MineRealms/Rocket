package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Factory160Tests {
    static final class Site {
        final Band team=new Band(UUID.randomUUID());
        final ServerLevel l;
        final BlockPos pad;
        final HandEntity lead,next;
        final Container box,second,sink;
        Site(GameTestHelper t,int y) {
            l=t.getLevel();
            pad=t.absolutePos(new BlockPos(4,0,4)).atY(y);
            for (var p:BlockPos.betweenClosed(pad.offset(-5,-1,-5),pad.offset(5,-1,5))) {
                l.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
                for (int i=1;i<=4;i++) l.setBlockAndUpdate(p.above(i),Blocks.AIR.defaultBlockState());
                l.setBlockAndUpdate(p.above(5),Blocks.GLASS.defaultBlockState());
            }
            BandData.get(l).add(team);
            box=barrel("仓库",pad.west(2));
            second=barrel("仓库2",pad.north(2));
            sink=barrel("交付箱",pad.south(2));
            lead=hire(pad,Profession.TRADER);
            next=hire(pad.east(),Profession.WARDEN);
            team.workOrder.putUUID("First",lead.getUUID());
            team.workOrder.putUUID("Second",next.getUUID());
        }
        private HandEntity hire(BlockPos pos,Profession type) {
            var h=(HandEntity)EntityType.VILLAGER.create(l);
            var member=new Member("值班",type,TradeTheme.FIELD);
            BandData.get(l).addHand(team,h.getUUID(),member);
            h.moveTo(pos,0,0);
            h.syncBand(team,member);
            h.setHealth(h.getMaxHealth());
            l.addFreshEntity(h);
            return h;
        }
        private Container barrel(String key,BlockPos at) {
            l.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
            bind(key,at);
            return BandService.container(l,GlobalPos.of(l.dimension(),at));
        }
        void bind(String key,BlockPos at) {
            CrewOrders.bind(team.workOrder,key,l,at,Direction.UP);
            team.workOrder.getCompound(key).putUUID("Issuer",team.commander);
        }
        CompoundTag job() {return team.workOrder.getCompound("Job");}
        void reload() {
            var b=BandData.load(BandData.get(l).save(new CompoundTag())).owned(team.commander);
            team.workOrder.put("Job",b.workOrder.getCompound("Job"));
        }
        void done() {
            for (var h:List.of(lead,next)) {
                BandData.get(l).removeHand(team,h.getUUID());
                h.discard();
            }
            BandData.get(l).removeEmptyBand(team);
        }
    }

    @GameTest(template="job_yard",batch="neo_factory160_stock",timeoutTicks=700)
    public static void stockShortfallUsesOnlyPermittedInventory(GameTestHelper t) {
        var s=new Site(t,236);
        s.sink.setItem(0,new ItemStack(Items.COPPER_INGOT,4));
        s.box.setItem(0,new ItemStack(Items.COPPER_INGOT,7));
        var sample=new ItemStack(Items.COPPER_INGOT);
        var keep=FactoryLine.row(s.l,"仓库",sample);
        keep.putString("Source","仓库");
        keep.put("Kind",sample.save(s.l.registryAccess()));
        keep.putInt("Count",1);
        var list=new net.minecraft.nbt.ListTag();
        list.add(keep);
        s.team.workOrder.put("Keep",list);
        CrewOrders.submit(s.l,s.team,s.team.commander,sample,10,5,1);
        var mark=s.team.workOrder.getCompound("仓库");
        mark.putUUID("Issuer",UUID.randomUUID());
        t.runAfterDelay(35,()->{
            t.assertTrue(s.sink.countItem(Items.COPPER_INGOT)==4 && s.box.countItem(Items.COPPER_INGOT)==7,
                    "Stock taken after permission was revoked");
            mark.putUUID("Issuer",s.team.commander);
        });
        t.succeedWhen(()->{
            t.assertTrue(!s.job().getBoolean("Active") && s.sink.countItem(Items.COPPER_INGOT)==10
                    && s.box.countItem(Items.COPPER_INGOT)==1 && !s.lead.getPersistentData().contains(CrewOrders.BAG),
                    "Reserve or receipt mismatch "+s.job());
            t.assertTrue(cn.minerealms.astracivilization.storage.NpcLifeMap.cost(s.lead,"格雷交货")<0
                    && cn.minerealms.astracivilization.storage.NpcLifeMap.cost(s.next,"格雷交货")==0,
                    "Delivery credited the wrong worker");
            com.mojang.logging.LogUtils.getLogger().info("BAND160_STOCK_OK version=neo reserve=1 delivery=10");
            s.done();
        });
    }

    @GameTest(template="job_yard",batch="neo_factory160_stock",timeoutTicks=240)
    public static void stockAlreadyPresentIsNotAWorkerDelivery(GameTestHelper t) {
        var s=new Site(t,232);
        s.sink.setItem(0,new ItemStack(Items.COPPER_INGOT,4));
        CrewOrders.submit(s.l,s.team,s.team.commander,new ItemStack(Items.COPPER_INGOT),4,0,1);
        t.assertTrue(s.job().getBoolean("Active"),"Order setup");
        t.succeedWhen(()->{
            t.assertTrue(!s.job().getBoolean("Active") && s.job().getInt("Count")==4,"Waiting for stock check");
            t.assertTrue(s.sink.countItem(Items.COPPER_INGOT)==4 && s.box.isEmpty()
                    && cn.minerealms.astracivilization.storage.NpcLifeMap.cost(s.lead,"格雷交货")==0,
                    "A stock check earned delivery experience");
            s.done();
        });
    }

    @GameTest(template="job_yard",batch="neo_factory160_mixed",timeoutTicks=1800)
    public static void mixedBatchRetainsCustodyAndCompletes(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.mixed(t);
    }

    @GameTest(template="job_yard",batch="neo_factory160_cascade",timeoutTicks=2600)
    public static void upstreamAndSurplusRecountAfterBlackout(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.cascade(t);
    }

    @GameTest(template="job_yard",batch="neo_factory160_watch_structure",timeoutTicks=240)
    public static void fluidInspectionAndUnformedController(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.structure(t);
    }

    @GameTest(template="job_yard",batch="neo_factory160_watch_flow",timeoutTicks=1300)
    public static void routeChecksActualSteps(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.fluid(t);
    }

    // GT validates structure patterns on a real-time worker. A headless
    // GameTestServer advances thousands of logical ticks while it waits.
    @GameTest(template="job_yard",batch="neo_factory160_watch_oven",timeoutTicks=20000)
    public static void cokeOvenAfterPlayerResealsCasing(GameTestHelper t) {
        if (!CrewOrders.gt()) {t.succeed();return;}
        Machines.oven(t);
    }

    private static final class Machines {
        static void oven(GameTestHelper t) {
            var s=new Site(t,281);
            // Only one inspector is assigned. Keep the idle relief hand
            // out of the sight line during the asynchronous structure test.
            s.next.moveTo(s.pad.west(3).south(3),0,0);
            s.next.setNoAi(true);
            var pos=s.pad.east(2);
            s.l.setBlockAndUpdate(pos,com.gregtechceu.gtceu.data.machine.GTMultiMachines.COKE_OVEN.defaultBlockState());
            var oven=(com.gregtechceu.gtceu.common.machine.multiblock.primitive.CokeOvenMachine)
                    com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(s.l,pos);
            oven.setFrontFacing(Direction.WEST);
            var brick=com.gregtechceu.gtceu.data.block.GTBlocks.CASING_COKE_BRICKS.get().defaultBlockState();
            var hole=pos.east(2).north();
            for (var p:BlockPos.betweenClosed(pos.north().below(),pos.east(2).south().above())) {
                if (!p.equals(pos) && !p.equals(pos.east()) && !p.equals(hole)) s.l.setBlockAndUpdate(p,brick);
            }
            MachineWatch.add(s.l,s.team,s.team.commander,pos);
            MachineWatch.start(s.l,s.team,s.team.commander);
            var route=s.team.workOrder.getCompound("Inspection");
            boolean[] steps={false,false};
            t.onEachTick(()->{
                if (!steps[0] && route.getString("State").contains("未成型")) {
                    t.assertTrue(!oven.isFormed() && s.l.isEmptyBlock(hole) && !route.contains("Read"),"Inspector changed the casing");
                    // External operator repairs the casing. Only GT can verify and form it.
                    s.l.setBlockAndUpdate(hole,brick);
                    steps[0]=true;
                }
                if (steps[0] && !steps[1] && oven.isFormed() && route.contains("Read")) {
                    t.assertTrue(oven.importItems.insertItem(0,new ItemStack(Items.COAL),false).isEmpty(),"Coal rejected");
                    steps[1]=true;
                    long started=s.l.getGameTime();
                    t.runAfterDelay(1100,()->t.assertTrue(route.getInt("Step")==1,
                            "Formed oven cycle did not sign within 1100 ticks "+started+" "+route+" "+oven.getRecipeLogic().getStatus()
                                    +" inspector="+s.lead.position()+" inReach="+HandStorage.inReach(s.l,s.lead,pos)));
                }
            });
            t.succeedWhen(()->{
                var sign=route.getList("Signed",10).getCompound(0);
                var out=oven.exportItems.getStackInSlot(0);
                var liquid=oven.exportFluids.getFluidInTank(0);
                t.assertTrue(steps[1] && oven.isFormed() && route.getInt("Step")==1 && !route.getBoolean("Active")
                        && MachineWatch.report(route).contains("复查通过")
                        && !out.isEmpty() && !liquid.isEmpty() && sign.getList("Products",10).size()==2
                        && sign.getString("Text").contains(liquid.getAmount()+" mB") && s.l.getBlockState(hole).is(brick.getBlock())
                        && !s.lead.getPersistentData().contains(CrewOrders.BAG),"Oven "+route+" formed="+oven.isFormed()
                        +" output="+out+" liquid="+liquid+" status="+oven.getRecipeLogic().getStatus());
                com.mojang.logging.LogUtils.getLogger().info("BAND160_OVEN_OK version=neo formed=true coal=1 product={} mb={}",out,liquid.getAmount());
                s.done();
            });
        }

        static void structure(GameTestHelper t) {
            var s=new Site(t,262);
            var at=s.pad.east(2);
            s.l.setBlockAndUpdate(at,com.gregtechceu.gtceu.data.machine.GTMultiMachines.ELECTRIC_BLAST_FURNACE.defaultBlockState());
            MachineWatch.add(s.l,s.team,s.team.commander,at);
            MachineWatch.start(s.l,s.team,s.team.commander);
            t.succeedWhen(()->{
                var r=s.team.workOrder.getCompound("Inspection");
                t.assertTrue(r.getString("State").contains("未成型") && r.getInt("Step")==0
                        && r.getList("Signed",10).isEmpty() && r.getBoolean("Active"),"Unformed inspection "+r);
                com.mojang.logging.LogUtils.getLogger().info("BAND160_STRUCTURE_OK version=neo formed=false signatures=0");
                s.done();
            });
        }

        static void fluid(GameTestHelper t) {
            var s=new Site(t,270);
            // The inactive relief hand otherwise starts in this inspector's
            // aisle. A shove between the reading and GT's completion hook can
            // put the second canner behind the first, losing the live sighting.
            s.next.moveTo(s.pad.west(3).south(3),0,0);
            s.next.setNoAi(true);
            s.lead.moveTo(s.pad.east(),0,0);
            var a=s.pad.east(2).south();
            var b=s.pad.east(2).north();
            for (var pos:List.of(a,b)) {
                s.l.setBlockAndUpdate(pos,com.gregtechceu.gtceu.data.machine.GTMachines.CANNER[1].defaultBlockState());
                MachineWatch.add(s.l,s.team,s.team.commander,pos);
            }
            var first=FactoryGT.machine(s.l,a,s.team.commander);
            var second=FactoryGT.machine(s.l,b,s.team.commander);
            var route=s.team.workOrder.getCompound("Inspection");
            MachineWatch.start(s.l,s.team,s.team.commander);
            long[] charged={4096,4096};
            boolean[] loaded={false,false};
            var execute=net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
            t.onEachTick(()->{
                if (charged[0]>0) charged[0]-=first.energyContainer.changeEnergy(Math.min(32,charged[0]));
                if (charged[1]>0) charged[1]-=second.energyContainer.changeEnergy(Math.min(32,charged[1]));
                if (!loaded[0] && route.contains("Read") && HandStorage.inReach(s.l,s.lead,a)) {
                    t.assertTrue(first.importItems.insertItem(0,new ItemStack(Items.WATER_BUCKET),false).isEmpty(),"Water rejected");
                    loaded[0]=true;
                }
                if (!loaded[1] && route.getInt("Step")==1 && route.contains("Read") && HandStorage.inReach(s.l,s.lead,b)) {
                    t.assertTrue(route.getList("Signed",10).getCompound(0).getString("Text").contains("1000 mB"),
                            "Fluid signature missing "+route.getInt("Step"));
                    var water=first.exportFluids.drain(1000,execute);
                    var bucket=first.exportItems.extractItem(0,1,false);
                    t.assertTrue(water.getAmount()==1000 && bucket.is(Items.BUCKET)
                            && second.importFluids.fill(water,execute)==1000
                            && second.importItems.insertItem(0,bucket,false).isEmpty(),"Watcher moved external feed");
                    loaded[1]=true;
                }
            });
            t.succeedWhen(()->{
                t.assertTrue(loaded[1] && route.getInt("Step")==2 && !route.getBoolean("Active")
                        && route.getList("Signed",10).size()==2 && second.exportItems.getStackInSlot(0).is(Items.WATER_BUCKET)
                        && FactoryGT.receipt(s.l,a).isEmpty() && FactoryGT.receipt(s.l,b).isEmpty()
                        && !s.lead.getPersistentData().contains(CrewOrders.BAG),"Route step="+route.getInt("Step")
                        +" feed="+loaded[0]+"/"+loaded[1]+" worker="+s.lead.position()
                        +" second="+second.getRecipeLogic().getStatus()+" input="+second.importItems.getStackInSlot(0)
                        +" mB="+second.importFluids.getFluidInTank(0).getAmount()+" output="+second.exportItems.getStackInSlot(0)
                        +" state="+route.getString("State"));
                com.mojang.logging.LogUtils.getLogger().info("BAND160_FLUID_OK version=neo sites=2 signatures=2 mb=1000");
                s.done();
            });
        }

        static void mixed(GameTestHelper t) {
            var s=new Site(t,244);
            var bronze=gt("bronze_ingot");
            var tin=gt("tin_ingot");
            var at=s.pad.east(2);
            s.l.setBlockAndUpdate(at,com.gregtechceu.gtceu.data.machine.GTMachines.ALLOY_SMELTER[1].defaultBlockState());
            var m=FactoryGT.machine(s.l,at,s.team.commander);
            m.energyContainer.setEnergyStored(0);
            s.bind("机器",at);
            s.box.setItem(0,new ItemStack(Items.COPPER_INGOT,3));
            s.second.setItem(0,new ItemStack(tin));
            CrewOrders.submit(s.l,s.team,s.team.commander,new ItemStack(bronze),4,1,1);
            long[] supply={8192};
            var probe=new net.neoforged.neoforge.items.ItemStackHandler(1);
            var materials=new net.minecraft.nbt.ListTag();
            materials.add(FactoryLine.row(s.l,"仓库",new ItemStack(Items.COPPER_INGOT,3)));
            materials.add(FactoryLine.row(s.l,"仓库2",new ItemStack(tin)));
            t.assertTrue(!FactoryPlan.fits(new FactoryLine(s.l,s.lead,s.team,s.job()),probe,materials)
                    && probe.getStackInSlot(0).isEmpty(),"Mixed rows shared a single slot or probe wrote to it");
            boolean[] observed=new boolean[5];
            var outside=new net.minecraft.world.SimpleContainer(1);
            t.onEachTick(()->{
                var j=s.job();
                if (j.isEmpty()) return;
                if (!observed[0] && j.getString("Reason").contains("储能不足")) {
                    t.assertTrue(s.box.countItem(Items.COPPER_INGOT)==3 && s.second.countItem(tin)==1,
                            "Charged raw stock before restart");
                    m.energyContainer.setEnergyStored(m.energyContainer.getEnergyCapacity());
                    observed[0]=true;
                }
                if (observed[0] && supply[0]>0) supply[0]-=m.energyContainer.changeEnergy(Math.min(32,supply[0]));
                if (observed[0] && !observed[1] && j.getInt("Loaded")==2) {
                    var role=j.getCompound("A");
                    s.lead.setHealth(3);
                    s.next.moveTo(s.lead.position());
                    var now=s.l.getGameTime();
                    var mark=s.team.workOrder.getCompound("仓库");
                    mark.putUUID("Issuer",UUID.randomUUID());
                    t.assertTrue(!FactoryLine.relief(s.l,s.team,s.next,j,role),"Material authority bypass");
                    mark.putUUID("Issuer",s.team.commander);
                    t.assertTrue(FactoryLine.relief(s.l,s.team,s.next,j,role) && !s.lead.getPersistentData().contains(CrewOrders.BAG)
                            && s.next.getPersistentData().getCompound(CrewOrders.BAG).getList("Cargo",10).size()==2,
                            "Failed mixed handover at "+now+" "+j);
                    var id=j.getUUID("Id");
                    s.reload();
                    t.assertTrue(s.job().getUUID("Id").equals(id) && s.job().getInt("Loaded")==2,"Resume lost item ownership");
                    observed[1]=true;
                }
                if (!observed[2] && j.hasUUID("Ticket")) {
                    t.assertTrue(j.getUUID("Ticket").equals(FactoryGT.receipt(s.l,at).getUUID("Ticket")),"Receipt absent");
                    s.reload();
                    s.team.workOrder.putBoolean("Paused",true);
                    // A paused hand otherwise resumes its normal patrol. Keep it on the
                    // elevated test platform while the independent machine finishes.
                    s.team.order=Order.STAY;
                    observed[2]=true;
                }
                if (observed[2] && !observed[3] && FactoryGT.receipt(s.l,at).getBoolean("Done")) {
                    var out=m.exportItems.extractItem(0,1,false);
                    t.assertTrue(out.is(bronze) && out.getCount()==1,"No real item available to transfer");
                    outside.setItem(0,out);
                    s.team.workOrder.remove("Paused");
                    s.team.order=Order.WORK;
                    observed[3]=true;
                }
                if (observed[3] && !observed[4] && j.getString("Reason").contains("暂停签收")) {
                    var remaining=m.exportItems.getStackInSlot(0).copy();
                    t.assertTrue(remaining.getCount()==3 && remaining.is(bronze) && s.sink.isEmpty()
                            && j.getInt("Cycles")==0 && j.hasUUID("Ticket"),"Signed after external draw");
                    // Return the same test item taken before signature, no new stock.
                    remaining.grow(outside.removeItem(0,1).getCount());
                    m.exportItems.setStackInSlot(0,remaining);
                    observed[4]=true;
                }
            });
            t.succeedWhen(()->{
                var job=s.job();
                t.assertTrue(observed[0] && observed[1] && observed[2] && observed[4] && outside.isEmpty() && !job.getBoolean("Active") && job.getInt("Cycles")==1
                        && job.getString("BatchEvidence").contains("实投 4") && s.box.isEmpty() && s.second.isEmpty()
                        && s.sink.countItem(bronze)==4 && FactoryGT.receipt(s.l,at).isEmpty(),
                        Arrays.toString(observed)+" "+job+" "+FactoryGT.receipt(s.l,at));
                com.mojang.logging.LogUtils.getLogger().info("BAND160_MIXED_OK version=neo copper=3 tin=1 bronze=4 cycles=1");
                s.done();
            });
        }

        static void cascade(GameTestHelper t) {
            var s=new Site(t,253);
            var bronze=gt("bronze_ingot");
            var tin=gt("tin_ingot");
            var pressAt=s.pad.east(2).north(2);
            var alloyAt=s.pad.east(2);
            s.l.setBlockAndUpdate(pressAt,com.gregtechceu.gtceu.data.machine.GTMachines.COMPRESSOR[1].defaultBlockState());
            s.l.setBlockAndUpdate(alloyAt,com.gregtechceu.gtceu.data.machine.GTMachines.ALLOY_SMELTER[1].defaultBlockState());
            s.bind("机器",alloyAt);
            s.bind("机器2",pressAt);
            var finished=s.barrel("成品仓",s.pad.west(2).south(2));
            var press=FactoryGT.machine(s.l,pressAt,s.team.commander);
            var alloy=FactoryGT.machine(s.l,alloyAt,s.team.commander);
            press.energyContainer.setEnergyStored(press.energyContainer.getEnergyCapacity());
            alloy.energyContainer.setEnergyStored(alloy.energyContainer.getEnergyCapacity());
            long[] charge={8192,8192};
            s.box.setItem(0,new ItemStack(Items.COPPER_INGOT,3));
            s.second.setItem(0,new ItemStack(gt("tin_nugget"),9));
            CrewOrders.submit(s.l,s.team,s.team.commander,new ItemStack(bronze),3,0,2);
            boolean[] seen=new boolean[3];
            t.onEachTick(()->{
                var j=s.job();
                if (charge[0]>0) charge[0]-=press.energyContainer.changeEnergy(Math.min(32,charge[0]));
                if (j.getInt("Cycles")==0 && j.getString("Plan").contains(" → ")) {
                    t.assertTrue("机器2".equals(j.getCompound("Lot").getString("Key")),"Wrong prerequisite "+j);
                    seen[0]=true;
                }
                if (j.getInt("Cycles")==1 && !seen[1] && s.box.countItem(tin)==1) {
                    t.assertTrue(s.box.countItem(Items.COPPER_INGOT)==3 && s.second.isEmpty(),"Prior step split the wrong stock");
                    alloy.energyContainer.setEnergyStored(0);
                    s.reload();
                    seen[1]=true;
                }
                if (seen[1] && !seen[2] && j.getString("Reason").contains("储能不足")) {
                    t.assertTrue(j.getInt("Cycles")==1 && s.box.countItem(tin)==1 && s.box.countItem(Items.COPPER_INGOT)==3,
                            "Prerequisite repeated or input charged while offline "+j);
                    seen[2]=true;
                }
                if (seen[2] && charge[1]>0) charge[1]-=alloy.energyContainer.changeEnergy(Math.min(32,charge[1]));
            });
            t.succeedWhen(()->{
                var j=s.job();
                t.assertTrue(seen[0] && seen[1] && seen[2] && !j.getBoolean("Active") && j.getInt("Cycles")==2
                        && s.sink.countItem(bronze)==3 && finished.countItem(bronze)==1 && s.box.isEmpty() && s.second.isEmpty()
                        && !s.lead.getPersistentData().contains(CrewOrders.BAG)
                        && FactoryGT.receipt(s.l,pressAt).isEmpty() && FactoryGT.receipt(s.l,alloyAt).isEmpty(),
                        Arrays.toString(seen)+" "+j);
                var proof=s.lead.getPersistentData().getCompound("AstraLifeMap").getCompound("Practice");
                t.assertTrue(proof.getCompound("格雷/机器").getInt("Proved")==1
                        && proof.getCompound("格雷/机器2").getInt("Proved")==1
                        && proof.getCompound("格雷交货").getInt("Proved")==1,
                        "Blackout or surplus credited a second operation "+proof);
                com.mojang.logging.LogUtils.getLogger().info("BAND160_CASCADE_OK version=neo nuggets=9 copper=3 delivery=3 surplus=1 cycles=2");
                s.done();
            });
        }

        private static Item gt(String name) {
            return BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:"+name));
        }
    }
}
