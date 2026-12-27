package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.common.data.GTMachines;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

final class GeneratorChecks {
    static void run(GameTestHelper t) { run(t,false); }
    static void run(GameTestHelper t,boolean relay) { run(t,relay,false); }
    static void run(GameTestHelper t,boolean relay,boolean resupply) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(resupply?222:relay?192:207);
        var data=BandData.get(l);
        var b=new BandData.Band(UUID.randomUUID());
        data.add(b);
        var chunks=new HashSet<ChunkPos>();
        for (var p:BlockPos.betweenClosed(at.offset(-5,-1,-5),at.offset(5,-1,5))) {
            var chunk=new ChunkPos(p);
            if (l.setChunkForced(chunk.x,chunk.z,true)) chunks.add(chunk);
            l.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        }
        var wire=new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:copper_single_wire")));
        var sink=box(l,b,"交付箱",at.west(2),wire.copyWithCount(4));
        var stock=box(l,b,"仓库",at.east(2),wire.copyWithCount(6));
        var raw=box(l,b,"原料箱",at.north(2),new ItemStack(Items.COPPER_INGOT,3));
        var mill=at.south(2);
        var source=mill.east();
        l.setBlockAndUpdate(mill,GTMachines.WIREMILL[1].defaultBlockState());
        var machine=(SimpleTieredMachine)MetaMachine.getMachine(l,mill);
        machine.setFrontFacing(Direction.NORTH);
        machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.of(1).getItems()[0].copy());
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
        var responders=new CompoundTag();
        responders.putUUID(aid.getStringUUID(),aid.getUUID());
        book.put("Responders",responders);
        var kit=new CompoundTag();
        kit.putUUID("Team",b.commander);
        kit.putUUID("Issuer",b.commander);
        var diesel=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse("gtceu:diesel"));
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
        } else kit.put("Supply",bucket.save(new CompoundTag()));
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
        boolean[] observed=new boolean[4];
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
                gen.setFrontFacing(Direction.WEST);
                observed[0]=true;
            }
            if (resupply && observed[0] && !observed[3] && job.getString("SupplyChain").contains("无适配燃料")) {
                t.assertTrue(depot.getItem(0).is(Items.WATER_BUCKET) && !kit.contains("Supply")
                        && raw.countItem(Items.COPPER_INGOT)==3,"False fuel match or early production");
                depot.setItem(1,bucket);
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
            if (gen.getRecipeLogic().isWorking()) observed[1]=true;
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
                    && ItemStack.of((relay?helper.getPersistentData().getCompound(Response.KEY):kit).getCompound("Supply")).is(Items.BUCKET),"Fuel not conserved");
            if (resupply) t.assertTrue(observed[3] && depot.getItem(1).isEmpty() && depot.getItem(0).is(Items.WATER_BUCKET)
                    && book.getCompound("ResponseLog").getInt("Refills")==1,"Reserve not conserved");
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
}
