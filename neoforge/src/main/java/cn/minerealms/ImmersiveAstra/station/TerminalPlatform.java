package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import java.util.UUID;

final class TerminalPlatform {
    static TerminalService.HabitatStatus habitatStatus(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var station = StationSystems.sceneStation(level, pos);
        if (station == null || station != StationSystems.sceneStation(level, player.blockPosition())
                || !station.visit(player.getUUID())) return null;
        return new TerminalService.HabitatStatus(station.label(), station.operational(), station.energy(),
                station.capacity(), station.oxygen(), station.docked() ? 1 : 0);
    }

    static TerminalService.Link link(ServerLevel level,BlockPos wall) {
        var s=StationSystems.stationAt(level,wall);
        if(s==null || s.sealed || (!StationWing.fixed(s,wall) && !StationModules.fixed(s,wall) && !StationSystems.supplyLight(level,wall,0)))return null;
        var view=StationService.view(s);
        return new TerminalService.Link(s.id,s.label(),s.energy(),s.capacity(),s.oxygen(),s.heat,s.annexes.size(),
                s.docked()?1:0,s.orbit.body,view==null?0:(int)Math.round(view.light().visibleFraction()*100),s.cabins.solar,s.online && s.backbone && s.energy()>640,new TerminalService.Power(0,0,0));
    }
    static boolean access(ServerPlayer p,UUID id) {
        var s=StationSystems.stationAt(p.serverLevel(),p.blockPosition());
        return s!=null && s.id.equals(id) && s.visit(p.getUUID());
    }
    static String action(int kind) {return switch(kind) {
        case 1 -> "检查舱室密封";
        case 2 -> "测量太阳可见度";
        case 3 -> "检查泊位";
        default -> "检查站务系统";
    };}
    static String perform(ServerPlayer p,int kind) {
        var s=StationSystems.stationAt(p.serverLevel(),p.blockPosition());
        return switch(kind) {
            case 1 -> "已密封空间 "+s.sealedCells(p.serverLevel()).size()+" m³";
            case 2 -> String.format(java.util.Locale.ROOT,"太阳可见度 %.2f%%",StationService.view(s).light().visibleFraction()*100);
            case 3 -> s.docked()?"泊位已锁定":"暂无飞船停靠";
            default -> s.operational()?"站务系统正常":"请检查核心、能源、供氧和航行状态";
        };
    }
}
