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

    // A falling store may also supply other consumers. Learn the net drain
    // from two consecutive observations, bounded by the controller's own
    // consumption. Never extrapolate over an unload, mode change or refill.
    static LifeSupportPlan forecast(CompoundTag history,CompoundTag state,long now,int approachSeconds) {
        var base=inspect(state);
        if (base==OFF || !state.getBoolean("Active") || !state.getBoolean("Breathable")
                || !state.getString("Need").isEmpty()) {
            history.remove("Runway");
            history.remove("FluidTrend");
            return base;
        }
        var prior=history.getCompound("Runway");
        long gap=now-prior.getLong("At");
        int power=state.getInt("Power"), min=state.getInt("MinPower");
        // The planned refill may change from oxygen to water before the
        // actual mode switches. Only a real load change resets this meter.
        String mode=state.getInt("WaterPerCycle")>0?"水":"氧气";
        boolean same=prior.contains("At") && gap>=0 && gap<=60 && prior.getInt("Load")==min
                && power<=prior.getInt("Power") && mode.equals(prior.getString("Mode"));
        int rate=same?prior.getInt("Rate"):0;
        if (!same || gap>=20) {
            var next=new CompoundTag();
            if (same) {
                int diff=(int)Math.min(Integer.MAX_VALUE,20L*(prior.getInt("Power")-power)/gap);
                // A single costly tick is insufficient evidence of a new load.
                rate=Math.min(diff,prior.getInt("Drain"));
                next.putInt("Drain",diff);
            }
            next.putLong("At",now);
            next.putInt("Rate",rate);
            next.putInt("Load",min);
            next.putInt("Power",power);
            next.putString("Mode",mode);
            history.put("Runway",next);
        }
        int seconds=rate>min?Math.min(base.powerCycles,Math.max(0,power)/rate):base.powerCycles;
        int travel=Math.max(0,Math.min(18,approachSeconds));
        // One worker may have to fetch another item. Count a return trip
        // and one control cycle. A second trip is only priced if the first
        // shortage actually triggers a dispatch.
        int again=travel*3+1;
        // A depot can draw water or oxygen independently of power (irrigation,
        // visitors, a second machine). A refill invalidates only that resource.
        int fluid=base.fluidCycles;
        String kind=base.fluid;
        int water=Math.max(0,state.getInt("WaterPerCycle"));
        int oxygen=Math.max(0,state.getInt("OxygenPerCycle"));
        if (water==0 && oxygen==0) history.remove("FluidTrend");
        else {
            var trend=history.getCompound("FluidTrend");
            boolean electrolysis=state.getBoolean("Electrolysis");
            int irrigation=Math.max(0,state.getInt("IrrigationPerCycle"));
            if (trend.getInt("W")!=water || trend.getInt("O")!=oxygen || trend.getInt("I")!=irrigation
                    || trend.getBoolean("Auto")!=electrolysis) {
                trend=new CompoundTag();
                trend.putInt("W",water);
                trend.putInt("O",oxygen);
                trend.putInt("I",irrigation);
                trend.putBoolean("Auto",electrolysis);
                history.put("FluidTrend",trend);
            }
            int storedWater=Math.max(0,state.getInt("Water"));
            int waterDrain=rate(trend,"Water",storedWater,now);
            if (water>0) fluid=storedWater/Math.max(water,waterDrain);
            else {
                int storedOxygen=Math.max(0,state.getInt("Oxygen"));
                int gas=storedOxygen/Math.max(oxygen,rate(trend,"Oxygen",storedOxygen,now));
                fluid=gas;
                if (electrolysis && gas<=12+again) {
                    // Price the compulsory switch using the stock that will
                    // actually be left at switch-over, including external loads.
                    kind="水";
                    long side=Math.max(irrigation,waterDrain);
                    long left=Math.max(0,storedWater-side*gas);
                    fluid=gas+(int)(left/(2L*oxygen+side));
                    int before=Math.max(min,rate);
                    int stored=Math.max(0,power);
                    long residual=Math.max(0,stored-(long)before*gas);
                    seconds=Math.min(seconds,gas+(int)(residual/(before+2L*min)));
                }
            }
        }
        boolean cell=seconds<=7+travel,liquid=fluid<=12+travel;
        boolean both=cell || liquid;
        return new LifeSupportPlan(seconds,fluid,kind,cell || both && seconds<=7+again,
                liquid || both && fluid<=12+again);
    }

    private static int rate(CompoundTag trend,String key,int units,long now) {
        var old=trend.getCompound(key);
        long gap=now-old.getLong("At");
        boolean stable=old.contains("At") && gap>=0 && gap<=60 && units<=old.getInt("Units");
        if (stable && gap<20) return old.getInt("Rate");
        var sample=new CompoundTag();
        sample.putInt("Units",units);
        sample.putLong("At",now);
        if (stable) {
            int drop=(int)Math.min(Integer.MAX_VALUE,(old.getInt("Units")-units)*20L/gap);
            sample.putInt("Drop",drop);
            sample.putInt("Rate",Math.min(old.getInt("Drop"),drop));
        }
        trend.put(key,sample);
        return sample.getInt("Rate");
    }

    // CrewBrain orders deadlines in ticks * 1024. Preserve the existing
    // pressure deadline for outages, and compare service slack for forecasts.
    int deadline(int original,boolean cell,int travel) {
        long seconds=cell?powerCycles:fluidCycles;
        long slack=Math.max(0,seconds-Math.max(0,travel));
        return (int)Math.min(original,slack*20*1024+Math.min(1023,seconds));
    }

    boolean imminent() {
        return preparePower && powerCycles<=3 || prepareFluid && fluidCycles<=3;
    }

    boolean late(int travel) {
        int lead=Math.max(0,Math.min(18,travel));
        return imminent() || preparePower && powerCycles<=lead || prepareFluid && fluidCycles<=lead;
    }

    String warning() {
        if (!preparePower && !prepareFluid) return "";
        return "按当前负载提前准备"+(preparePower?" 备用电源（约 "+powerCycles+" 秒）":"")
                +(prepareFluid?" "+fluid+"（约 "+fluidCycles+" 秒）":"")
                +(preparePower && prepareFluid?"，先补"+(powerCycles<=fluidCycles?"电":"液")+"，再核对另一项余量":"")
                +(imminent()?"，优先保障供氧，无补给时撤至安全点":"");
    }
}
