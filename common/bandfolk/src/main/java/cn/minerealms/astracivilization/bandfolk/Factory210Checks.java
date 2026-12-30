package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.common.block.FluidPipeBlock;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.machine.electric.TransformerMachine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/** Real GT fixtures shared between loaders. The test rig alone operates the
 * valve, switch and supply. No callback in FactoryPower has write access. */
final class Factory210Checks {
    static void run(GameTestHelper t,BlockState mill,BlockState transformer,BlockState source) {
        var level=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,1,3)).atY(290);
        var cable=at.west();
        var step=at.west(2);
        var gen=at.west(3);
        var valve=gen.above(2);
        var owner=UUID.randomUUID();
        try {
            level.setBlockAndUpdate(at,mill);
            level.setBlockAndUpdate(step,transformer);
            level.setBlockAndUpdate(gen,source);
            var machine=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
            var tx=(TransformerMachine)MetaMachine.getMachine(level,step);
            var generator=(SimpleGeneratorMachine)MetaMachine.getMachine(level,gen);
            machine.setFrontFacing(Direction.NORTH);
            tx.setFrontFacing(Direction.WEST);
            generator.setFrontFacing(Direction.EAST);
            level.setBlockAndUpdate(cable,BuiltInRegistries.BLOCK.get(ResourceLocation.parse("gtceu:tin_hex_cable")).defaultBlockState());
            var wire=(CableBlockEntity)level.getBlockEntity(cable);
            wire.setConnection(Direction.EAST,true,false);
            wire.setConnection(Direction.WEST,true,false);
            var pipe=BuiltInRegistries.BLOCK.stream().filter(b->b instanceof FluidPipeBlock).findFirst().orElseThrow();
            for (var p:List.of(gen.above(),valve)) {
                level.setBlockAndUpdate(p,pipe.defaultBlockState());
                var tube=(FluidPipeBlockEntity)level.getBlockEntity(p);
                tube.setConnection(Direction.DOWN,true,false);
                if (!p.equals(valve)) tube.setConnection(Direction.UP,true,false);
            }
            var end=(FluidPipeBlockEntity)level.getBlockEntity(valve);
            end.setBlocked(Direction.DOWN,true);
            var reading=new FactoryPower(level,machine,owner,p->true);
            String text=reading.apply(16);
            t.assertTrue(text.contains("电缆") && text.contains("变压器") && text.contains("发电机")
                    && text.contains("燃料仓空") && text.contains("流体管封闭 "+valve.toShortString())
                    && end.isBlocked(Direction.DOWN) && generator.energyContainer.getEnergyStored()==0,text);
            String limited=new FactoryPower(level,machine,owner,p->!p.equals(step)).apply(16);
            t.assertTrue(limited.contains("未核实") && !limited.contains(gen.toShortString()) && !limited.contains("燃料仓空"),limited);
            generator.setOwnerUUID(UUID.randomUUID());
            String hidden=new FactoryPower(level,machine,owner,p->true).apply(16);
            t.assertTrue(hidden.contains("未核实") && !hidden.contains(gen.toShortString()) && !hidden.contains("流体管封闭"),hidden);
            generator.setOwnerUUID(owner);
            end.setBlocked(Direction.DOWN,false);
            tx.setWorkingEnabled(false);
            String stopped=new FactoryPower(level,machine,owner,p->true).apply(16);
            t.assertTrue(stopped.contains("停用") && !stopped.contains("燃料仓空") && !tx.isWorkingEnabled(),stopped);
            tx.setWorkingEnabled(true);
            generator.energyContainer.setEnergyStored(256);
            String fresh=new FactoryPower(level,machine,owner,p->true).apply(16);
            t.assertTrue(fresh.contains("有储能") && !fresh.contains("燃料仓空") && machine.energyContainer.getEnergyStored()==0
                    && generator.energyContainer.getEnergyStored()==256 && reading.apply(16).equals(text),fresh);
            evidence(t,at);
            com.mojang.logging.LogUtils.getLogger().info("BAND210_POWER_OK before={} after={}",text,fresh);
        } finally {
            for (var p:List.of(valve,gen.above(),gen,step,cable,at)) level.removeBlock(p,false);
        }
        t.succeed();
    }

    private static void evidence(GameTestHelper t,BlockPos at) {
        var stock=new ItemStack(Items.COPPER_INGOT,3);
        var target=new ItemStack(Items.BUCKET);
        var job=new CompoundTag();
        job.putUUID("Id",UUID.randomUUID());
        job.putBoolean("Active",true);
        int[] calls={0,0};
        var input=new FactoryTrace.Input(1,new ItemStack[]{stock},s->s.is(Items.COPPER_INGOT));
        var rule=new FactoryTrace.Rule("fixture",1,60,16,16,List.of(input),List.of());
        var site=new FactoryTrace.Site("机器 "+at.toShortString(),rule,Map.of("Power","不足"),v->{
            calls[1]++;
            return "实测";
        },s->{calls[0]++;s.shrink(1);return false;});
        var other=new FactoryTrace.Site("备机",rule,Map.of("Switch","已停机","Power","不足"),
                v->{throw new AssertionError("Walked a rejected candidate");},null);
        var survey=new FactoryTrace(List.of(new FactoryTrace.Stock(stock,3)),item->List.of(site,other));
        survey.diagnose(job,target,1,1,10,"");
        var trace=job.getCompound("FactoryTrace");
        t.assertTrue(calls[0]==1 && calls[1]==1 && stock.getCount()==3 && trace.getCompound("Causes").getBoolean("Filter")
                && trace.getString("Checks").contains("排除") && trace.getString("Checks").contains("账面缺料"),trace.toString());
        t.assertTrue(FactoryTrace.outageRisk(job,"机器",at,"fixture",15,16,0,16,60)>0
                && FactoryTrace.outageRisk(job,"机器",at,"fixture",15,16,32,16,60)==0
                && FactoryTrace.outageRisk(job,"机器",at,"fixture",615,16,0,16,60)==0,"Stale or unrelated outage");
        var lot=new CompoundTag();
        lot.putString("Recipe","fixture");
        lot.putString("Key","机器2");
        lot.putLong("At",at.east().asLong());
        var ticket=UUID.randomUUID();
        FactoryTrace.resumed(job,lot,20);
        FactoryTrace.armed(job,lot,ticket);
        FactoryTrace.received(job,lot,UUID.randomUUID(),1,21);
        t.assertTrue(trace.getString("PowerPlan").contains("换用") && !trace.contains("PowerReceived"),trace.toString());
        var restored=job.copy();
        FactoryTrace.received(restored,lot,ticket,1,24);
        t.assertTrue(restored.getCompound("FactoryTrace").getInt("PowerReceived")==1,restored.toString());
    }
}
