package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Separate histories for each registered controller. Never load a remote chunk to sample it. */
final class StationWatch {
    static final List<String> GENERATORS=List.of("发电机","发电机2","发电机3");
    static final List<String> STATIONS = names("值守站"), SHELTERS = names("避难点");
    private static List<String> names(String prefix) {
        var result = new ArrayList<String>();
        result.add(prefix);
        for (int i=2;i<=8;i++) result.add(prefix+i);
        return List.copyOf(result);
    }
    static Set<String> sites(Set<String> base) {
        var all=new LinkedHashSet<>(base);
        all.addAll(GENERATORS);
        all.addAll(STATIONS);
        all.addAll(SHELTERS);
        return Set.copyOf(all);
    }

    static int airFor(double oneWay,boolean rescue) {
        return 20+(rescue?5:12)+(int)Math.ceil(2*Math.max(0,oneWay)/1.5);
    }

    // One itinerary, not two independent "round trips" from the same origin.
    static int airVia(BlockPos origin,BlockPos depot,BlockPos target) {
        double distance=Math.sqrt(origin.distSqr(depot))+Math.sqrt(depot.distSqr(target))
                +Math.sqrt(target.distSqr(origin));
        return airFor(distance*.5,false)+4; // inspect, exchange the spent container, verify
    }

    static int deadline(CompoundTag trend,int pressure,int energy,int minimum,long now) {
        long elapsed=now-trend.getLong("Sample");
        int drop=trend.getInt("Pressure")-pressure;
        // Compare the shorter of the measured air runway and a static pressure margin.
        int air=Math.max(0,Math.min(100,pressure));
        int ticks=air*20;
        if (drop>0 && elapsed>0 && elapsed<=60 && trend.contains("Sample"))
            ticks=(int)Math.min(ticks,air*elapsed/drop);
        return ticks*1024 + (int)Math.min(1023,Math.max(0,energy)*1023L/Math.max(1,minimum));
    }

    static void hold(CompoundTag book,ServerLevel level,BlockPos at,long now) {
        if (!book.getBoolean("AirFirst")) return;
        var flags=book.getCompound("SafetyHolds");
        var flag=new CompoundTag();
        flag.putLong("Until",now+12);
        flag.putLong("At",at.asLong());
        flags.put(level.dimension().location().toString(),flag);
        book.put("SafetyHolds",flags);
    }
    static String pause(CompoundTag book,ServerLevel level,long now) {
        if (!book.getBoolean("AirFirst")) return "";
        var flag=book.getCompound("SafetyHolds").getCompound(level.dimension().location().toString());
        long ttl=flag.getLong("Until")-now;
        return ttl>0 && ttl<=12 ? "值守站 "+BlockPos.of(flag.getLong("At")).toShortString()
                +" 供氧告急，先救援，稳定后自动开下一批" : "";
    }
}
