package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;

/** No GT dependency. Use identical readings for standalone and integrated bases. */
final class Factory258AirChecks {
    private Factory258AirChecks() {}

    static void run(GameTestHelper t) {
        var state=new CompoundTag();
        for (String key:java.util.List.of("Active","Breathable","Known","Enabled")) state.putBoolean(key,true);
        state.putInt("MinPower",100);
        state.putInt("Power",1700);
        state.putInt("OxygenPerCycle",5);
        state.putInt("Oxygen",55);
        var history=new CompoundTag();
        var local=LifeSupportPlan.forecast(history,state,0,0);
        var remote=LifeSupportPlan.forecast(history,state,0,4);
        t.assertTrue(local.prepareFluid() && !local.preparePower() && remote.prepareFluid() && remote.preparePower()
                && remote.fluidCycles()==11 && remote.powerCycles()==17 && remote.warning().contains("先补液")
                && remote.deadline(Integer.MAX_VALUE,false,4)<remote.deadline(Integer.MAX_VALUE,true,4),
                "Did not protect the second trip "+remote);
        state.putBoolean("Electrolysis",true);
        state.putInt("Oxygen",25);
        state.putInt("Water",120);
        state.putInt("IrrigationPerCycle",2);
        var split=LifeSupportPlan.forecast(history,state,20,4);
        t.assertTrue(split.powerCycles()==9 && split.fluidCycles()==14 && split.fluid().equals("水")
                && split.warning().contains("先补电") && !split.late(4) && split.late(9),"Bad switch budget "+split);
        state.putInt("Power",1400);
        state.putInt("Oxygen",20);
        state.putInt("Water",110);
        LifeSupportPlan.forecast(history,state,40,4);
        state.putInt("Power",1100);
        state.putInt("Oxygen",15);
        state.putInt("Water",100);
        var loaded=LifeSupportPlan.forecast(history.copy(),state,60,4);
        // Two independent observed drains of 300 power and 10 water/sec.
        // After three gas cycles 70 water remains. Electrolysis costs a further 10/sec.
        t.assertTrue(loaded.powerCycles()==3 && loaded.fluidCycles()==6 && loaded.late(4),"Ignored concurrent drains "+loaded);
        var reloaded=history.copy();
        state.putInt("Power",2400);
        state.putInt("Water",500);
        var refilled=LifeSupportPlan.forecast(reloaded,state,60,4);
        t.assertTrue(refilled.powerCycles()==10 && refilled.fluidCycles()==44 && !refilled.late(4),
                "Stale load after refill "+refilled);
        state.putLong("Breach",123);
        var stopped=LifeSupportPlan.forecast(reloaded,state,80,4);
        t.assertTrue(!stopped.prepareFluid() && !stopped.preparePower() && !reloaded.contains("FluidTrend")
                && !reloaded.contains("Runway") && state.getInt("Water")==500 && state.getInt("Power")==2400,
                "Forecast issued supplies through a breach");
        com.mojang.logging.LogUtils.getLogger().info("BAND258_AIR_OK twoTrips=1 splitPower=9 netPower=3 netFluid=6 breach=held");
        t.succeed();
    }
}
