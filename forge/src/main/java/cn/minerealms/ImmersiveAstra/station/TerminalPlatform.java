package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import java.util.UUID;

final class TerminalPlatform {
    static TerminalService.HabitatStatus habitatStatus(ServerPlayer player, BlockPos pos) {
        var station = StationService.current(player);
        if (station == null || !station.contains(pos.getX(), pos.getZ()) || station.isElevator()
                || !station.accessible(player.getUUID())) return null;
        var level = player.serverLevel();
        boolean online = station.status == StationData.Status.READY && station.energy > 640
                && level.hasChunkAt(station.core())
                && MetaMachine.getMachine(level, station.core()) instanceof StationMachine core && core.isFormed();
        return new TerminalService.HabitatStatus(station.label(), online, (int) station.energy,
                station.capacity(), (int) station.oxygen, station.docked.size());
    }

    static TerminalService.Link link(ServerLevel level,BlockPos wall) {
        if(!level.dimension().equals(StationService.host(level.getServer())))return null;
        var s=StationData.get(level.getServer()).at(wall.getX(),wall.getZ());
        if(s==null || s.archived || s.isElevator() || !StationTemplate.isLightingMount(level,s,wall))return null;
        var view=StationService.view(s);
        boolean ok=s.status==StationData.Status.READY && s.energy>640 && level.hasChunkAt(s.core())
                && MetaMachine.getMachine(level,s.core()) instanceof StationMachine core && core.isFormed();
        return new TerminalService.Link(s.id,s.label(),(int)s.energy,s.capacity(),(int)s.oxygen,s.industrialHeat,
                s.annexes.size(),s.docked.size(),s.body,view==null?0:(int)Math.round(view.light().visibleFraction()*100),s.cabins.solar,ok,StationWallPower.reading(level,s.id));
    }
    static boolean access(ServerPlayer p,UUID id) {
        var s=StationService.current(p);
        return s!=null && s.id.equals(id) && s.accessible(p.getUUID());
    }
    static String action(int kind) {
        return switch(kind) {
            case 0 -> "为舱外服充电";
            case 1 -> "检测气密性";
            case 2 -> "测量太阳可见度";
            case 3 -> "登上停靠飞船";
            case 4 -> "投入维生补给筒";
            default -> "检查主结构";
        };
    }
    static String perform(ServerPlayer p,int kind) {
        var s=StationService.current(p);
        var level=p.serverLevel();
        switch(kind) {
            case 0 -> {
                if(!s.owns(p.getUUID()))return "需要站长权限";
                double start=s.energy;
                StationService.chargeSuit(s,p,level);
                return s.energy<start ? "已充入 "+(long)(start-s.energy)+" EU" : "请穿戴需要充电的舱外服";
            }
            case 1 -> {
                var leaks=StationPressure.leaks(level,s);
                return leaks.isEmpty()?"未发现泄漏点":"发现 "+leaks.size()+" 处泄漏 · "+leaks.get(0).toShortString();
            }
            case 2 -> {
                var view=StationService.view(s);
                return view==null?"观测数据暂不可用":String.format(java.util.Locale.ROOT,"太阳可见度 %.2f%%  ·  %s",view.light().visibleFraction()*100,s.body);
            }
            case 3 -> {
                if(!s.canDock(p.getUUID()))return "需要船员权限";
                for(var ship : java.util.List.copyOf(s.docked)) {
                    if(level.getEntity(ship) instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity rocket && rocket.boardFromStation(p,s))
                        return "已登船";
                }
                return "暂无允许登乘的载人飞船";
            }
            case 4 -> {
                if(!s.canAccessCargo(p.getUUID()))return "需要货运权限";
                double start=s.oxygen+s.absorber;
                StationService.supplyFromPlayer(s,p,level);
                return s.oxygen+s.absorber>start ? "已补充维生储备":"储备已满、航行中或缺少补给筒";
            }
            default -> {return StationTemplate.structureIntact(level,s)?"母站结构完整":"母站结构需要维修";}
        }
    }
}
