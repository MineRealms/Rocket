package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.core.registries.BuiltInRegistries;

final class MixedProductionChecks {
    static void run(GameTestHelper t) {
        var f=new WorkshopTests.Site(t,212);
        var at=f.pad.east(3).north();
        f.level.setBlockAndUpdate(at,GTMachines.WIREMILL[1].defaultBlockState());
        var mill=(SimpleTieredMachine)MetaMachine.getMachine(f.level,at);
        mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        mill.energyContainer.setEnergyStored(0);
        CrewOrders.bind(f.band.workOrder,"机器",f.level,at,Direction.UP);
        var furnace=f.pad.east();
        f.level.setBlockAndUpdate(furnace,net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState());
        CrewOrders.bind(f.band.workOrder,WorkshopFurnace.KEY,f.level,furnace,Direction.UP);
        f.store.setItem(0,new ItemStack(Items.RAW_COPPER,2));
        f.second.setItem(0,new ItemStack(Items.COAL,2));
        f.keep("仓库2",Items.COAL);
        t.assertTrue(WorkshopFurnace.find(f.level,Items.COPPER_INGOT,java.util.Map.of(Items.RAW_COPPER,2))!=null,"Missing copper smelting");
        var wire=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire"));
        f.owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(wire));
        CrewOrders.command(f.owner,"统筹 4");
        t.assertTrue(f.job().getBoolean("Adaptive"),"Missing approval");
        var id=f.job().getUUID("Id");
        boolean[] phase=new boolean[2];
        t.onEachTick(()->{
            if (!phase[0] && f.job().getBoolean("Blackout")) {
                t.assertTrue(f.store.countItem(Items.RAW_COPPER)==2,"Debited before power");
                mill.energyContainer.setEnergyStored(2048);
                phase[0]=true;
            }
            if (!phase[1] && f.job().getInt("Crafted")>0) {
                f.reload();
                phase[1]=true;
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(!f.job().getBoolean("Active") && f.sink.countItem(wire)==4,FactoryReview.report(f.band.workOrder));
            t.assertTrue(phase[0] && phase[1] && f.job().getUUID("Id").equals(id) && f.job().getInt("Cycles")==2
                && f.bench.isEmpty() && f.store.isEmpty() && f.job().getInt("Bridges")==2
                && f.second.countItem(Items.COAL)==1 && f.job().getInt("Fuel")==1,
                "Mixed route or conservation failed "+f.job());
            com.mojang.logging.LogUtils.getLogger().info("MIXED40_OK raw=2 fuel=1 cycles=2 delivered=4 reserve=1 resumed=true");
            f.done();
        });
    }
}
