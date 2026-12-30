package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvCargo;
import cn.minerealms.ImmersiveAstra.hv.HvFlightComputer;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationCustodyHatch;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import cn.minerealms.ImmersiveAstra.workflow.FreightWiring;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** A server-side route ledger. Physical launch pads and elevator cabins execute its orders. */
@EventBusSubscriber(modid = Astra.MOD_ID)
public final class FreightData extends SavedData {
    final ColonyNetwork colonies = new ColonyNetwork(this);
    private static final int MAX_CARRIERS = 8;
    private static final int LIFT_UNLOAD_WAIT = 2400;

    private static int liftCapacity(boolean heavy, boolean fluid) {
        if (fluid) return heavy ? FreightPort.TANK : 8000;
        return heavy ? HvCargo.freightUnits(HvVehicle.H40, false) : HvCargo.MAX_CONSTRUCTION_ITEMS;
    }
    private static final TicketType<UUID> FREIGHT = TicketType.create("astra_freight", Comparator.<UUID>naturalOrder(), 80);
    private MinecraftServer server;
    private record CargoReceipt(UUID owner, boolean signed) {}
    private final Map<UUID, CargoReceipt> cargoReceipts = new LinkedHashMap<>();
    private final Map<UUID, FreightPort> ports = new LinkedHashMap<>();
    private final Map<FreightAddress, UUID> byAddress = new LinkedHashMap<>();
    private final Map<UUID, Route> routes = new LinkedHashMap<>();
    private final Map<UUID, Order> orders = new LinkedHashMap<>();
    private final Map<UUID, UUID> byShip = new LinkedHashMap<>();
    private final Map<UUID, Shipment> shipments = new LinkedHashMap<>();
    private final Map<UUID, UUID> requestedRoute = new LinkedHashMap<>();
    private final Map<UUID, HandoffReceipt> handoffs = new LinkedHashMap<>();

    private final Map<UUID, OrbitalFreight.Permit> shuttlePermits = new LinkedHashMap<>();
    private final Map<UUID, OrbitalFreight.Permit> pendingShuttlePermits = new LinkedHashMap<>();
    private final java.util.Set<UUID> settledCabinRequests = new java.util.HashSet<>();

