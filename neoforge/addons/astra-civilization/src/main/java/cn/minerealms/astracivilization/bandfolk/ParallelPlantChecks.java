package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayer;

/** Eight independent real orders. The grid holds its supply until every machine owns exactly one ticket. */
final class ParallelPlantChecks {
    private final ServerLevel level;
    private final BlockPos base;
    private final Set<ChunkPos> chunks=new HashSet<>();
    private final BandData.Band owners=new BandData.Band(UUID.randomUUID());
    private final CompoundTag book=owners.workOrder;
    private final List<HandEntity> workers=new ArrayList<>();
    private final List<SimpleTieredMachine> cells=new ArrayList<>();
    private final List<ItemStack> samples=new ArrayList<>(),raw=new ArrayList<>();
    private Container stock,delivery,byproducts;
    private FakePlayer operator;
    private int elapsed,peak;
    private boolean resumed,opened;

    static void run(GameTestHelper t) {
        var rig=new ParallelPlantChecks(t.getLevel(),t.absolutePos(new BlockPos(2,0,2)).atY(230));
        rig.open();
        t.succeedWhen(()->{
            t.assertTrue(rig.step(),"Awaiting eight real GT orders "+rig.report());
            rig.release();
        });
    }

    ParallelPlantChecks(ServerLevel level,BlockPos base) {
        this.level=level;
        this.base=base;
    }

    private static void require(boolean ready,String message) {
        if (!ready) throw new IllegalStateException(message);
    }

    void open() {
        var seen=new HashSet<ChunkPos>();
        for (var at:BlockPos.betweenClosed(base.offset(-7,-1,-6),base.offset(7,-1,6))) {
            var chunk=new ChunkPos(at);
            if (seen.add(chunk) && level.setChunkForced(chunk.x,chunk.z,true)) chunks.add(chunk);
            for (int dy=0;dy<5;dy++) {
                if (!level.isEmptyBlock(at.above(dy))) throw new IllegalStateException("Occupied test site "+at.above(dy));
            }
        }
        opened=true;
        for (var at:BlockPos.betweenClosed(base.offset(-7,-1,-6),base.offset(7,-1,6)))
            level.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
        BandData.get(level).add(owners);
        operator=new FakePlayer(level,new GameProfile(owners.commander,"Dispatcher"));
        operator.moveTo(base,0,0);
        stock=CrewOrderTests.box(level,owners,"仓库",base.west(2),ItemStack.EMPTY);
        delivery=CrewOrderTests.box(level,owners,"交付箱",base.east(2),ItemStack.EMPTY);
        byproducts=CrewOrderTests.box(level,owners,"成品仓",base.north(2),ItemStack.EMPTY);
        for (String metal:List.of("tin","copper","iron","gold","silver","lead","nickel","aluminium","zinc","coal","bauxite","cobalt")) {
            if (samples.size()>=8) break;
            try {
                var sample=LineDesignGT.product("gtceu:purified_"+metal+"_ore",ItemStack.EMPTY);
                var ore=LineDesignGT.product("gtceu:crushed_"+metal+"_ore",ItemStack.EMPTY);
                for (var r:ProcessPlanner.candidates(level,GTRecipeTypes.ORE_WASHER_RECIPES,sample)) {
                    var sheet=WetDesignGT.describe(r);
                    if (sheet.circuit()!=1 || sheet.solids().size()!=1 || !CrewOrder.same(sheet.solids().get(0),ore)
                            || sheet.feeds().size()!=1 || sheet.feeds().get(0).getFluid()!=Fluids.WATER
                            || sheet.feeds().get(0).getAmount()!=1000 || r.getInputEUt().getTotalEU()>32) continue;
                    samples.add(sample);
                    raw.add(sheet.solids().get(0).copy());
                    break;
                }
            } catch (IllegalArgumentException unavailable) { /* select another registered ore */ }
        }
        require(samples.size()==8,"Need eight distinct GT ores");
        for (int i=0;i<8;i++) {
            var at=base.offset(-3+2*(i%4),0,i<4?-4:4);
            level.setBlockAndUpdate(at,GTMachines.ORE_WASHER[1].defaultBlockState());
            var unit=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
            unit.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
            unit.energyContainer.setEnergyStored(512);
            cells.add(unit);
            CrewOrders.bind(book,FactoryFleet.site("机器",i+1),level,at,Direction.UP);
            stock.setItem(i,new ItemStack(Items.WATER_BUCKET));
            stock.setItem(8+i,raw.get(i).copy());
            var worker=CrewOrderTests.hand(level,owners,at.relative(i<4?Direction.SOUTH:Direction.NORTH,3),BandData.Profession.TRADER);
            workers.add(worker);
        }
    }

