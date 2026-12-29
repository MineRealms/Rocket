package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import java.util.EnumSet;
import java.util.Locale;
import java.util.UUID;

final class StationAccess {
    enum Role { VISITOR, CREW, ENGINEER, CARGO }

    static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("station").executes(c -> handle(c,"status",null,null));
        permissions(root,false);
        root.then(Commands.literal("visit").then(Commands.argument("player", GameProfileArgument.gameProfile())
                .executes(c -> handle(c,"visit",null,null))));
        root.then(Commands.literal("home").executes(c -> handle(c,"home",null,null)));
        root.then(Commands.literal("list").executes(c -> handle(c,"list",null,null)));
        var site = Commands.argument("id",UuidArgument.uuid()).suggests((ctx,builder) -> {
            var player = ctx.getSource().getPlayer();
            var space = player == null ? null : player.server.getLevel(SpaceRuntime.host());
            if (space != null) for (var s : StationSystems.all(player.server))
                if (visible(s, player.getUUID(), space.getGameTime()) && s.id.toString().startsWith(builder.getRemainingLowerCase())) builder.suggest(s.id.toString(),Component.literal(s.name));
            return builder.buildFuture();
        });
        permissions(site,true);
        for (String cmd : new String[]{"select","seal","unseal","accept","status","cancel","site"})
            site.then(Commands.literal(cmd).executes(c -> handle(c,cmd,null,UuidArgument.getUuid(c,"id"))));
        for (String cmd : new String[]{"strip","decommission","relocate"})
            site.then(Commands.literal(cmd).then(Commands.literal("confirm")
                    .executes(c -> handle(c,cmd,null,UuidArgument.getUuid(c,"id")))));
        site.then(Commands.literal("rename").then(Commands.argument("name",StringArgumentType.greedyString())
                .executes(c -> handle(c,"rename",null,UuidArgument.getUuid(c,"id")))));
        site.then(Commands.literal("transfer").then(Commands.argument("player",GameProfileArgument.gameProfile())
                .executes(c -> handle(c,"transfer",null,UuidArgument.getUuid(c,"id")))));
        IaCommands.mount(event.getDispatcher(), root.then(site));
    }

    private static void permissions(ArgumentBuilder<CommandSourceStack,?> root, boolean explicit) {
        for (String op : new String[]{"commission","supply","moon","earth"})
            root.then(Commands.literal(op).executes(c -> handle(c,op,null,explicit ? UuidArgument.getUuid(c,"id") : null)));
        for (String cmd : new String[]{"grant","revoke"}) {
            var action = Commands.literal(cmd);
            for (Role role : Role.values())
                action.then(Commands.literal(role.name().toLowerCase(Locale.ROOT))
                        .then(Commands.argument("player",GameProfileArgument.gameProfile())
                                .executes(c -> handle(c,cmd,role,explicit ? UuidArgument.getUuid(c,"id") : null))));
            root.then(action);
        }
        var team = Commands.literal("team");
        for (String op : new String[]{"on","off","own","confirm"})
            team.then(Commands.literal(op).executes(c -> handle(c,op,null,explicit ? UuidArgument.getUuid(c,"id") : null)));
        root.then(team);
    }

    private static boolean visible(StationService station, UUID actor, long now) {
        return station.owns(actor) || station.visit(actor) || station.pendingCaptain(actor)
                || (actor.equals(station.offeredTo) && !station.teamOwned && station.offerExpires > now);
    }

    private static int handle(CommandContext<CommandSourceStack> ctx, String action, Role role, UUID id)
            throws CommandSyntaxException {
        var actor = ctx.getSource().getPlayerOrException();
        var space = actor.server.getLevel(SpaceRuntime.host());
        if (space == null) return 0;
        var data = StationIndex.get(space);
        UUID who = actor.getUUID();
        UUID target = null;
        if (role != null || action.equals("visit") || action.equals("transfer")) {
            var profiles = GameProfileArgument.getGameProfiles(ctx,"player");
            if (profiles.size() != 1) return fail(actor);
            target = profiles.iterator().next().getId();
            if (target == null || who.equals(target)) return fail(actor);
        }
        var here = StationSystems.stationAt(actor.serverLevel(),actor.blockPosition());
        var s = id != null ? data.byId(id) : here != null && here.owns(who) ? here : data.service(who);
        if (action.equals("list")) {
            for (var entry : data.all()) if (visible(entry, who, space.getGameTime()))
                actor.displayClientMessage(Component.literal(entry.name + "  " + entry.id),false);
            return 1;
        }
        if (action.equals("home")) data.home(who);
        else if (action.equals("visit") || action.equals("select")) {
            if (!data.select(who,action.equals("visit") ? data.service(target) : s)) return fail(actor);
        } else if (s == null || actor.isSpectator()) return fail(actor);
        else if (action.equals("site")) {
            if (!s.owns(who) && !actor.hasPermissions(2)) return fail(actor);
            var center = s.center;
            var area = StationIndex.area(center);
            long outside = s.annexes.stream().flatMap(annex -> annex.plan().walls().keySet().stream())
                    .map(pos -> pos.offset(StationWing.anchor(s)))
                    .filter(pos -> !area.contains(pos.getX(),pos.getZ())).count();
            actor.displayClientMessage(Component.translatable("immersiveastra.station.site.summary",
                    s.label(),center.toShortString(),2048,outside),false);
            int conflict = (int)data.all().stream().filter(other -> other != s
                    && !area.hasClearance(StationIndex.area(other.center))).count();
            actor.displayClientMessage(Component.translatable("immersiveastra.station.site.neighbors",conflict,
                    cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.bound(actor.server,s) ? 1 : 0),false);
            return 1;
        } else if (action.equals("accept")) {
            if (!who.equals(s.offeredTo) || s.teamOwned || s.offerExpires <= space.getGameTime()
                    || data.count(who) >= StationIndex.LIMIT || !idle(space,s,actor)) return fail(actor);
            data.transfer(s,who);
        } else if (action.equals("confirm")) {
            if (!s.pendingCaptain(who) || data.count(who) >= StationIndex.LIMIT || !idle(space,s,actor)) return fail(actor);
            var team = s.team;
            data.transfer(s,who);
            s.team = team;
            s.teamOwned = true;
        } else if (!s.owns(who)) return fail(actor);
        else if (action.equals("commission") || action.equals("supply") || action.equals("moon") || action.equals("earth"))
            return s.orbit.command(actor,s,action);
        else if (role != null) {
            var rights = s.roles.computeIfAbsent(target,k -> EnumSet.noneOf(Role.class));
            if (action.equals("grant")) rights.add(role); else rights.remove(role);
            if (rights.isEmpty()) s.roles.remove(target);
            if (!s.dock(target)) data.clearRoute(target,s.id);
        } else switch (action) {
            case "status" -> {
                actor.displayClientMessage(Component.literal(s.name + "  " + s.id),false);
                s.status(actor);
                return 1;
            }
            case "rename" -> {
                var name = StringArgumentType.getString(ctx,"name").strip();
                if (name.isEmpty() || name.length() > 40 || name.indexOf('§') >= 0
                        || name.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)) return fail(actor);
                s.name = name;
            }
            case "transfer" -> {
                if (s.teamOwned || data.count(target) >= StationIndex.LIMIT || !idle(space,s,actor)) return fail(actor);
                var receiver = actor.server.getPlayerList().getPlayer(target);
                if (receiver == null) return fail(actor);
                s.offeredTo = target;
                s.offerExpires = space.getGameTime()+6000;
                receiver.displayClientMessage(Component.translatable("astra.station.offered",actor.getScoreboardName(),
                        s.name,"/ia station " + s.id + " accept"),false);
            }
            case "cancel" -> s.offeredTo = null;
            case "seal" -> {
                if (s.sealed || !idle(space,s,actor)) return fail(actor);
                s.sealed = true;
                s.online = false;
                data.invalidate(s);
                StationSystems.syncField(space,s.center,false);
            }
            case "unseal" -> {
                if (!s.sealed) return fail(actor);
                s.sealed = false;
                s.tick(space);
            }
            case "strip","decommission","relocate" -> {
                if (s.risk.hasMaintenance()) {
                    actor.displayClientMessage(Component.translatable("immersiveastra.station.risk.lifecycle"),false);
                    return 0;
                }
                if (!s.sealed || !actor.mayBuild() || !idle(space,s,actor)) return fail(actor);
                if (action.equals("strip") ? !StationWing.disassemble(space,actor,s)
                        : !StationSystems.dismantle(space,actor,s,action.equals("relocate"))) return fail(actor);
            }
            case "on","off","own" -> {
                var team = action.equals("off") ? null : StationParty.id(who);
                if (s.teamOwned && !action.equals("off") || !action.equals("off") && team == null) return fail(actor);
                if (action.equals("own") && !who.equals(StationParty.captain(team))) return fail(actor);
                if (s.teamOwned || action.equals("own")) {
                    if (!idle(space,s,actor)) return fail(actor);
                    if (s.teamOwned && !s.owner.equals(who)) {
                        if (data.count(who) >= StationIndex.LIMIT) return fail(actor);
                        data.transfer(s,who);
                    } else data.invalidate(s);
                }
                s.team = team;
                s.teamOwned = action.equals("own");
            }
            default -> { return fail(actor); }
        }
        data.setDirty();
        actor.displayClientMessage(Component.translatable("astra.station.updated",action),false);
        return 1;
    }

    private static final net.minecraft.server.level.TicketType<UUID> CHECK =
            net.minecraft.server.level.TicketType.create("astra_station_check",java.util.Comparator.<UUID>naturalOrder(),200);

    private static boolean idle(ServerLevel level, StationService station, ServerPlayer actor) {
        var server = level.getServer();
        if (cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.bound(server,station))
            return explain(actor,"unbind");
        if (StationBerths.get(server).active(station.id)
                || station.orbit.moving() || station.pending != 0 || station.remainingTicks > 0
                || cn.minerealms.ImmersiveAstra.freight.FreightData.get(server).stationBusy(server,station.id)
                || cn.minerealms.ImmersiveAstra.lunar.LunarSystems.active(level,station.center)) return explain(actor,"in_use");
        for (var player : level.players()) if (StationSystems.claimAt(level,player.blockPosition()) == station
                || new AABB(station.center).inflate(16,8,4).intersects(player.getBoundingBox())) return false;
        // Synchronous chunk lookup alone does not ensure that docked ships have loaded.
        // Hold short-lived tickets only over the berth strip and ask for a retry if needed.
        boolean loaded = true;
        for (int dx=-4;dx<=0;dx++) for (int dz=-1;dz<=0;dz++) {
            var chunk = new net.minecraft.world.level.ChunkPos(station.center.offset(dx*16,0,dz*16));
            level.getChunkSource().addRegionTicket(CHECK,chunk,2,station.id);
            loaded &= level.areEntitiesLoaded(chunk.toLong());
        }
        if (!loaded) return explain(actor,"loading");
        var docks = new AABB(station.center).expandTowards(-51,0,0).inflate(4,32,8);
        return level.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.hv.FlightRocket.class,docks).isEmpty()
                || explain(actor,"in_use");
    }

    private static boolean explain(ServerPlayer player, String reason) {
        player.displayClientMessage(Component.translatable("astra.station." + reason),false);
        return false;
    }

    private static int fail(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("astra.station.not_available"),false);
        return 0;
    }
}