    public record BusView(UUID id, FreightAddress address, boolean sending, boolean sealed, boolean present, String industrial) {
        public UUID workflowId() {
            return UUID.nameUUIDFromBytes(("freight-bus:" + id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private record HandoffReceipt(UUID center, UUID owner, UUID source, UUID target, String filter, int amount, long completedAt) {
        CompoundTag save(UUID operation) {
            var tag = new CompoundTag();
            tag.putUUID("Operation", operation);
            tag.putUUID("Center", center);
            tag.putUUID("Owner", owner);
            tag.putUUID("Source", source);
            tag.putUUID("Target", target);
            tag.putString("Filter", filter);
            tag.putInt("Amount", amount);
            tag.putLong("CompletedAt", completedAt);
            return tag;
        }
    }

    public enum Transport {
        ROCKET, ELEVATOR, SHUTTLE, FREIGHTER;

        static Transport read(String name) {
            try { return valueOf(name); }
            catch (IllegalArgumentException ignored) { return ROCKET; }
        }
    }
    private enum Phase { RESERVED, FLYING, RETURNING, RETURN_TO_SOURCE, DELIVERED, REFUND }

    public record ShipmentView(String status, int amount, boolean received, boolean closed, UUID vehicle, int signedAmount) {
        public boolean succeeded() { return received && closed && "delivered".equals(status); }
    }

    private static final class Shipment {
        final UUID id, route, owner;
        final int amount;
        final long expires, requestedAt;
        final FreightFilter filter;
        final Transport transport;
        UUID vehicle;
        boolean received, closed;
        // Positive only for an opt-in cabin request. Persist the pre-dispatch deficit.
        int constructionNeed;
        int signedAmount;
        String status = "requested";

        Shipment(UUID id, Route route, int amount, long expires, long requestedAt) {
            this.id = id;
            this.route = route.destination;
            this.owner = route.owner;
            this.amount = amount;
            this.expires = expires;
            this.requestedAt = requestedAt;
            this.filter = route.filter;
            this.transport = route.transport;
        }

        Shipment(CompoundTag data, FreightFilter filter) {
            constructionNeed=data.getInt("ConstructionNeed");
            this.id = data.getUUID("Id");
            this.route = data.getUUID("Route");
            this.owner = data.getUUID("Owner");
            this.amount = data.getInt("Amount");
            this.expires = data.getLong("Expires");
            this.requestedAt = data.contains("RequestedAt") ? data.getLong("RequestedAt") : Math.max(0, expires - 1200);
            this.filter = filter;
            this.transport = Transport.read(data.getString("Transport"));
            this.vehicle = data.hasUUID("Vehicle") ? data.getUUID("Vehicle") : null;
            this.received = data.getBoolean("Received");
            this.closed = data.getBoolean("Closed");
            this.signedAmount = data.contains("SignedAmount") ? data.getInt("SignedAmount") : received ? amount : 0;
            this.status = data.getString("Status");
        }

        CompoundTag save() {
            var data = new CompoundTag();
            data.putUUID("Id", id);
            data.putUUID("Route", route);
            data.putUUID("Owner", owner);
            data.putInt("Amount", amount);
            data.putLong("Expires", expires);
            data.putLong("RequestedAt", requestedAt);
            if(constructionNeed>0)data.putInt("ConstructionNeed",constructionNeed);
            data.putString("Filter", filter.toString());
            data.putString("Transport", transport.name());
            if (vehicle != null) data.putUUID("Vehicle", vehicle);
            data.putBoolean("Received", received);
            data.putBoolean("Closed", closed);
            data.putInt("SignedAmount", signedAmount);
            data.putString("Status", status);
            return data;
        }
    }

    static final class Route {
        final UUID destination;
        final UUID owner;
        final List<UUID> sources = new ArrayList<>();
        FreightAddress carrier;
        FreightAddress backup;
        final List<FreightAddress> additional = new ArrayList<>();

        List<FreightAddress> carriers() {
            var pool = new java.util.LinkedHashSet<FreightAddress>();
            if (carrier != null) pool.add(carrier);
            if (backup != null) pool.add(backup);
            pool.addAll(additional);
            return List.copyOf(pool);
        }

        void replaceCarriers(List<FreightAddress> pool) {
            carrier = pool.isEmpty() ? null : pool.get(0);
            backup = pool.size() < 2 ? null : pool.get(1);
            additional.clear();
            if (pool.size() > 2) additional.addAll(pool.subList(2, pool.size()));
        }
        Transport transport = Transport.ROCKET;
        UUID shuttleToken;
        InterplanetaryFreight.RoutePlan freighter;
        FreightFilter filter;
        String name = "";
        int low = 32, target = 128, minimum = 1, maxBatch = 128, priority;
        int waitSeconds = 30;
        long shortageSince = -1, delivered, trips;
        int windowStart = -1, windowEnd = -1;
        boolean enabled, replenishing, requireSignal;
        String status = "paused";
        UUID lastOrder;
        UUID automatic, lastLanded;
        long signedLimit, dispatchUntil;

        Route(UUID destination, UUID owner) {
            this.destination = destination;
            this.owner = owner;
        }

        CompoundTag save() {
            var n = new CompoundTag();
            n.putUUID("Destination", destination);
            n.putUUID("Owner", owner);
            var list = new ListTag();
            for (var id : sources) {
                var row = new CompoundTag();
                row.putUUID("Port", id);
                list.add(row);
            }
            n.put("Sources", list);
            if (carrier != null) n.put("Carrier", carrier.save());
            if (backup != null) n.put("Backup", backup.save());
            var extras = new ListTag();
            for (var pad : additional) extras.add(pad.save());
            n.put("AdditionalPads", extras);
            n.putString("Transport", transport.name());
            if (shuttleToken != null) n.putUUID("ShuttleToken", shuttleToken);
            if (freighter != null) n.put("Freighter", freighter.save());
            if (filter != null) n.putString("Filter", filter.toString());
            n.putString("Name", name);
            n.putInt("Low", low);
            n.putInt("Target", target);
            n.putInt("Minimum", minimum);
            n.putInt("MaxBatch", maxBatch);
            n.putInt("Priority", priority);
            n.putInt("WindowStart", windowStart);
            n.putInt("WindowEnd", windowEnd);
            n.putInt("Wait", waitSeconds);
            n.putLong("ShortageSince", shortageSince);
            n.putLong("Delivered", delivered);
            n.putLong("Trips", trips);
            n.putBoolean("Enabled", enabled);
            n.putBoolean("Replenishing", replenishing);
            n.putBoolean("RequireSignal", requireSignal);
            n.putString("Status", status);
            if (lastOrder != null) n.putUUID("LastOrder", lastOrder);
            if (automatic != null) {
                n.putUUID("Automatic", automatic);
                n.putLong("SignedLimit", signedLimit);
                n.putLong("DispatchUntil", dispatchUntil);
            }
            if (lastLanded != null) n.putUUID("LastLanded", lastLanded);
            return n;
        }
    }

    private static final class Order {
        final UUID id, route, source, station;
        UUID refundPort;
        UUID returnAddress(){return refundPort==null?source:refundPort;}
        final boolean fromOrbit;
        List<ItemStack> cargo;
        FluidStack fluid;
        OrbitalFreight.Flight shuttle;
        InterplanetaryFreight.Flight freighter;
        Phase phase = Phase.RESERVED;
        UUID ship;
        FreightAddress assigned;
        int lane = -1;
        long unloadDeadline;
        int elevatorSigned;

        Order(UUID id, UUID route, UUID source, UUID station, boolean fromOrbit, List<ItemStack> cargo, FluidStack fluid) {
            this.id = id;
            this.route = route;
            this.source = source;
            this.station = station;
            this.fromOrbit = fromOrbit;
            this.cargo = cargo;
            this.fluid = fluid;
        }

        int amount() {
            return fluid.isEmpty() ? cargo.stream().mapToInt(ItemStack::getCount).sum() : fluid.getAmount();
        }

        double payload(HvVehicle vehicle) {
            return HvCargo.freightMass(vehicle, amount(), !fluid.isEmpty());
        }

        boolean fits(FreightPort port) {
            return fluid.isEmpty() ? port.fits(cargo) : port.tank.fill(fluid, FluidAction.SIMULATE) == fluid.getAmount();
        }

        void clearCargo() {
            cargo = List.of();
            fluid = FluidStack.EMPTY;
        }

        void deposit(FreightPort port) {
            if (fluid.isEmpty()) port.receive(cargo);
            else if (port.tank.fill(fluid, FluidAction.EXECUTE) != fluid.getAmount())
                throw new IllegalStateException("Freight destination changed during server transaction");
            clearCargo();
        }

        CompoundTag save(net.minecraft.core.HolderLookup.Provider registries) {
            var n = new CompoundTag();
            n.putUUID("Id", id);
            n.putUUID("Route", route);
            n.putUUID("Source", source);
            if(refundPort!=null)n.putUUID("RefundPort",refundPort);
            n.putUUID("Station", station);
            n.putBoolean("FromOrbit", fromOrbit);
            n.putString("Phase", phase.name());
            n.putInt("Lane", lane);
            if (elevatorSigned > 0) n.putInt("ElevatorSigned", elevatorSigned);
            if (shuttle != null) n.put("Shuttle", shuttle.save());
            if (freighter != null) n.put("FreighterFlight", freighter.save());
            if (unloadDeadline > 0) n.putLong("UnloadDeadline", unloadDeadline);
            if (assigned != null) n.put("AssignedPad", assigned.save());
            if (ship != null) n.putUUID("Ship", ship);
            var list = new ListTag();
            for (var stack : cargo) list.add(stack.save(registries));
            n.put("Cargo", list);
            if (!fluid.isEmpty()) n.put("Fluid", fluid.save(registries));
            return n;
        }
    }

    public record View(UUID id, UUID owner, String name, String filter, String status,
                       boolean enabled, int priority, int pending, long delivered, long trips) {}

    public static FreightData get(MinecraftServer server) {
        var data = server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(FreightData::new, FreightData::load),
                "immersiveastra_freight");
        data.server = server;
        return data;
    }

    /** Opt-in team network. Only bind cargo to an idle, commissioned freighter.
     * A human route, a changed binding, a queued request and an active flight always take precedence. */
    // A chunk ticket is not evidence that the block entities are
    // available yet. Never join a pending chunk future during a restore.
    public static CompoundTag factoryNetwork(ServerLevel level, BlockPos at, UUID actor, ItemStack sample, CompoundTag request) {
        var reply=new CompoundTag();
        if (sample.isEmpty() || !sample.getComponentsPatch().isEmpty() || level.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4)==null
                || !(level.getBlockEntity(at) instanceof FreightPortBlockEntity tile)) return reply;
        var port=tile.port();
        if (port==null || !port.publicAccess() || !actor.equals(port.owner)
                || port.filter!=null && (port.filter.tag() || port.filter.fluid() || !port.filter.matches(sample))) return reply;
        if (request.hasUUID("Port") && !port.id.equals(request.getUUID("Port"))) return reply;
        var server=level.getServer();
        var data=get(server);
        var route=data.routes.get(port.id);
        var filter=FreightFilter.parse(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(sample.getItem()).toString());
        if (filter==null) return reply;
        reply.putUUID("Port",port.id);
        reply.putBoolean("Sending",port.sending);
        reply.putInt("Available",Math.max(0,port.count(filter)-port.keep));
        reply.putInt("BufferGap",Math.max(0,port.keep-port.count(filter)));
        if (port.sending) {
            for (var other:data.routes.values()) if (other.sources.contains(port.id)) {
                if (other.automatic==null || !request.hasUUID("Id") || !other.automatic.equals(request.getUUID("Id")))
                    reply.putBoolean("Occupied",true);
            }
            return reply;
        }
        if (!request.hasUUID("Id")) return reply;
        UUID id=request.getUUID("Id");
        if (route!=null) {
            boolean idle=route.automatic!=null && route.freighter==null && route.sources.isEmpty()
                    && route.carrier==null && !route.enabled;
            if (!actor.equals(route.owner) || !idle && (!id.equals(route.automatic) || route.freighter==null) || route.freighter!=null && (
                    !route.enabled || route.filter==null || !route.filter.equals(filter) || route.sources.size()!=1
                    || !request.hasUUID("Sender") || !route.sources.contains(request.getUUID("Sender"))
                    || !request.hasUUID("Ship") || !route.freighter.ship().equals(request.getUUID("Ship"))
                    || route.low!=(route.signedLimit>0?request.getInt("Low"):1) || route.target!=request.getInt("Target"))) {
                reply.putBoolean("Occupied",true);
                return reply;
            }
            reply.putLong("Signed",route.delivered);
            reply.putString("Status",route.status);
            if (!idle && route.freighter!=null && request.getBoolean("StopNew")) {
                // Editing a recurring order must not cancel or relaunch the cargo in flight.
                route.signedLimit=Math.max(1,route.delivered);
                route.dispatchUntil=server.overworld().getGameTime();
                data.setDirty();
            }
            if (!idle && route.freighter!=null && request.getBoolean("Renew") && route.signedLimit==0) {
                route.dispatchUntil=server.overworld().getGameTime()+400;
                data.setDirty();
            }
            // Export evidence only after validating the matching automatic route, ship and source.
            if (!idle && route.freighter!=null) {
                var sender=data.port(request.getUUID("Sender"));
                reply.putBoolean("Authorized",sender!=null && sender.publicAccess()
                        && data.freighterAuthorized(server,route,sender,port)
                        && (sender.filter==null || sender.filter.equals(filter)));
                if (route.lastLanded!=null) reply.putUUID("Landed",route.lastLanded);
                var order=data.orders.get(port.id);
                if (order!=null && order.freighter!=null && sender!=null && order.source.equals(sender.id)) {
                    reply.putUUID("Flight",order.id);
                    var stage=order.freighter.stage;
                    var vessel = cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.find(server.overworld(), route.freighter.ship());
                    boolean sourceAtHome = vessel != null && route.freighter.startsAtHome(vessel.body());
                    reply.putBoolean("Boarding",stage==InterplanetaryFreight.Stage.LOADING && sourceAtHome
                            || stage==InterplanetaryFreight.Stage.LOADING_REMOTE);
                }
            }
            if (data.orders.containsKey(port.id) || data.requestedRoute.containsKey(port.id)) {
                reply.putBoolean("Busy",true); return reply;
            }
            if (request.getBoolean("Release")) {
                if (data.unbindFreighter(port.id,actor)) {
                    route.automatic=id;
                    reply.putBoolean("Released",true);
                }
                return reply;
            }
        }
        if (!request.hasUUID("Pick") || request.getInt("Amount")<1) return reply;
        var source=data.port(request.getUUID("Pick"));
        if (source==null || !actor.equals(source.owner) || !source.publicAccess() || !source.sending
                || !online(server,source) || !online(server,port) || source.filter!=null && !source.filter.equals(filter)) return reply;
        for (var other:data.routes.values()) if (other!=route && other.sources.contains(source.id)) return reply;
        var from=InterplanetaryFreight.endpoint(server,source.address,actor);
        var to=InterplanetaryFreight.endpoint(server,port.address,actor);
        if (from==null || to==null || from.body().equals(to.body())) return reply;
        var ships=cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.inService(server.overworld()).stream()
                .filter(v->InterplanetaryFreight.eligible(v,actor)
                        && InterplanetaryFreight.homeBodyMatches(v.body(), from, to))
                .sorted(java.util.Comparator.comparingInt(v->-cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.bank(server.overworld(),v.id())))
                .toList();
        for (var v:ships) {
            if (request.hasUUID("Avoid") && request.getUUID("Avoid").equals(v.id())) continue;
            if (!data.linkFreighter(server,source,port,actor,v.id())) continue;
            var linked=data.route(port.id);
            linked.filter=filter;
            linked.automatic=id;
            linked.lastLanded=null;
            linked.signedLimit=request.getBoolean("BoundLot")
                    ? linked.delivered+Math.min(128,request.getInt("Amount")) : 0;
            linked.dispatchUntil=request.getBoolean("BoundLot")?request.getLong("DispatchUntil"):server.overworld().getGameTime()+400;
            reply.putLong("Signed",linked.delivered);
            linked.low=1;
            linked.target=Math.min(128,request.getInt("Amount"))+Math.max(0,port.keep);
            if (linked.signedLimit>0) {
                linked.target=(int)Math.min(Integer.MAX_VALUE,(long)port.count(filter)+Math.min(128,request.getInt("Amount")));
                linked.low=linked.target;
            }
            linked.minimum=Math.min(linked.target,linked.maxBatch);
            linked.waitSeconds=90;
            linked.enabled=true;
            data.setDirty();
            reply.putUUID("Ship",v.id());
            reply.putUUID("Sender",source.id);
            reply.putUUID("Route",port.id);
            reply.putInt("Target",linked.target);
            reply.putInt("Low",linked.low);
            return reply;
        }
        return reply;
    }

    /** Read-only Bandfolk quote. Loading is through the public sender capability.
     * The original route remains solely responsible for permissions, launch costs and signed receipts. */
    public static CompoundTag factoryRoute(ServerLevel level,BlockPos at,UUID actor,ItemStack sample,CompoundTag bound) {
        var reply=new CompoundTag();
        reply.putString("Status","发货口、航线或授权已变");
        if (!level.hasChunkAt(at) || !(level.getBlockEntity(at) instanceof FreightPortBlockEntity tile)) return reply;
        var source=tile.port();
        if (source==null || !source.publicAccess() || !source.sending || !source.owner.equals(actor)
                || sample.isEmpty() || !sample.getComponentsPatch().isEmpty()) return reply;
        var server=level.getServer();
        var data=get(server);
        Route route=null;
        for (var r:data.routes.values()) {
            if (!r.enabled || !r.sources.contains(source.id)) continue;
            // An ambiguous sender could divert stock to a second destination.
            if (route!=null || r.sources.size()!=1 || !r.owner.equals(actor) || r.carrier==null
                    || r.filter==null || r.filter.tag() || r.filter.fluid() || !r.filter.matches(sample)) return reply;
            route=r;
        }
        if (route==null || route.low<1 || route.target<route.low) return reply;
        var destination=data.port(route.destination);
        if (destination==null || !destination.present || !destination.owner.equals(actor)
                || destination.address.dimension().equals(level.dimension())) return reply;
        if (!bound.isEmpty() && (!source.id.equals(bound.getUUID("Sender")) || !route.destination.equals(bound.getUUID("Route"))
                || bound.getInt("Low")!=route.low || bound.getInt("Target")!=route.target)) return reply;
        reply.putUUID("Route",route.destination);
        reply.putUUID("Sender",source.id);
        reply.putString("World",level.dimension().location().toString());
        reply.putLong("At",at.asLong());
        reply.putInt("Low",route.low);
        reply.putInt("Target",route.target);
        reply.putLong("Signed",route.delivered);
        reply.putLong("Trips",route.trips);
        reply.putString("Remote",destination.address.dimension().location().toString());
        reply.putString("Status",destination.address.dimension().location()+" "+route.status+" 累计签收 "+route.delivered);
        if (data.orders.containsKey(route.destination) || data.requestedRoute.containsKey(route.destination)) {
            reply.putBoolean("Valid",true);
            return reply;
        }
        var remote=destination.address.level(server);
        if (remote==null || !remote.hasChunkAt(destination.address.pos()) || !online(server,destination)
                || route.transport!=Transport.SHUTTLE && (!FreightIntegration.available(server,destination) || !FreightIntegration.available(server,source))) {
            reply.putString("Status","等待两端货运网络上线");
            return reply;
        }
        reply.putBoolean("Valid",true);
        boolean network=route.transport!=Transport.SHUTTLE;
        long stock=(long)destination.count(route.filter)+(network?FreightIntegration.stock(server,destination,route.filter):0);
        long staged=(long)source.count(route.filter)+(network?FreightIntegration.stock(server,source,route.filter):0);
        int need=(int)Math.min(Integer.MAX_VALUE,Math.max(0,route.target-stock-staged+source.keep));
        reply.putInt("Stock",(int)Math.min(Integer.MAX_VALUE,stock));
        reply.putInt("Need",need);
        reply.putBoolean("Ready",need>0 && (stock<route.low || route.replenishing));
        return reply;
    }

    /** Only on-site stock is withdrawable. Never turn a flight manifest or a network estimate into items. */
    public static CompoundTag factoryReceipt(ServerLevel level, BlockPos at, UUID actor, ItemStack sample, CompoundTag bound) {
        var reply=new CompoundTag();
        if (!level.hasChunkAt(at) || !(level.getBlockEntity(at) instanceof FreightPortBlockEntity tile)) return reply;
        var destination=tile.port();
        if (destination==null || !destination.publicAccess() || destination.sending || !destination.owner.equals(actor)
                || sample.isEmpty() || !sample.getComponentsPatch().isEmpty()) return reply;
        var data=get(level.getServer());
        var route=data.routes.get(destination.id);
        if (route==null || !route.enabled || !route.owner.equals(actor) || route.sources.size()!=1 || route.filter==null
                || route.filter.tag() || route.filter.fluid() || !route.filter.matches(sample)) return reply;
        var source=data.port(route.sources.iterator().next());
        if (source==null || !source.present || !source.owner.equals(actor) || source.address.dimension().equals(level.dimension())
                || !source.publicAccess() || !routePortsMatch(source,destination)) return reply;
        if (!bound.isEmpty() && (!bound.hasUUID("Route") || !destination.id.equals(bound.getUUID("Route"))
                || !bound.hasUUID("Sender") || !source.id.equals(bound.getUUID("Sender")))) return reply;
        reply.putUUID("Route",destination.id);
        reply.putUUID("Sender",source.id);
        reply.putLong("Signed",route.delivered);
        reply.putLong("Trips",route.trips);
        reply.putInt("Available",Math.max(0,destination.count(route.filter)-Math.max(0,destination.keep)));
        reply.putString("Status",route.status+" 累计签收 "+route.delivered);
        return reply;
    }

    FreightPort port(FreightAddress address) {
        return ports.get(byAddress.get(address));
    }

    FreightPort port(UUID id) {
        return ports.get(id);
    }

    FreightPort place(FreightAddress address, UUID owner, boolean sending) {
        // A chunk rollback can leave a newer, still-present ledger entry here.
        // Preserve the former escrow and invalidate handles before replacing its tile.
        var previous = port(address);
        if (previous != null) {
            previous.accessEpoch++;
            setDirty();
            if (previous.industrial.isEmpty() && previous.owner.equals(owner) && previous.sending == sending)
                return previous;
            previous.present = false;
            byAddress.remove(address);
        }
        for (var port : ports.values()) {
            if (!port.present && port.industrial.isEmpty() && port.owner.equals(owner)
                    && port.address.equals(address) && port.sending == sending) {
                port.present = true;
                byAddress.put(address, port.id);
                setDirty();
                return port;
            }
        }
        var port = new FreightPort(UUID.randomUUID(), owner, address, sending, this::setDirty);
        ports.put(port.id, port);
        byAddress.put(address, port.id);
        setDirty();
        return port;
    }

    void remove(ServerLevel level, FreightAddress address) {
        var port = port(address);
        if (port == null || !port.industrial.isEmpty()) return;
        boolean verified = level.getBlockEntity(address.pos()) instanceof FreightPortBlockEntity bus
                && bus.matches(port);
        detach(level, port, verified);
    }

    private void detach(ServerLevel level, FreightPort port, boolean verified) {
        var address = port.address;
        FreightWiring.forget(level, port.owner, port.id);
        byAddress.remove(address, port.id);
        port.present = false;
        port.accessEpoch++;
        setDirty();
        // A stale block must not spill another owner's stock. The matching
        // owner can reattach the original port by rebuilding it in place.
        if (!verified || port.sealed) return;
        for (int slot = 0; slot < port.stock.getSlots(); slot++) {
            var stack = port.stock.extractItem(slot, Integer.MAX_VALUE, false);
            if (!stack.isEmpty()) Containers.dropItemStack(level, address.pos().getX() + .5,
                    address.pos().getY() + .5, address.pos().getZ() + .5, stack);
        }
        setDirty();
    }

    public boolean bindIndustrial(StationCustodyHatch hatch, ServerLevel level, UUID center, UUID actor) {
        if (!hatch.eligible(actor)) return false;
        var core = TelemetryAssets.get(level.getServer()).registered(center);
        if (core == null || !TelemetryAssets.centerType(core.type()) || !actor.equals(core.owner())) return false;
        var address = new FreightAddress(level, hatch.getPos());
        var existing = port(address);
        if (existing != null) return center.equals(existing.center) && actor.equals(existing.owner)
                && hatch.materialPort().equals(existing.industrial);
        FreightPort port = ports.values().stream().filter(candidate -> !candidate.present
                        && candidate.address.equals(address) && candidate.owner.equals(actor)
                        && center.equals(candidate.center) && hatch.materialPort().equals(candidate.industrial))
                .findFirst().orElse(null);
        if (port == null) {
            if (atBindingLimit(center) || hatch.batchInProgress()) return false;
            port = new FreightPort(UUID.randomUUID(), actor, address, hatch.input(), this::setDirty);
            port.industrial = hatch.materialPort();
            port.center = center;
            port.sealed = true;
            ports.put(port.id, port);
        }
        port.present = true;
        byAddress.put(address, port.id);
        hatch.materialChanged();
        setDirty();
        return true;
    }

    public record FactoryStock(UUID center, net.neoforged.neoforge.items.IItemHandlerModifiable items,
                               net.neoforged.neoforge.fluids.capability.templates.FluidTank fluids) {}

    public FactoryStock factoryStock(StationCustodyHatch hatch, ServerLevel level) {
        var port = port(new FreightAddress(level, hatch.getPos()));
        if (port == null || !port.present || !hatch.materialPort().equals(port.industrial)
                || !Objects.equals(hatch.getOwnerUUID(), port.owner)) return null;
        return new FactoryStock(port.center, port.stock, port.tank);
    }

    public void removeIndustrial(StationCustodyHatch hatch, ServerLevel level) {
        var address = new FreightAddress(level, hatch.getPos());
        if (factoryStock(hatch, level) != null) detach(level, port(address), true);
    }

    private boolean atBindingLimit(UUID center) {
        return ports.values().stream().filter(value -> center.equals(value.center)).count() >= 128;
    }

    public enum BusBinding {
        PROTECTED, HANDOFF, RELEASED, BUSY, NOT_EMPTY, REJECTED;

        public boolean changed() { return this == PROTECTED || this == HANDOFF || this == RELEASED; }
    }

    public BusBinding bindBus(ServerLevel level, BlockPos pos, UUID actor, UUID centerId, boolean alternate) {
        var center = cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets.get(level.getServer()).registered(centerId);
        var port = port(new FreightAddress(level.dimension(), pos));
        if (center == null || !TelemetryAssets.centerType(center.type()) || !center.owner().equals(actor)
                || port == null || !port.present || !port.owner.equals(actor)
                || !(level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile) || !tile.matches(port)
                || port.center != null && !center.id().equals(port.center)) return BusBinding.REJECTED;
        if (!alternate && port.sealed) return BusBinding.PROTECTED;
        if (busy(port)) return BusBinding.BUSY;
        if (alternate && port.center != null) {
            if (port.sealed && !port.empty()) return BusBinding.NOT_EMPTY;
            port.center = null;
            port.sealed = false;
        } else {
            if (alternate && onRoute(port)) return BusBinding.REJECTED;
            if (port.center == null && atBindingLimit(centerId)) return BusBinding.REJECTED;
            port.center = centerId;
            port.sealed = !alternate;
        }
        port.accessEpoch++;
        setDirty();
        tile.refreshMaterialCapabilities();
        return port.center == null ? BusBinding.RELEASED : port.sealed ? BusBinding.PROTECTED : BusBinding.HANDOFF;
    }

    private boolean busy(FreightPort port) {
        if (orders.values().stream().anyMatch(order -> order.source.equals(port.id)
                || order.route.equals(port.id) || port.id.equals(order.refundPort))) return true;
        return routes.values().stream().anyMatch(route -> requestedRoute.containsKey(route.destination)
                && (route.destination.equals(port.id) || route.sources.contains(port.id)));
    }

    private boolean onRoute(FreightPort port) {
        return routes.containsKey(port.id) || routes.values().stream().anyMatch(route -> route.sources.contains(port.id));
    }

    public List<BusView> workflowBuses(UUID center) {
        return ports.values().stream().filter(port -> center.equals(port.center))
                .map(port -> new BusView(port.id, port.address, port.sending, port.sealed, port.present, port.industrial)).toList();
    }

    public void inspectSignalWires(ServerLevel level, UUID center, UUID owner, BlockPos origin,
                                   java.util.function.BiConsumer<BlockPos, String> mark) {
        java.util.function.Consumer<BlockPos> post = pos -> {
            if (pos.closerThan(origin, 96)) mark.accept(pos, "wire_relay");
        };
        java.util.function.Consumer<BlockPos> endpoint = pos -> {
            if (!pos.closerThan(origin, 96)) return;
            if (level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile && owner.equals(tile.owner())) {
                if (tile.role() == FreightBlocks.Role.PROCESSOR) mark.accept(pos, "processor");
                if (tile.role() == FreightBlocks.Role.RELAY) mark.accept(pos, tile.relayReceiver ? "relay_rx" : "relay_tx");
            }
        };
        for (var bus : ports.values()) {
            if (!center.equals(bus.center) || !bus.owner.equals(owner) || !bus.address.dimension().equals(level.dimension())
                    || !bus.address.pos().closerThan(origin, 96) || !online(level.getServer(), bus)) continue;
            FreightWiring.trace(level, bus.address.pos(), owner, false, endpoint, post);
            if (!bus.sending) FreightWiring.trace(level, bus.address.pos(), owner, true, endpoint, post);
        }
    }

    public boolean workflowRouteAccess(UUID center, UUID receiver) {
        var port = ports.get(receiver);
        return port != null && (!port.sealed || center.equals(port.center));
    }

    public Long workflowBusStock(UUID center, UUID id, String material) {
        var port = ports.get(id);
        var filter = FreightFilter.parse(material);
        return filter != null && port != null && port.present && center.equals(port.center) ? (long) port.count(filter) : null;
    }

    public net.neoforged.neoforge.items.IItemHandlerModifiable workflowPortInventory(UUID center, UUID actor, UUID id) {
        var port = ports.get(id);
        return port != null && port.present && center.equals(port.center) && port.authorizes(actor) ? port.menuInventory() : null;
    }

    public net.neoforged.neoforge.fluids.capability.IFluidHandler workflowPortFluid(UUID center, UUID actor, UUID id) {
        var port = ports.get(id);
        return port != null && port.present && center.equals(port.center) && port.authorizes(actor) ? port.tank : null;
    }

    /** Atomically moves real port stock. The operation UUID makes retries idempotent. */
    public String handoff(MinecraftServer server, UUID center, UUID actor, UUID operation, UUID sourceId,
                          UUID targetId, String material, int amount) {
        var filter = FreightFilter.parse(material);
        if (filter == null || amount < 1 || amount > FreightPort.TANK) return "handoff_invalid";
        var previous = handoffs.get(operation);
        if (previous != null) {
            return previous.equals(new HandoffReceipt(center, actor, sourceId, targetId, filter.toString(), amount,
                    previous.completedAt)) ? "accepted" : "handoff_invalid";
        }
        var source = ports.get(sourceId);
        var target = ports.get(targetId);
        if (source == null || target == null || source == target || !source.present || !target.present
                || !center.equals(source.center) || !center.equals(target.center)
                || !source.authorizes(actor) || !target.authorizes(actor)) return "handoff_invalid";
        if (filter.fluid()) {
            if (!filter.matches(source.tank.getFluid()) || source.tank.getFluidAmount() < amount) return "handoff_short";
            var request = source.tank.getFluid().copy();
            request.setAmount(amount);
            if (target.tank.fill(request, FluidAction.SIMULATE) != amount) return "handoff_full";
            var moved = source.tank.drain(request, FluidAction.EXECUTE);
            if (moved.getAmount() != amount || target.tank.fill(moved, FluidAction.EXECUTE) != amount)
                throw new IllegalStateException("Freight handoff changed during server transaction");
        } else {
            var selected = source.select(filter, amount);
            if (selected.stream().mapToInt(ItemStack::getCount).sum() != amount) return "handoff_short";
            if (!target.fits(selected)) return "handoff_full";
            source.take(selected);
            target.receive(selected);
        }
        handoffs.put(operation, new HandoffReceipt(center, actor, sourceId, targetId, filter.toString(), amount,
                server.overworld().getGameTime()));
        if (handoffs.size() > 4096) handoffs.keySet().stream().findFirst().ifPresent(handoffs::remove);
        setDirty();
        return "accepted";
    }

    private static boolean routePortsMatch(FreightPort source, FreightPort target) {
        if (!source.sealed && !target.sealed) return source.center == null && target.center == null;
        return source.sealed && target.sealed && Objects.equals(source.center, target.center);
    }

    Route route(UUID receiver) {
        return routes.get(receiver);
    }

    boolean compatible(MinecraftServer server, FreightPort source, FreightPort destination, UUID owner,
                       FreightAddress carrier, Transport transport) {
        var candidate = new Route(destination.id, owner);
        candidate.transport = transport;
        return transport == Transport.ELEVATOR ? elevatorSite(server, owner, source, destination, carrier) != null
                : station(server, candidate, source, destination, carrier) != null;
    }

    boolean link(FreightPort source, FreightPort destination, UUID owner, FreightAddress carrier, Transport transport) {
        return link(source, destination, owner, carrier, transport, false);
    }

    boolean link(FreightPort source, FreightPort destination, UUID owner, FreightAddress carrier, Transport transport, boolean backup) {
        if (transport == Transport.SHUTTLE || transport == Transport.FREIGHTER || source == null || destination == null || !source.present || !destination.present || !source.sending
                || destination.sending || !source.authorizes(owner) || !destination.owner.equals(owner)
                || !routePortsMatch(source, destination)
                || source.address.dimension().equals(destination.address.dimension()) || orders.containsKey(destination.id)
                || (transport == Transport.ELEVATOR || routes.get(destination.id) != null
                    && routes.get(destination.id).transport == Transport.ELEVATOR) && requestedRoute.containsKey(destination.id)) return false;
        var route = routes.computeIfAbsent(destination.id, id -> new Route(id, owner));
        if (!route.owner.equals(owner) || (route.transport == Transport.SHUTTLE || route.transport == Transport.FREIGHTER) && backup
                || route.transport == Transport.FREIGHTER && requestedRoute.containsKey(destination.id)) return false;
        if (route.transport == Transport.SHUTTLE || route.transport == Transport.FREIGHTER) {
            route.automatic = null;
            route.lastLanded = null;
            route.freighter = null;
            route.sources.clear();
            route.filter = null;
            route.shuttleToken = null;
            route.enabled = false;
        }
        if (backup) {
            if (route.carrier == null || route.transport != Transport.ROCKET || transport != Transport.ROCKET
                    || route.carrier.equals(carrier)) return false;
            route.additional.remove(carrier);
            route.backup = carrier;
        } else {
            if (route.transport != transport) { route.backup = null; route.additional.clear(); }
            route.additional.remove(carrier);
            if (Objects.equals(route.backup, carrier)) route.backup = null;
            route.carrier = carrier;
            route.transport = transport;
        }
        if (!route.sources.contains(source.id)) route.sources.add(source.id);
        if (route.filter == null) route.filter = source.filter;
        setDirty();
        return true;
    }

    UUID availableFreighter(ServerLevel level, FreightAddress yard, UUID actor) {
        return cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.inService(level).stream()
                .filter(ship -> InterplanetaryFreight.eligible(ship, actor) && yard.pos().equals(ship.anchor())
                        && yard.dimension().location().equals(ship.dimension()))
                .map(ship -> ship.id()).filter(id -> !freighterAssigned(id, null))
                .min(Comparator.naturalOrder()).orElse(null);
    }

    private boolean freighterAssigned(UUID ship, UUID except) {
        return routes.values().stream().anyMatch(route -> route.transport == Transport.FREIGHTER
                && route.freighter != null && route.freighter.ship().equals(ship) && !route.destination.equals(except));
    }

    boolean linkFreighter(MinecraftServer server, FreightPort source, FreightPort destination, UUID owner, UUID ship) {
        if (source == null || destination == null || !source.present || !destination.present || !source.sending
                || destination.sending || !source.authorizes(owner) || !destination.owner.equals(owner)
                || !routePortsMatch(source, destination) || orders.containsKey(destination.id)
                || requestedRoute.containsKey(destination.id) || freighterAssigned(ship, destination.id)) return false;
        var vessel = cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.find(server.overworld(), ship);
        if (!InterplanetaryFreight.eligible(vessel, owner)) return false;
        var from = InterplanetaryFreight.endpoint(server, source.address, owner);
        var to = InterplanetaryFreight.endpoint(server, destination.address, owner);
        if (from == null || to == null || from.body().equals(to.body())) return false;
        // A freighter is registered to an orbital station, but either endpoint may be
        // a surface port. The old check required an endpoint UUID to equal the home
        // station, which made surface-to-surface Moon/Mars routes impossible even
        // though the interplanetary flight state machine supports remote loading.
        if (!InterplanetaryFreight.homeBodyMatches(vessel.body(), from, to)) return false;
        var plan = new InterplanetaryFreight.RoutePlan(ship, vessel.station(), from, to);
        if (plan.travelTicks(server) == 0) return false;
        var route = routes.computeIfAbsent(destination.id, id -> new Route(id, owner));
        if (!route.owner.equals(owner)) return false;
        var shipDimension = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                vessel.dimension());
        route.replaceCarriers(List.of(new FreightAddress(shipDimension, vessel.anchor())));
        route.sources.clear();
        route.sources.add(source.id);
        route.transport = Transport.FREIGHTER;
        route.freighter = plan;
        route.shuttleToken = null;
        shuttlePermits.remove(route.destination);
        pendingShuttlePermits.remove(route.destination);
        route.filter = source.filter;
        route.enabled = false;
        route.replenishing = false;
        route.shortageSince = -1;
        route.automatic = null;
        route.lastLanded = null;
        route.lastOrder = null;
        state(route, "paused");
        setDirty();
        return true;
    }

