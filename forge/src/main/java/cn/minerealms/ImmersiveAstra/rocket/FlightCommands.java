package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.station.*;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

final class FlightCommands {
    private FlightCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        IaCommands.mount(dispatcher, Commands.literal("tanker")
                .then(Commands.literal("launch").then(Commands.argument("pad", BlockPosArgument.blockPos())
                        .then(Commands.argument("station", UuidArgument.uuid()).executes(ctx -> {
                            var player = ctx.getSource().getPlayerOrException();
                            var pad = pad(player, BlockPosArgument.getLoadedBlockPos(ctx, "pad"));
                            return pad != null && pad.launchTanker(player, UuidArgument.getUuid(ctx, "station")) ? 1 : 0;
                        }))))
                .then(Commands.literal("recover").then(Commands.argument("pad", BlockPosArgument.blockPos()).executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    var pad = pad(player, BlockPosArgument.getLoadedBlockPos(ctx, "pad"));
                    return pad != null && pad.craft() != null && pad.craft().missionPurpose() == cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose.TANKER && pad.action("recover", player.getUUID()) ? 1 : 0;
                })))
                .then(Commands.literal("refuel").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    return player.getVehicle() instanceof HvRocketEntity ship && ship.refuel(player) ? 1 : 0;
                }))
                .then(Commands.literal("status").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    var station = StationService.current(player);
                    if (station == null || !station.canAccessCargo(player.getUUID())
                            || !player.blockPosition().closerThan(station.core(), 8)) return 0;
                    int stock = StationBerths.get(player.server).tankerStock(station.id);
                    player.sendSystemMessage(Component.literal("C-20 / " + stock * 1000 + " mB light fuel + " + stock * 1800 + " mB LOX"));
                    return 1;
                })));
        IaCommands.mount(dispatcher, Commands.literal("s50")
                .then(Commands.literal("dock").then(Commands.argument("station", UuidArgument.uuid()).executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    return player.getVehicle() instanceof RocketEntity ship
                            && ship.dockCrew(player, UuidArgument.getUuid(ctx, "station")) ? 1 : 0;
                })))
                .then(Commands.literal("leave").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    return player.getVehicle() instanceof RocketEntity ship && ship.leaveCrew(player) ? 1 : 0;
                }))
                .then(Commands.literal("board").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    var ship = docked(player);
                    return ship != null && ship.boardCrew(player) ? 1 : 0;
                }))
                .then(Commands.literal("return").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    return player.getVehicle() instanceof RocketEntity ship && ship.returnCrew(player) ? 1 : 0;
                })));
    }

    private static HvGroundMachine pad(ServerPlayer player, BlockPos position) {
        var level = player.serverLevel();
        return player.isAlive() && !player.isSpectator() && player.blockPosition().closerThan(position, 8)
                && level.mayInteract(player, position) && MetaMachine.getMachine(level, position) instanceof HvGroundMachine pad
                ? pad : null;
    }

    private static RocketEntity docked(ServerPlayer player) {
        var station = StationService.current(player);
        if (station == null || !player.blockPosition().closerThan(station.core(), 5)) return null;
        var claim = StationBerths.get(player.server).claim(station.id, StationBerths.Port.P3);
        if (claim == null || !claim.moored()) return null;
        return player.serverLevel().getEntity(claim.ship()) instanceof RocketEntity ship ? ship : null;
    }
}
