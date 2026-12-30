package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels;
import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber(modid = "immersiveastra")
public final class LiftPassengerShuttle extends SavedData {
    private static final int PRELOAD_TICKS = 180;
    private static final long MAX_WAIT = 2400;
    private static final TicketType<UUID> ARRIVAL = TicketType.create("astra_lift_shuttle", Comparator.<UUID>naturalOrder(), 100);
    private final Map<UUID, Trip> trips = new LinkedHashMap<>();
    private final Map<UUID, Trip> recoveries = new LinkedHashMap<>();
    private final Map<UUID, OrbitalFerry> cabins = new LinkedHashMap<>();
    private final Map<UUID, Set<LoadingTicket>> tickets = new LinkedHashMap<>();

    private record LoadingTicket(ServerLevel level, ChunkPos chunk) {}

    public record Stop(UUID id, String name, boolean lift) {}

    private record Trip(UUID pilot, UUID id, UUID origin, UUID target, BlockPos boarding, long expires, long arrives) {
        CompoundTag save() {
            var row = new CompoundTag();
            row.putUUID("Pilot", pilot);
            row.putUUID("Id", id);
            row.putUUID("Origin", origin);
            row.putUUID("Target", target);
            row.putLong("Boarding", boarding.asLong());
            row.putLong("Expires", expires);
            row.putLong("Arrives", arrives);
            return row;
        }

        Trip depart(long now, int duration) { return new Trip(pilot, id, origin, target, boarding, now + duration + MAX_WAIT, now + duration); }
    }