    boolean unbindFreighter(UUID receiver, UUID owner) {
        var route = routes.get(receiver);
        if (route == null || route.transport != Transport.FREIGHTER || !route.owner.equals(owner)
                || orders.containsKey(receiver) || requestedRoute.containsKey(receiver)) return false;
        route.automatic = null;
        route.freighter = null;
        route.replaceCarriers(List.of());
        route.sources.clear();
        route.enabled = false;
        route.replenishing = false;
        state(route, "paused");
        setDirty();
        return true;
    }

    private boolean freighterAuthorized(MinecraftServer server, Route route, FreightPort source, FreightPort target) {
        var plan = route.freighter;
        if (plan == null || source == null || target == null || !source.present || !target.present
                || !source.sending || target.sending || !source.authorizes(route.owner)
                || !target.owner.equals(route.owner) || !routePortsMatch(source, target)) return false;
        var vessel = cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.find(server.overworld(), plan.ship());
        return InterplanetaryFreight.eligible(vessel, route.owner) && plan.home().equals(vessel.station())
                && InterplanetaryFreight.homeAuthorized(server, vessel, route.owner)
                && InterplanetaryFreight.homeBodyMatches(vessel.body(), plan.source(), plan.target())
                && plan.source().equals(InterplanetaryFreight.endpoint(server, source.address, route.owner))
                && plan.target().equals(InterplanetaryFreight.endpoint(server, target.address, route.owner));
    }

    boolean approveShuttle(MinecraftServer server, FreightPort source, UUID receiver, UUID actor, UUID token,
                           boolean heavy) {
        var destination = ports.get(receiver);
        if (source == null || destination == null || source.filter == null || orders.containsKey(receiver)
                || !source.owner.equals(actor) || !source.sending || destination.sending) return false;
        var from = OrbitalFreight.at(server, source.address);
        var to = OrbitalFreight.at(server, destination.address);
        if (from == null || to == null) return false;
        var proposed = new OrbitalFreight.Permit(token, source.id, destination.id, from.id(), to.id(), source.filter, heavy,
                source.accessEpoch, destination.accessEpoch);
        if (!OrbitalFreight.authorized(server, proposed, source, destination)) return false;
        pendingShuttlePermits.put(receiver, proposed);
        setDirty();
        return true;
    }

    boolean revokeShuttle(FreightPort source, UUID receiver, UUID actor, UUID token) {
        var pending = pendingShuttlePermits.get(receiver);
        if (pending != null && pending.token().equals(token) && pending.source().equals(source.id) && source.owner.equals(actor)) {
            pendingShuttlePermits.remove(receiver);
            setDirty();
            return true;
        }
        var permit = shuttlePermits.get(receiver);
        if (permit == null || !permit.token().equals(token) || !permit.source().equals(source.id)
                || !source.owner.equals(actor)) return false;
        shuttlePermits.remove(receiver);
        var route = routes.get(receiver);
        if (route != null && route.transport == Transport.SHUTTLE) {
            route.enabled = false;
            state(route, "shuttle_permission");
        }
        setDirty();
        return true;
    }

    boolean activateShuttle(MinecraftServer server, FreightPort destination, UUID actor, UUID token) {
        var permit = pendingShuttlePermits.get(destination.id);
        if (permit == null) permit = shuttlePermits.get(destination.id);
        if (permit == null || !permit.token().equals(token) || !destination.owner.equals(actor)
                || orders.containsKey(destination.id) || requestedRoute.containsKey(destination.id)) return false;
        var source = ports.get(permit.source());
        if (!OrbitalFreight.authorized(server, permit, source, destination)) return false;
        var route = routes.computeIfAbsent(destination.id, id -> new Route(id, actor));
        if (!route.owner.equals(actor)) return false;
        route.replaceCarriers(List.of(source.address));
        route.sources.clear();
        route.sources.add(source.id);
        route.transport = Transport.SHUTTLE;
        route.freighter = null;
        pendingShuttlePermits.remove(destination.id, permit);
        shuttlePermits.put(destination.id, permit);
        route.shuttleToken = token;
        route.filter = permit.filter();
        route.enabled = false;
        route.replenishing = false;
        route.automatic = null;
        route.lastLanded = null;
        route.lastOrder = null;
        state(route, "paused");
        setDirty();
        return true;
    }

    void revokeAllShuttles(FreightPort source, UUID actor) {
        if (source == null || !source.sending || !source.owner.equals(actor)) return;
        for (var permit : List.copyOf(shuttlePermits.values())) {
            if (source.id.equals(permit.source())) revokeShuttle(source, permit.target(), actor, permit.token());
        }
        for (var permit : List.copyOf(pendingShuttlePermits.values())) {
            if (source.id.equals(permit.source())) revokeShuttle(source, permit.target(), actor, permit.token());
        }
    }

    int shuttlePermitsFrom(FreightPort port) {
        return port == null ? 0 : (int) shuttlePermits.values().stream()
                .filter(permit -> permit.source().equals(port.id)).count();
    }

    record ShuttleProgress(String id, String state, int signed, int total, long seconds) {}

    ShuttleProgress shuttleProgress(FreightPort source, UUID receiver, long now) {
        Order order = receiver == null ? orders.values().stream().filter(active -> source != null
                && source.sending && (active.shuttle != null || active.freighter != null)
                && active.source.equals(source.id)).findFirst().orElse(null) : orders.get(receiver);
        if (order == null) return null;
        if (order.freighter != null) {
            var flight = order.freighter;
            return new ShuttleProgress(order.id.toString().substring(0, 8), routes.get(order.route).status,
                    flight.signed, flight.loaded, flight.seconds(now));
        }
        if (order.shuttle == null) return null;
        var flight = order.shuttle;
        long window = switch (flight.stage) {
            case LOADING -> OrbitalFreight.LOADING + OrbitalFreight.DEPARTURE + OrbitalFreight.CRUISE + OrbitalFreight.APPROACH;
            case OUTBOUND -> OrbitalFreight.DEPARTURE + OrbitalFreight.CRUISE + OrbitalFreight.APPROACH;
            case CRUISE -> OrbitalFreight.CRUISE + OrbitalFreight.APPROACH;
            case APPROACH, RETURN_APPROACH -> OrbitalFreight.APPROACH;
            case LEAVING -> OrbitalFreight.DEPARTURE + OrbitalFreight.CRUISE + OrbitalFreight.APPROACH;
            case RETURN_CRUISE -> OrbitalFreight.CRUISE + OrbitalFreight.APPROACH;
            default -> 0;
        };
        long seconds = Math.max(0, window - Math.max(0, now - flight.since) + 19) / 20;
        return new ShuttleProgress(order.id.toString().substring(0, 8), routes.get(order.route).status, flight.signed, flight.initialLoad, seconds);
    }

    public record FreighterProgress(UUID route, String name, UUID ship, long seconds, int signed) {}

    public List<FreighterProgress> freighterProgress(MinecraftServer server, Predicate<UUID> visible) {
        long now = server.overworld().getGameTime();
        return routes.values().stream().filter(route -> route.freighter != null && visible.test(route.owner))
                .map(route -> {
                    var order = orders.get(route.destination);
                    var flight = order == null ? null : order.freighter;
                    String name = route.name.isBlank() ? route.destination.toString().substring(0, 8) : route.name;
                    return new FreighterProgress(route.destination, name, route.freighter.ship(),
                            flight == null ? 0 : flight.seconds(now),
                            flight == null ? 0 : flight.signed);
                }).toList();
    }

    private OrbitalFreight.Permit activePermit(MinecraftServer server, Route route, FreightPort source, FreightPort target) {
        var permit = shuttlePermits.get(route.destination);
        return permit != null && permit.token().equals(route.shuttleToken) && source != null && permit.source().equals(source.id)
                && permit.filter().equals(route.filter) && OrbitalFreight.authorized(server, permit, source, target)
                ? permit : null;
    }

    boolean toggle(UUID receiver, UUID actor) {
        var route = routes.get(receiver);
        if (route == null || !route.owner.equals(actor)) return false;
        if (!route.enabled && (route.carrier == null || route.filter == null || route.sources.isEmpty())) return false;
        route.enabled = !route.enabled;
        route.status = route.enabled ? "idle" : "paused";
        setDirty();
        return true;
    }

    public List<View> views(Predicate<UUID> permitted) {
        return routes.values().stream().filter(route -> permitted.test(route.owner)).map(route -> {
            var order = orders.get(route.destination);
            return new View(route.destination, route.owner, route.name.isBlank() ? route.destination.toString().substring(0, 8) : route.name,
                    route.filter == null ? "" : route.filter.toString(), route.status, route.enabled, route.priority,
                    order == null || order.phase == Phase.DELIVERED ? 0 : order.amount(), route.delivered, route.trips);
        }).toList();
    }

    // Look up both ends. A downlink can have several orbital sources on different stations.
    private UUID routeStation(MinecraftServer server, UUID portId) {
        var port = ports.get(portId);
        if (port == null) return null;
        var address = port.address;
        var endpoint = OrbitalFreight.at(server, address);
        return endpoint == null ? null : endpoint.id();
    }

    /** Resolve names from live UUIDs. A renamed station never changes a route key or a saved graph. */
    public String stationLabel(MinecraftServer server, UUID receiver) {
        var route = routes.get(receiver);
        return route == null ? "" : stationLabel(server, receiver, route.owner);
    }

    public String stationLabel(MinecraftServer server, UUID receiver, UUID viewer) {
        var route = routes.get(receiver);
        if (route == null || viewer == null) return "";
        var labels = new java.util.LinkedHashSet<String>();
        for (UUID port : java.util.stream.Stream.concat(java.util.stream.Stream.of(receiver), route.sources.stream()).toList()) {
            var id = routeStation(server, port);
            if (id == null) continue;
            var endpoint = OrbitalFreight.byId(server, id);
            if (endpoint != null && (endpoint.canAccessCargo(viewer)
                    || route.owner.equals(viewer) && sharedShuttleEndpoint(server, route, port))) labels.add(endpoint.label());
        }
        if (route.transport == Transport.ELEVATOR && route.carrier != null && route.owner.equals(viewer)) {
            var lift = ElevatorRoutes.freightSite(server, route.carrier.pos());
            if (lift != null && lift.independent()) labels.add(lift.label());
        }
        if (route.freighter != null && route.owner.equals(viewer)) {
            if (route.freighter.source().station() == null) labels.add(route.freighter.source().body());
            if (route.freighter.target().station() == null) labels.add(route.freighter.target().body());
        }
        return String.join(" / ", labels);
    }

    private boolean sharedShuttleEndpoint(MinecraftServer server, Route route, UUID id) {
        if (route.transport != Transport.SHUTTLE || route.sources.isEmpty() || !route.sources.get(0).equals(id)) return false;
        return activePermit(server, route, ports.get(id), ports.get(route.destination)) != null;
    }

    public List<View> displayViews(MinecraftServer server, Predicate<UUID> permitted) {
        return displayViews(server, permitted, null);
    }

    public List<View> displayViews(MinecraftServer server, Predicate<UUID> permitted, UUID viewer) {
        return views(permitted).stream().map(v -> {
            String label = stationLabel(server, v.id(), viewer == null ? v.owner() : viewer);
            return label.isEmpty() ? v : new View(v.id(), v.owner(), label + " · " + v.name(),
                    v.filter(), v.status(), v.enabled(), v.priority(), v.pending(), v.delivered(), v.trips());
        }).toList();
    }

