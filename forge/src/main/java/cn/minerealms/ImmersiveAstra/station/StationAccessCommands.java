package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class StationAccessCommands {
    private StationAccessCommands() {}

    private static boolean visible(StationData.Station station, net.minecraft.server.level.ServerPlayer player) {
        var actor = player.getUUID();
        return station.owns(actor) || station.accessible(actor)
                || (actor.equals(station.offeredTo) && !station.teamOwned && station.offerRevision == station.revision
                    && station.offerExpires > player.server.overworld().getGameTime());
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var station = Commands.argument("id", UuidArgument.uuid()).suggests((ctx, builder) -> {
            var player = ctx.getSource().getPlayer();
            if (player != null) StationData.get(player.server).all().stream()
                    .filter(s -> visible(s, player) && s.id.toString().startsWith(builder.getRemainingLowerCase()))
                    .forEach(s -> builder.suggest(s.id.toString(), Component.literal(s.label())));
            return builder.buildFuture();
        });
        station.then(Commands.literal("team")
                .then(Commands.literal("on").executes(ctx -> share(ctx, true)))
                .then(Commands.literal("off").executes(ctx -> share(ctx, false))));
        StationManagement.register(station);
        station.then(roles(true)).then(roles(false));
        station.then(Commands.literal("status").then(Commands.argument("player", GameProfileArgument.gameProfile())
                .executes(ctx -> {
                    var s = ownedStation(ctx);
                    var profiles = GameProfileArgument.getGameProfiles(ctx, "player");
                    if (s == null || profiles.size() != 1) return failed(ctx);
                    var profile = profiles.iterator().next();
                    var id = profile.getId();
                    boolean fromTeam = s.sharedTeam() != null && StationParty.contains(s.sharedTeam(), id);
                    ctx.getSource().sendSuccess(() -> Component.translatable("immersiveastra.station.permissions.status",
                            s.name, profile.getName(), s.roles(id).toString(), Component.translatable(fromTeam ? "options.on" : "options.off")), false);
                    return 1;
                })));
        var root = Commands.literal("station").executes(ctx -> {
            var p = ctx.getSource().getPlayerOrException();
            for (var s : StationData.get(p.server).all()) {
                if (visible(s, p))
                    ctx.getSource().sendSuccess(() -> Component.literal(s.label() + "  " + s.id
                            + (s.retired ? " [retired]" : s.archived ? " [archived]" : "")), false);
            }
            return 1;
        }).then(station);
        var flight = Commands.literal("flight");
        flight.then(Commands.literal("passenger").then(Commands.argument("player", GameProfileArgument.gameProfile()).executes(ctx -> {
            var pilot = ctx.getSource().getPlayerOrException();
            var guests = GameProfileArgument.getGameProfiles(ctx, "player");
            if (guests.size() != 1) return failed(ctx);
            var guestId = guests.iterator().next().getId();
            var vehicle = pilot.getVehicle();
            boolean invited = vehicle instanceof HvRocketEntity rocket ? rocket.invitePassenger(pilot, guestId)
                    : vehicle instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity ship && ship.invitePassenger(pilot, guestId);
            if (!invited) return failed(ctx);
            var guest = pilot.server.getPlayerList().getPlayer(guestId);
            if (guest != null) guest.sendSystemMessage(Component.translatable(
                    "immersiveastra.station.permissions.boarding_invite", pilot.getDisplayName()));
            return result(ctx, true, "invited");
        })));
        flight.then(Commands.literal("disembark").executes(ctx -> {
            var p = ctx.getSource().getPlayerOrException();
            var vehicle = p.getVehicle();
            return result(ctx, vehicle instanceof HvRocketEntity rocket ? rocket.leavePassengerSeat(p)
                    : vehicle instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity ship && ship.leavePassengerSeat(p), "left");
        }));
        flight.then(Commands.literal("berths").executes(ctx -> {
            var pilot = ctx.getSource().getPlayerOrException();
            var desk = StationData.get(pilot.server).at(pilot.getX(), pilot.getZ());
            if (!pilot.level().dimension().equals(StationService.host(pilot.server)) || desk == null || !desk.canDock(pilot.getUUID()) || !pilot.blockPosition().closerThan(desk.core(), 6)) return 0;
            var ledger = StationBerths.get(pilot.server);
            for (var port : StationBerths.Port.values()) {
                if (port == StationBerths.Port.L1) continue;
                var claim = ledger.claim(desk.id, port);
                String state = claim == null ? "free" : claim.moored() ? "moored" : "reserved_status";
                String marker = port == StationBerths.Port.P3 ? StationPassengerPorts.heavyMarker(desk).toShortString() : port == StationBerths.Port.P2 ? StationPassengerPorts.secondMarker(desk).toShortString() : "";
                var message = Component.translatable("immersiveastra.berth.status", port.name(),
                        Component.translatable("immersiveastra.berth." + state), marker);
                ctx.getSource().sendSuccess(() -> message, false);
            }
            return 1;
        }));
        IaCommands.mount(event.getDispatcher(), root);
        IaCommands.mount(event.getDispatcher(), flight);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> roles(boolean enable) {
        var node = Commands.literal(enable ? "grant" : "revoke");
        for (var role : StationData.Role.values()) {
            node.then(Commands.literal(role.name().toLowerCase(Locale.ROOT))
                    .then(Commands.argument("player", GameProfileArgument.gameProfile()).executes(ctx -> {
                        var s = ownedStation(ctx);
                        var profiles = GameProfileArgument.getGameProfiles(ctx, "player");
                        var p = ctx.getSource().getPlayerOrException();
                        return result(ctx, s != null && profiles.size() == 1 && StationData.get(p.server)
                                .setRole(s, p.getUUID(), profiles.iterator().next().getId(), role, enable), "updated");
                    })));
        }
        return node;
    }

    private static StationData.Station ownedStation(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        var p = ctx.getSource().getPlayerOrException();
        var data = StationData.get(p.server);
        data.refreshTeams();
        var s = data.station(UuidArgument.getUuid(ctx, "id"));
        return s != null && !s.isElevator() && s.owns(p.getUUID()) ? s : null;
    }

    private static int share(CommandContext<CommandSourceStack> ctx, boolean enabled) throws CommandSyntaxException {
        var s = ownedStation(ctx);
        var p = ctx.getSource().getPlayerOrException();
        if (s == null) return failed(ctx);
        if (enabled && StationParty.id(p.getUUID()) == null) {
            ctx.getSource().sendFailure(Component.translatable("immersiveastra.station.permissions.need_party"));
            return 0;
        }
        if (s.teamOwned && (enabled || !StationManagement.idle(p.server,s))) return failed(ctx);
        StationData.get(p.server).setTeamSharing(s, p.getUUID(), enabled);
        return result(ctx, true, enabled ? "team_on" : "team_off");
    }

    private static int failed(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendFailure(Component.translatable("immersiveastra.station.permissions.unavailable"));
        return 0;
    }

    private static int result(CommandContext<CommandSourceStack> ctx, boolean accepted, String key) {
        if (!accepted) return failed(ctx);
        ctx.getSource().sendSuccess(() -> Component.translatable("immersiveastra.station.permissions." + key), false);
        return 1;
    }
}