    boolean step() {
        if (++elapsed<3) return false;
        if (elapsed==3) for (int i=0;i<8;i++) {
            book.putUUID("First",workers.get(i).getUUID());
            operator.setItemInHand(InteractionHand.MAIN_HAND,samples.get(i).copy());
            String issued=FactoryFleet.order(operator,owners,new String[]{"并线","1","1"});
            require(issued.startsWith("工线 "),issued);
        }
        var board=book.getCompound("Job");
        if (!resumed) {
            var committed=new HashSet<Long>();
            for (var job:FactoryFleet.jobs(board)) {
                var lot=job.getCompound("Industrial").getCompound("Lot");
                if (lot.getBoolean("Sent")) require(committed.add(lot.getLong("At")),"Two lanes took one machine");
            }
            if (committed.size()<8) return false;
            // Round-trip only the test team. The live trial can also have a thousand unrelated residents.
            var isolated=new BandData();
            isolated.add(owners);
            var after=BandData.load(isolated.save(NeoCivilCompat.REGISTRIES)).owned(owners.commander).workOrder.getCompound("Job");
            require(after.equals(board),"Parallel state did not persist");
            book.put("Job",after.copy());
            resumed=true;
        }
        int working=0;
        for (var machine:cells) {
            machine.energyContainer.changeEnergy(32);
            if (machine.getRecipeLogic().isWorking()) working++;
        }
        peak=Math.max(peak,working);
        if (board.getBoolean("Active")) return false;
        var jobs=FactoryFleet.jobs(board);
        require(peak==8 && jobs.size()==8
                && jobs.stream().allMatch(job->job.getInt("Cycles")==1 && job.getLong("LiquidIn")==1000)
                && workers.stream().allMatch(h->h.jobs.freight.isEmpty())
                && CrewOrder.count(stock,new ItemStack(Items.BUCKET))==8,"Parallel accounting "+report());
        for (int i=0;i<8;i++) require(CrewOrder.count(stock,raw.get(i))==0
                && CrewOrder.count(stock,samples.get(i))==0 && CrewOrder.count(byproducts,samples.get(i))==0
                && CrewOrder.count(delivery,samples.get(i))==1,"Stock mismatch at "+i);
        com.mojang.logging.LogUtils.getLogger().info("PLANT_PARALLEL_OK lanes=8 working={} restored=8 buckets=8 delivered=8 elapsed={}",peak,elapsed);
        return true;
    }

    String report() {
        return "ticks="+elapsed+" peak="+peak+" saved="+resumed+" "+FactoryFleet.summary(book.getCompound("Job"));
    }

    void release() {
        if (opened) {
            var data=BandData.get(level);
            for (var worker:workers) { data.removeHand(owners,worker.getUUID());worker.discard(); }
            data.removeEmptyBand(owners);
            if (stock!=null) stock.clearContent();
            if (byproducts!=null) byproducts.clearContent();
            if (delivery!=null) delivery.clearContent();
            for (var at:BlockPos.betweenClosed(base.offset(-7,-1,-6),base.offset(7,0,6))) {
                if (!level.isEmptyBlock(at)) level.setBlock(at,Blocks.AIR.defaultBlockState(),35);
            }
            var pad=new net.minecraft.world.phys.AABB(base).inflate(7,2,6);
            for (var drop:level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,pad)) drop.discard();
            opened=false;
            require(data.owned(owners.commander)==null,"Team not released");
        }
        for (var chunk:chunks) level.setChunkForced(chunk.x,chunk.z,false);
        chunks.clear();
    }
}
