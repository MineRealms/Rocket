package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.network.chat.Component;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import java.util.UUID;

final class TerminalPlatform {
    // Keep translatable components intact across the station snapshot channel.
    static String encode(Component text, net.minecraft.world.level.Level level) {
        return text == null ? "" : Component.Serializer.toJson(text, level.registryAccess());
    }
    static String decode(String text, net.minecraft.world.level.Level level) {
        if (!text.startsWith("{") || level == null) return text;
        var message = Component.Serializer.fromJson(text, level.registryAccess());
        return message == null ? "" : message.getString();
    }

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
    static Component action(int kind) {return switch(kind) {
        case 1 -> Component.translatable("ia.ui.terminal.integrity");
        case 2 -> Component.translatable("ia.ui.terminal.visibility");
        case 3 -> Component.translatable("ia.ui.terminal.berth");
        default -> Component.translatable("ia.ui.terminal.systems");
    };}
    static Component perform(ServerPlayer p,int kind) {
        var s=StationSystems.stationAt(p.serverLevel(),p.blockPosition());
        return switch(kind) {
            case 1 -> Component.translatable("ia.ui.terminal.sealed", s.sealedCells(p.serverLevel()).size());
            case 2 -> {
                var view=StationService.view(s);
                yield view==null ? Component.translatable("ia.ui.terminal.no_reading")
                        : Component.translatable("ia.ui.terminal.sun_view",String.format(java.util.Locale.ROOT,"%.2f",view.light().visibleFraction()*100));
            }
            case 3 -> s.docked()?Component.translatable("ia.ui.terminal.locked"):Component.translatable("ia.ui.terminal.empty");
            default -> s.operational()?Component.translatable("ia.ui.terminal.nominal"):Component.translatable("ia.ui.terminal.fault");
        };
    }
}
