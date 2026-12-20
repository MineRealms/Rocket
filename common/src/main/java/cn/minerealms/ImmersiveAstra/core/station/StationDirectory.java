package cn.minerealms.ImmersiveAstra.core.station;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import cn.minerealms.ImmersiveAstra.station.DirectoryBridge;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.WeakHashMap;

/** A read-only page snapshot. Each mutation resolves the station and actor again on the server. */
public final class StationDirectory {
    private StationDirectory() {}
    public static final int PAGE = 5;
    public static final List<String> TYPES = List.of("general", "industry", "cargo", "science",
            "magic", "lunar", "supply", "shipyard", "trade");
    public enum Role { VISITOR, CREW, ENGINEER, CARGO }
    public record Entry(UUID id, boolean manages, String name, String type, String body, String status,
                        int deck, boolean archived, boolean crew, boolean cargo, boolean sharing, boolean teamOwned,
                        boolean legacy, int personalRoles, boolean inheritedCrew, boolean pendingCaptain) {}
    private record Page(int number, List<Entry> entries) {}
    private static final Map<ServerPlayer,Page> pages = new WeakHashMap<>();

    /** Recheck the displayed entries without opening new screens or reading station chunks. */
    public static void refreshAccess(ServerPlayer player) {
        var page = pages.get(player);
        if (page == null) return;
        for (var entry : page.entries()) {
            var current = DirectoryBridge.lookup(player,entry.id());
            if (current == null || entry.manages() != current.manages()
                    || entry.personalRoles() != current.personalRoles() || entry.inheritedCrew() != current.inheritedCrew()
                    || entry.pendingCaptain() != current.pendingCaptain() || entry.archived() != current.archived()) {
                open(player,page.number(),true);
                return;
            }
        }
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack,UUID> stationId(boolean manage) {
        return Commands.argument("id", UuidArgument.uuid()).suggests((ctx,builder) -> {
            var player = ctx.getSource().getPlayer();
            if (player != null) DirectoryBridge.visible(player)
                    .filter(s -> manage ? s.manages : s.cargo && !s.archived)
                    .filter(s -> s.id.toString().startsWith(builder.getRemainingLowerCase()))
                    .forEach(s -> builder.suggest(s.id.toString(), Component.literal(s.name)));
            return builder.buildFuture();
        });
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var command = Commands.literal("directory")
                .executes(c -> open(c.getSource().getPlayerOrException(), 0))
                .then(Commands.argument("page", IntegerArgumentType.integer(0))
                        .executes(c -> open(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c,"page"))));
        var edit = stationId(true);
        for (String type : TYPES) {
            edit.then(Commands.literal(type).executes(c -> {
                var player = c.getSource().getPlayerOrException();
                if (!DirectoryBridge.configure(player, UuidArgument.getUuid(c,"id"), type)) return denied(player);
                return open(player, 0);
            }));
        }
        command.then(Commands.literal("type").then(edit));
        command.then(Commands.literal("freight").then(stationId(false)
                .then(Commands.argument("page", IntegerArgumentType.integer(0)).executes(c ->
                        freight(c.getSource().getPlayerOrException(), UuidArgument.getUuid(c,"id"),
                                IntegerArgumentType.getInteger(c,"page"), null, false)))));
        command.then(Commands.literal("route").then(stationId(false)
                .then(Commands.argument("route", UuidArgument.uuid())
                        .suggests((ctx,builder) -> {
                            var player = ctx.getSource().getPlayer();
                            var id = UuidArgument.getUuid(ctx,"id");
                            var entry = player == null ? null : DirectoryBridge.lookup(player,id);
                            if (entry != null && entry.cargo && !entry.archived)
                                for (var route : FreightData.get(player.server).stationRoutes(player.server,id,player.getUUID()))
                                    if (route.id().toString().startsWith(builder.getRemainingLowerCase()))
                                        builder.suggest(route.id().toString(),Component.literal(route.name()));
                            return builder.buildFuture();
                        }).then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(c -> freight(c.getSource().getPlayerOrException(), UuidArgument.getUuid(c,"id"), 0,
                                UuidArgument.getUuid(c,"route"), BoolArgumentType.getBool(c,"enabled")))))));
        IaCommands.mount(dispatcher, Commands.literal("station").then(command));
    }

    private static int denied(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("ia.directory.denied"), false);
        return 0;
    }

    private static int page(CompoundTag tag, int requested, int count) {
        int max = Math.max(0, (count - 1) / PAGE);
        int page = Math.min(requested, max);
        tag.putInt("Page", page);
        tag.putInt("Last", max);
        tag.putInt("Count", count);
        return page * PAGE;
    }

    private static int open(ServerPlayer player, int requested) {
        return open(player,requested,false);
    }

    private static int open(ServerPlayer player, int requested, boolean update) {
        var all = DirectoryBridge.visible(player).sorted(Comparator
                .comparing((Entry e) -> !e.manages())
                .thenComparing(Entry::type).thenComparing(Entry::name).thenComparing(Entry::id)).toList();
        var tag = new CompoundTag();
        int start = page(tag, requested, all.size());
        var rows = new ListTag();
        var shown = List.copyOf(all.subList(start, Math.min(start + PAGE, all.size())));
        pages.put(player,new Page(tag.getInt("Page"),shown));
        tag.putBoolean("Update",update);
        for (var e : shown) {
            var row = new CompoundTag();
            row.putUUID("Id", e.id);
            row.putString("Name", e.name);
            row.putString("Type", TYPES.contains(e.type) ? e.type : "general");
            row.putString("Orbit", e.body);
            row.putString("Status", e.archived ? "archived" : e.status);
            row.putInt("Deck", e.deck);
            row.putBoolean("Owner", e.manages);
            row.putInt("PersonalRoles", e.personalRoles);
            row.putBoolean("TeamCrew", e.inheritedCrew);
            row.putBoolean("PendingCaptain", e.pendingCaptain);
            row.putBoolean("Dock", e.crew && !e.archived);
            row.putBoolean("Cargo", e.cargo && !e.archived);
            row.putBoolean("Team", e.sharing);
            row.putBoolean("TeamOwned", e.teamOwned);
            row.putBoolean("Legacy", e.legacy);
            row.putBoolean("Archived", e.archived);
            // Do not load remote chunks to refresh the chart. Only advertise actual reservations.
            var manifest = new StringBuilder();
            var registry = cn.minerealms.ImmersiveAstra.station.StationBerths.get(player.server);
            for (var port : cn.minerealms.ImmersiveAstra.station.StationBerths.Port.values()) {
                var claim = registry.claim(e.id, port);
                if (claim != null) {
                    if (manifest.length() != 0) manifest.append("  ");
                    manifest.append(port.name()).append(claim.moored() ? " ●" : " ◇");
                }
            }
            row.putString("PortClaims", manifest.toString());
            rows.add(row);
        }
        tag.put("Rows", rows);
        DirectoryBridge.send(player, tag);
        return 1;
    }

    private static int freight(ServerPlayer player, UUID id, int requested, UUID route, boolean enabled) {
        var s = DirectoryBridge.lookup(player, id);
        if (s == null || !s.cargo || s.archived) return denied(player);
        var data = FreightData.get(player.server);
        var routes = data.stationRoutes(player.server, id, player.getUUID());
        if (route != null) {
            if (routes.stream().noneMatch(v -> v.id().equals(route))
                    || !data.workflowRoute(route, player.getUUID(), enabled, null)) return denied(player);
            routes = data.stationRoutes(player.server, id, player.getUUID());
        }
        var tag = new CompoundTag();
        tag.putUUID("Station", id);
        tag.putString("Name", s.name);
        var rows = new ListTag();
        int start = page(tag, requested, routes.size());
        for (var v : routes.subList(start, Math.min(start + PAGE, routes.size()))) {
            var row = new CompoundTag();
            row.putUUID("Id", v.id());
            row.putString("Name", v.name());
            row.putString("Status", v.status());
            row.putInt("Pending", v.pending());
            row.putLong("Trips", v.trips());
            row.putBoolean("Enabled", v.enabled());
            rows.add(row);
        }
        tag.put("Rows", rows);
        DirectoryBridge.send(player, tag);
        return 1;
    }
}
