package cn.minerealms.astracivilization.bandfolk;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.common.data.*;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

@net.minecraftforge.gametest.GameTestHolder("bandfolk_restart")
@net.minecraftforge.gametest.PrefixGameTestTemplate(false)
public class OrderRestart {
    @net.minecraft.gametest.framework.GameTest(template="hand_meadow",timeoutTicks=1900)
    public static void verify(GameTestHelper t){
        var level=t.getLevel();level.setDayTime(2000);
        var data=BandData.get(level);var id=UUID.fromString("f72b0605-31e1-4d05-9999-4e622795451a");
        var band=data.owned(id);
        var p=new BlockPos(343,205,343);
        var chunk=new ChunkPos(p);
        level.setChunkForced(chunk.x,chunk.z,true);
        var sample=new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:copper_single_wire")));
        if(band==null) {
            var team=new Band(id);data.add(team);
            for(var block:BlockPos.betweenClosed(p.offset(-4,-1,-4),p.offset(6,-1,4)))level.setBlockAndUpdate(block,Blocks.STONE.defaultBlockState());
            var src=box(level,team,"仓库",p.north(2),new ItemStack(Items.COPPER_INGOT,4));
            box(level,team,"交付箱",p.west(2),sample.copyWithCount(14));
            box(level,team,"工具箱",p.south(2),new ItemStack(Items.IRON_PICKAXE));
            var m=p.east(4);
            level.setBlockAndUpdate(m,GTMachines.WIREMILL[1].defaultBlockState());
            var mill=(SimpleTieredMachine)MetaMachine.getMachine(level,m);
            mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.of(1).getItems()[0].copy());
            mill.energyContainer.setEnergyStored(30000);
            CrewOrders.bind(team.workOrder,"机器",level,m,Direction.UP);
            CrewOrders.bind(team.workOrder,"集合点",level,p.east(2),Direction.UP);
            level.setBlockAndUpdate(p.east(2),Blocks.GOLD_BLOCK.defaultBlockState());
            var list=new net.minecraft.nbt.CompoundTag();
            var row=new ItemStack(Items.IRON_PICKAXE).save(new net.minecraft.nbt.CompoundTag());
            row.putString("Box","工具箱");row.putInt("Amount",1);list.put("S1",row);team.workOrder.put("Supplies",list);
            var a=hand(level,team,p,Profession.WARDEN);
            var b=hand(level,team,p.south(),Profession.FARMHAND);
            CrewOrders.start(team,id,a,b,sample,16);
            var job=team.workOrder.getCompound("Job");
            t.succeedWhen(()->{
                t.assertTrue(job.getInt("Pending")==2 && b.jobs.freight.countItem(Items.IRON_PICKAXE)==1,"No pending "+CrewOrders.summary(team.workOrder));
                t.assertTrue(src.countItem(Items.COPPER_INGOT)==3,"Expected exactly one ingot in production");
                a.setNoAi(true);b.setNoAi(true);mill.energyContainer.setEnergyStored(0);data.setDirty();
                com.mojang.logging.LogUtils.getLogger().info("ORDER_STOP pending=2 tool=1 raw={} workers={} {}",src.countItem(Items.COPPER_INGOT),a.getUUID(),b.getUUID());
            });
            return;
        }
        var j=band.workOrder.getCompound("Job");
        var aa=j.getCompound("A").getUUID("Worker");var bb=j.getCompound("B").getUUID("Worker");
        boolean[] resumed={false};
        t.succeedWhen(()->{
            var a=(HandEntity)level.getEntity(aa);var b=(HandEntity)level.getEntity(bb);
            t.assertTrue(a!=null && b!=null,"Crew did not load");
            if(!resumed[0]) {
                t.assertTrue(b.jobs.freight.countItem(Items.IRON_PICKAXE)==1 && j.getInt("Pending")==2,"Bad persisted manifest");
                ((SimpleTieredMachine)MetaMachine.getMachine(level,p.east(4))).energyContainer.setEnergyStored(30000);
                a.setNoAi(false);b.setNoAi(false);resumed[0]=true;
            }
            t.assertTrue(j.getString("Stage").equals("集合") && j.getInt("Batches")==1 && j.getInt("Cycles")==1
                        && a.jobs.freight.countItem(sample.getItem())==16 && b.jobs.freight.countItem(Items.IRON_PICKAXE)==1
                        && ((Container)level.getBlockEntity(p.north(2))).countItem(Items.COPPER_INGOT)==3,"Restart lost cargo "+CrewOrders.summary(band.workOrder));
            com.mojang.logging.LogUtils.getLogger().info("ORDER_RESTART_OK pending=0 tool=1 raw=3 wire=16 batches=1 workers={} {}",aa,bb);
            level.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}