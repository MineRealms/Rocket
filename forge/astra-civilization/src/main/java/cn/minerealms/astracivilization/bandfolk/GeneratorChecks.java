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
    static void run(GameTestHelper t) {
        var l=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,0,5)).atY(207);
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
        kit.put("Supply",bucket.save(new CompoundTag()));
        aid.getPersistentData().put(Response.KEY,kit);
        CrewOrders.start(b,b.commander,worker,null,wire,16);
        var job=book.getCompound("Job");
        job.putBoolean("Process",true);
        job.putInt("Batches",6);
        var id=job.getUUID("Id");
        boolean[] observed=new boolean[3];
        t.onEachTick(()->{
            if (!observed[0] && job.getBoolean("Blackout")) {
                t.assertTrue(sink.countItem(wire.getItem())==10 && raw.countItem(Items.COPPER_INGOT)==3,"Premature debit");
                t.assertTrue(GeneratorCare.dry(l,mill,source,Direction.UP,b.commander)==null,"Disconnected generator accepted");
                gen.setFrontFacing(Direction.WEST);
                observed[0]=true;
            }
            if (gen.getRecipeLogic().isWorking()) observed[1]=true;
            if (machine.getRecipeLogic().isWorking()) observed[2]=true;
        });
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active") && sink.countItem(wire.getItem())==16,
                    Arrays.toString(observed)+" "+job.getString("Reason")+" "+job.getString("FuelReport")
                    +" "+book.getCompound("ResponseLog")+" "+job.getCompound("A").getString("Message"));
            t.assertTrue(id.equals(job.getUUID("Id")) && observed[0] && observed[1] && observed[2]
                    && raw.isEmpty() && stock.isEmpty() && worker.jobs.freight.isEmpty(),"Invalid cycle "+Arrays.toString(observed));
            t.assertTrue(book.getCompound("ResponseLog").getLong("FuelMB")==1000
                    && ItemStack.of(kit.getCompound("Supply")).is(Items.BUCKET),"Fuel not conserved");
            com.mojang.logging.LogUtils.getLogger().info("BAND80_GRID_OK dry=true bucket=1 copper=3 wire=4+6+6 ticket=unchanged");
            for (var h:List.of(worker,aid)) {h.discard();data.removeHand(b,h.getUUID());}
            data.removeEmptyBand(b);
            for (var chunk:chunks) l.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}
