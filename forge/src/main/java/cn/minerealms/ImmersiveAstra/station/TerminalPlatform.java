package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.network.chat.Component;

import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import java.util.UUID;

final class TerminalPlatform {
    // Keep translatable components intact across the station snapshot channel.
    static String encode(Component text, net.minecraft.world.level.Level level) {
        return text == null ? "" : Component.Serializer.toJson(text);
    }
    static String decode(String text, net.minecraft.world.level.Level level) {
        if (!text.startsWith("{") || level == null) return text;
        var message = Component.Serializer.fromJson(text);
        return message == null ? "" : message.getString();
    }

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
    static Component action(int kind) {
        return switch(kind) {
            case 0 -> Component.translatable("ia.ui.terminal.charge");
            case 1 -> Component.translatable("ia.ui.terminal.seal");
            case 2 -> Component.translatable("ia.ui.terminal.visibility");
            case 3 -> Component.translatable("ia.ui.terminal.board");
            case 4 -> Component.translatable("ia.ui.terminal.restock");
            default -> Component.translatable("ia.ui.terminal.check");
        };
    }
    static Component perform(ServerPlayer p,int kind) {
        var s=StationService.current(p);
        var level=p.serverLevel();
        switch(kind) {
            case 0 -> {
                if(!s.owns(p.getUUID()))return Component.translatable("ia.ui.terminal.owner");
                double start=s.energy;
                StationService.chargeSuit(s,p,level);
                return s.energy<start ? Component.translatable("ia.ui.terminal.charged", (long)(start-s.energy)) : Component.translatable("ia.ui.terminal.suit");
            }
            case 1 -> {
                var leaks=StationPressure.leaks(level,s);
                return leaks.isEmpty()?Component.translatable("ia.ui.terminal.tight"):Component.translatable("ia.ui.terminal.leaks", leaks.size(), leaks.get(0).toShortString());
            }
            case 2 -> {
                var view=StationService.view(s);
                return view==null?Component.translatable("ia.ui.terminal.no_reading"):Component.translatable("ia.ui.terminal.sun_body", String.format(java.util.Locale.ROOT,"%.2f",view.light().visibleFraction()*100),s.body);
            }
            case 3 -> {
                if(!s.canDock(p.getUUID()))return Component.translatable("ia.ui.terminal.crew");
                for(var ship : java.util.List.copyOf(s.docked)) {
                    if(level.getEntity(ship) instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity rocket && rocket.boardFromStation(p,s))
                        return Component.translatable("ia.ui.terminal.aboard");
                }
                return Component.translatable("ia.ui.terminal.no_ship");
            }
            case 4 -> {
                if(!s.canAccessCargo(p.getUUID()))return Component.translatable("ia.ui.terminal.cargo");
                double start=s.oxygen+s.absorber;
                StationService.supplyFromPlayer(s,p,level);
                return s.oxygen+s.absorber>start ? Component.translatable("ia.ui.terminal.loaded"):Component.translatable("ia.ui.terminal.full");
            }
            default -> {return StationTemplate.structureIntact(level,s)?Component.translatable("ia.ui.terminal.intact"):Component.translatable("ia.ui.terminal.repair");}
        }
    }
}