    private boolean touches(MinecraftServer server, Route route, UUID station) {
        return station.equals(routeStation(server, route.destination))
                || route.sources.stream().anyMatch(id -> station.equals(routeStation(server, id)));
    }

    boolean permitsColonyRelocation(MinecraftServer server, UUID actor, UUID previous, InterplanetaryFreight.Endpoint site,
                                   java.util.Set<UUID> receivers) {
        var space = server.getLevel(cn.minerealms.ImmersiveAstra.space.SpaceRuntime.host());
        var replacement = site.station();
        var target = StationSystems.byId(server, replacement);
        if (space == null || !StationSystems.retiredAt(space, previous, site.body())
                || target == null || !target.ready() || !target.canAccessCargo(actor)
                || target.getEnergyStored() <= 0 || target.oxygen() <= 0
                || !StationSystems.intact(space, target.anchor())) return false;
        if (stationBusy(server, previous) || stationBusy(server, replacement)
                || routes.values().stream().anyMatch(r -> (r.enabled || requestedRoute.containsKey(r.destination))
                        && ColonyRelocation.usesStation(r.freighter, previous, replacement))
                || shipments.values().stream().anyMatch(s -> !s.closed && (actor.equals(s.owner) || receivers.contains(s.route))))
            return false;
        return orders.values().stream().noneMatch(order -> {
            var route = routes.get(order.route);
            if (route == null || actor.equals(route.owner) || receivers.contains(order.route)
                    || receivers.contains(order.source) || receivers.contains(order.returnAddress())) return true;
            return ColonyRelocation.usesStation(route.freighter, previous, replacement);
        });
    }

    /** Include reserved loads even when a physical port has since been broken. */
    public boolean stationBusy(MinecraftServer server, UUID station) {
        return holdsStationOrbit(server, station) || routes.values().stream().anyMatch(route ->
                (route.enabled || requestedRoute.containsKey(route.destination)) && touches(server, route, station));
    }

    public boolean holdsStationOrbit(MinecraftServer server, UUID station) {
        return orders.values().stream().anyMatch(order -> station.equals(order.station)
                || order.shuttle != null && station.equals(order.shuttle.origin)
                || order.freighter != null && routes.containsKey(order.route) && touches(server, routes.get(order.route), station));
    }

    /** Only the route owner can see or switch automation from the station directory. */
    public List<View> stationRoutes(MinecraftServer server, UUID station, UUID actor) {
        return views(actor::equals).stream().filter(view -> touches(server, routes.get(view.id()), station)).toList();
    }

    /** Read indexed claims without acquiring endpoint chunk tickets. */
    public Boolean shuttleClear(MinecraftServer server, UUID receiver, UUID actor) {
        var route = routes.get(receiver);
        if (route == null || route.transport != Transport.SHUTTLE || !route.owner.equals(actor) || route.sources.isEmpty()) return null;
        var permit = activePermit(server, route, ports.get(route.sources.get(0)), ports.get(receiver));
        if (permit == null) return null;
        var berths = StationBerths.get(server);
        var port = OrbitalFreight.port(permit.heavy());
        return berths.claim(permit.origin(), port) == null && berths.claim(permit.destination(), port) == null;
    }

    public boolean workflowRoute(UUID receiver, UUID actor, Boolean enabled, Integer target) {
        var route = routes.get(receiver);
        if (route == null || !route.owner.equals(actor) || target != null && target < 1
                || Boolean.TRUE.equals(enabled) && (route.carrier == null || route.filter == null || route.sources.isEmpty())) return false;
        if (target != null) {
            route.target = target;
            route.low = Math.min(route.low, target);
        }
        if (enabled != null && route.enabled != enabled) {
            route.enabled = enabled;
            route.status = enabled ? "idle" : "paused";
        }
        setDirty();
        return true;
    }

    /** An exact batch on a configured route. Does not change automatic stock control on that route. */
    public boolean requestShipment(MinecraftServer server, UUID receiver, UUID actor, UUID operation, int amount, long ttl) {
        var previous = shipments.get(operation);
        if (previous != null) {
            return previous.route.equals(receiver) && previous.owner.equals(actor) && previous.amount == amount;
        }
        if (settledCabinRequests.contains(operation)) return false;
        var route = routes.get(receiver);
        var destination = ports.get(receiver);
        if (route != null && route.automatic != null) return false;
        if (route != null && route.transport == Transport.FREIGHTER && route.sources.stream().map(ports::get)
                .noneMatch(source -> freighterAuthorized(server, route, source, destination))) return false;
        if (route != null && route.transport == Transport.SHUTTLE && route.sources.stream()
                .noneMatch(id -> activePermit(server, route, ports.get(id), destination) != null)) return false;
        if (route != null && route.transport == Transport.ELEVATOR && route.sources.stream().map(ports::get)
                .noneMatch(source -> source != null && source.authorizes(actor)
                        && elevatorSite(server, actor, source, destination, route.carrier) != null)) return false;
        if (route == null || !route.owner.equals(actor) || route.filter == null || route.sources.isEmpty()
                || destination != null && destination.sealed && route.sources.stream().map(ports::get)
                        .noneMatch(source -> source != null && source.authorizes(actor) && routePortsMatch(source, destination))
                || route.carrier == null || amount < 1 || amount > Math.min(route.maxBatch, capacity(server, route, route.carriers()))
                || requestedRoute.containsKey(receiver) || orders.containsKey(receiver)) return false;
        if (shipments.size() >= 4096) {
            var oldest = shipments.values().stream().filter(request -> request.closed).findFirst();
            if (oldest.isEmpty()) return false;
            shipments.remove(oldest.get().id);
        }
        long now = server.overworld().getGameTime();
        var shipment = new Shipment(operation, route, amount, now + Math.max(20, Math.min(ttl, 72_000)), now);
        shipments.put(operation, shipment);
        requestedRoute.put(receiver, operation);
        state(route, "requested");
        setDirty();
        return true;
    }

    public boolean cancelShipment(MinecraftServer server, UUID operation, UUID actor) {
        var request = shipments.get(operation);
        if (request == null || request.closed || !request.owner.equals(actor)) return false;
        return stopDispatch(server, routes.get(request.route), request, "request_cancelled");
    }

    private boolean stopDispatch(MinecraftServer server, Route route, Shipment request, String reason) {
        if (route == null) return false;
        var order = orders.get(route.destination);
        boolean loadingShuttle = order != null && order.shuttle != null && order.shuttle.stage == OrbitalFreight.Stage.LOADING;
        if (order != null && order.phase != Phase.RESERVED && !loadingShuttle) return false;
        closeShipment(request, reason);
        if (loadingShuttle) {
            var berths = StationBerths.get(server);
            berths.release(order.station, order.id);
            berths.release(order.shuttle.origin, order.id);
            moveShuttle(route, order.shuttle, OrbitalFreight.Stage.REFUND, server.overworld().getGameTime(), reason);
            return true;
        }
        if (order != null) {
            order.phase = Phase.REFUND;
            if (order.ship != null && order.assigned != null) {
                var level = order.assigned.level(server);
                if (level != null && level.hasChunkAt(order.assigned.pos())
                        && MetaMachine.getMachine(level, order.assigned.pos()) instanceof LaunchComplexMachine pad
                        && pad.craft() != null && order.ship.equals(pad.craft().getUUID())) {
                    pad.action("hold", route.owner);
                }
            }
        }
        state(route, reason);
        return true;
    }

    public ShipmentView shipment(UUID operation, UUID actor) {
        var shipment = shipments.get(operation);
        if (shipment == null || !shipment.owner.equals(actor)) return null;
        return new ShipmentView(shipment.status, shipment.amount, shipment.received, shipment.closed, shipment.vehicle, shipment.signedAmount);
    }

    private void receipt(UUID id, UUID actor, boolean signed) {
        if (id == null) return;
        cargoReceipts.put(id, new CargoReceipt(actor, signed));
        if (cargoReceipts.size() > 4096) cargoReceipts.remove(cargoReceipts.keySet().iterator().next());
        setDirty();
    }

    public boolean pickedUpShipment(UUID vehicle, UUID owner) {
        var receipt = cargoReceipts.get(vehicle);
        return receipt != null && receipt.owner.equals(owner) || signedShipment(vehicle, owner);
    }

    public boolean signedShipment(UUID vehicle, UUID owner) {
        if (vehicle == null || owner == null) return false;
        var saved = cargoReceipts.get(vehicle);
        if (saved != null) return saved.signed && saved.owner.equals(owner);
        return shipments.values().stream().anyMatch(receipt ->
                receipt.transport != Transport.FREIGHTER && receipt.received
                        && owner.equals(receipt.owner) && vehicle.equals(receipt.vehicle));
    }

    static boolean inWindow(int start, int end, long dayTime) {
        if (start < 0 || end < 0 || start == end) return true;
        int hour = (Math.floorMod(dayTime, 24000) + 6000) % 24000 / 1000;
        return start < end ? start <= hour && hour < end : start <= hour || hour < end;
    }

    static boolean scheduledLift(MinecraftServer server, Route route) {
        if (route.transport != Transport.ELEVATOR || route.carrier == null) return false;
        var carrier = ElevatorRoutes.freightSite(server, route.carrier.pos());
        return carrier != null && carrier.heavy() && carrier.owner().equals(route.owner);
    }

    static long agedPriority(int priority, long waited) {
        return priority + Math.max(0, waited) / 1200;
    }

    private long dispatchPriority(MinecraftServer server, Route route, long now) {
        if (!scheduledLift(server, route)) return route.priority;
        var request = shipments.get(requestedRoute.get(route.destination));
        long since = request == null ? route.shortageSince : request.requestedAt;
        return agedPriority(route.priority, since < 0 ? 0 : now - since);
    }

    private int capacity(MinecraftServer server, Route route, List<FreightAddress> carriers) {
        if (route.transport == Transport.FREIGHTER)
            return route.freighter == null ? 0 : InterplanetaryFreight.capacity(route.filter.fluid());
        if (route.transport == Transport.SHUTTLE) {
            var permit = shuttlePermits.get(route.destination);
            return permit == null ? 0 : OrbitalFreight.capacity(permit.heavy(), route.filter.fluid());
        }
        if (route.transport == Transport.ELEVATOR) {
            var lift = ElevatorRoutes.freightSite(server, route.carrier.pos());
            return lift == null ? 0 : liftCapacity(lift.heavy(), route.filter.fluid());
        }
        return carriers.stream().mapToInt(address -> {
            var world = address.level(server);
            var registered = world == null ? null : TelemetryAssets.get(server).registered(world, address.pos());
            // Resolve the real pad when loaded, and accept both saved Forge and NeoForge identifiers.
            var vehicle = world != null && world.hasChunkAt(address.pos())
                    && MetaMachine.getMachine(world, address.pos()) instanceof LaunchComplexMachine machine
                    && machine.freightCarrier() ? machine.vehicle()
                    : registered != null && (registered.type().getPath().equals("gt_heavy_launch_pad")
                            || registered.type().getPath().equals("heavy_launch_pad")) ? HvVehicle.H40 : HvVehicle.C20;
            return HvCargo.freightUnits(vehicle, route.filter.fluid());
        }).max().orElse(0);
    }

    private void closeShipment(Shipment shipment, String status) {
        shipment.status = status;
        shipment.closed = true;
        if (shipment.transport != Transport.ROCKET) settledCabinRequests.add(shipment.id);
        requestedRoute.remove(shipment.route, shipment.id);
        setDirty();
    }

    public boolean workflowCarrier(MinecraftServer server, UUID receiver, UUID actor,
                                   net.minecraft.resources.ResourceKey<Level> dimension,
                                   net.minecraft.core.BlockPos pos, boolean include) {
        var route = routes.get(receiver);
        if (route == null || !route.owner.equals(actor) || route.transport != Transport.ROCKET || pos == null
                || !Level.OVERWORLD.equals(dimension)) return false;
        var pad = new FreightAddress(dimension, pos);
        var pool = new ArrayList<>(route.carriers());
        if (include) {
            if (!readyPad(server, pad, actor)) return false;
            var destination = ports.get(receiver);
            boolean compatible = route.sources.stream().map(ports::get)
                    .anyMatch(source -> station(server, route, source, destination, pad) != null);
            if (!compatible) return false;
            if (pool.contains(pad)) return true;
            if (pool.size() >= MAX_CARRIERS) return false;
            pool.add(pad);
        } else {
            if (!pool.remove(pad)) return true;
            if (pool.isEmpty() && !orders.containsKey(receiver)) route.enabled = false;
        }
        route.replaceCarriers(pool);
        setDirty();
        return true;
    }

    public boolean workflowElevator(UUID receiver, UUID actor, ElevatorRoutes.FreightSite lift) {
        var route = routes.get(receiver);
        return route != null && route.transport == Transport.ELEVATOR && route.carrier != null && lift.owner().equals(actor)
                && route.carrier.pos().equals(lift.ground()) && workflowRoute(receiver, actor, true, null);
    }

    public boolean workflowElevator(UUID receiver, UUID actor, StationService destination) {
        var route = routes.get(receiver);
        return route != null && route.transport == Transport.ELEVATOR && route.carrier != null
                && destination != null && ElevatorRoutes.paired(server, destination, route.carrier.pos()) && workflowRoute(receiver, actor, true, null);
    }

    public Long workflowStock(MinecraftServer server, StationService station, UUID actor, String selector) {
        var filter = FreightFilter.parse(selector);
        if (filter == null || station == null || !station.canAccessCargo(actor)) return null;
        var networks = new ArrayList<FreightPort>();
        long result = 0;
        boolean known = false;
        for (var port : ports.values()) {
            if (!port.present || !port.authorizes(actor) || !port.address.dimension().equals(cn.minerealms.ImmersiveAstra.space.SpaceRuntime.host())
                    || !port.address.pos().closerThan(station.anchor(), 128)
                    || stationAt(server, port.address) != station) continue;
            if (!online(server, port) || !FreightIntegration.available(server, port)) return null;
            known = true;
            result += port.count(filter);
            if (networks.stream().noneMatch(other -> FreightIntegration.sameNetwork(server, other, port))) {
                result += FreightIntegration.stock(server, port, filter);
                networks.add(port);
            }
        }
        return known ? result : null;
    }

    private void state(Route route, String status) {
        var shipment = shipments.get(requestedRoute.get(route.destination));
        if (shipment != null && !shipment.status.equals(status)) {
            shipment.status = status;
            setDirty();
        }
        if (!route.status.equals(status)) {
            route.status = status;
            setDirty();
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 == 0) get(event.getServer()).update(event.getServer());
        ShuttleVisual.advance(event.getServer());
    }

    @SubscribeEvent
    public static void stopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        ShuttleVisual.clearFreighters(event.getServer());
    }

    private void update(MinecraftServer server) {
        var activeShuttles = new java.util.HashMap<UUID, Order>();
        for (var order : orders.values()) if (order.shuttle != null) activeShuttles.put(order.id, order);
        StationBerths.get(server).reconcileShuttles((station, id) -> {
            if (LiftPassengerShuttle.holdsBerth(server, station, id)) return true;
            var order = activeShuttles.get(id);
            if (order == null || order.shuttle.stage == OrbitalFreight.Stage.REFUND) return false;
            return station.equals(order.shuttle.origin) || station.equals(order.station)
                    && order.shuttle.stage.ordinal() <= OrbitalFreight.Stage.LEAVING.ordinal();
        });
        long now = server.overworld().getGameTime();
        routes.values().stream().sorted(Comparator.comparingLong((Route route) -> dispatchPriority(server, route, now))
                        .reversed().thenComparing(route -> route.destination))
                .forEach(route -> update(server, route));
    }

    private static boolean constructionAuthorized(MinecraftServer server, Route route, Shipment request) {
        return request == null || request.constructionNeed <= 0 || !request.closed
                && request.owner.equals(route.owner) && Objects.equals(request.filter, route.filter)
                && cn.minerealms.ImmersiveAstra.station.CabinSupply.authorizes(
                    server.getPlayerList().getPlayer(request.owner), request.id, route.destination, request.filter, request.amount);
    }

