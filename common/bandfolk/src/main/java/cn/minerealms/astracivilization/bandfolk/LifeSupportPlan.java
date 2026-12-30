package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.nbt.CompoundTag;

/** One cycle per second. Forecast from the actual operating mode, not tank capacity.
 * Advice cannot clear a real halt, create a resource, or grant access to a depot. */
record LifeSupportPlan(int powerCycles,int fluidCycles,String fluid,boolean preparePower,boolean prepareFluid) {
    private static final int NONE=Integer.MAX_VALUE;
    private static final LifeSupportPlan OFF=new LifeSupportPlan(NONE,NONE,"",false,false);

    static LifeSupportPlan inspect(CompoundTag state) {
        if (!state.getBoolean("Known") || !state.getBoolean("Enabled") || state.contains("Breach")) return OFF;
        int power=state.getInt("MinPower");
        if (power<=0) return OFF;
        int energy=Math.max(0,state.getInt("Power"))/power;
        int water=state.getInt("WaterPerCycle");
        int oxygen=state.getInt("OxygenPerCycle");
        int cycles=NONE;
        String kind="";
        if (water>0) {
            cycles=Math.max(0,state.getInt("Water"))/water;
            kind="水";
        } else if (oxygen>0) {
            // Supplied O2 automatically switches to electrolysis. Never ask for
            // another oxygen tank if the controller already has a usable fallback.
            cycles=Math.max(0,state.getInt("Oxygen"))/oxygen;
            kind="氧气";
            if (state.getBoolean("Electrolysis")) {
                if (cycles<=12) {
                    int irrigation=Math.max(0,state.getInt("IrrigationPerCycle"));
                    long remaining=Math.max(0L,state.getInt("Water")-cycles*(long)irrigation);
                    energy=energy<=cycles?energy:cycles+(energy-cycles)/3;
                    cycles+=(int)(remaining/(2L*oxygen+irrigation));
                    kind="水";
                }
            }
        }
        boolean active=state.getBoolean("Active") && state.getBoolean("Breathable")
                && state.getString("Need").isEmpty();
        return new LifeSupportPlan(energy,cycles,kind,active && energy<=7,active && cycles<=12);
    }

    String warning() {
        if (!preparePower && !prepareFluid) return "";
        return "按当前负载提前准备"+(preparePower?" 备用电源（约 "+powerCycles+" 秒）":"")
                +(prepareFluid?" "+fluid+"（约 "+fluidCycles+" 秒）":"");
    }
}
