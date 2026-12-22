package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import static cn.minerealms.astracivilization.bandfolk.PlanetSupply.pos;

/** One independent pressure history per colony. Never infer that a running motor means breathable air. */
final class ColonyCare {
    private ColonyCare() {}

    static boolean hold(ServerLevel level,BandData.Band band) {
        var base=ColonyCycle.local(band.workOrder,level);
        if (ColonyCharter.hold(level,band,base)) return true;
        if (!base.contains("值守站")) return false;
        var mark=base.getCompound("值守站");
        if (!mark.hasUUID("Issuer") || !band.canManage(mark.getUUID("Issuer")) || !level.hasChunkAt(pos(mark))) return true;
        long now=level.getGameTime();
        if (!base.contains("Checked") || now-base.getLong("Checked")>=20 || now<base.getLong("Checked")) {
            var state=CrewSpace.call("read",level,pos(mark),null,band.commander);
            sample(base,state,now);
            BandData.get(level).setDirty();
        }
        return base.getBoolean("Suspended");
    }

    static void sample(CompoundTag base,CompoundTag state,long now) {
        int pressure=state.getInt("Pressure");
        int previous=base.getInt("Air");
        boolean known=state.getBoolean("Known");
        boolean powered=state.getInt("Power")>=state.getInt("MinPower");
        boolean falling=base.contains("Air") && pressure<previous;
        boolean alarm=!known || !state.getBoolean("Enabled") || !powered || !state.getBoolean("Active")
                || !state.getBoolean("Breathable") || state.contains("Breach") || !state.getString("Need").isEmpty() || falling;
        if (alarm && !base.getBoolean("Suspended")) base.putInt("Outages",base.getInt("Outages")+1);
        if (!alarm && base.getBoolean("Suspended")) base.putInt("Recovered",base.getInt("Recovered")+1);
        base.putBoolean("Suspended",alarm);
        base.putLong("Checked",now);
        base.putInt("Air",pressure);
        base.putInt("Energy",state.getInt("Power"));
        base.putString("Health",!known?"设备离线":state.contains("Breach")?"舱体破损，请修复":
                !state.getBoolean("Enabled")?"手动关闭":!powered?"供氧断电":falling?"气压下降":
                alarm?"正在恢复供氧 "+state.getString("Need"):"可生产");
    }

    static void report(CompoundTag o,StringBuilder s) {
        var all=o.getCompound("Bases");
        for (String world:all.getAllKeys()) {
            var base=all.getCompound(world);
            if (!base.contains("值守站")) continue;
            s.append("\n").append(world).append(" 供氧 ").append(pos(base.getCompound("值守站")).toShortString())
                    .append(" 电量 ").append(base.getInt("Energy")).append(" 气压 ").append(base.getInt("Air"))
                    .append(" ").append(base.getString("Health")).append(" 恢复 ").append(base.getInt("Recovered"));
        }
    }
}