    private static LiftPassengerShuttle get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(LiftPassengerShuttle::new, (tag, registries) -> load(tag)), "immersiveastra_lift_shuttle");
    }

    private static LiftPassengerShuttle load(CompoundTag tag) {
        var data = new LiftPassengerShuttle();
        loadTrips(tag.getList("Trips", Tag.TAG_COMPOUND), data.trips);
        loadTrips(tag.getList("Recoveries", Tag.TAG_COMPOUND), data.recoveries);
        return data;
    }

    private static void loadTrips(ListTag rows, Map<UUID, Trip> into) {
        for (var value : rows) {
            var row = (CompoundTag) value;
            if (!row.hasUUID("Pilot") || !row.hasUUID("Id") || !row.hasUUID("Origin") || !row.hasUUID("Target")) continue;
            var trip = new Trip(row.getUUID("Pilot"), row.getUUID("Id"), row.getUUID("Origin"), row.getUUID("Target"),
                    BlockPos.of(row.getLong("Boarding")), row.getLong("Expires"), row.getLong("Arrives"));
            into.put(trip.pilot, trip);
        }
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        tag.put("Trips", saveTrips(trips));
        tag.put("Recoveries", saveTrips(recoveries));
        return tag;
    }

    private static ListTag saveTrips(Map<UUID, Trip> trips) {
        var rows = new ListTag();
        trips.values().forEach(trip -> rows.add(trip.save()));
        return rows;
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        IaCommands.mount(event.getDispatcher(), Commands.literal("elevator").then(Commands.literal("shuttle")
                .then(Commands.literal("list").executes(context -> {
                    var player = context.getSource().getPlayerOrException();
                    var choices = destinations(player);
                    if (choices.isEmpty()) say(player, "none", "No authorized transfer destinations from this location.");
                    for (var stop : choices) {
                        var action = new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/ia elevator shuttle book " + stop.id);
                        var hint = new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(stop.id.toString()));
                        player.sendSystemMessage(Component.literal("› " + stop.name + "  ·  " + stop.id.toString().substring(0, 8))
                                .withStyle(style -> style.withColor(ChatFormatting.AQUA)
                                        .withClickEvent(action).withHoverEvent(hint)));
                    }
                    return choices.size();
                }))
                .then(Commands.literal("book").then(Commands.argument("destination", UuidArgument.uuid())
                        .suggests((ctx,builder) -> {
                            var player = ctx.getSource().getPlayer();
                            if (player != null) for (var stop : destinations(player)) {
                                String id = stop.id.toString();
                                if (id.startsWith(builder.getRemainingLowerCase())) builder.suggest(id, Component.literal(stop.name));
                            }
                            return builder.buildFuture();
                        }).executes(context ->
                        book(context.getSource().getPlayerOrException(), UuidArgument.getUuid(context, "destination")) ? 1 : 0)))
                .then(Commands.literal("cancel").executes(context -> {
                    var player = context.getSource().getPlayerOrException();
                    if (cancel(player)) return 1;
                    player.displayClientMessage(Component.translatable("ia.actions.no_trip"), true);
                    return 0;
                }))));
    }

    public static List<Stop> destinations(ServerPlayer player) {
        var from = current(player);
        if (from == null || !admitted(player.serverLevel(), from, player.getUUID())) return List.of();
        var result = new ArrayList<Stop>();
        for (var site : StationSystems.all(player.server)) addStop(player, from, new OrbitalFreight.Endpoint(site, null), result);
        for (var lift : ElevatorRoutes.freightSites(player.server, ignored -> true))
            if (lift.independent()) addStop(player, from, new OrbitalFreight.Endpoint(null, lift), result);
        return List.copyOf(result);
    }

    private static void addStop(ServerPlayer player, OrbitalFreight.Endpoint origin, OrbitalFreight.Endpoint target, List<Stop> list) {
        if (target != null && FerryFlight.served(player.serverLevel(),origin,target) && admitted(player.serverLevel(), target, player.getUUID()))
            list.add(new Stop(target.id(), target.label(), target.lift()));
    }

    private record Ticket(UUID ship, int grade, int cost, String origin, String destination) {}

    /** Recheck at cast-off. An empty high-tier hull must not mask another usable shuttle. */
    private static Ticket quote(ServerPlayer player,OrbitalFreight.Endpoint from,OrbitalFreight.Endpoint to){
        var level=player.serverLevel();
        String origin=from.lift()?"earth":from.station().orbitalBody();
        String destination=to.lift()?"earth":to.station().orbitalBody();
        if(from.lift() || to.lift())return new Ticket(null,0,0,origin,destination);
        Ticket best=null;
        int need=Integer.MAX_VALUE;
        for(var ship:OrbitalVessels.inService(level)){
            if(ship.hull()!=OrbitalShipyardTier.Hull.SHUTTLE || !ship.dimension().equals(level.dimension().location())
                    || !(ship.station().equals(from.id()) || ship.station().equals(to.id())))continue;
            int grade=OrbitalVessels.drive(level,ship.id());
            int cost=TransitPlan.charge(grade,origin,destination,level.getGameTime(),false);
            if(OrbitalVessels.bank(level,ship.id())<cost){need=Math.min(need,cost);continue;}
            if(best==null || grade>best.grade() || grade==best.grade() && ship.id().compareTo(best.ship())<0)
                best=new Ticket(ship.id(),grade,cost,origin,destination);
        }
        if(best==null && need!=Integer.MAX_VALUE)
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("ia.drive.empty",need),true);
        return best;
    }

    public static boolean book(ServerPlayer player, UUID destination) {
        var server = player.server;
        var from = current(player);
        var to = OrbitalFreight.byId(server, destination);
        var data = get(server);
        if (from == null || to == null || !FerryFlight.served(player.serverLevel(),from,to) || !player.isAlive() || player.isSpectator()
                || player.isPassenger() || data.trips.containsKey(player.getUUID()) || data.recoveries.containsKey(player.getUUID())
                || !admitted(player.serverLevel(), from, player.getUUID()) || !admitted(player.serverLevel(), to, player.getUUID())
                || !nearGate(player, from) || !breathable(player.serverLevel(), from, player.blockPosition())) {
            say(player, "denied", "Use an authorized, pressurized elevator or station waiting area.");
            return false;
        }
        if (!OrbitalFreight.canDepart(player.serverLevel(), from, false)) {
            insufficient(player, from);
            return false;
        }
        if(quote(player,from,to)==null)return false;
        var id = UUID.randomUUID();
        var berths = StationBerths.get(server);
        if (!berths.reserveShuttle(from.id(), id, StationBerths.Port.P1)
                || !berths.reserveShuttle(to.id(), id, StationBerths.Port.P1)) {
            berths.release(from.id(), id);
            berths.release(to.id(), id);
            say(player, "busy", "One of the passenger berths is occupied.");
            return false;
        }
        var trip = new Trip(player.getUUID(), id, from.id(), to.id(), player.blockPosition(),
                server.overworld().getGameTime() + MAX_WAIT, 0);
        data.trips.put(player.getUUID(), trip);
        data.setDirty();
        if (!to.lift() && !OrbitalFreight.canDepart(player.serverLevel(), to, false))
            player.sendSystemMessage(Component.translatable("immersiveastra.liftshuttle.return_supply"));
        say(player, "boarding", "Transfer to %s reserved. Remain in the waiting area.", to.label());
        return true;
    }

    static boolean holdsBerth(MinecraftServer server, UUID station, UUID flight) {
        if (cn.minerealms.ImmersiveAstra.expedition.BeltFlights.holdsBerth(server,station,flight)) return true;
        for (var trip : get(server).trips.values()) {
            if (trip.id.equals(flight) && (trip.origin.equals(station) || trip.target.equals(station))) return true;
        }
        return false;
    }

    public static boolean cancel(ServerPlayer player) {
        var data = get(player.server);
        var trip = data.trips.remove(player.getUUID());
        if (trip == null) return false;
        var car = data.cabins.get(trip.id);
        UUID lastSite = null;
        if (car != null && player.level() == car.level() && (player.getVehicle() == car || player.distanceToSqr(car) < 16)) {
            lastSite = car.arriving ? trip.target : trip.origin;
        }
        data.release(player.server, trip);
        data.setDirty();
        if (trip.arrives > 0) recover(player, trip, lastSite);
        say(player, "cancelled", "Transfer cancelled. Return to the terminal controls.");
        return true;
    }

    private static void recover(ServerPlayer player, Trip trip, UUID lastSite) {
        if (!player.isAlive() || player.isSpectator()) return;
        var level = player.serverLevel();
        var local = current(player);
        if (local == null && lastSite != null) local = OrbitalFreight.byId(player.server, lastSite);
        if (!cn.minerealms.ImmersiveAstra.space.SpaceRuntime.inSpace(level)) return;
        if (local != null && !local.id().equals(trip.origin) && !local.id().equals(trip.target)) return;
        // Crossing the rendering seam does not grant an early landing. Aborts,
        // disconnects and interrupted saves return to the authorized origin.
        var home = OrbitalFreight.byId(player.server, trip.origin);
        if (home != null && admitted(level, home, trip.pilot)) {
            // The origin ticket may have expired on the inbound leg. Reload only
            // the arrival neighborhood, after checking access.
            var gate = gate(home);
            for (int dx = -8; dx <= 8; dx += 16) for (int dz = -8; dz <= 8; dz += 16)
                level.getChunkAt(gate.offset(dx, 0, dz));
            if (powered(level, home)) {
                var safe = exitAt(level, home, player, trip.boarding);
                if (safe == null) safe = arrival(level, home, player);
                if (safe != null) {
                    relocate(player, safe);
                    return;
                }
            }
        }
        StationSystems.evacuatePassenger(player);
    }

    private static void relocate(ServerPlayer player, Vec3 at) {
        StationSystems.allowSiteTransition(player);
        player.teleportTo(player.serverLevel(), at.x, at.y, at.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }

    @SubscribeEvent
    public static void mount(net.neoforged.neoforge.event.entity.EntityMountEvent event) {
        if (!(event.getEntityBeingMounted() instanceof OrbitalFerry car) || car.level().isClientSide) return;
        var rider = event.getEntityMounting();
        if (event.isMounting() ? !car.canAddPassenger(rider) : car.protectsRider(rider)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void disconnect(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        var data = get(server);
        long now = server.overworld().getGameTime();
        if (!data.recoveries.isEmpty()) {
            for (var trip : List.copyOf(data.recoveries.values())) {
                var player = server.getPlayerList().getPlayer(trip.pilot);
                if (player == null) continue;
                data.recoveries.remove(trip.pilot);
                data.setDirty();
                recover(player, trip, null);
            }
        }
        for (var trip : List.copyOf(data.trips.values())) {
            var player = server.getPlayerList().getPlayer(trip.pilot);
            if (player == null) {
                data.trips.remove(trip.pilot);
                // A restart can leave a saved player in flight while the cabin was transient.
                if (trip.arrives > 0) data.recoveries.put(trip.pilot, trip);
                data.release(server, trip);
                data.setDirty();
            } else if (now >= trip.expires) {
                cancel(player);
            } else if (trip.arrives > 0 || now % 20 == 0) {
                data.validate(player, trip, now);
            }
        }
    }

    private boolean validate(ServerPlayer player, Trip trip, long now) {
        var level = player.serverLevel();
        var server = player.server;
        var from = OrbitalFreight.byId(server, trip.origin);
        var to = OrbitalFreight.byId(server, trip.target);
        var local = current(player);
        var car = cabins.get(trip.id);
        boolean arrived = local != null && trip.target.equals(local.id());
        boolean booked = trip.arrives == 0;
        int duration=car==null?FerryFlight.DURATION:car.duration();
        int exchange=duration/2;
        int age = booked ? 0 : (int) Math.min(duration, Math.max(0, duration + now - trip.arrives));
        boolean crossing = car != null && !car.arriving && age >= exchange;
        boolean checkpoint = booked || crossing || now % 20 == 0 || age == duration;
        if (local == null || !arrived && !trip.origin.equals(local.id()) || from == null || to == null
                || !player.isAlive() || player.isSpectator() || now >= trip.expires
                || !admitted(level, from, trip.pilot) || !admitted(level, to, trip.pilot)
                || checkpoint && !FerryFlight.served(level, from, to)
                || booked && (arrived || player.isPassenger() || !player.blockPosition().closerThan(trip.boarding, 8)
                || !breathable(level, from, player.blockPosition()))
                || !booked && (car == null || car.isRemoved() || car.level() != level
                || player.getVehicle() != car || car.arriving != arrived)) {
            return abort(player);
        }

        var claims = StationBerths.get(server);
        if (!reserved(claims, from.id(), trip.id) || !reserved(claims, to.id(), trip.id)) return abort(player);
        if (checkpoint) {
            if (booked || age<=exchange) requestTickets(level, from, trip.id);
            if (booked || age>=exchange-PRELOAD_TICKS) requestTickets(level, to, trip.id);
        }
        if (booked) return depart(level, player, trip, from, to, now);

        if (crossing) {
            if (!destinationClear(level, to, player, car) || !advance(level, player, car, exchange)) return abort(player);
            var entry=FerryFlight.position(car.targetPort,exchange,duration,true);
            if (!level.isPositionEntityTicking(BlockPos.containing(entry)) || !FerryFlight.clear(level,FerryFlight.hull(entry))
                    || !vacant(level,car,player,FerryFlight.hull(entry))) return abort(player);
            cross(level, player, car);
            return true;
        }
        if (!advance(level, player, car, age)) return abort(player);

        if (age == duration && arrived) {
            var landing = arrival(level, to, player);
            if (landing == null || !powered(level, to)) return abort(player);
            trips.remove(trip.pilot);
            setDirty();
            release(server, trip);
            relocate(player, landing);
            say(player, "arrived", "Passenger transfer arrived at %s.", to.label());
            return false;
        }
        if (now % 20 == 0) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("ia.drive.flight",to.label(),
                    cn.minerealms.ImmersiveAstra.shipyard.DriveBayMachine.name(car.engine()),(duration-age+19)/20),true);
        }
        return true;
    }

    private static boolean reserved(StationBerths claims, UUID station, UUID flight) {
        var berth = claims.claim(station, StationBerths.Port.P1);
        return berth != null && berth.shuttle() && berth.ship().equals(flight);
    }

    private static boolean abort(ServerPlayer player) {
        cancel(player);
        return false;
    }

    private boolean depart(ServerLevel level, ServerPlayer rider, Trip trip, OrbitalFreight.Endpoint from,
                           OrbitalFreight.Endpoint to, long now) {
        // Resources can change between booking and the first clear tick. Never spawn a
        // vehicle or hold either P1 berth while waiting for propellant to be delivered.
        if (!OrbitalFreight.canDepart(level, from, false)) {
            cancel(rider);
            insufficient(rider, from);
            return false;
        }
        // No debit or cabin before both regions are ticking. A confirmed structural
        // failure must release both reservations instead of monopolizing them for MAX_WAIT.
        if (!level.isPositionEntityTicking(gate(from)) || !level.isPositionEntityTicking(gate(to)))
            return hold(rider);
        if (!intact(level, from) || !intact(level, to)) return abort(rider);
        if (!hasPower(level, from) || !hasPower(level, to) || arrival(level, to, rider) == null) {
            return hold(rider);
        }
        var port = berth(level, from, rider);
        var targetPort = berth(level, to, rider);
        if (port == null || targetPort == null) return hold(rider);
        var car = new OrbitalFerry(level);
        var ticket=quote(rider,from,to);
        if(ticket==null){cancel(rider);return false;}
        int engine=ticket.grade(),cost=ticket.cost();
        car.route(ticket.origin(),ticket.destination(),engine);
        car.port = port;
        car.targetPort = targetPort;
        car.leg(trip.pilot, 0);
        car.setPos(port);
        if (!level.addFreshEntity(car) || !rider.startRiding(car, true)) {
            car.discard();
            return hold(rider);
        }
        cabins.put(trip.id, car);
        if (!OrbitalFreight.payDeparture(rider.server, level, from, false)) {
            liftCabin(trip.id);
            recover(rider, trip, trip.origin);
            cancel(rider);
            insufficient(rider, from);
            return false;
        }
        car.positionRider(rider);
        if(cost>0){
            if(engine<3 && !from.lift() && cn.minerealms.ImmersiveAstra.shipyard.DriveBayMachine.useRcs(level,from.id()))
                cost-=cost/10;
            OrbitalVessels.debit(level,ticket.ship(),cost);
        }
        trips.put(trip.pilot, trip.depart(now,car.duration()));
        setDirty();
        return true;
    }

    private static void insufficient(ServerPlayer player, OrbitalFreight.Endpoint origin) {
        if (origin.lift()) say(player, "lift_supply", "Check elevator power and terminal readiness.");
        else say(player, "supply", "Departure requires 32,000 EU plus 16,000 EU reserve, 240 mB fuel and 432 mB oxidizer.");
    }

    private static boolean hold(ServerPlayer player) {
        say(player, "hold", "Waiting for a clear arrival corridor or propulsion.");
        return false;
    }

    private static Vec3 berth(ServerLevel level, OrbitalFreight.Endpoint site, ServerPlayer rider) {
        return FerryFlight.berth(level, gate(site), port -> level.isPositionEntityTicking(BlockPos.containing(port))
                && vacant(level, null, rider, FerryFlight.lane(level,port)));
    }

    private static boolean destinationClear(ServerLevel level, OrbitalFreight.Endpoint site,
                                            ServerPlayer rider, OrbitalFerry car) {
        return level.isPositionEntityTicking(BlockPos.containing(car.targetPort))
                && powered(level, site) && arrival(level, site, rider) != null
                && FerryFlight.laneClear(level, car.targetPort)
                && vacant(level, car, rider, FerryFlight.lane(level,car.targetPort));
    }

    private static boolean vacant(ServerLevel level, OrbitalFerry car, ServerPlayer rider, AABB volume) {
        return level.getEntities(car, volume, entity -> entity != rider && !entity.isSpectator()
                && (entity instanceof OrbitalFerry || entity instanceof LivingEntity || entity.canBeCollidedWith() || entity.isPickable())).isEmpty();
    }

    private static void cross(ServerLevel level, ServerPlayer player, OrbitalFerry car) {
        car.port = car.targetPort;
        car.arriving = true;
        car.leg(player.getUUID(), car.duration()/2);
        car.setPos(FerryFlight.position(car.port,car.duration()/2,car.duration(),true));
        car.setOldPosAndRot();
        StationSystems.allowSiteTransition(player);
        car.positionRider(player);
        player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        player.connection.send(new ClientboundTeleportEntityPacket(car));
        level.getChunkSource().move(player);
        cn.minerealms.ImmersiveAstra.network.IntegrationNetwork.sendView(player);
    }

    private static boolean advance(ServerLevel level, ServerPlayer player, OrbitalFerry car, int age) {
        var next = FerryFlight.position(car.port,age,car.duration(),car.arriving);
        var swept = FerryFlight.hull(car.position()).minmax(FerryFlight.hull(next));
        if (!FerryFlight.clear(level, swept) || !vacant(level, car, player, swept)) return false;
        car.leg(player.getUUID(), age);
        car.setPos(next);
        car.positionRider(player);
        return true;
    }

    private void requestTickets(ServerLevel level, OrbitalFreight.Endpoint site, UUID flight) {
        var held = tickets.computeIfAbsent(flight, id -> new LinkedHashSet<>());
        var gateChunk = new ChunkPos(gate(site));
        var serviceChunk = new ChunkPos(site.service());
        requestTicket(held, level, gateChunk, flight);
        if (!gateChunk.equals(serviceChunk)) requestTicket(held, level, serviceChunk, flight);
    }

    private static void requestTicket(Set<LoadingTicket> held, ServerLevel level, ChunkPos chunk, UUID flight) {
        held.add(new LoadingTicket(level, chunk));
        level.getChunkSource().addRegionTicket(ARRIVAL, chunk, 3, flight);
    }

    private static boolean intact(ServerLevel level, OrbitalFreight.Endpoint site) {
        // Elevator terminals use their own live machinery check in OrbitalFreight.powered.
        return site.lift() || StationSystems.intact(level, site.anchor());
    }

    static boolean powered(ServerLevel level,OrbitalFreight.Endpoint site) {
        return intact(level, site) && hasPower(level, site);
    }

    private static boolean hasPower(ServerLevel level, OrbitalFreight.Endpoint site) {
        if (site.lift()) return OrbitalFreight.powered(level,site);
        return site.station().ready() && site.station().energy()>=16_000;
    }

    private void liftCabin(UUID id) {
        var cabin = cabins.remove(id);
        if (cabin == null) return;
        cabin.releasePassengers();
        cabin.discard();
    }

    private void release(MinecraftServer server, Trip trip) {
        var held = tickets.remove(trip.id);
        if (held != null) {
            for (var ticket : held) ticket.level.getChunkSource().removeRegionTicket(ARRIVAL, ticket.chunk, 3, trip.id);
        }
        liftCabin(trip.id);
        var claims = StationBerths.get(server);
        claims.release(trip.origin, trip.id);
        claims.release(trip.target, trip.id);
    }

    private static Vec3 arrival(ServerLevel level, OrbitalFreight.Endpoint endpoint, ServerPlayer passenger) {
        var gate = gate(endpoint);
        for (int radius = 0; radius <= 5; radius++) {
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
                for (int y = -1; y <= 3; y++) {
                    var point = exitAt(level, endpoint, passenger, gate.offset(x, y, z));
                    if (point != null) return point;
                }
            }
        }
        return null;
    }

    private static Vec3 exitAt(ServerLevel level, OrbitalFreight.Endpoint endpoint, ServerPlayer passenger, BlockPos feet) {
        if (!level.hasChunkAt(feet) || !level.getWorldBorder().isWithinBounds(feet)
                || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                || !breathable(level, endpoint, feet)) return null;
        var point = Vec3.atBottomCenterOf(feet);
        var box = EntityType.PLAYER.getDimensions().makeBoundingBox(point);
        return level.noCollision(passenger, box) && !level.containsAnyLiquid(box) ? point : null;
    }

    private static boolean nearGate(ServerPlayer player, OrbitalFreight.Endpoint endpoint) {
        return player.blockPosition().closerThan(gate(endpoint), 14);
    }

    private static BlockPos gate(OrbitalFreight.Endpoint endpoint) {
        return endpoint.lift() ? endpoint.anchor().offset(0, 0, 80) : endpoint.anchor();
    }

    private static OrbitalFreight.Endpoint current(ServerPlayer player) {
        var site = ElevatorRoutes.siteAt(player.serverLevel(), player.getX(), player.getZ());
        if (site != null) return OrbitalFreight.byId(player.server, site.id());
        // The room predicate stops at the hull. A departing cabin is still in its station's airspace.
        var station = StationSystems.claimAt(player.serverLevel(),player.blockPosition());
        return station == null ? null : new OrbitalFreight.Endpoint(station,null);
    }

    private static boolean admitted(ServerLevel world, OrbitalFreight.Endpoint endpoint, UUID actor) {
        if (endpoint.lift() && !endpoint.orbitingEarth()) return false;
        if (!endpoint.lift()) return endpoint.station().ready() && endpoint.station().visit(actor);
        var site = ElevatorRoutes.siteAt(world, endpoint.anchor().getX(), endpoint.anchor().getZ());
        return site != null && site.id().equals(endpoint.id()) && ElevatorRoutes.canVisit(world, site, actor);
    }

    static boolean breathable(ServerLevel world, OrbitalFreight.Endpoint endpoint, BlockPos feet) {
        return endpoint.lift() ? ElevatorRoutes.breathable(world, feet)
                : StationSystems.breathable(world, feet);
    }

    private static void say(ServerPlayer player, String key, String fallback, Object... args) {
        player.displayClientMessage(Component.translatableWithFallback("immersiveastra.liftshuttle." + key, fallback, args), true);
    }
}
