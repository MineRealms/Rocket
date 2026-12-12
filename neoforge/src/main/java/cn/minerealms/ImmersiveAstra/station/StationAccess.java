package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.EnumSet;
import java.util.Locale;
import java.util.UUID;

final class StationAccess {
    enum Role { VISITOR, CREW, ENGINEER, CARGO }

    static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("station").executes(c -> handle(c, "status", null));
        for (String op : new String[]{"commission","supply","moon","earth"})
            root.then(Commands.literal(op).executes(c -> handle(c,op,null)));
        for (String command : new String[]{"grant", "revoke"}) {
            var action = Commands.literal(command);
            for (Role role : Role.values()) {
                action.then(Commands.literal(role.name().toLowerCase(Locale.ROOT))
                        .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                .executes(c -> handle(c, command, role))));
            }
            root.then(action);
        }
        root.then(Commands.literal("team")
                .then(Commands.literal("on").executes(c -> handle(c, "on", null)))
                .then(Commands.literal("off").executes(c -> handle(c, "off", null))));
        root.then(Commands.literal("visit").then(Commands.argument("player", GameProfileArgument.gameProfile())
                .executes(c -> handle(c, "visit", null))));
        root.then(Commands.literal("home").executes(c -> handle(c, "home", null)));
        event.getDispatcher().register(root);
    }

    private static int handle(CommandContext<CommandSourceStack> ctx, String action, Role role) throws CommandSyntaxException {
        ServerPlayer actor = ctx.getSource().getPlayerOrException();
        var space = actor.server.getLevel(SpaceRuntime.SPACE);
        if (space == null) return 0;
        var data = StationIndex.get(space);
        UUID actorId = actor.getUUID(), target = actorId;
        if (role != null || action.equals("visit")) {
            var profiles = GameProfileArgument.getGameProfiles(ctx, "player");
            if (profiles.size() != 1) return 0;
            target = profiles.iterator().next().getId();
        }
        var station = data.service(actorId);
        if (action.equals("home")) data.visit(actorId, actorId);
        else if (action.equals("visit")) {
            var destination = data.service(target);
            if (destination == null || !destination.dock(actorId)) return fail(actor);
            data.visit(actorId, target);
        } else if (station == null) return fail(actor);
        else if (action.equals("commission") || action.equals("supply") || action.equals("moon") || action.equals("earth"))
            return station.orbit.command(actor,station,action);
        else if (role != null) {
            if (target.equals(actorId)) return fail(actor);
            var rights = station.roles.computeIfAbsent(target, id -> EnumSet.noneOf(Role.class));
            if (action.equals("grant")) rights.add(role); else rights.remove(role);
            if (rights.isEmpty()) station.roles.remove(target);
        } else if (action.equals("status")) {
            station.status(actor);
            return 1;
        } else {
            UUID team = action.equals("on") ? StationParty.id(actorId) : null;
            if (action.equals("on") && team == null) return fail(actor);
            station.team = team;
        }
        data.setDirty();
        actor.displayClientMessage(Component.translatable("astra.station.updated", action), false);
        return 1;
    }

    private static int fail(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("astra.station.not_available"), false);
        return 0;
    }
}
