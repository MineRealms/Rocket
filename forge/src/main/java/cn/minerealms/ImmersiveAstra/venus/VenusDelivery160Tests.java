package cn.minerealms.ImmersiveAstra.venus;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

// Called by the shared roster fixture. Use the Venus resident's own supply
// logic, which intentionally does not inherit the general SuppliesRun goal.
public final class VenusDelivery160Tests {
    private VenusDelivery160Tests() {}
    public static net.minecraft.world.entity.ai.goal.Goal planCare(VenusResident medic) {
        var run = medic.supplies().storeRun();
        return run.canUse() ? run : null;
    }
    public static void consume(GameTestHelper test,VenusResident resident,BarrelBlockEntity barrel) {
        resident.setHealth(4);
        resident.moveTo(barrel.getBlockPos().east(2),90,0);
        resident.supplies().accessStore(test.getLevel(),barrel);
        test.assertTrue(resident.getHealth()>4 && barrel.getItem(0).getCount()==1,"Venus resident did not use delivered food");
    }
}
