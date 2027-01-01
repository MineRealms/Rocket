package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.common.data.GTMachines;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Imitation180Tests {
    @GameTest(template="hand_meadow",batch="teaching180_guard")
    public static void conditionalRepeat(GameTestHelper t) {
        RehearsalChecks180.longLine(t);
    }

    @GameTest(template="hand_meadow",batch="teaching224_storage",timeoutTicks=500)
    public static void correctedShelfSurvivesReload(GameTestHelper t) {
        RehearsalChecks180.storage(t,TeachingMenus180.teacher(t.getLevel(),UUID.randomUUID()));
    }

    @GameTest(template="hand_meadow",batch="teaching235_storage")
    public static void fillThenOverflowAtNewShelves(GameTestHelper t) {
        RehearsalChecks180.overflow(t,TeachingMenus180.teacher(t.getLevel(),UUID.randomUUID()));
    }

    @GameTest(template="hand_meadow",batch="teaching244_storage",timeoutTicks=500)
    public static void rotateAndDeliverRemainder(GameTestHelper t) {
        RehearsalChecks180.overflow(t,TeachingMenus180.teacher(t.getLevel(),UUID.randomUUID()),true);
    }

    @GameTest(template="hand_meadow",batch="teaching254_storage",timeoutTicks=500)
    public static void mirroredShelfUpstairs(GameTestHelper t) {
        RehearsalChecks180.overflow(t,TeachingMenus180.teacher(t.getLevel(),UUID.randomUUID()),false,true);
    }

    @GameTest(template="hand_meadow",batch="teaching253_inputs",timeoutTicks=2400)
    public static void retainMoldAndReturnSideOutput(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        IndustrialChecks180.start(t,IndustrialChecks180.Scenario.TOOLS);
    }

    @GameTest(template="hand_meadow",batch="teaching264_returns",timeoutTicks=5200)
    public static void repeatToolLoanThenReconcileSideOutput(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        IndustrialChecks180.start(t,IndustrialChecks180.Scenario.LOANS);
    }

    @GameTest(template="hand_meadow",batch="teaching265_alloy",timeoutTicks=4800)
    public static void transferBothFeedersOfAnAlloy(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        IndustrialChecks180.start(t,IndustrialChecks180.Scenario.ALLOY);
    }

    @GameTest(template="hand_meadow",batch="teaching264_bath",timeoutTicks=1800)
    public static void witnessBathThenRepeatFromTheSameTank(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        PortTeachingChecks.run(t,false);
    }

    @GameTest(template="hand_meadow",batch="teaching264_freezer",timeoutTicks=4600)
    public static void witnessFormedFreezerAndRecoveryHatch(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        PortTeachingChecks.run(t,true);
    }

    @GameTest(template="hand_meadow",batch="teaching273_bath",timeoutTicks=3100)
    public static void observeContinuousWashingAndShareTwoTanks(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        PortTeachingChecks.transfer(t,false);
    }

    @GameTest(template="hand_meadow",batch="teaching274_freezer",timeoutTicks=8500)
    public static void rotateFreezerAndVerifyBothRecoveries(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        PortTeachingChecks.transfer(t,true);
    }

    @GameTest(template="hand_meadow",batch="teaching283_repair",timeoutTicks=3400)
    public static void repairShortBatchThenFinishTenCycles(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        IndustrialChecks180.start(t,IndustrialChecks180.Scenario.TOP_UP);
    }

    @GameTest(template="hand_meadow",batch="teaching283_overdraw",timeoutTicks=2200)
    public static void rejectExcessDuringShortBatchRepair(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        IndustrialChecks180.start(t,IndustrialChecks180.Scenario.OVERDRAW);
    }

    @GameTest(template="hand_meadow",batch="teaching284_variant",timeoutTicks=5600)
    public static void transferCoolingToAnotherMetal(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        PortTeachingChecks.changeMetal(t);
    }

    @GameTest(template="hand_meadow",batch="teaching180_resume",timeoutTicks=2400)
    public static void resumeAndDeliver(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        IndustrialChecks180.start(t,IndustrialChecks180.Scenario.RESUME);
    }

    @GameTest(template="hand_meadow",batch="teaching214_wire",timeoutTicks=5200)
    public static void learnConditionalWireLine(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        IndustrialChecks180.start(t,IndustrialChecks180.Scenario.WIRE);
    }

    @GameTest(template="hand_meadow",batch="teaching225_order",timeoutTicks=3600)
    public static void sourceLessonsFeedAnOrder(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        IndustrialChecks180.start(t,IndustrialChecks180.Scenario.ORDER);
    }
}

