package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class DepotIndustryTests {
    private static CompoundTag setup(Factory160Tests.Site s) {
        var office=new CompoundTag();
        var base=new CompoundTag();
        var bases=new CompoundTag();
        var mark=s.team.workOrder.getCompound("仓库");
        base.put("仓库",mark.copy());
        s.team.workOrder.remove("仓库");
        bases.put(mark.getString("World"),base);
        office.put("Bases",bases);
        office.put("Rules",new ListTag());
        office.putBoolean("Run",true);
        s.team.workOrder.put("Office",office);
        return base;
    }

    private static CompoundTag rule(Factory160Tests.Site s,String mode,ItemStack item) {
        var rule=new CompoundTag();
        rule.putUUID("Id",UUID.randomUUID());
        rule.putUUID("Issuer",s.team.commander);
        rule.putString("Mode",mode);
        rule.put("Sample",item.save(s.l.registryAccess()));
        rule.put("Depot",PlanetSupply.base(s.team,s.l).getCompound("仓库").copy());
        rule.putInt("Rank",5);
        rule.putInt("Min",1);
        rule.putInt("Target",4);
        s.team.workOrder.getCompound("Office").getList("Rules",10).add(rule);
        return rule;
    }

    @GameTest(template="job_yard",batch="bandfolk_depot_fallback")
    public static void emptySeamUsesExistingOutputBarrel(GameTestHelper test) {
        var s=new Factory160Tests.Site(test,302);
        setup(s);
        var coal=new ItemStack(Items.COAL);
        var seam=rule(s,"采集",coal);
        seam.put("Seam",new ListTag());
        seam.putInt("Rank",9);
        var harvest=rule(s,"采收",coal);
        harvest.put("Destination",s.team.workOrder.getCompound("仓库2").copy());
        s.second.setItem(0,new ItemStack(Items.COAL,5));
        test.assertTrue(PlanetSupply.tick(s.l,s.lead,s.team) && s.second.countItem(Items.COAL)==1
                && s.box.isEmpty() && harvest.hasUUID("Worker"),"No physical collection from the authorized fallback");
        s.lead.load(s.lead.saveWithoutId(new CompoundTag()));
        harvest.putUUID("Issuer",UUID.randomUUID());
        PlanetSupply.tick(s.l,s.lead,s.team);
        test.assertTrue(s.box.isEmpty(),"Revoked order deposited goods");
        harvest.putUUID("Issuer",s.team.commander);
        PlanetSupply.tick(s.l,s.lead,s.team);
        test.assertTrue(s.box.countItem(Items.COAL)==4 && s.second.countItem(Items.COAL)==1
                && !harvest.hasUUID("Worker") && !PlanetSupply.tick(s.l,s.lead,s.team),"Invalid warehouse total after reload");
        s.done();
        test.succeed();
    }

    @GameTest(template="job_yard",batch="bandfolk_depot_jobs")
    public static void productionJobsKeepSeparateWorkersAndTargets(GameTestHelper test) {
        if (!CrewOrders.gt()) {test.succeed();return;}
        var s=new Factory160Tests.Site(test,302);
        var base=setup(s);
        var mark=s.pad.east(3);
        s.l.setBlockAndUpdate(mark,com.gregtechceu.gtceu.data.machine.GTMachines.COMPRESSOR[1].defaultBlockState());
        CrewOrders.bind(base,"机器",s.l,mark,Direction.UP);
        base.getCompound("机器").putUUID("Issuer",s.team.commander);
        var iron=rule(s,"生产",new ItemStack(Items.IRON_BLOCK));
        var coal=rule(s,"生产",new ItemStack(Items.COAL_BLOCK));
        test.assertTrue(PlanetSupply.tick(s.l,s.lead,s.team) && PlanetSupply.tick(s.l,s.next,s.team),"Parallel dispatch failed");
        var first=DepotIndustry.worker(s.team,s.lead);
        var second=DepotIndustry.worker(s.team,s.next);
        test.assertTrue(first!=null && second!=null && !first.getUUID("Id").equals(second.getUUID("Id"))
                && first.getUUID("BaseRule").equals(iron.getUUID("Id")) && second.getUUID("BaseRule").equals(coal.getUUID("Id")),
                "Two workers were assigned the same order");
        var saved=BandData.load(BandData.get(s.l).save(new CompoundTag())).owned(s.team.commander);
        test.assertTrue(DepotIndustry.worker(saved,s.lead).equals(first) && DepotIndustry.worker(saved,s.next).equals(second),
                "Reload merged the independent orders");
        s.box.setItem(0,new ItemStack(Items.IRON_BLOCK,4));
        s.box.setItem(1,new ItemStack(Items.COAL_BLOCK,4));
        s.next.moveTo(s.lead.position());
        PlanetSupply.tick(s.l,s.lead,s.team);
        PlanetSupply.tick(s.l,s.next,s.team);
        test.assertTrue(!first.getBoolean("Active") && !second.getBoolean("Active")
                && s.box.countItem(Items.IRON_BLOCK)==4 && s.box.countItem(Items.COAL_BLOCK)==4,"Existing stock was consumed twice");
        s.done();
        test.succeed();
    }

    @GameTest(template="job_yard",batch="bandfolk_depot_expansion")
    public static void compressorNeedsRealMachineAndCable(GameTestHelper test) {
        if (!CrewOrders.gt()) {test.succeed();return;}
        var s=new Factory160Tests.Site(test,302);
        var base=setup(s);
        var player=new FakePlayer(s.l,new GameProfile(s.team.commander,"DepotOwner"));
        var center=s.pad.east(3);
        var plot=new CompoundTag();
        plot.putUUID("Issuer",s.team.commander);
        plot.putLong("At",center.below().asLong());
        var plots=new ListTag();
        plots.add(plot);
        base.put("Plots",plots);
        var product=new ItemStack(Items.IRON_BLOCK);
        var line=rule(s,"扩产",product);
        test.assertTrue(DepotExpansion.design(line,product,"自动","LV",1)==null,"LV compressor blueprint unavailable");
        var plan=line.getList("Modules",10);
        for (int i=0;i<2;i++) {
            var key=ResourceLocation.parse(plan.getCompound(i).getString("Block"));
            var block=BuiltInRegistries.BLOCK.get(key);
            s.box.setItem(i,new ItemStack(block));
        }
        for (int i=0;i<2;i++) {
            s.lead.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(s.pad));
            test.assertTrue(DepotExpansion.step(s.l,s.lead,s.team,line,s.box,0,player),"No authorized pickup "+line);
            var bag=s.lead.getPersistentData().getCompound(PlanetSupply.BAG);
            var item=CrewOrders.stack(s.l,bag,"Item");
            var at=center.offset(net.minecraft.core.BlockPos.of(plan.getCompound(i).getLong("Offset")));
            s.lead.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(at.above()));
            test.assertTrue(DepotExpansion.place(s.l,s.lead,s.team,line,item,player) && item.isEmpty(),
                    "Failed to install a real block "+line);
            PlanetSupply.save(s.l,s.lead,s.team,line,bag,item);
        }
        test.assertTrue(line.getBoolean("Done") && s.box.isEmpty() && base.contains("机器")
                && FactoryGT.machine(s.l,center,s.team.commander)!=null,"Line did not register a commissioned machine");
        s.done();
        test.succeed();
    }

    @GameTest(template="job_yard",batch="bandfolk_depot_emergency")
    public static void emergencySuppliesAndPressureRecovery(GameTestHelper test) {
        if (!net.neoforged.fml.ModList.get().isLoaded("immersiveastra")) {test.succeed();return;}
        var s=new Factory160Tests.Site(test,302);
        var base=setup(s);
        var station=s.pad.east(3);
        var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:habitat_regulator"));
        s.l.setBlockAndUpdate(station,block.defaultBlockState());
        s.second.setItem(0,new ItemStack(Items.WATER_BUCKET));
        test.assertTrue(DepotCare.supply(s.l,station,s.second) && s.second.countItem(Items.BUCKET)==1
                && !DepotCare.supply(s.l,station,s.second),"Water bucket repeated or lost");
        var tank=s.l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK,station,Direction.UP);
        test.assertTrue(tank.getFluidInTank(1).getAmount()==1000,"Water was not committed to the controller");
        var state=new CompoundTag();
        state.putBoolean("Enabled",true);
        state.putBoolean("Safe",true);
        state.putInt("Pressure",80);
        DepotCare.sample(base,state,0);
        test.assertTrue(base.getBoolean("Suspended"),"Zero power failed to suspend");
        state.putInt("Energy",5000);
        DepotCare.sample(base,state,20);
        state.putInt("Pressure",70);
        DepotCare.sample(base,state,40);
        DepotCare.sample(base,state,60);
        DepotCare.sample(base,state,80);
        test.assertTrue(base.getBoolean("Suspended"),"Falling pressure was accepted");
        DepotCare.sample(base,state,100);
        test.assertTrue(!base.getBoolean("Suspended") && base.getInt("Recovered")==1,"No recovery after stable readings");
        state.putString("Need","水");
        DepotCare.sample(base,state,120);
        test.assertTrue(base.getString("Health").contains("缺水"),"The missing supply was not named: "+base.getString("Health"));
        state.remove("Need");
        state.putLong("Breach",station.asLong());
        state.putBoolean("Safe",false);
        DepotCare.sample(base,state,140);
        test.assertTrue(base.getBoolean("Suspended") && base.getString("Health").contains(station.toShortString()),
                "The breach was not located: "+base.getString("Health"));
        s.done();
        test.succeed();
    }
}