    private void update(MinecraftServer server, Route route) {
        var destination = ports.get(route.destination);
        var order = orders.get(route.destination);
        var request = shipments.get(requestedRoute.get(route.destination));
        long now = server.overworld().getGameTime();
        // A station can stop ticking when the last player leaves. Recheck at dispatch.
        if ((order == null || order.phase == Phase.RESERVED
                || order.shuttle != null && order.shuttle.stage == OrbitalFreight.Stage.LOADING)
                && !constructionAuthorized(server, route, request)
                && stopDispatch(server, route, request, "request_cancelled")) return;
        if (order != null && order.freighter != null) {
            if (request != null && order.phase == Phase.RESERVED
                    && (now >= request.expires || !Objects.equals(route.filter, request.filter))) {
                stopDispatch(server, route, request, now >= request.expires ? "request_expired" : "configuration_changed");
            }
            runFreighter(server, route, order, destination, now);
            return;
        }
        if (order != null && order.shuttle != null) {
            runShuttle(server, route, order, destination, now);
            return;
        }
        if (request != null && (order == null || order.phase == Phase.RESERVED)
                && (now >= request.expires || route.transport != request.transport
                || !Objects.equals(route.filter, request.filter) || route.carrier == null
                || destination == null || !destination.present)) {
            stopDispatch(server, route, request, now >= request.expires ? "request_expired" : "configuration_changed");
            return;
        }
        if ((destination == null || !destination.present) && order == null) {
            state(route, "destination_offline");
            return;
        }
        if (route.carrier == null && order == null) {
            if (route.enabled) { route.enabled = false; state(route, "paused"); setDirty(); }
            return;
        }
        if (order != null && order.phase == Phase.REFUND) {
            if (order.lane >= 0) {
                if (!ElevatorRoutes.releaseOrder(server, order.id)) return;
                order.lane = -1;
                setDirty();
            }
            refund(route, order);
            return;
        }
        if (!route.enabled && order == null && request == null) {
            if (route.transport != Transport.SHUTTLE && online(server, destination))
                FreightIntegration.unload(server, destination);
            return;
        }
        if (route.transport == Transport.SHUTTLE && route.sources.stream()
                .noneMatch(id -> activePermit(server, route, ports.get(id), destination) != null)) {
            if (request != null) stopDispatch(server, route, request, "shuttle_permission");
            else state(route, "shuttle_permission");
            return;
        }
        if (order == null && scheduledLift(server, route)
                && !inWindow(route.windowStart, route.windowEnd, server.overworld().getDayTime())) {
            state(route, "elevator_waiting_window");
            return;
        }
        var carrier = route.transport == Transport.SHUTTLE || route.transport == Transport.FREIGHTER
                ? null : order != null ? order.assigned : route.carrier;
        if (carrier != null) lease(server, route.destination, carrier, 3);
        int unloaded = 0;
        if (destination != null && destination.present) {
            lease(server, route.destination, destination.address, 2);
            if (route.transport != Transport.SHUTTLE && online(server, destination))
                unloaded = FreightIntegration.unload(server, destination);
        }
        if (order != null) {
            var source = ports.get(order.source);
            if (source != null && source.present) lease(server, route.destination, source.address, 2);
            if (route.transport == Transport.ELEVATOR) runElevator(server, route, order);
            else runRocket(server, route, order);
            return;
        }
        if (!online(server, destination) || route.filter == null) {
            state(route, "destination_offline");
            return;
        }
        if (route.automatic != null && (route.signedLimit > 0 && route.delivered >= route.signedLimit
                || now >= route.dispatchUntil || request != null)) return;
        if (unloaded > 0) return;
        if (route.transport != Transport.SHUTTLE && !FreightIntegration.available(server, destination)) {
            state(route, "me_offline");
            return;
        }
        var destLevel = destination.address.level(server);
        if (route.requireSignal && !FreightSignal.gate(destLevel, destination.address.pos(), route.owner)) {
            // The transmitter may use a dispatch bus at the remote endpoint. Warm
            // only the sources covered by this active route, never a relay found by name.
            for (var sourceId : route.sources) {
                var source = ports.get(sourceId);
                if (source == null || !source.present) continue;
                boolean permitted = route.transport == Transport.SHUTTLE ? activePermit(server, route, source, destination) != null
                        : source.authorizes(route.owner) && routePortsMatch(source, destination);
                if (permitted) lease(server, route.destination, source.address, 2);
            }
            state(route, "waiting_signal");
            return;
        }
        long count = (long) destination.count(route.filter)
                + (route.transport == Transport.SHUTTLE ? 0 : FreightIntegration.stock(server, destination, route.filter));
        if (request == null && (count >= route.target || !route.replenishing && count >= route.low)) {
            if (route.replenishing || route.shortageSince != -1) {
                route.replenishing = false;
                route.shortageSince = -1;
                setDirty();
            }
            state(route, "stocked");
            return;
        }
        if (request == null && (!route.replenishing || route.shortageSince < 0)) {
            route.replenishing = true;
            route.shortageSince = now;
            setDirty();
        }
        boolean carrierOffline = false, carrierBusy = false;
        boolean destinationFull = false;
        boolean networkOffline = false;
        for (UUID id : route.sources) {
            var source = ports.get(id);
            var permit = route.transport == Transport.SHUTTLE ? activePermit(server, route, source, destination) : null;
            if (source == null || !source.present || (route.transport == Transport.SHUTTLE ? permit == null
                    : !source.authorizes(route.owner) || !routePortsMatch(source, destination))) continue;
            lease(server, route.destination, source.address, 2);
            if (!online(server, source)) continue;
            if (permit == null && !FreightIntegration.available(server, source)) {
                networkOffline = true;
                continue;
            }
            if (permit == null && FreightIntegration.sameNetwork(server, source, destination)) continue;
            var candidates = new ArrayList<FreightAddress>();
            StationService station = null;
            OrbitalFreight.Endpoint shuttleTarget = null;
            ElevatorRoutes.FreightSite lift = null;
            boolean freighter = route.transport == Transport.FREIGHTER;
            long travel = 0;
            if (freighter) {
                if (!freighterAuthorized(server, route, source, destination)) { carrierOffline = true; continue; }
                travel = route.freighter.travelTicks(server);
                if (travel == 0) { carrierOffline = true; continue; }
                if (byShip.containsKey(route.freighter.ship())) { carrierBusy = true; continue; }
                candidates.add(route.carrier);
            }
            for (var pad : freighter ? List.<FreightAddress>of() : route.carriers()) {
                if (route.transport == Transport.ELEVATOR) {
                    lift = elevatorSite(server, route.owner, source, destination, pad);
                    if (lift == null) carrierOffline = true;
                    else candidates.add(pad);
                    continue;
                }
                if (permit != null) {
                    shuttleTarget = OrbitalFreight.at(server, destination.address);
                    if (shuttleTarget == null) carrierOffline = true;
                    else candidates.add(pad);
                    continue;
                }
                var target = station(server, route, source, destination, pad);
                if (target == null) { carrierOffline = true; continue; }
                if (route.transport == Transport.ROCKET) {
                    lease(server, route.destination, pad, 3);
                    if (!readyPad(server, pad, route.owner)) { carrierOffline = true; continue; }
                    if (orders.values().stream().anyMatch(active -> pad.equals(active.assigned))) {
                        carrierBusy = true;
                        continue;
                    }
                }
                station = target;
                candidates.add(pad);
            }
            if (!freighter && station == null && lift == null && shuttleTarget == null) continue;
            int wanted = request == null
                    ? (int) Math.min(capacity(server, route, candidates), Math.min(route.maxBatch, route.target - count)) : request.amount;
            if (route.automatic != null && route.signedLimit > 0)
                wanted = (int)Math.min(wanted, route.signedLimit - route.delivered);
            if (permit == null) FreightIntegration.supply(server, source, route.filter, wanted);
            long countAvailable = FreightIntegration.dispatchable(server, source, route.filter, permit == null);
            int limit = (int) Math.min(wanted, countAvailable);
            List<ItemStack> cargo = List.of();
            FluidStack liquid = FluidStack.EMPTY;
            if (route.filter.fluid()) {
                if (route.filter.matches(source.tank.getFluid())) {
                    var sample = source.tank.drain(limit, FluidAction.SIMULATE);
                    int accepted = destination.tank.fill(sample, FluidAction.SIMULATE);
                    destinationFull |= !sample.isEmpty() && (request == null
                            ? accepted < Math.min(route.minimum, sample.getAmount()) : limit == wanted && accepted < wanted);
                    if (accepted > 0) liquid = sample.copyWithAmount(accepted);
                }
            } else {
                var selected = source.select(route.filter, limit);
                cargo = destination.fit(selected);
                int availableItems = selected.stream().mapToInt(ItemStack::getCount).sum();
                int acceptableItems = cargo.stream().mapToInt(ItemStack::getCount).sum();
                destinationFull |= request == null ? acceptableItems < Math.min(route.minimum, availableItems)
                        : availableItems == wanted && acceptableItems < wanted;
            }
            int amount = liquid.isEmpty() ? cargo.stream().mapToInt(ItemStack::getCount).sum() : liquid.getAmount();
            if (request != null ? amount != request.amount : amount == 0 || amount < Math.min(route.minimum, wanted)
                    && (route.automatic != null && route.signedLimit > 0 || now - route.shortageSince < route.waitSeconds * 20L)) continue;
            FreightAddress selectedPad = candidates.get(0);
            FlightRocket assignedShip = null;
            if (route.transport == Transport.ROCKET) {
                for (var address : candidates) {
                    var machine = (LaunchComplexMachine) MetaMachine.getMachine(address.level(server), address.pos());
                    if (machine.busy() || amount > HvCargo.freightUnits(machine.vehicle(), route.filter.fluid())) continue;
                    var ship = machine.craft();
                    if (ship == null) ship = machine.assembleFreight(route.owner, station.id);
                    if (ship == null || !route.owner.equals(ship.owner())
                            || !ship.isFreight()
                            || ship.computer().phase() != HvFlightComputer.Phase.PAD || byShip.containsKey(ship.getUUID())) continue;
                    if (!station.id.equals(ship.stationId())) continue;
                    assignedShip = ship;
                    selectedPad = address;
                    break;
                }
                if (assignedShip == null) { carrierBusy = true; continue; }
            }
            UUID orderId = request == null ? UUID.randomUUID() : request.id;
            if (permit != null) {
                var origin = OrbitalFreight.at(server, source.address);
                var sky = source.address.level(server);
                if (!prepareShuttle(server, sky, route, origin, shuttleTarget, permit, orderId)) {
                    return;
                }
            }
            if (!freighter) {
                if (liquid.isEmpty()) source.take(cargo);
                else source.tank.drain(liquid, FluidAction.EXECUTE);
            }
            var shipment = new Order(orderId, route.destination, source.id,
                    freighter ? route.freighter.home() : shuttleTarget != null ? shuttleTarget.id() : lift != null ? lift.id() : station.id,
                    !source.address.dimension().equals(Level.OVERWORLD), cargo, liquid);
            shipment.assigned = selectedPad;
            if (freighter) {
                shipment.freighter = new InterplanetaryFreight.Flight(travel, amount, now + InterplanetaryFreight.LOADING_TICKS);
                shipment.ship = route.freighter.ship();
                byShip.put(shipment.ship, route.destination);
                if (request != null) request.vehicle = shipment.ship;
            }
            if (permit != null) {
                shipment.shuttle = new OrbitalFreight.Flight(permit.origin(), permit.token(), permit.heavy(), amount, now);
                shipment.phase = Phase.FLYING;
                if (request != null) request.vehicle = orderId;
            }
            if (assignedShip != null) {
                shipment.ship = assignedShip.getUUID();
                byShip.put(shipment.ship, route.destination);
                if (request != null) request.vehicle = shipment.ship;
            }
            orders.put(route.destination, shipment);
            route.lastOrder = shipment.id;
            route.shortageSince = -1;
            state(route, freighter ? "freighter_loading" : permit == null ? "reserved" : "shuttle_loading");
            setDirty();
            return;
        }
        state(route, destinationFull ? "destination_full" : networkOffline ? "me_offline" : carrierBusy ? "carrier_busy" : carrierOffline ? "carrier_offline" : "waiting_supply");
    }

    private boolean dockFreighter(MinecraftServer server, Route route, Order order, FreightPort source,
                                    FreightPort target, boolean sourceIsHome, long now) {
        var flight = order.freighter;
        boolean terminalIsSource;
        int movement = 0;
        long legStart = now;
        switch (flight.stage) {
            case LOADING -> terminalIsSource = sourceIsHome;
            case LOADING_REMOTE -> terminalIsSource = true;
            case UNLOADING -> terminalIsSource = false;
            case REFUND -> terminalIsSource = sourceIsHome || flight.carried;
            default -> {
                boolean fromSource = switch (flight.stage) {
                    case OUTBOUND, RECOVERING -> true;
                    case POSITIONING -> false;
                    default -> !sourceIsHome && !flight.carried;
                };
                long departure = flight.due - flight.travel;
                if (now < departure + ShuttleVisual.PORT_TICKS) {
                    terminalIsSource = fromSource;
                    movement = 1;
                    legStart = departure;
                } else if (now >= flight.due - ShuttleVisual.PORT_TICKS) {
                    terminalIsSource = !fromSource;
                    movement = -1;
                    legStart = flight.due - ShuttleVisual.PORT_TICKS;
                } else return false;
            }
        }
        var terminal = terminalIsSource ? source : target;
        boolean home = terminalIsSource == sourceIsHome;
        if (terminal == null || !terminal.present) return false;
        lease(server, route.destination, terminal.address, 2);
        return ShuttleVisual.placeFreighter(server, order.ship, home ? route.carrier : null, terminal.address, now, legStart, movement);
    }

    private static boolean freighterStock(MinecraftServer server, FreightPort source, FreightFilter filter, Order order) {
        if (order.freighter.withdrawn) return true;
        if (source == null || filter == null) return false;
        if (FreightIntegration.dispatchable(server, source, filter, source.keep > 0) < order.amount()) return false;
        return order.fluid.isEmpty()
                ? order.cargo.stream().allMatch(stack -> filter.matches(stack)
                        && (source.filter == null || source.filter.matches(stack))) && source.containsShipment(order.cargo)
                : filter.matches(order.fluid) && (source.filter == null || source.filter.matches(order.fluid))
                && source.tank.drain(order.fluid, FluidAction.SIMULATE).getAmount() == order.fluid.getAmount();
    }

    private void withdrawFreighter(FreightPort source, Order order) {
        if (order.freighter.withdrawn) return;
        if (order.fluid.isEmpty()) source.take(order.cargo);
        else source.tank.drain(order.fluid, FluidAction.EXECUTE);
        order.freighter.withdrawn = true;
        setDirty();
    }

    private void runFreighter(MinecraftServer server, Route route, Order order, FreightPort target, long now) {
        var flight = order.freighter;
        var plan = route.freighter;
        var source = refundTarget(order);
        if (plan == null) {
            refund(route, order);
            return;
        }
        var vessel = cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.find(server.overworld(), plan.ship());
        boolean sourceIsHome = vessel != null && plan.startsAtHome(vessel.body());
        if (order.phase == Phase.REFUND) {
            moveFreighter(route, order, InterplanetaryFreight.Stage.REFUND, now, "waiting_refund");
            order.phase = Phase.FLYING;
        }
        boolean authorized = freighterAuthorized(server, route, source, target);
        boolean atBerth = (authorized || flight.stage == InterplanetaryFreight.Stage.REFUND
                || flight.stage == InterplanetaryFreight.Stage.RETURNING || flight.stage == InterplanetaryFreight.Stage.RECOVERING)
                && dockFreighter(server, route, order, source, target, sourceIsHome, now);
        if (authorized && target.present) {
            lease(server, route.destination, target.address, 2);
            if (online(server, target)) FreightIntegration.unload(server, target);
        }
        switch (flight.stage) {
            case LOADING -> {
                if (!authorized || !dispatchEnabled(route, order) || now >= flight.due + InterplanetaryFreight.UNLOAD_WAIT) {
                    moveFreighter(route, order, InterplanetaryFreight.Stage.REFUND, now, "freighter_returning");
                    return;
                }
                if (now < flight.due) return;
                if (!atBerth) {
                    state(route, "freighter_berth_blocked");
                    return;
                }
                if (sourceIsHome) {
                    lease(server, route.destination, source.address, 2);
                    if (!online(server, source)) return;
                    if (!freighterStock(server, source, route.filter, order)) {
                        state(route, "waiting_supply");
                        return;
                    }
                }
                if (!InterplanetaryFreight.payDeparture(server, plan, flight.travel)) {
                    state(route, "freighter_power");
                    return;
                }
                if (sourceIsHome) withdrawFreighter(source, order);
                order.phase = Phase.FLYING;
                moveFreighter(route, order, sourceIsHome ? InterplanetaryFreight.Stage.OUTBOUND
                        : InterplanetaryFreight.Stage.POSITIONING, now + flight.travel, "freighter_cruise");
            }
            case POSITIONING -> {
                if (now >= flight.due) moveFreighter(route, order, InterplanetaryFreight.Stage.LOADING_REMOTE,
                        now + InterplanetaryFreight.LOADING_TICKS, "freighter_loading");
            }
            case LOADING_REMOTE -> {
                if (now < flight.due) return;
                // Positioning has already started, but the remote bus still owns the cargo.
                if (!constructionAuthorized(server, route, shipments.get(order.id))) {
                    moveFreighter(route, order, InterplanetaryFreight.Stage.RETURNING,
                            now + flight.travel, "freighter_returning");
                    return;
                }
                if (source != null && source.present) lease(server, route.destination, source.address, 2);
                if (authorized && atBerth && online(server, source) && freighterStock(server, source, route.filter, order)) {
                    withdrawFreighter(source, order);
                    flight.carried = true;
                    moveFreighter(route, order, InterplanetaryFreight.Stage.OUTBOUND, now + flight.travel, "freighter_cruise");
                } else if (!authorized || now >= flight.due + InterplanetaryFreight.UNLOAD_WAIT) {
                    moveFreighter(route, order, InterplanetaryFreight.Stage.RETURNING, now + flight.travel, "freighter_returning");
                }
            }
            case OUTBOUND -> {
                if (now < flight.due) return;
                if (authorized) moveFreighter(route, order, InterplanetaryFreight.Stage.UNLOADING,
                        now + InterplanetaryFreight.UNLOAD_WAIT, "freighter_unloading");
                else moveFreighter(route, order, InterplanetaryFreight.Stage.RETURNING, now + flight.travel, "freighter_returning");
            }
            case UNLOADING -> {
                if (!authorized || now >= flight.due) {
                    moveFreighter(route, order, InterplanetaryFreight.Stage.RETURNING, now + flight.travel, "freighter_returning");
                    return;
                }
                if (!atBerth) {
                    state(route, "freighter_berth_blocked");
                    return;
                }
                if (!online(server, target) || !FreightIntegration.available(server, target)) return;
                int signed = unloadPartial(order, target, route.freighter);
                if (signed > 0) {
                    flight.signed += signed;
                    route.delivered += signed;
                    var receipt = shipments.get(order.id);
                    if (receipt != null) {
                        receipt.signedAmount = flight.signed;
                        receipt.received = flight.signed == flight.loaded;
                    }
                    setDirty();
                }
                if (order.amount() != 0) return;
                if (flight.signed > 0 && flight.signed == flight.loaded) route.lastLanded = order.id;
                route.trips++;
                if (sourceIsHome) {
                    order.phase = Phase.DELIVERED;
                    moveFreighter(route, order, InterplanetaryFreight.Stage.RETURNING, now + flight.travel, "freighter_returning");
                } else close(route, order, "delivered");
            }
            case RETURNING -> {
                if (now < flight.due) return;
                if (order.amount() != 0) {
                    moveFreighter(route, order, InterplanetaryFreight.Stage.REFUND, now, "waiting_refund");
                } else if (atBerth) close(route, order, "delivered");
                else state(route, "freighter_berth_blocked");
            }
            case REFUND -> {
                if (!flight.withdrawn) {
                    close(route, order, "returned_to_source");
                    return;
                }
                if (source != null && source.present) lease(server, route.destination, source.address, 2);
                if (!online(server, source)) { state(route, "waiting_refund"); return; }
                if (!atBerth) { state(route, "freighter_berth_blocked"); return; }
                if (unloadPartial(order, source) > 0) setDirty();
                if (order.amount() > 0) { state(route, "waiting_refund"); return; }
                if (!sourceIsHome && flight.carried) {
                    moveFreighter(route, order, InterplanetaryFreight.Stage.RECOVERING,
                            now + flight.travel, "freighter_returning");
                } else close(route, order, flight.signed == 0 ? "returned_to_source" : "freighter_partial_return");
            }
            case RECOVERING -> {
                if (now < flight.due) return;
                if (atBerth) close(route, order, flight.signed == 0 ? "returned_to_source" : "freighter_partial_return");
                else state(route, "freighter_berth_blocked");
            }
        }
    }