// Loaded only by the optional GT scenario.
final class TeachingPlatform180 {
    static BlockState bath() {return GTMachines.CHEMICAL_BATH[1].defaultBlockState();}
    static BlockState freezer() {return com.gregtechceu.gtceu.common.data.machines.GTMultiMachines.VACUUM_FREEZER.defaultBlockState();}
    static BlockState casing() {return com.gregtechceu.gtceu.common.data.GTBlocks.CASING_ALUMINIUM_FROSTPROOF.get().defaultBlockState();}
    static BlockState[] hatches() {
        return new BlockState[]{GTMachines.ITEM_IMPORT_BUS[2].defaultBlockState(),GTMachines.ITEM_EXPORT_BUS[2].defaultBlockState(),
                GTMachines.ENERGY_INPUT_HATCH[5].defaultBlockState(),GTMachines.AUTO_MAINTENANCE_HATCH.defaultBlockState(),
                GTMachines.FLUID_IMPORT_HATCH[2].defaultBlockState(),GTMachines.FLUID_EXPORT_HATCH[2].defaultBlockState()};
    }
    static net.minecraftforge.fluids.FluidStack medium(boolean multi) {
        if (!multi) return new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000);
        return com.gregtechceu.gtceu.common.data.GTMaterials.Helium.getFluid(
                com.gregtechceu.gtceu.api.fluids.store.FluidStorageKeys.LIQUID,1000);
    }
    static BlockState press(int tier) { return GTMachines.COMPRESSOR[tier].defaultBlockState(); }
    static BlockState alloy(int tier) { return GTMachines.ALLOY_SMELTER[tier].defaultBlockState(); }
    static BlockState wiremill(int tier) { return GTMachines.WIREMILL[tier].defaultBlockState(); }
    static BlockState extruder() { return GTMachines.EXTRUDER[2].defaultBlockState(); }
    static BlockState lathe() { return GTMachines.LATHE[3].defaultBlockState(); }
    static void issue(ServerLevel l,BandData.Band b,HandEntity h,net.minecraft.world.item.ItemStack goal) {
        CrewOrders.start(b,b.commander,h,null,goal,2);
        var job=b.workOrder.getCompound("Job");
        job.putBoolean("Process",true);
        job.putInt("Batches",2);
    }
    static String quote(ServerLevel l,BandData.Band b,HandEntity h,net.minecraft.world.item.ItemStack goal,
                        net.minecraft.world.item.ItemStack input) {
        var seen=new net.minecraft.nbt.ListTag();
        var job=CrewOrders.build(b,b.commander,h,null,goal,4);
        job.putInt("Need",4);
        job.putInt("Batches",2);
        var row=input.copyWithCount(1).save(new net.minecraft.nbt.CompoundTag());
        row.putString("From","仓库");
        row.putInt("Qty",input.getCount());
        seen.add(row);
        b.workOrder.put("Job",job);
        try {
            var choice=new ProcessPlanner(new CrewOrder(l,h,b),seen).choose();
            return choice==null?job.toString():choice.steps();
        } finally {b.workOrder.remove("Job");}
    }
    static void circuit(com.gregtechceu.gtceu.api.machine.SimpleTieredMachine mill,int n) {
        mill.getCircuitInventory().setStackInSlot(0,com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient.of(n).getItems()[0].copy());
    }

}

final class TeachingMenus180 {
    static ServerPlayer teacher(ServerLevel l,UUID id) {
        return new FakePlayer(l,new com.mojang.authlib.GameProfile(id,"Tutor"));
    }

    static void open(ServerPlayer p,AbstractContainerMenu menu) {
        p.containerMenu=menu;
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Open(p,menu));
    }

    static void close(ServerPlayer p) {
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Close(p,p.containerMenu));
        p.containerMenu=p.inventoryMenu;
    }
}
