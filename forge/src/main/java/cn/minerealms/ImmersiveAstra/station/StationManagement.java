package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips;
import cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/** Lifecycle commands are checked again on the server, including when invoked from a stale directory. */
public final class StationManagement {
    private StationManagement() {}

    static void register(RequiredArgumentBuilder<CommandSourceStack, UUID> station) {
        station.then(Commands.literal("refit").executes(ctx -> StationRefit.remote(
                ctx.getSource().getPlayerOrException(), UuidArgument.getUuid(ctx,"id"))));
        station.then(Commands.literal("site").executes(ctx -> run(ctx,"site")));
        station.then(Commands.literal("rename").then(Commands.argument("name", StringArgumentType.greedyString())
                .executes(ctx -> run(ctx,"rename"))));
        station.then(Commands.literal("transfer").then(Commands.argument("player", EntityArgument.player())
                .executes(ctx -> run(ctx,"transfer"))));
        station.then(Commands.literal("retire").executes(ctx -> fail(ctx,"confirm"))
                .then(Commands.literal("confirm").executes(ctx -> run(ctx,"retire"))));
        station.then(Commands.literal("team").then(Commands.literal("own").executes(ctx -> run(ctx,"own"))));
        for (String action : new String[]{"archive","restore","select","accept","cancel"})
            station.then(Commands.literal(action).executes(ctx -> run(ctx,action)));
    }

    public static boolean busy(MinecraftServer server, StationData.Station s) {
        if (s.travel != StationData.Travel.IDLE || s.expansionJob != 0 || s.status == StationData.Status.BUILDING
                || !s.docked.isEmpty() || s.lander != null || s.shipmentCraft != null
                || s.status == StationData.Status.RESERVED && (s.delivery != null
                    || !s.escrow.getList("Items",Tag.TAG_COMPOUND).isEmpty() || !s.partialDeliveries.isEmpty())
                || !s.constructionShipment.getList("Items",Tag.TAG_COMPOUND).isEmpty()
                || StationService.workflowActive(server,s) || StationLogistics.get(server).busy(s.id)
                || HvProgramData.get(server).missions().stream().anyMatch(m -> m.active && s.id.equals(m.station))
                || cn.minerealms.ImmersiveAstra.orbitalmagic.rift.RiftData.active(server,s.id)
                || StationHatchRelay.inTransit(server,s.id)
                || FreightData.get(server).stationBusy(server,s.id)) return true;
        return s.isElevator() && (ElevatorTrips.get(server).busy(s.id)
                || HeavyElevatorConstruction.busy(server.overworld(),s.id));
    }

    private static int run(CommandContext<CommandSourceStack> ctx, String action) throws CommandSyntaxException {
        var actor = ctx.getSource().getPlayerOrException();
        var server = actor.server;
        var data = StationData.get(server);
        data.refreshTeams();
        var s = data.station(UuidArgument.getUuid(ctx,"id"));
        var id = actor.getUUID();
        long now = server.overworld().getGameTime();
        if (s == null || actor.isSpectator()) return fail(ctx,"denied");
        if (action.equals("site")) {
            if (!s.owns(id) && !actor.hasPermissions(2)) return fail(ctx,"denied");
            var anchor = s.anchor();
            long outside = s.annexes.stream().flatMap(annex -> annex.blocks().stream())
                    .filter(cell -> !s.contains(anchor.getX()+cell.local().getX(),anchor.getZ()+cell.local().getZ()))
                    .count();
            ctx.getSource().sendSuccess(() -> Component.translatable("immersiveastra.station.site.summary",
                    s.label(),anchor.toShortString(),2048,outside),false);
            ctx.getSource().sendSuccess(() -> Component.translatable("immersiveastra.station.site.pending",
                    s.docked.size(),busy(server,s) ? 1 : 0),false);
            return 1;
        }
        if (action.equals("select")) {
            if (!data.select(id,s)) return fail(ctx,"denied");
        } else if (action.equals("accept")) {
            if (!id.equals(s.offeredTo) || now >= s.offerExpires || s.offerRevision != s.revision || s.teamOwned
                    || s.isElevator() || s.archived) return fail(ctx,"expired");
            if (!data.hasRoom(id,false)) return fail(ctx,"capacity");
            if (!idle(server,s)) return fail(ctx,"busy");
            data.transfer(s,id);
        } else {
            if (!s.owns(id)) return fail(ctx,"denied");
            switch (action) {
                case "rename" -> {
                    var name = StringArgumentType.getString(ctx,"name").strip();
                    if (name.isEmpty() || name.length() > 40 || name.codePoints().anyMatch(c ->
                            Character.isISOControl(c) || Character.getType(c) == Character.FORMAT || c == 167))
                        return fail(ctx,"name");
                    s.name = name;
                    data.accessChanged(s);
                }
                case "restore" -> {
                    if (!data.restore(s)) return fail(ctx,"capacity");
                }
                case "archive", "retire" -> {
                    boolean retire = action.equals("retire");
                    if (retire && s.risk.hasMaintenance()) {
                        actor.displayClientMessage(Component.translatable("immersiveastra.station.risk.lifecycle"),false);
                        return 0;
                    }
                    if (s.retired || !retire && (s.archived || s.isElevator())) return fail(ctx,"denied");
                    if (!idle(server,s)) return fail(ctx,"busy");
                    StationService.keep(server,s,false);
                    data.close(s, retire, s.cursor == 0 && s.status == StationData.Status.RESERVED);
                }
                case "own" -> {
                    if (!idle(server,s)) return fail(ctx,"busy");
                    if (!data.bindTeam(s,id)) return fail(ctx,"leader");
                }
                case "transfer" -> {
                    var to = EntityArgument.getPlayer(ctx,"player");
                    if (s.teamOwned || s.archived || s.isElevator() || id.equals(to.getUUID())) return fail(ctx,"denied");
                    if (!idle(server,s)) return fail(ctx,"busy");
                    s.offeredTo = to.getUUID();
                    s.offerExpires = now + 6000;
                    s.offerRevision = s.revision;
                    to.sendSystemMessage(Component.translatable("immersiveastra.station.manage.offer",
                            actor.getDisplayName(),s.label(),"/rocket station " + s.id + " accept"));
                }
                case "cancel" -> s.offeredTo = null;
                default -> { return fail(ctx,"denied"); }
            }
        }
        StationVisibility.publish(server);
        ctx.getSource().sendSuccess(() -> Component.translatable("immersiveastra.station.manage.done",s.label()),false);
        return 1;
    }

    static boolean idle(MinecraftServer server, StationData.Station station) {
        var level = server.getLevel(StationService.host(server));
        return level != null && level.players().stream().noneMatch(p -> station.contains(p.getX(),p.getZ()))
                && !busy(server,station);
    }

    private static int fail(CommandContext<CommandSourceStack> ctx,String key) {
        ctx.getSource().sendFailure(Component.translatable("immersiveastra.station.manage." + key));
        return 0;
    }
}