    private void moveFreighter(Route route, Order order, InterplanetaryFreight.Stage stage, long due, String status) {
        order.freighter.stage = stage;
        order.freighter.due = due;
        if (stage != InterplanetaryFreight.Stage.LOADING && order.phase == Phase.RESERVED) order.phase = Phase.FLYING;
        state(route, status);
        setDirty();
    }

    private boolean prepareShuttle(MinecraftServer server, ServerLevel sky, Route route, OrbitalFreight.Endpoint origin,
                                   OrbitalFreight.Endpoint target, OrbitalFreight.Permit permit, UUID order) {
        if (sky == null || origin == null || target == null) {
            state(route, "shuttle_permission");
            return false;
        }
        leaseShuttle(server, sky, route.destination, origin, permit.heavy());
        leaseShuttle(server, sky, route.destination, target, permit.heavy());
        if (!OrbitalFreight.powered(sky, origin) || !OrbitalFreight.powered(sky, target)) {
            state(route, "shuttle_power");
            return false;
        }
        if (!OrbitalFreight.berthReady(sky, origin, permit.heavy()) || !OrbitalFreight.berthReady(sky, target, permit.heavy())) {
            state(route, "shuttle_berth");
            return false;
        }
        var berths = StationBerths.get(server);
        var port = OrbitalFreight.port(permit.heavy());
        UUID first = origin.id().compareTo(target.id()) < 0 ? origin.id() : target.id();
        UUID second = first.equals(origin.id()) ? target.id() : origin.id();
        if (!berths.reserveShuttle(first, order, port)) {
            state(route, "carrier_busy");
            return false;
        }
        if (!berths.reserveShuttle(second, order, port)) {
            berths.release(first, order);
            state(route, "carrier_busy");
            return false;
        }
        if (!OrbitalFreight.payDeparture(server, sky, origin, permit.heavy())) {
            berths.release(origin.id(), order);
            berths.release(target.id(), order);
            state(route, "shuttle_power");
            return false;
        }
        berths.moor(origin.id(), order);
        return true;
    }

    private static void leaseShuttle(MinecraftServer server, ServerLevel sky, UUID route, OrbitalFreight.Endpoint station, boolean heavy) {
        if (sky == null || station == null) return;
        lease(server, route, new FreightAddress(sky, station.service()), 2);
        lease(server, route, new FreightAddress(sky, BlockPos.containing(OrbitalFreight.dock(station, heavy))), 2);
    }

