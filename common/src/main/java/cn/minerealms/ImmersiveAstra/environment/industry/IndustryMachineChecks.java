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

    public static void testRecovery(java.util.function.BiConsumer<Boolean, String> check) {
        var owner = UUID.randomUUID();
        var pos = new BlockPos(2, 1, 2);
        var map = new IndustryMap();
        var site = map.touch(pos, owner, 0);
        for (int second = 1; second <= 600; second++) {
            site.load.step(32, 0, second % 18 == 0 ? 32 : 0, 0, 7,
                    false, false, 0, -1, IndustrialLoad.Mode.INDUSTRIAL);
        }
        check.accept(site.load.damage == 100, "Expected saturated wear");
        for (int second = 1; second <= 1801; second++) {
            site.load.step(0, 0, 0, 0, 0, false, false, 0, -1, IndustrialLoad.Mode.INDUSTRIAL);
            check.accept(!site.load.canRetire(second), "Stopped before wear recovered");
        }
        check.accept(site.load.stress() == 1, "Missing wear at the old cutoff");
        var saved = map.save(new net.minecraft.nbt.CompoundTag());
        var restored = new IndustryMap();
        restored.load(saved);
        var previous = restored.get(pos, owner);
        check.accept(previous.load.damage == site.load.damage, "Lost wear on reload");
        previous.measured = true;
        previous.record(false, true, 0, 1);
        restored.distribute(p -> false);
        check.accept(restored.active.isEmpty() && !previous.measured && !previous.workingNow(),
                "Unloaded site still active or retained a power sample");
        restored.resume(previous.chunk + 1);
        check.accept(restored.active.isEmpty(), "Woke an unrelated chunk");
        restored.resume(previous.chunk);
        restored.resume(previous.chunk);
        check.accept(restored.active.size() == 1 && restored.active.contains(previous)
                && previous.load.damage == site.load.damage, "Reload replayed old work or skipped the site");
        for (int second = 1802; second <= 1810; second++) {
            previous.load.step(0, 0, 0, 0, 0, false, false, 0, -1, IndustrialLoad.Mode.INDUSTRIAL);
        }
        check.accept(previous.load.idle() && previous.load.canRetire(1810), "Recovery never completed");
        previous.load.exhaust = 40;
        check.accept(previous.load.canRetire(1801), "Persistent external pollution kept the site active");
    }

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
