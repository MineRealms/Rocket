package cn.minerealms.ImmersiveAstra.environment.industry;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

public final class IndustryMachineChecks {
    private IndustryMachineChecks() {}

    public static void testFurnace(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(2, 1, 2));
        var owner = UUID.randomUUID();
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("gtceu:lv_electric_furnace"));
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var furnace = (WorkableTieredMachine) MetaMachine.getMachine(level, pos);
        furnace.setOwnerUUID(owner);
        furnace.energyContainer.setEnergyStored(furnace.energyContainer.getEnergyCapacity());
        furnace.importItems.setStackInSlot(0, new ItemStack(Items.POTATO));
        boolean[] consumedPower = {false};
        test.succeedWhen(() -> {
            var site = Industry.map(level).get(pos, owner);
            if (site != null && site.net < 0) consumedPower[0] = true;
            var product = furnace.exportItems.getStackInSlot(0);
            test.assertTrue(product.is(Items.BAKED_POTATO) && product.getCount() == 1
                    && furnace.importItems.getStackInSlot(0).isEmpty(), "Expected one finished recipe");
            test.assertTrue(consumedPower[0], "GT work did not register a negative net reading");
            test.assertTrue(site != null && site.load.dust > 0 && site.load.dust < .06,
                    "GT recipe output should contribute exactly one dust pulse");
        });
    }
}
