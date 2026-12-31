package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

/** Regression drill driven by real world ticks. No player has to be logged in for replenishment. */
public final class OfficeChecks {
    private final ServerLevel level;
    private final BandData.Band band=new BandData.Band(UUID.randomUUID());
    private final CompoundTag book=band.workOrder;
    private final Set<ChunkPos> chunks=new HashSet<>();
    private final BlockPos pad=new BlockPos(552,221,408);
    private final List<SimpleTieredMachine> line=new ArrayList<>();
    private final Container stock,out,bench,market,tools;
    private final HandEntity a,b;
    private final net.neoforged.neoforge.fluids.capability.IFluidHandler tank;
    private final FakePlayer player;
    private boolean saved,stalled,working;
    private long started;
    private int phase;

    private static ItemStack ore(String kind) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:"+kind+"_tin_ore")));
    }

    public OfficeChecks(ServerLevel level) {
        this.level=level;
        for (var p:BlockPos.betweenClosed(pad.offset(-7,-1,-6),pad.offset(7,-1,6))) {
            var chunk=new ChunkPos(p);
            if (level.setChunkForced(chunk.x,chunk.z,true)) chunks.add(chunk);
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            for (int dy=1;dy<=4;dy++) level.setBlockAndUpdate(p.above(dy),Blocks.AIR.defaultBlockState());
        }
        BandData.get(level).add(band);
        stock=box(level,band,"仓库",pad.west(3),new ItemStack(Items.SNOW,2));
        stock.setItem(1,ore("crushed").copyWithCount(2));
        stock.setItem(2,new ItemStack(Items.BUCKET));
        out=box(level,band,"交付箱",pad.east(3),ItemStack.EMPTY);
        bench=box(level,band,Workshop.BOX,pad.south(4),new ItemStack(Items.EMERALD,25));
        market=box(level,band,Demand.MARKET,pad.south(4).east(),new ItemStack(Items.IRON_NUGGET,18));
        tools=box(level,band,"工具箱",pad.west(3).north(2),FactoryGT.tape());
        station("机器",pad.north(2),GTMachines.ORE_WASHER)
                .getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        station("机器6",pad.west(2).south(),GTMachines.EXTRACTOR);
        station("机器10",pad.east(2).north(2),GTMachines.COMPRESSOR).energyContainer.setEnergyStored(96);
        station("机器32",pad.west(4).south(2),GTMachines.CHEMICAL_REACTOR);
        var drum=pad.east(3).south(2);
        level.setBlockAndUpdate(drum,GTMachines.BRONZE_DRUM.defaultBlockState());
        CrewOrders.bind(book,"流体交付罐2",level,drum,Direction.UP);
        tank=net.neoforged.neoforge.fluids.FluidUtil.getFluidHandler(level,drum,Direction.UP).orElseThrow(IllegalStateException::new);
        var hatch=pad.north(2).west(2);
        level.setBlockAndUpdate(hatch,GTMachines.MAINTENANCE_HATCH.defaultBlockState());
        var repair=(IMaintenanceMachine)MetaMachine.getMachine(level,hatch);
        repair.setMaintenanceProblems(IMaintenanceMachine.NO_PROBLEMS);
        repair.setTimeActive(ConfigHolder.INSTANCE.machines.maintenanceCheckRate-10);
        CrewOrders.bind(book,"维护仓",level,hatch,Direction.UP);
        a=hand(level,band,pad.west(),BandData.Profession.FARMHAND);
        b=hand(level,band,pad.east(),BandData.Profession.TRADER);
        player=new FakePlayer(level,new GameProfile(band.commander,"PlannerQA"));
        player.moveTo(pad,0,0);
        Demand.configure(band,band.commander,new String[]{"采购","2","18"},new ItemStack(Items.IRON_NUGGET));
        configure(ItemStack.EMPTY,"保电 30");
        configure(ItemStack.EMPTY,"预算 18");
        configure(ore("purified"),"物品 1 1 8");
        configure(new ItemStack(Items.IRON_INGOT),"物品 1 1 4");
        var simulated=office().getList("Rules",10).getCompound(0).copy();
        FactoryOffice.observe(simulated,8,100);
        FactoryOffice.observe(simulated,6,200);
        if (FactoryOffice.estimate(simulated,72000)!=1 || simulated.getInt("Stock")!=6)
            throw new IllegalStateException("offline forecast");
        started=level.getGameTime();
    }

    public UUID owner() { return band.commander; }
    public void ship(BlockPos at) {
        player.moveTo(at.getX()+0.5,at.getY()+1,at.getZ()+0.5,0,90);
        stock.setItem(20,new ItemStack(Items.GOLD_INGOT,6));
        configure(new ItemStack(Items.GOLD_INGOT),"航线 9");
        if (office().getList("Rules",10).size()!=3) throw new IllegalStateException("missing freight rule");
    }

    private CompoundTag office() { return book.getCompound("Office"); }
    private void configure(ItemStack sample,String args) {
        player.setItemInHand(InteractionHand.MAIN_HAND,sample);
        String result=FactoryOffice.configure(player,band,("工厂 "+args).split(" "));
        if (!result.startsWith("工厂运行") && !result.startsWith("工厂停派")) throw new IllegalStateException(result);
    }
    private SimpleTieredMachine station(String key,BlockPos at,MachineDefinition[] family) {
        level.setBlockAndUpdate(at,family[1].defaultBlockState());
        var m=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
        m.energyContainer.setEnergyStored(m.energyContainer.getEnergyCapacity());
        line.add(m);
        CrewOrders.bind(book,key,level,at,Direction.UP);
        return m;
    }

    public String status() {
        return "phase="+phase+" saved="+saved+" stalled="+stalled+" held="+a.jobs.freight+"/"+b.jobs.freight+" "
                +FactoryOffice.report(office())+" "+FactoryFleet.summary(book.getCompound("Job"));
    }

    public boolean finished() {
        var board=book.getCompound("Job");
        long elapsed=level.getGameTime()-started;
        if (elapsed%250==0) com.mojang.logging.LogUtils.getLogger().info("FACTORY13_PROGRESS {}",status().replace('\n',' '));
        for (int i=0;i<line.size();i++) if (i!=2 || stalled) line.get(i).energyContainer.changeEnergy(32);
        if (!stalled && elapsed>=320) {
            if (market.getItem(0).getCount()!=18 || !line.get(2).importItems.isEmpty()
                    || line.get(2).getRecipeLogic().isWorking()) throw new IllegalStateException("reserve violated");
            stalled=true;
        }
        for (var j:FactoryFleet.jobs(board)) {
            // Approaching the first barrel alone must never be charged as a failed purchase.
            if (j.contains("BuyAfter")) throw new IllegalStateException("Lost purchase en route "+status());
            var lot=j.getCompound("Industrial").getCompound("Lot");
            if (lot.contains("Reagent") && lot.getBoolean("Sent") && !saved) {
                var copy=BandData.load(BandData.get(level).save(NeoCivilCompat.REGISTRIES)).owned(band.commander).workOrder;
                if (!copy.equals(book)) throw new IllegalStateException("lost orders");
                book.put("Job",copy.getCompound("Job").copy());
                book.put("Office",copy.getCompound("Office").copy());
                saved=true;
            }
            if (j.getInt("MaxDepth")>=2 && j.getInt("Cycles")>=2) working=true;
        }
        if (phase==0 && CrewOrder.count(out,ore("purified"))==1 && CrewOrder.count(out,new ItemStack(Items.IRON_INGOT))==1
                && CrewOrder.count(stock,new ItemStack(Items.BUCKET))==1 && a.jobs.freight.isEmpty() && b.jobs.freight.isEmpty()) {
            if (!saved || !working || !office().getBoolean("Due") || tools.isEmpty() || office().getInt("Funds")!=0
                    || office().getLong("Paid")!=18 || CrewOrder.count(bench,new ItemStack(Items.EMERALD))!=7
                    || CrewOrder.count(market,new ItemStack(Items.EMERALD))!=18 || market.getItem(0).getCount()!=9)
                throw new IllegalStateException(status());
            com.mojang.logging.LogUtils.getLogger().info("FACTORY13_CONTROL_OK forecast=1 budget=18 floor=30 maintenance=1 restored=1 water=1000");
            out.clearContent();
            phase=1;
        }
        if (phase==1 && CrewOrder.count(out,ore("purified"))==1 && CrewOrder.count(stock,new ItemStack(Items.BUCKET))==1
                && a.jobs.freight.isEmpty() && b.jobs.freight.isEmpty()) {
            if (market.getItem(0).getCount()!=9 || office().getLong("Paid")!=18 || CrewOrder.count(stock,new ItemStack(Items.SNOW))!=0
                    || !line.get(1).importItems.isEmpty())
                throw new IllegalStateException(status());
            com.mojang.logging.LogUtils.getLogger().info("FACTORY13_RESTOCK_OK demand=2 water=2000 emptyBucket=1 overspend=0");
            var salt=com.gregtechceu.gtceu.data.material.GTMaterials.SaltWater.getFluid(1000);
            var container=net.neoforged.neoforge.fluids.FluidUtil.getFilledBucket(salt);
            if (container.isEmpty()) throw new IllegalStateException("salt water bucket");
            stock.setItem(10,new ItemStack(Items.SNOW));
            stock.setItem(11,new ItemStack(Items.GHAST_TEAR));
            stock.setItem(12,new ItemStack(Items.BUCKET));
            configure(container,"流体 1000 1000 9 2");
            phase=2;
        }
        if (phase==2 && tank.getFluidInTank(0).getAmount()==1000 && CrewOrder.count(stock,new ItemStack(Items.BUCKET))==2) {
            if (!tank.getFluidInTank(0).isFluidEqual(com.gregtechceu.gtceu.data.material.GTMaterials.SaltWater.getFluid(1000))
                    || !stock.getItem(11).isEmpty() && stock.getItem(11).is(Items.GHAST_TEAR))
                throw new IllegalStateException(status());
            com.mojang.logging.LogUtils.getLogger().info("FACTORY13_CHEM_OK water=1000 reactor=1 saltwater=1000 emptyBuckets=2");
            return true;
        }
        return false;
    }

    public void close() {
        var data=BandData.get(level);
        for (var h:List.of(a,b)) { data.removeHand(band,h.getUUID()); h.discard(); }
        data.removeEmptyBand(band);
        for (var chunk:chunks) level.setChunkForced(chunk.x,chunk.z,false);
    }
}
