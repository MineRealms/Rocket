package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;

/** Keep the incident open across independent power, room and pressure faults.
 * Use actual station readings. No out-of-dimension crew or load tickets. */
final class AirIncident {
    private AirIncident() {}
    static void unmanned(ServerLevel world,BandData.Band band,Map<ServerLevel,List<PathfinderMob>> local) {
        var book=band.workOrder;
        if (!book.getBoolean("AirFirst")) return;
        // Reuse the server's dimension lookup, never enumerate chunks or crew by radius.
        for (String key:StationWatch.STATIONS) {
            if (book.contains(key)) include(world,band,book.getCompound(key),local);
        }
        var bases=book.getCompound("Office").getCompound("Bases");
        for (String id:bases.getAllKeys()) {
            var base=bases.getCompound(id);
            if (base.contains("值守站")) include(world,band,base.getCompound("值守站"),local);
        }
    }
    private static void include(ServerLevel world,BandData.Band band,CompoundTag mark,Map<ServerLevel,List<PathfinderMob>> local) {
        if (!mark.hasUUID("Issuer") || !band.canManage(mark.getUUID("Issuer"))) return;
        var level=PlanetNetwork.world(world,mark);
        if (level!=null && !local.containsKey(level) && level.hasChunkAt(PlanetSupply.pos(mark)))
            local.put(level,new ArrayList<>());
    }

    record Finding(boolean hold,boolean isolation,boolean verified,boolean falling,String text) {}
    static Finding evaluate(CompoundTag history,CompoundTag state,long now) {
        boolean known=state.getBoolean("Known");
        int p=state.getInt("Pressure"),eu=state.getInt("Power"),min=state.getInt("MinPower");
        var test=history.getCompound("Stability");
        history.put("Stability",test);
        long dt=now-test.getLong("Tick");
        boolean recent=test.contains("Tick") && dt>=0 && dt<=60;
        int last=recent?test.getInt("Pressure"):p;
        boolean falling=known && p<last;
        boolean leak=state.contains("Breach");
        boolean isolated=!known || !state.getBoolean("Enabled") || leak;
        boolean good=!isolated && !falling && eu>=min && state.getBoolean("Active")
                && state.getBoolean("Breathable") && state.getString("Need").isEmpty();
        var reasons=new StringJoiner("、");
        if (!known) reasons.add("无法读取，待现场复查");
        else {
            if (!state.getBoolean("Enabled")) reasons.add("手动停机");
            if (leak) reasons.add("破口 "+BlockPos.of(state.getLong("Breach")).toShortString()+"，请玩家修复");
            if (eu<min) reasons.add("缺电");
            if (!state.getString("Need").isEmpty()) reasons.add("缺"+state.getString("Need"));
            if (falling) reasons.add((state.getBoolean("Active")?"运行中仍失压 ":"气压下降 ")+last+"→"+p);
            if (!state.getBoolean("Breathable")) reasons.add("不可呼吸");
            if (!state.getBoolean("Active") && reasons.length()==0) reasons.add("设备未运行");
        }
        if (!good) {
            if (!test.contains("Since")) test.putLong("Since",now);
            test.remove("Recovering");
            test.putString("Reason",reasons.toString());
        } else if (test.contains("Since")) {
            if (!test.contains("Recovering") || !recent) test.putLong("Recovering",now);
            long span=now-test.getLong("Recovering");
            if (span>=40) {
                test.putLong("Duration",Math.max(0,now-test.getLong("Since")));
                test.remove("Since");
                test.remove("Recovering");
            } else reasons.add("已启动，观察气压 "+span+"/40 刻");
        }
        if (known) {
            test.putLong("Tick",now);
            test.putInt("Pressure",p);
        }
        boolean hold=test.contains("Since");
        return new Finding(hold,isolated,good && !hold,falling,reasons.toString());
    }

    static String report(CompoundTag record,long now) {
        var test=record.getCompound("Stability");
        if (!test.contains("Reason")) return "";
        if (!test.contains("Since")) return "上次恢复用时 "+test.getLong("Duration")+" 刻";
        return "待处理 "+test.getString("Reason")+"，已持续 "+Math.max(0,now-test.getLong("Since"))+" 刻";
    }
}