    private void runShuttle(MinecraftServer server, Route route, Order order, FreightPort destination, long now) {
        var shuttle = order.shuttle;
        var berths = StationBerths.get(server);
        var port = OrbitalFreight.port(shuttle.heavy);
        var source = refundTarget(order);
        var sky = source == null ? null : source.address.level(server);
        var origin = OrbitalFreight.byId(server, shuttle.origin);
        var target = OrbitalFreight.byId(server, order.station);
        var permit = activePermit(server, route, source, destination);
        boolean authorized = permit != null && permit.token().equals(shuttle.permit);
        long elapsed = Math.max(0, now - shuttle.since);
        if (shuttle.stage != OrbitalFreight.Stage.REFUND) {
            berths.reserveShuttle(shuttle.origin, order.id, port);
        }
        if (shuttle.stage.ordinal() <= OrbitalFreight.Stage.LEAVING.ordinal()) {
            berths.reserveShuttle(order.station, order.id, port);
        }
        switch (shuttle.stage) {
            case LOADING -> {
                var request = shipments.get(requestedRoute.get(route.destination));
                if (request != null && now >= request.expires) {
                    stopDispatch(server, route, request, "request_expired");
                    break;
                }
                if (!authorized || elapsed >= OrbitalFreight.UNLOAD_WAIT) {
                    berths.release(order.station, order.id);
                    berths.release(shuttle.origin, order.id);
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.REFUND, now,
                            authorized ? "shuttle_returned" : "shuttle_permission");
                    break;
                }
                leaseShuttle(server, sky, route.destination, target, shuttle.heavy);
                if (berths.port(shuttle.origin, order.id) == port) {
                    berths.moor(shuttle.origin, order.id);
                    visualShuttle(server, sky, route, order, origin, 0, false);
                }
                if (elapsed < OrbitalFreight.LOADING) break;
                if (berths.port(shuttle.origin, order.id) != port || berths.port(order.station, order.id) != port) {
                    state(route, "carrier_busy");
                    break;
                }
                if (!OrbitalFreight.powered(sky, origin) || !OrbitalFreight.powered(sky, target)) {
                    state(route, "shuttle_power");
                    break;
                }
                if (!OrbitalFreight.berthReady(sky, origin, shuttle.heavy) || !OrbitalFreight.berthReady(sky, target, shuttle.heavy)) {
                    state(route, "shuttle_berth");
                    break;
                }
                berths.undock(shuttle.origin, order.id);
                moveShuttle(route, shuttle, OrbitalFreight.Stage.OUTBOUND, now, "shuttle_departing");
            }
            case OUTBOUND -> {
                visualShuttle(server, sky, route, order, origin, (double) elapsed / OrbitalFreight.DEPARTURE, true);
                if (elapsed >= OrbitalFreight.DEPARTURE) {
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.CRUISE, now, "shuttle_cruise");
                }
            }
            case CRUISE -> {
                if (!authorized) {
                    berths.release(order.station, order.id);
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.RETURN_CRUISE, now, "shuttle_permission");
                } else if (elapsed >= OrbitalFreight.CRUISE) {
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.APPROACH, now, "shuttle_approach");
                }
            }
            case APPROACH -> {
                if (!authorized) {
                    berths.release(order.station, order.id);
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.RETURN_CRUISE, now, "shuttle_permission");
                    break;
                }
                visualShuttle(server, sky, route, order, target, 1 - (double) elapsed / OrbitalFreight.APPROACH, true);
                if (elapsed >= OrbitalFreight.APPROACH) {
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.UNLOADING, now, "shuttle_unloading");
                }
            }
            case UNLOADING -> {
                leaseShuttle(server, sky, route.destination, target, shuttle.heavy);
                if (destination != null && destination.present) lease(server, route.destination, destination.address, 2);
                if (!authorized || elapsed >= OrbitalFreight.UNLOAD_WAIT) {
                    berths.undock(order.station, order.id);
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.LEAVING, now,
                            authorized ? "shuttle_returning" : "shuttle_permission");
                    break;
                }
                if (berths.port(order.station, order.id) != port || !OrbitalFreight.powered(sky, target)
                        || !OrbitalFreight.berthReady(sky, target, shuttle.heavy) || !online(server, destination)) {
                    state(route, "shuttle_approach_hold");
                    break;
                }
                berths.moor(order.station, order.id);
                visualShuttle(server, sky, route, order, target, 0, false);
                int signed = unloadPartial(order, destination);
                if (signed > 0) {
                    shuttle.signed += signed;
                    route.delivered += signed;
                    var receipt = shipments.get(order.id);
                    if (receipt != null) {
                        receipt.signedAmount = shuttle.signed;
                        receipt.received = shuttle.signed == shuttle.initialLoad;
                    }
                    setDirty();
                }
                if (order.amount() == 0) {
                    route.trips++;
                    berths.undock(order.station, order.id);
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.LEAVING, now, "received");
                } else state(route, shuttle.signed == 0 ? "destination_full" : "shuttle_partial");
            }
            case LEAVING -> {
                visualShuttle(server, sky, route, order, target, (double) elapsed / OrbitalFreight.DEPARTURE, true);
                if (elapsed >= OrbitalFreight.DEPARTURE) {
                    berths.release(order.station, order.id);
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.RETURN_CRUISE, now, "shuttle_returning");
                }
            }
            case RETURN_CRUISE -> {
                if (elapsed >= OrbitalFreight.CRUISE) {
                    moveShuttle(route, shuttle, OrbitalFreight.Stage.RETURN_APPROACH, now, "shuttle_recovering");
                }
            }
            case RETURN_APPROACH -> {
                visualShuttle(server, sky, route, order, origin, 1 - (double) elapsed / OrbitalFreight.APPROACH, true);
                if (elapsed < OrbitalFreight.APPROACH) break;
                boolean clear = berths.port(shuttle.origin, order.id) == port && OrbitalFreight.powered(sky, origin)
                        && OrbitalFreight.berthReady(sky, origin, shuttle.heavy);
                if (!clear && elapsed < OrbitalFreight.APPROACH + OrbitalFreight.UNLOAD_WAIT) {
                    state(route, "shuttle_return_hold");
                    break;
                }
                berths.release(shuttle.origin, order.id);
                if (order.amount() == 0) close(route, order, clear ? "delivered" : "shuttle_recovered_escrow");
                else moveShuttle(route, shuttle, OrbitalFreight.Stage.REFUND, now, "shuttle_returned");
            }
            case REFUND -> {
                if (source == null || !source.present || !order.fits(source)) {
                    state(route, "waiting_refund");
                    break;
                }
                order.deposit(source);
                close(route, order, shuttle.signed == 0 ? "returned_to_source" : "shuttle_partial_return");
            }
        }
    }

    private void moveShuttle(Route route, OrbitalFreight.Flight shuttle, OrbitalFreight.Stage stage, long now, String status) {
        shuttle.stage = stage;
        shuttle.since = now;
        state(route, status);
        setDirty();
    }

    private int unloadPartial(Order order, FreightPort target) {
        return unloadPartial(order, target, null);
    }

    private int unloadPartial(Order order, FreightPort target, InterplanetaryFreight.RoutePlan plan) {
        if (!order.fluid.isEmpty()) {
            int moved = target.tank.fill(order.fluid, FluidAction.EXECUTE);
            if (plan != null && moved > 0) colonies.accepted(plan, target, ItemStack.EMPTY, moved);
            order.fluid.shrink(moved);
            return moved;
        }
        int moved = 0;
        var leftovers = new ArrayList<ItemStack>();
        for (var stack : order.cargo) {
            var remaining = FreightPort.insert(target.stock, stack.copy(), false);
            int received = stack.getCount() - remaining.getCount();
            if (plan != null && received > 0) colonies.accepted(plan, target, stack, received);
            moved += received;
            if (!remaining.isEmpty()) leftovers.add(remaining);
        }
        order.cargo = leftovers;
        return moved;
    }

    private static void visualShuttle(MinecraftServer server, ServerLevel sky, Route route, Order order,
                                      OrbitalFreight.Endpoint station, double progress, boolean thrust) {
        if (sky == null || station == null) return;
        var shuttle = order.shuttle;
        leaseShuttle(server, sky, route.destination, station, shuttle.heavy);
        ShuttleVisual.show(sky, order.id, OrbitalFreight.dock(station, shuttle.heavy), shuttle.heavy,
                OrbitalFreight.vertical(station, shuttle.heavy), shuttle.stage, progress, thrust);
    }

    private static boolean readyPad(MinecraftServer server, FreightAddress address, UUID owner) {
        var level = address == null ? null : address.level(server);
        return level != null && level.hasChunkAt(address.pos())
                && MetaMachine.getMachine(level, address.pos()) instanceof LaunchComplexMachine pad
                && pad.freightCarrier() && pad.isFormed()
                && TelemetryAssets.controls(level, address.pos(), owner);
    }

    Integer signalIfOnline(MinecraftServer server, FreightPort port, FreightSignal.Metric metric) {
        if (!online(server, port)) return null;
        var route = routes.get(port.id);
        if (metric == FreightSignal.Metric.STOCK || metric == FreightSignal.Metric.NEED) {
            var filter = route == null ? port.filter : route.filter;
            if (filter == null || metric == FreightSignal.Metric.NEED && route == null
                    || !FreightIntegration.available(server, port)) return null;
        }
        if (metric == FreightSignal.Metric.FUEL) {
            if (route == null || route.transport != Transport.ROCKET || route.carrier == null) return null;
            var carrierLevel = route.carrier.level(server);
            if (carrierLevel == null || !carrierLevel.hasChunkAt(route.carrier.pos())) return null;
        }
        return signal(server, port, metric);
    }

    int signal(MinecraftServer server, FreightPort port, FreightSignal.Metric metric) {
        var route = routes.get(port.id);
        var order = orders.get(port.id);
        var filter = route == null ? port.filter : route.filter;
        long count = filter == null ? 0 : (long) port.count(filter) + FreightIntegration.stock(server, port, filter);
        int moving = order == null || order.phase == Phase.DELIVERED ? 0 : order.amount();
        return switch (metric) {
            case STOCK -> (int) Math.min(Integer.MAX_VALUE, count);
            case NEED -> route == null ? 0 : (int) Math.max(0, route.target - count - moving);
            case IN_TRANSIT -> moving;
            case READY -> online(server, port) && FreightIntegration.available(server, port) ? 1 : 0;
            case DRIVE -> route==null || route.freighter==null ? 0 : OrbitalVessels.drive(server.overworld(),route.freighter.ship());
            case DRIVE_CHARGE -> route==null || route.freighter==null ? 0 : OrbitalVessels.bank(server.overworld(),route.freighter.ship());
            case FUEL -> {
                var carrier = order != null ? order.assigned : route == null ? null : route.carrier;
                var level = carrier == null ? null : carrier.level(server);
                if (level == null || !level.hasChunkAt(carrier.pos())
                        || !(MetaMachine.getMachine(level, carrier.pos()) instanceof LaunchComplexMachine machine)) yield 0;
                yield machine.freightFuel();
            }
        };
    }

    // A redirect can outlive a removed bus or come from an older save. Check
    // custody again on every attempt, including the two partial-return paths.
    private FreightPort refundTarget(Order order) {
        var original = ports.get(order.source);
        if (order.refundPort == null) return original;
        var target = ports.get(order.refundPort);
        return original != null && target != null && target.sending && !target.sealed
                && target.industrial.isEmpty() && original.owner.equals(target.owner)
                && original.address.dimension().equals(target.address.dimension())
                && original.address.pos().distSqr(target.address.pos()) <= 256
                && refundable(order, original.owner) ? target : null;
    }

    private boolean refundable(Order order, UUID actor) {
        var source=ports.get(order.source);
        if(source==null || !source.owner.equals(actor) || !source.sending || source.sealed
                || !source.industrial.isEmpty() || order.amount()<=0) return false;
        if(order.freighter!=null)return order.freighter.withdrawn
                && order.freighter.stage==InterplanetaryFreight.Stage.REFUND;
        if(order.shuttle!=null)return order.shuttle.stage==OrbitalFreight.Stage.REFUND;
        return order.phase==Phase.REFUND && order.lane<0;
    }

    java.util.Map<UUID,String> refunds(UUID actor){
        var pending=new java.util.LinkedHashMap<UUID,String>();
        for(var order:orders.values())if(refundable(order,actor)){
            var original=ports.get(order.source);
            var current=ports.get(order.returnAddress());
            var route=routes.get(order.route);
            pending.put(order.id,original.address.dimension().location()+" "+original.address.pos().toShortString()
                    +" → "+(current==null?"?":current.address.pos().toShortString())+"  "+order.amount()
                    +(order.fluid.isEmpty()?" × "+order.cargo.get(0).getHoverName().getString():" mB")
                    +"  "+(route==null?"":route.status));
        }
        return pending;
    }

    // Only change the next refund attempt. Cargo stays in escrow until normal berth and capacity checks pass.
    boolean redirectRefund(net.minecraft.server.level.ServerPlayer player, UUID id){
        var level=player.serverLevel();
        var bus=port(new FreightAddress(level,player.blockPosition().below()));
        if(bus==null || !bus.sending || bus.sealed || !bus.industrial.isEmpty()
                || !bus.owner.equals(player.getUUID()) || !online(level.getServer(),bus))return false;
        for(var order:orders.values())if(order.id.equals(id) && refundable(order,player.getUUID())){
            var original=ports.get(order.source);
            if(!original.address.dimension().equals(bus.address.dimension())
                    || original.address.pos().distSqr(bus.address.pos())>256 || bus.id.equals(order.returnAddress())
                    || !order.fits(bus))return false;
            order.refundPort=bus.id;
            setDirty();
            return true;
        }
        return false;
    }

    public net.minecraft.core.BlockPos constructionBus(net.minecraft.server.level.ServerPlayer player){
        var at=player.blockPosition().below();
        return constructionPort(player,at)==null?null:at;
    }

    private FreightPort constructionPort(net.minecraft.server.level.ServerPlayer player, net.minecraft.core.BlockPos at){
        var bus=port(new FreightAddress(player.serverLevel(),at));
        return bus!=null && !bus.sending && !bus.sealed && bus.industrial.isEmpty()
                && bus.owner.equals(player.getUUID()) && online(player.serverLevel().getServer(),bus)?bus:null;
    }

    /** The original request still reserves the deficit even after the job changes builder or bus. */
    public boolean constructionPending(UUID operation) {
        var receipt = shipments.get(operation);
        return receipt != null && receipt.constructionNeed > 0 && !receipt.closed;
    }

    /** A receipt alone is insufficient if a named stack arrived or the load was diverted. */
    public boolean constructionApplied(UUID operation,UUID actor,Map<net.minecraft.world.item.Item,Integer> remaining) {
        var receipt=shipments.get(operation);
        if(receipt==null || receipt.constructionNeed<=0 || !receipt.owner.equals(actor)
                || !receipt.closed || !receipt.received || receipt.signedAmount<=0)return false;
        for(var entry:remaining.entrySet())
            if(receipt.filter.matches(new ItemStack(entry.getKey())))
                return receipt.constructionNeed-entry.getValue()>=receipt.signedAmount;
        return false;
    }

    public UUID constructionPortId(net.minecraft.server.level.ServerPlayer player, BlockPos at) {
        var bus=constructionPort(player,at);
        return bus==null?null:bus.id;
    }

    /** Builders explicitly opt in to the receiver's own exact, manually dispatched route. */
    public UUID orderConstruction(net.minecraft.server.level.ServerPlayer player,BlockPos at,UUID expected,
                                  Map<net.minecraft.world.item.Item,Integer> missing) {
        var bus=constructionPort(player,at);
        if(bus==null || !bus.id.equals(expected))return null;
        var route=routes.get(bus.id);
        if(route==null || route.enabled || route.automatic!=null || route.filter==null
                || route.filter.tag() || route.filter.fluid() || route.carrier==null
                || !route.owner.equals(player.getUUID()) || requestedRoute.containsKey(bus.id)
                || orders.containsKey(bus.id))return null;
        for(var entry:missing.entrySet()){
            if(entry.getValue()<=0 || !route.filter.matches(new ItemStack(entry.getKey())))continue;
            var server=player.serverLevel().getServer();
            int amount=Math.min(entry.getValue(),Math.min(route.maxBatch,capacity(server,route,route.carriers())));
            var id=UUID.randomUUID();
            if(amount<=0 || !requestShipment(server,bus.id,player.getUUID(),id,amount,24000))return null;
            shipments.get(id).constructionNeed=entry.getValue();
            setDirty();
            return id;
        }
        return null;
    }

    public int supplyConstruction(net.minecraft.server.level.ServerPlayer player, net.minecraft.core.BlockPos at,
                                  net.minecraft.world.item.Item item,int count){
        var bus=constructionPort(player,at);
        if(bus==null||count<=0)return 0;
        int left=count;
        var sample=new ItemStack(item);
        for(int i=0;i<bus.stock.getSlots() && left>0;i++){
            if(ItemStack.isSameItemSameComponents(sample,bus.stock.getStackInSlot(i)))
                left-=bus.stock.extractItem(i,left,false).getCount();
        }
        if(left!=count)setDirty();
        return count-left;
    }

    static boolean sameCargo(ItemStack a,ItemStack b){return ItemStack.isSameItemSameComponents(a,b);}

    static boolean online(MinecraftServer server, FreightPort port) {
        if (port == null || !port.present) return false;
        var level = port.address.level(server);
        if (level == null || !level.hasChunkAt(port.address.pos())) return false;
        if (port.industrial.isEmpty()) return level.getBlockEntity(port.address.pos()) instanceof FreightPortBlockEntity tile
                && tile.matches(port);
        return MetaMachine.getMachine(level, port.address.pos()) instanceof StationCustodyHatch hatch
                && port.industrial.equals(hatch.materialPort()) && hatch.eligible(port.owner);
    }

    static void lease(MinecraftServer server, UUID route, FreightAddress address, int radius) {
        var level = address.level(server);
        if (level == null) return;
        level.getChunkSource().addRegionTicket(FREIGHT, new ChunkPos(address.pos()), radius, route);
        // Vanilla stops ticking entities and machines after 300 ticks without players
        // or persistent forced chunks. These expiring route tickets also need a wake-up.
        level.resetEmptyTime();
    }

    private static StationService stationAt(MinecraftServer server, FreightAddress address) {
        var world = address.level(server);
        return world == null ? null : StationSystems.stationAt(world, address.pos());
    }

    private static ElevatorRoutes.FreightSite elevatorSite(MinecraftServer server, UUID actor, FreightPort source,
                                                          FreightPort destination, FreightAddress carrier) {
        if (source == null || destination == null || carrier == null || !carrier.dimension().equals(Level.OVERWORLD)) return null;
        boolean up = source.address.dimension().equals(Level.OVERWORLD);
        var ground = up ? source.address : destination.address;
        var orbit = up ? destination.address : source.address;
        if (!ground.dimension().equals(Level.OVERWORLD)
                || !orbit.dimension().equals(cn.minerealms.ImmersiveAstra.space.SpaceRuntime.host())) return null;
        var site = ElevatorRoutes.freightSite(server, carrier.pos());
        return site != null && site.owner().equals(actor) && ground.pos().closerThan(site.ground(), site.heavy() ? 192 : 96)
                && ElevatorRoutes.freightEndpoint(server, site, orbit.pos()) ? site : null;
    }

    private static StationService station(MinecraftServer server, Route route, FreightPort source, FreightPort destination, FreightAddress carrier) {
        if (source == null || destination == null || carrier == null
                || !carrier.dimension().equals(Level.OVERWORLD)) return null;
        boolean fromOrbit = !source.address.dimension().equals(Level.OVERWORLD);
        FreightAddress orbit = fromOrbit ? source.address : destination.address;
        FreightAddress ground = fromOrbit ? destination.address : source.address;
        if (!ground.dimension().equals(Level.OVERWORLD) || !orbit.dimension().equals(cn.minerealms.ImmersiveAstra.space.SpaceRuntime.host())) return null;
        if (!ground.pos().closerThan(carrier.pos(), 96)) return null;
        var station = stationAt(server, orbit);
        if (station == null || !station.canAccessCargo(route.owner) || !station.orbiting("earth")
                || !station.ready() || !orbit.pos().closerThan(station.anchor(), 128)) return null;
        var world = carrier.level(server);
        if (world != null && world.hasChunkAt(carrier.pos())
                && MetaMachine.getMachine(world, carrier.pos()) instanceof LaunchComplexMachine pad
                && pad.vehicle() == HvVehicle.H40) {
            var orbitalLevel = orbit.level(server);
            if (orbitalLevel == null) return null;
            // The heavy collar is 40 m west of the station and outside a normal bus ticket.
            lease(server, route.destination, new FreightAddress(orbitalLevel, HeavyCargoBerth.collar(station)), 2);
            if (!HeavyCargoBerth.ready(orbitalLevel, station)) return null;
            if (fromOrbit && ReturnDock.find(destination.address.level(server), destination, route.owner, null, pad.vehicle()) == null)
                return null;
        }
        return station;
    }

    private boolean dispatchEnabled(Route route, Order order) {
        return route.enabled || order.id.equals(requestedRoute.get(route.destination));
    }

    private boolean rocketAuthorized(MinecraftServer server, Route route, Order order) {
        var source = ports.get(order.source);
        var target = ports.get(order.route);
        if (source == null || target == null || !source.present
                || !source.sending || target.sending || !source.authorizes(route.owner) || !target.owner.equals(route.owner)
                || !routePortsMatch(source, target)) return false;
        // An airborne uplink can wait for the original receiver to be rebuilt.
        // The load remains in escrow until deliver() verifies the live tile.
        if (!target.present && (order.fromOrbit || order.phase != Phase.FLYING)) return false;
        var endpoint = OrbitalFreight.at(server, (order.fromOrbit ? source : target).address);
        return endpoint != null && endpoint.id().equals(order.station) && endpoint.canAccessCargo(route.owner);
    }

    private void runRocket(MinecraftServer server, Route route, Order order) {
        if (order.phase == Phase.RESERVED && !rocketAuthorized(server, route, order)) {
            order.phase = Phase.REFUND;
            state(route, "waiting_refund");
            setDirty();
            return;
        }
        var level = order.assigned == null ? null : order.assigned.level(server);
        if (level == null || !level.hasChunkAt(order.assigned.pos())
                || !(MetaMachine.getMachine(level, order.assigned.pos()) instanceof LaunchComplexMachine pad) || !pad.isFormed()
                || !TelemetryAssets.controls(level, order.assigned.pos(), route.owner)) {
            state(route, "carrier_offline");
            return;
        }
        if (order.phase != Phase.RESERVED) {
            if (pad.craft() == null && pad.freightMissing(order.ship)) {
                // A missing entity after reload cannot destroy escrow or refund
                // a delivery which was already signed in this ledger.
                if (order.phase == Phase.DELIVERED) close(route, order, "delivered");
                else {
                    order.phase = Phase.REFUND;
                    setDirty();
                }
            }
            return;
        }
        if (!dispatchEnabled(route, order)) {
            if (order.ship != null && pad.craft() != null && order.ship.equals(pad.craft().getUUID()) && pad.busy()) {
                pad.action("hold", route.owner);
            }
            state(route, "paused");
            return;
        }
        if (order.ship == null) {
            if (order.amount() > HvCargo.freightUnits(pad.vehicle(), route.filter.fluid())) {
                order.phase = Phase.REFUND;
                setDirty();
                return;
            }
            var ready = station(server, route, ports.get(order.source), ports.get(order.route), order.assigned);
            if (ready == null || !ready.id.equals(order.station)) {
                order.phase = Phase.REFUND;
                setDirty();
                return;
            }
            var ship = pad.craft();
            if (ship == null) ship = pad.assembleFreight(route.owner, order.station);
            else if (!route.owner.equals(ship.owner()) || !order.station.equals(ship.stationId())
                    || !ship.isFreight()
                    || ship.computer().phase() != HvFlightComputer.Phase.PAD || byShip.containsKey(ship.getUUID())) {
                state(route, "carrier_busy");
                return;
            }
            if (ship == null) {
                state(route, pad.status());
                return;
            }
            order.ship = ship.getUUID();
            var request = shipments.get(order.id);
            if (request != null) request.vehicle = order.ship;
            byShip.put(order.ship, order.route);
            setDirty();
        }
        var craft = pad.craft();
        if (craft == null || !order.ship.equals(craft.getUUID())) {
            if (pad.freightMissing(order.ship)) {
                order.phase = Phase.REFUND;
                setDirty();
            }
            return;
        }
        if (craft.computer().phase() == HvFlightComputer.Phase.PAD && !pad.busy()) {
            pad.action(craft.loaded() ? "launch" : "load", route.owner);
        }
        state(route, pad.status());
    }

    private boolean liftAuthorized(Route route, Order order) {
        var source = ports.get(order.source);
        var target = ports.get(order.route);
        return source != null && source.present && target != null && target.present
                && source.authorizes(route.owner) && target.owner.equals(route.owner) && routePortsMatch(source, target);
    }

    /** Buffer mutations and the amount still in custody are committed by the same ledger. */
    private boolean liftUnload(MinecraftServer server, Route route, Order order) {
        if (order.phase == Phase.DELIVERED) return true;
        var destination = ports.get(order.route);
        if (!online(server, destination)) {
            state(route, "destination_offline");
            return false;
        }
        int moved = unloadPartial(order, destination);
        if (moved > 0) {
            order.elevatorSigned += moved;
            route.delivered += moved;
            var request = shipments.get(order.id);
            if (request != null) {
                request.signedAmount = order.elevatorSigned;
                request.received = order.amount() == 0;
            }
            setDirty();
        }
        if (order.amount() > 0) {
            state(route, order.elevatorSigned == 0 ? "destination_full" : "elevator_partial");
            return false;
        }
        // Persist the signature before the separate lane release can fail or be retried.
        order.phase = Phase.DELIVERED;
        route.trips++;
        setDirty();
        return true;
    }

    private void completeLiftReturn(Route route, Order order) {
        order.lane = -1;
        order.phase = Phase.REFUND;
        setDirty();
        refund(route, order);
    }

    private void runElevator(MinecraftServer server, Route route, Order order) {
        var lift = order.assigned == null ? null : ElevatorRoutes.freightSite(server, order.assigned.pos());
        if (lift == null) { state(route, "carrier_offline"); return; }
        var service = lift.id().equals(order.station) ? null : StationSystems.byId(server, order.station);
        boolean legacy = service != null && ElevatorRoutes.paired(server, service, lift.ground());
        if (!lift.id().equals(order.station) && !legacy) {
            state(route, "elevator_claim_lost");
            return;
        }
        boolean up = !order.fromOrbit;
        if (order.phase == Phase.RESERVED) {
            if (!liftAuthorized(route, order) || !lift.owner().equals(route.owner)) {
                order.phase = Phase.REFUND;
                state(route, "elevator_permission");
                setDirty();
                return;
            }
            order.lane = ElevatorRoutes.dispatchOrder(server, lift.id(), lift.ground(), order.id, up);
            if (order.lane < 0 || !ElevatorRoutes.loadedLeg(server, order.id, up)) {
                state(route, "carrier_busy");
                setDirty();
                return;
            }
            order.phase = Phase.FLYING;
            state(route, "in_transit");
            setDirty();
            return;
        }
        if (!ElevatorRoutes.hasOrder(server, lift.id(), order.id, order.lane)) {
            state(route, "elevator_claim_lost");
            return;
        }
        if (order.phase == Phase.RETURN_TO_SOURCE) {
            ElevatorRoutes.dispatchOrder(server, lift.id(), lift.ground(), order.id, !up);
            if (ElevatorRoutes.atOrderDock(server, lift.id(), order.id, order.lane, !up)
                    && ElevatorRoutes.freightOnline(server, lift) && ElevatorRoutes.releaseOrder(server, order.id)) {
                completeLiftReturn(route, order);
            } else state(route, ElevatorRoutes.loadedLeg(server, order.id, !up) ? "elevator_returning" : "elevator_return_hold");
            return;
        }
        if (!ElevatorRoutes.atOrderDock(server, lift.id(), order.id, order.lane, up)) return;
        if (order.phase == Phase.DELIVERED) {
            if (ElevatorRoutes.releaseOrder(server, order.id)) close(route, order, "delivered");
            return;
        }
        long now = server.overworld().getGameTime();
        if (order.unloadDeadline <= 0) { order.unloadDeadline = now + LIFT_UNLOAD_WAIT; setDirty(); }
        if (!liftAuthorized(route, order) || !lift.owner().equals(route.owner) || now >= order.unloadDeadline) {
            order.phase = Phase.RETURN_TO_SOURCE;
            state(route, "elevator_returning");
            setDirty();
        } else if (ElevatorRoutes.freightOnline(server, lift) && liftUnload(server, route, order)
                && ElevatorRoutes.releaseOrder(server, order.id)) close(route, order, "delivered");
    }

    private Order order(FlightRocket rocket) {
        var order = orders.get(byShip.get(rocket.getUUID()));
        return order != null && rocket.getUUID().equals(order.ship) && order.station.equals(rocket.stationId())
                && routes.get(order.route).owner.equals(rocket.owner()) ? order : null;
    }

    public boolean permitsLaunch(MinecraftServer server, FlightRocket rocket) {
        var order = order(rocket);
        if (order == null || order.phase != Phase.RESERVED) return false;
        var route = routes.get(order.route);
        var station = station(server, route, ports.get(order.source), ports.get(order.route), order.assigned);
        var shipment = shipments.get(order.id);
        return (shipment == null || !shipment.closed && server.overworld().getGameTime() < shipment.expires)
                && constructionAuthorized(server, route, shipment)
                && dispatchEnabled(route, order) && station != null && station.id.equals(order.station)
                && rocketAuthorized(server, route, order)
                && online(server, ports.get(order.source)) && online(server, ports.get(order.route));
    }

    public boolean permitsDeparture(MinecraftServer server, FlightRocket rocket) {
        var order = order(rocket);
        if (order == null) return false;
        // Older save files recorded the countdown as an in-flight order.
        if (order.phase == Phase.FLYING) {
            order.phase = Phase.RESERVED;
            setDirty();
        }
        return permitsLaunch(server, rocket);
    }

    public double launchPayload(FlightRocket rocket) {
        var order = order(rocket);
        return order == null ? Double.POSITIVE_INFINITY : order.fromOrbit ? HvCargo.busMass(rocket.vehicle()) : order.payload(rocket.vehicle());
    }

    public void launched(FlightRocket rocket) {
        var order = order(rocket);
        if (order == null || order.phase != Phase.RESERVED) return;
        order.phase = Phase.FLYING;
        if (!order.fromOrbit) receipt(rocket.missionId(), rocket.owner(), false);
        state(routes.get(order.route), "in_transit");
        setDirty();
    }

    public void held(FlightRocket rocket) {
        var order = order(rocket);
        if (order != null && order.phase == Phase.FLYING && !rocket.computer().verifiedFlight()
                && rocket.transfers() == 0) {
            order.phase = Phase.RESERVED;
            setDirty();
        }
    }

    /** Called at the existing hard dock, on the server, while this C-20 is in orbit. */
    public boolean docked(MinecraftServer server, FlightRocket rocket) {
        var order = order(rocket);
        if (order == null) return true;
        var route = routes.get(order.route);
        if (order.phase == Phase.FLYING) {
            if (!rocketAuthorized(server, route, order)) {
                order.phase = Phase.RETURN_TO_SOURCE;
                state(route, order.fromOrbit ? "returning_without_cargo" : "returning_to_source");
                setDirty();
                return true;
            }
            if (order.fromOrbit) {
                var source = ports.get(order.source);
                if (!online(server, source) || !source.authorizes(route.owner)
                        || !rocket.computer().hasReturnReserve(order.payload(rocket.vehicle()))) {
                    state(route, "returning_without_cargo");
                    return true;
                }
                var destination = ports.get(order.route);
                if (destination != null && destination.authorizes(route.owner) && destination.address.dimension().equals(Level.OVERWORLD)) {
                    var dock = ReturnDock.find(destination.address.level(server), destination, route.owner, null, rocket.vehicle());
                    if (dock != null) rocket.selectFreightDock(dock.getPos(), dock.landing());
                }
                if (rocket.vehicle() == HvVehicle.H40 && rocket.freightDock() == null) {
                    state(route, "return_dock_offline");
                    long now = server.overworld().getGameTime();
                    if (order.unloadDeadline == 0) {
                        order.unloadDeadline = now + 2400;
                        setDirty();
                    }
                    // The uncollected cargo stays with the orbital source and is released on recovery.
                    return now >= order.unloadDeadline;
                }
                order.phase = Phase.RETURNING;
                receipt(rocket.missionId(), route.owner, false);
                state(route, "returning");
                setDirty();
            } else {
                if (!deliver(server, route, order, null, rocket.missionId())) {
                    long now = server.overworld().getGameTime();
                    if (order.unloadDeadline == 0) {
                        order.unloadDeadline = now + 2400;
                        setDirty();
                    }
                    if (now < order.unloadDeadline) return false;
                    order.phase = Phase.RETURN_TO_SOURCE;
                    state(route, "returning_to_source");
                    setDirty();
                    return true;
                }
            }
        }
        if (order.phase == Phase.RETURNING || order.phase == Phase.DELIVERED) {
            rocket.computer().setOrbitalCargo(order.phase == Phase.RETURNING ? order.payload(rocket.vehicle()) : HvCargo.busMass(rocket.vehicle()));
        }
        return true;
    }

    public boolean recovered(MinecraftServer server, FlightRocket rocket) {
        var order = order(rocket);
        if (order == null) return true;
        var route = routes.get(order.route);
        if (order.phase == Phase.RETURNING) {
            boolean unloaded = rocket.freightDock() == null ? deliver(server, route, order, null, rocket.missionId()) : unloadAtDock(server, rocket);
            if (!unloaded) return false;
        }
        if (order.phase == Phase.DELIVERED) close(route, order, "delivered");
        else {
            order.phase = Phase.REFUND;
            refund(route, order);
            setDirty();
        }
        return true;
    }

    public boolean unloadAtDock(MinecraftServer server, FlightRocket rocket) {
        var order = order(rocket);
        if (order == null || order.phase == Phase.DELIVERED) return true;
        if (!rocket.landedAtFreightDock()) return false;
        if (order.phase == Phase.REFUND) return true;
        if (order.phase != Phase.RETURNING) return false;
        var route = routes.get(order.route);
        if (!rocketAuthorized(server, route, order)) {
            order.phase = Phase.REFUND;
            state(route, "waiting_refund");
            setDirty();
            return true;
        }
        var port = ports.get(order.route);
        ReturnDockMachine dock = null;
        if (port != null && port.authorizes(route.owner)) {
            dock = ReturnDock.find(port.address.level(server), port, route.owner, rocket.freightDock(), rocket.vehicle());
        }
        if (dock == null || !rocket.blockPosition().equals(dock.landing())) {
            state(route, "return_dock_offline");
            return false;
        }
        return deliver(server, route, order, dock, rocket.missionId());
    }

    public void lost(FlightRocket rocket) {
        var order = order(rocket);
        if (order == null) return;
        var route = routes.get(order.route);
        if (order.phase == Phase.RESERVED || order.phase == Phase.REFUND || order.phase == Phase.RETURN_TO_SOURCE
                || order.phase == Phase.FLYING && order.fromOrbit) {
            order.phase = Phase.REFUND;
            refund(route, order);
            setDirty();
        } else close(route, order, "flight_failed");
    }

    private boolean deliver(MinecraftServer server, Route route, Order order) {
        return deliver(server, route, order, null, null);
    }

    private boolean deliver(MinecraftServer server, Route route, Order order, ReturnDockMachine dock, UUID mission) {
        if (order.phase == Phase.DELIVERED) return true;
        if (!rocketAuthorized(server, route, order)) {
            order.phase = Phase.REFUND;
            state(route, "waiting_refund");
            setDirty();
            return true;
        }
        var destination = ports.get(order.route);
        if (!online(server, destination) || !order.fits(destination)) {
            state(route, !online(server, destination) ? "destination_offline" : "destination_full");
            return false;
        }
        if (dock != null && !dock.payForUnload()) {
            state(route, "return_dock_waiting");
            return false;
        }
        int signed = order.amount();
        order.deposit(destination);
        if (mission != null) receipt(mission, route.owner, true);
        var request = shipments.get(order.id);
        if (request != null) { request.received = true; request.signedAmount = request.amount; }
        route.delivered += signed;
        route.trips++;
        order.phase = Phase.DELIVERED;
        state(route, "received");
        setDirty();
        return true;
    }

    private void refund(Route route, Order order) {
        if (order.freighter != null && !order.freighter.withdrawn) {
            close(route, order, "returned_to_source");
            return;
        }
        var source = refundTarget(order);
        if (source == null || !source.present || !order.fits(source)) {
            state(route, "waiting_refund");
            return;
        }
        order.deposit(source);
        close(route, order, order.elevatorSigned == 0 ? "returned_to_source" : "elevator_partial_return");
    }

    private void close(Route route, Order order, String status) {
        orders.remove(order.route, order);
        if (order.ship != null) byShip.remove(order.ship);
        var request = shipments.get(order.id);
        if (request != null && !request.closed) closeShipment(request, status);
        state(route, status);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        var cargoLog = new ListTag();
        cargoReceipts.forEach((id, receipt) -> {
            var row = new CompoundTag();
            row.putUUID("Id", id);
            row.putUUID("Owner", receipt.owner);
            row.putBoolean("Signed", receipt.signed);
            cargoLog.add(row);
        });
        tag.put("CargoReceipts", cargoLog);
        var portList = new ListTag();
        for (var port : ports.values()) portList.add(port.save(registries));
        var routeList = new ListTag();
        for (var route : routes.values()) routeList.add(route.save());
        var orderList = new ListTag();
        for (var order : orders.values()) orderList.add(order.save(registries));
        tag.put("Ports", portList);
        tag.put("Colonies", colonies.save());
        tag.put("Routes", routeList);
        tag.put("Orders", orderList);
        var receipts = new ListTag();
        shipments.values().forEach(shipment -> receipts.add(shipment.save()));
        tag.put("Shipments", receipts);
        var handoffList = new ListTag();
        handoffs.forEach((operation, receipt) -> handoffList.add(receipt.save(operation)));
        tag.put("Handoffs", handoffList);
        var permits = new ListTag();
        shuttlePermits.values().forEach(permit -> permits.add(permit.save()));
        tag.put("ShuttlePermits", permits);
        var pending = new ListTag();
        pendingShuttlePermits.values().forEach(permit -> pending.add(permit.save()));
        tag.put("PendingShuttlePermits", pending);
        var settled = new ListTag();
        settledCabinRequests.forEach(id -> settled.add(net.minecraft.nbt.NbtUtils.createUUID(id)));
        tag.put("SettledShuttleRequests", settled);
        return tag;
    }

    private static FreightData load(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        var data = new FreightData();
        data.colonies.load(tag.getList("Colonies", Tag.TAG_COMPOUND));
        for (Tag entry : tag.getList("ShuttlePermits", Tag.TAG_COMPOUND)) {
            var permit = OrbitalFreight.Permit.read((CompoundTag) entry);
            if (permit != null) data.shuttlePermits.put(permit.target(), permit);
        }
        for (Tag entry : tag.getList("PendingShuttlePermits", Tag.TAG_COMPOUND)) {
            var permit = OrbitalFreight.Permit.read((CompoundTag) entry);
            if (permit != null) data.pendingShuttlePermits.put(permit.target(), permit);
        }
        for (Tag entry : tag.getList("SettledShuttleRequests", Tag.TAG_INT_ARRAY)) {
            try { data.settledCabinRequests.add(net.minecraft.nbt.NbtUtils.loadUUID(entry)); }
            catch (IllegalArgumentException ignored) {}
        }
        for (var entry : tag.getList("CargoReceipts", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            if (row.hasUUID("Id") && row.hasUUID("Owner")) data.cargoReceipts.put(row.getUUID("Id"),
                    new CargoReceipt(row.getUUID("Owner"), row.getBoolean("Signed")));
        }
        for (Tag entry : tag.getList("Handoffs", Tag.TAG_COMPOUND)) {
            var record = (CompoundTag) entry;
            if (record.hasUUID("Operation") && record.hasUUID("Center") && record.hasUUID("Owner")
                    && record.hasUUID("Source") && record.hasUUID("Target")) {
                data.handoffs.put(record.getUUID("Operation"), new HandoffReceipt(record.getUUID("Center"),
                        record.getUUID("Owner"), record.getUUID("Source"), record.getUUID("Target"),
                        record.getString("Filter"), record.getInt("Amount"), record.getLong("CompletedAt")));
            }
        }
        for (Tag entry : tag.getList("Ports", Tag.TAG_COMPOUND)) {
            var port = FreightPort.read((CompoundTag) entry, data::setDirty, registries);
            if (port == null) continue;
            data.ports.put(port.id, port);
            if (port.present) {
                var previous = data.byAddress.put(port.address, port.id);
                if (previous != null && !previous.equals(port.id)) data.ports.get(previous).present = false;
            }
        }
        for (Tag entry : tag.getList("Routes", Tag.TAG_COMPOUND)) {
            var node = (CompoundTag) entry;
            if (!node.hasUUID("Destination") || !node.hasUUID("Owner")) continue;
            var route = new Route(node.getUUID("Destination"), node.getUUID("Owner"));
            for (Tag source : node.getList("Sources", Tag.TAG_COMPOUND)) {
                var ref = (CompoundTag) source;
                if (ref.hasUUID("Port")) route.sources.add(ref.getUUID("Port"));
            }
            if (node.contains("Carrier")) route.carrier = FreightAddress.read(node.getCompound("Carrier"));
            if (node.contains("Backup")) route.backup = FreightAddress.read(node.getCompound("Backup"));
            route.transport = Transport.read(node.getString("Transport"));
            if (node.hasUUID("ShuttleToken")) route.shuttleToken = node.getUUID("ShuttleToken");
            if (node.contains("Freighter")) route.freighter = InterplanetaryFreight.RoutePlan.read(node.getCompound("Freighter"));
            if (route.transport == Transport.ROCKET) {
                var pool = new ArrayList<>(route.carriers());
                for (Tag t : node.getList("AdditionalPads", Tag.TAG_COMPOUND)) {
                    var pad = FreightAddress.read((CompoundTag)t);
                    if (pool.size() >= MAX_CARRIERS) break;
                    if (pad != null && !pool.contains(pad)) pool.add(pad);
                }
                route.replaceCarriers(pool);
            }
            route.filter = FreightFilter.parse(node.getString("Filter"));
            route.name = node.getString("Name");
            route.low = Math.max(1, node.getInt("Low"));
            route.target = Math.max(route.low, node.getInt("Target"));
            route.minimum = Math.max(1, node.getInt("Minimum"));
            route.maxBatch = Math.max(route.minimum, node.getInt("MaxBatch"));
            route.priority = node.getInt("Priority");
            route.windowStart = node.contains("WindowStart") ? Math.max(-1, Math.min(23, node.getInt("WindowStart"))) : -1;
            route.windowEnd = node.contains("WindowEnd") ? Math.max(-1, Math.min(23, node.getInt("WindowEnd"))) : -1;
            route.waitSeconds = Math.max(0, node.getInt("Wait"));
            route.shortageSince = node.getLong("ShortageSince");
            route.delivered = node.getLong("Delivered");
            route.trips = node.getLong("Trips");
            route.replenishing = node.getBoolean("Replenishing");
            route.requireSignal = node.getBoolean("RequireSignal");
            route.enabled = node.getBoolean("Enabled");
            route.status = node.getString("Status");
            if (node.hasUUID("LastOrder")) route.lastOrder = node.getUUID("LastOrder");
            if (node.hasUUID("Automatic")) {
                route.automatic = node.getUUID("Automatic");
                route.signedLimit = node.getLong("SignedLimit");
                route.dispatchUntil = node.getLong("DispatchUntil");
            }
            if (node.hasUUID("LastLanded")) route.lastLanded = node.getUUID("LastLanded");
            data.routes.put(route.destination, route);
        }
        for (Tag entry : tag.getList("Orders", Tag.TAG_COMPOUND)) {
            var node = (CompoundTag) entry;
            if (!node.hasUUID("Id") || !node.hasUUID("Route") || !node.hasUUID("Source") || !node.hasUUID("Station")) continue;
            var route = node.getUUID("Route");
            if (!data.routes.containsKey(route)) continue;
            var cargo = node.getList("Cargo", Tag.TAG_COMPOUND).stream()
                    .map(n -> ItemStack.parseOptional(registries, (CompoundTag) n)).filter(stack -> !stack.isEmpty()).toList();
            var order = new Order(node.getUUID("Id"), route, node.getUUID("Source"), node.getUUID("Station"),
                    node.getBoolean("FromOrbit"), cargo, FluidStack.parseOptional(registries, node.getCompound("Fluid")));
            order.assigned = node.contains("AssignedPad") ? FreightAddress.read(node.getCompound("AssignedPad")) : data.routes.get(route).carrier;
            if(node.hasUUID("RefundPort"))order.refundPort=node.getUUID("RefundPort");
            try { order.phase = Phase.valueOf(node.getString("Phase")); }
            catch (IllegalArgumentException invalid) { order.phase = Phase.REFUND; }
            // Legacy delivered rocket orders retained a second, inert cargo
            // snapshot until vehicle recovery. Only the receiving port owns it.
            if (order.phase == Phase.DELIVERED) order.clearCargo();
            order.lane = node.contains("Lane") ? node.getInt("Lane") : -1;
            order.elevatorSigned = node.getInt("ElevatorSigned");
            if (node.contains("Shuttle")) order.shuttle = OrbitalFreight.Flight.read(node.getCompound("Shuttle"));
            order.unloadDeadline = node.getLong("UnloadDeadline");
            if (node.contains("FreighterFlight")) order.freighter = InterplanetaryFreight.Flight.read(node.getCompound("FreighterFlight"));
            if (node.hasUUID("Ship")) {
                order.ship = node.getUUID("Ship");
                data.byShip.put(order.ship, route);
            }
            data.orders.put(route, order);
        }
        for (Tag entry : tag.getList("Shipments", Tag.TAG_COMPOUND)) {
            var node = (CompoundTag) entry;
            if (!node.hasUUID("Id") || !node.hasUUID("Route") || !node.hasUUID("Owner") || node.getInt("Amount") < 1) continue;
            var filter = FreightFilter.parse(node.getString("Filter"));
            if (filter == null) continue;
            var request = new Shipment(node, filter);
            var route = data.routes.get(request.route);
            if (route == null || !route.owner.equals(request.owner)) continue;
            data.shipments.put(request.id, request);
            if (!request.closed) data.requestedRoute.put(request.route, request.id);
        }
        return data;
    }
}
