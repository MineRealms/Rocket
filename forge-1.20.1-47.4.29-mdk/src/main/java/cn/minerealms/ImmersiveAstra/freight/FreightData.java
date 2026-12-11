package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips;
import cn.minerealms.ImmersiveAstra.hv.HvCargo;
import cn.minerealms.ImmersiveAstra.hv.HvFlightComputer;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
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
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/** A server-side route ledger. Physical launch pads and elevator cabins execute its orders. */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class FreightData extends SavedData {
    private static final int MAX_CARRIERS = 8;
    private static final int BATCH_LIMIT = HvCargo.MAX_CONSTRUCTION_ITEMS;
    private static final TicketType<UUID> FREIGHT = TicketType.create("astra_freight", Comparator.<UUID>naturalOrder(), 80);
    private final Map<UUID, FreightPort> ports = new LinkedHashMap<>();
    private final Map<FreightAddress, UUID> byAddress = new LinkedHashMap<>();
    private final Map<UUID, Route> routes = new LinkedHashMap<>();
    private final Map<UUID, Order> orders = new LinkedHashMap<>();
    private final Map<UUID, UUID> byShip = new LinkedHashMap<>();
    private final Map<UUID, Shipment> shipments = new LinkedHashMap<>();
    private final Map<UUID, UUID> requestedRoute = new LinkedHashMap<>();

    public enum Transport { ROCKET, ELEVATOR }
    private enum Phase { RESERVED, FLYING, RETURNING, DELIVERED, REFUND }

    public record ShipmentView(String status, int amount, boolean received, boolean closed, UUID vehicle) {
        public boolean succeeded() { return received && closed && "delivered".equals(status); }
    }

    private static final class Shipment {
        final UUID id, route, owner;
        final int amount;
        final long expires;
        final FreightFilter filter;
        final Transport transport;
        UUID vehicle;
        boolean received, closed;
        String status = "requested";

        Shipment(UUID id, Route route, int amount, long expires) {
            this.id = id;
            this.route = route.destination;
            this.owner = route.owner;
            this.amount = amount;
            this.expires = expires;
            this.filter = route.filter;
            this.transport = route.transport;
        }

        Shipment(CompoundTag data, FreightFilter filter) {
            this.id = data.getUUID("Id");
            this.route = data.getUUID("Route");
            this.owner = data.getUUID("Owner");
            this.amount = data.getInt("Amount");
            this.expires = data.getLong("Expires");
            this.filter = filter;
            this.transport = "ELEVATOR".equals(data.getString("Transport")) ? Transport.ELEVATOR : Transport.ROCKET;
            this.vehicle = data.hasUUID("Vehicle") ? data.getUUID("Vehicle") : null;
            this.received = data.getBoolean("Received");
            this.closed = data.getBoolean("Closed");
            this.status = data.getString("Status");
        }

        CompoundTag save() {
            var data = new CompoundTag();
            data.putUUID("Id", id);
            data.putUUID("Route", route);
            data.putUUID("Owner", owner);
            data.putInt("Amount", amount);
            data.putLong("Expires", expires);
            data.putString("Filter", filter.toString());
            data.putString("Transport", transport.name());
            if (vehicle != null) data.putUUID("Vehicle", vehicle);
            data.putBoolean("Received", received);
            data.putBoolean("Closed", closed);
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
        FreightFilter filter;
        String name = "";
        int low = 32, target = 128, minimum = 1, maxBatch = 128, priority;
        int waitSeconds = 30;
        long shortageSince = -1, delivered, trips;
        boolean enabled, replenishing, requireSignal;
        String status = "paused";
        UUID lastOrder;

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
            if (filter != null) n.putString("Filter", filter.toString());
            n.putString("Name", name);
            n.putInt("Low", low);
            n.putInt("Target", target);
            n.putInt("Minimum", minimum);
            n.putInt("MaxBatch", maxBatch);
            n.putInt("Priority", priority);
            n.putInt("Wait", waitSeconds);
            n.putLong("ShortageSince", shortageSince);
            n.putLong("Delivered", delivered);
            n.putLong("Trips", trips);
            n.putBoolean("Enabled", enabled);
            n.putBoolean("Replenishing", replenishing);
            n.putBoolean("RequireSignal", requireSignal);
            n.putString("Status", status);
            if (lastOrder != null) n.putUUID("LastOrder", lastOrder);
            return n;
        }
    }

    private static final class Order {
        final UUID id, route, source, station;
        final boolean fromOrbit;
        final List<ItemStack> cargo;
        final FluidStack fluid;
        Phase phase = Phase.RESERVED;
        UUID ship;
        FreightAddress assigned;
        int lane = -1;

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

        double payload() {
            return fluid.isEmpty() ? HvCargo.payload(amount(), 0, 0) : HvCargo.BUS_MASS + amount();
        }

        boolean fits(FreightPort port) {
            return fluid.isEmpty() ? port.fits(cargo) : port.tank.fill(fluid, FluidAction.SIMULATE) == fluid.getAmount();
        }

        void deposit(FreightPort port) {
            if (fluid.isEmpty()) port.receive(cargo);
            else port.tank.fill(fluid, FluidAction.EXECUTE);
        }

        CompoundTag save() {
            var n = new CompoundTag();
            n.putUUID("Id", id);
            n.putUUID("Route", route);
            n.putUUID("Source", source);
            n.putUUID("Station", station);
            n.putBoolean("FromOrbit", fromOrbit);
            n.putString("Phase", phase.name());
            n.putInt("Lane", lane);
            if (assigned != null) n.put("AssignedPad", assigned.save());
            if (ship != null) n.putUUID("Ship", ship);
            var list = new ListTag();
            for (var stack : cargo) list.add(stack.save(new CompoundTag()));
            n.put("Cargo", list);
            if (!fluid.isEmpty()) n.put("Fluid", fluid.writeToNBT(new CompoundTag()));
            return n;
        }
    }

    public record View(UUID id, UUID owner, String name, String filter, String status,
                       boolean enabled, int priority, int pending, long delivered, long trips) {}

    public static FreightData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FreightData::load, FreightData::new,
                "immersiveastra_freight");
    }

    FreightPort port(FreightAddress address) {
        return ports.get(byAddress.get(address));
    }

    FreightPort port(UUID id) {
        return ports.get(id);
    }

    FreightPort place(FreightAddress address, UUID owner, boolean sending) {
        for (var port : ports.values()) {
            if (!port.present && port.owner.equals(owner) && port.address.equals(address) && port.sending == sending) {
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
        var port = ports.get(byAddress.remove(address));
        if (port == null) return;
        port.present = false;
        for (int slot = 0; slot < port.stock.getSlots(); slot++) {
            var stack = port.stock.extractItem(slot, Integer.MAX_VALUE, false);
            if (!stack.isEmpty()) Containers.dropItemStack(level, address.pos().getX() + .5,
                    address.pos().getY() + .5, address.pos().getZ() + .5, stack);
        }
        setDirty();
    }

    Route route(UUID receiver) {
        return routes.get(receiver);
    }

    boolean link(FreightPort source, FreightPort destination, UUID owner, FreightAddress carrier, Transport transport) {
        return link(source, destination, owner, carrier, transport, false);
    }

    boolean link(FreightPort source, FreightPort destination, UUID owner, FreightAddress carrier, Transport transport, boolean backup) {
        if (source == null || destination == null || !source.present || !destination.present || !source.sending
                || destination.sending || !source.authorizes(owner) || !destination.owner.equals(owner)
                || source.address.dimension().equals(destination.address.dimension()) || orders.containsKey(destination.id)) return false;
        var route = routes.computeIfAbsent(destination.id, id -> new Route(id, owner));
        if (!route.owner.equals(owner)) return false;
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
        var route = routes.get(receiver);
        if (route == null || !route.owner.equals(actor) || route.filter == null || route.sources.isEmpty()
                || route.carrier == null || amount < 1 || amount > Math.min(route.maxBatch, capacity(route))
                || requestedRoute.containsKey(receiver) || orders.containsKey(receiver)) return false;
        if (shipments.size() >= 4096) {
            var oldest = shipments.values().stream().filter(request -> request.closed).findFirst();
            if (oldest.isEmpty()) return false;
            shipments.remove(oldest.get().id);
        }
        var shipment = new Shipment(operation, route, amount,
                server.overworld().getGameTime() + Math.max(20, Math.min(ttl, 72_000)));
        shipments.put(operation, shipment);
        requestedRoute.put(receiver, operation);
        state(route, "requested");
        setDirty();
        return true;
    }

    public ShipmentView shipment(UUID operation, UUID actor) {
        var shipment = shipments.get(operation);
        if (shipment == null || !shipment.owner.equals(actor)) return null;
        return new ShipmentView(shipment.status, shipment.amount, shipment.received, shipment.closed, shipment.vehicle);
    }

    private static int capacity(Route route) {
        return route.filter.fluid()
                ? route.transport == Transport.ELEVATOR ? FreightPort.TANK : (int) (HvCargo.MAX_PAYLOAD - HvCargo.BUS_MASS)
                : BATCH_LIMIT;
    }

    private void closeShipment(Shipment shipment, String status) {
        shipment.status = status;
        shipment.closed = true;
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

    public boolean workflowElevator(UUID receiver, UUID actor, StationData.Station destination) {
        var route = routes.get(receiver);
        return route != null && route.transport == Transport.ELEVATOR && route.carrier != null
                && destination != null && destination.elevatorGround() != null
                && route.carrier.pos().equals(destination.elevatorGround()) && workflowRoute(receiver, actor, true, null);
    }

    public Long workflowStock(MinecraftServer server, StationData.Station station, UUID actor, String selector) {
        var filter = FreightFilter.parse(selector);
        if (filter == null || station == null || !station.canAccessCargo(actor)) return null;
        var networks = new ArrayList<FreightPort>();
        long result = 0;
        boolean known = false;
        for (var port : ports.values()) {
            if (!port.present || !port.authorizes(actor) || !port.address.dimension().equals(StationService.host(server))
                    || !port.address.pos().closerThan(station.anchor(), 128)
                    || StationData.get(server).at(port.address.pos().getX(), port.address.pos().getZ()) != station) continue;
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
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.getServer().getTickCount() % 20 == 0) {
            get(event.getServer()).update(event.getServer());
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        FreightSignal.stopped(event.getServer());
    }

    private void update(MinecraftServer server) {
        routes.values().stream().sorted(Comparator.comparingInt((Route route) -> route.priority).reversed())
                .forEach(route -> update(server, route));
    }

    private void update(MinecraftServer server, Route route) {
        var destination = ports.get(route.destination);
        var order = orders.get(route.destination);
        var request = shipments.get(requestedRoute.get(route.destination));
        long now = server.overworld().getGameTime();
        if (request != null && order == null && (now >= request.expires || route.transport != request.transport
                || !Objects.equals(route.filter, request.filter) || route.carrier == null
                || destination == null || !destination.present)) {
            String error = now >= request.expires ? "request_expired" : "configuration_changed";
            closeShipment(request, error);
            state(route, error);
            return;
        }
        if (destination == null) return;
        if (route.carrier == null && order == null) {
            if (route.enabled) { route.enabled = false; state(route, "paused"); setDirty(); }
            return;
        }
        if (order != null && order.phase == Phase.REFUND) {
            refund(route, order);
            return;
        }
        if (!route.enabled && order == null && request == null) {
            if (online(server, destination)) FreightIntegration.unload(server, destination);
            return;
        }
        var carrier = order != null ? order.assigned : route.carrier;
        if (carrier != null) lease(server, route.destination, carrier, 3);
        int unloaded = 0;
        if (destination.present) {
            lease(server, route.destination, destination.address, 2);
            if (online(server, destination)) unloaded = FreightIntegration.unload(server, destination);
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
        if (unloaded > 0) return;
        if (!FreightIntegration.available(server, destination)) {
            state(route, "me_offline");
            return;
        }
        var destLevel = destination.address.level(server);
        if (route.requireSignal && !destLevel.hasNeighborSignal(destination.address.pos())
                && !FreightSignal.permits(destLevel, destination.address.pos(), route.owner)) {
            state(route, "waiting_signal");
            return;
        }
        long count = (long) destination.count(route.filter) + FreightIntegration.stock(server, destination, route.filter);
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
            if (source == null || !source.present || !source.authorizes(route.owner)) continue;
            lease(server, route.destination, source.address, 2);
            if (!online(server, source)) continue;
            if (!FreightIntegration.available(server, source)) {
                networkOffline = true;
                continue;
            }
            if (FreightIntegration.sameNetwork(server, source, destination)) continue;
            var candidates = new ArrayList<FreightAddress>();
            StationData.Station station = null;
            for (var pad : route.carriers()) {
                var target = station(server, route, source, destination, pad);
                if (target == null) continue;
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
            if (station == null) continue;
            int wanted = request == null
                    ? (int) Math.min(capacity(route), Math.min(route.maxBatch, route.target - count)) : request.amount;
            FreightIntegration.supply(server, source, route.filter, wanted);
            long countAvailable = Math.max(0, (long) source.count(route.filter)
                    + FreightIntegration.stock(server, source, route.filter) - source.keep);
            int limit = (int) Math.min(wanted, countAvailable);
            List<ItemStack> cargo = List.of();
            FluidStack liquid = FluidStack.EMPTY;
            if (route.filter.fluid()) {
                if (route.filter.matches(source.tank.getFluid())) {
                    var sample = source.tank.drain(limit, FluidAction.SIMULATE);
                    int accepted = destination.tank.fill(sample, FluidAction.SIMULATE);
                    destinationFull |= !sample.isEmpty() && accepted == 0;
                    if (accepted > 0) liquid = new FluidStack(sample, accepted);
                }
            } else {
                var selected = source.select(route.filter, limit);
                cargo = destination.fit(selected);
                destinationFull |= !selected.isEmpty() && cargo.isEmpty();
            }
            int amount = liquid.isEmpty() ? cargo.stream().mapToInt(ItemStack::getCount).sum() : liquid.getAmount();
            if (request != null ? amount != request.amount : amount == 0 || amount < Math.min(route.minimum, wanted)
                    && now - route.shortageSince < route.waitSeconds * 20L) continue;
            FreightAddress selectedPad = candidates.get(0);
            HvRocketEntity assignedShip = null;
            if (route.transport == Transport.ROCKET) {
                for (var address : candidates) {
                    var machine = (HvGroundMachine) MetaMachine.getMachine(address.level(server), address.pos());
                    if (machine.busy()) continue;
                    var ship = machine.craft();
                    if (ship == null) ship = machine.assembleFreight(route.owner, station.id);
                    if (ship == null || !route.owner.equals(ship.owner()) || !station.id.equals(ship.stationId())
                            || ship.missionPurpose() != cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose.FREIGHT
                            || ship.computer().phase() != HvFlightComputer.Phase.PAD || byShip.containsKey(ship.getUUID())) continue;
                    assignedShip = ship;
                    selectedPad = address;
                    break;
                }
                if (assignedShip == null) { carrierBusy = true; continue; }
            }
            if (liquid.isEmpty()) source.take(cargo);
            else source.tank.drain(liquid, FluidAction.EXECUTE);
            var shipment = new Order(request == null ? UUID.randomUUID() : request.id, route.destination, source.id, station.id,
                    !source.address.dimension().equals(Level.OVERWORLD), cargo, liquid);
            shipment.assigned = selectedPad;
            if (assignedShip != null) {
                shipment.ship = assignedShip.getUUID();
                byShip.put(shipment.ship, route.destination);
                if (request != null) request.vehicle = shipment.ship;
            }
            orders.put(route.destination, shipment);
            route.lastOrder = shipment.id;
            route.shortageSince = -1;
            state(route, "reserved");
            setDirty();
            return;
        }
        state(route, destinationFull ? "destination_full" : networkOffline ? "me_offline" : carrierBusy ? "carrier_busy" : carrierOffline ? "carrier_offline" : "waiting_supply");
    }

    private static boolean readyPad(MinecraftServer server, FreightAddress address, UUID owner) {
        var level = address == null ? null : address.level(server);
        return level != null && level.hasChunkAt(address.pos())
                && MetaMachine.getMachine(level, address.pos()) instanceof HvGroundMachine pad
                && pad.kind() == HvGroundMachine.Kind.LP2 && pad.isFormed()
                && TelemetryAssets.controls(level, address.pos(), owner);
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
            case FUEL -> {
                var carrier = order != null ? order.assigned : route == null ? null : route.carrier;
                var level = carrier == null ? null : carrier.level(server);
                if (level == null || !level.hasChunkAt(carrier.pos())
                        || !(MetaMachine.getMachine(level, carrier.pos()) instanceof HvGroundMachine machine)) yield 0;
                var craft = machine.craft();
                yield craft != null ? craft.fuelLoaded()
                        : machine.fluid(0) == null ? 0 : machine.fluid(0).tank.getFluidInTank(0).getAmount();
            }
        };
    }

    private static boolean online(MinecraftServer server, FreightPort port) {
        if (port == null || !port.present) return false;
        var level = port.address.level(server);
        return level != null && level.hasChunkAt(port.address.pos())
                && level.getBlockEntity(port.address.pos()) instanceof FreightPortBlockEntity;
    }

    private static void lease(MinecraftServer server, UUID route, FreightAddress address, int radius) {
        var level = address.level(server);
        if (level == null) return;
        level.getChunkSource().addRegionTicket(FREIGHT, new ChunkPos(address.pos()), radius, route);
        // Vanilla stops ticking entities and machines after 300 ticks without players
        // or persistent forced chunks. These expiring route tickets also need a wake-up.
        level.resetEmptyTime();
    }

    private static StationData.Station station(MinecraftServer server, Route route, FreightPort source, FreightPort destination, FreightAddress carrier) {
        if (source == null || destination == null || carrier == null
                || !carrier.dimension().equals(Level.OVERWORLD)) return null;
        boolean fromOrbit = !source.address.dimension().equals(Level.OVERWORLD);
        FreightAddress orbit = fromOrbit ? source.address : destination.address;
        FreightAddress ground = fromOrbit ? destination.address : source.address;
        if (!ground.dimension().equals(Level.OVERWORLD) || !orbit.dimension().equals(StationService.host(server))) return null;
        if (!ground.pos().closerThan(carrier.pos(), 96)) return null;
        var station = StationData.get(server).at(orbit.pos().getX(), orbit.pos().getZ());
        if (station == null || !station.canAccessCargo(route.owner) || !station.orbiting("earth")
                || station.status != StationData.Status.READY || !orbit.pos().closerThan(station.anchor(), 128)) return null;
        if (route.transport == Transport.ELEVATOR) {
            return station.isElevator() && carrier.pos().equals(station.elevatorGround()) ? station : null;
        }
        return !station.isElevator() ? station : null;
    }

    private boolean dispatchEnabled(Route route, Order order) {
        return route.enabled || order.id.equals(requestedRoute.get(route.destination));
    }

    private void runRocket(MinecraftServer server, Route route, Order order) {
        var level = order.assigned == null ? null : order.assigned.level(server);
        if (level == null || !level.hasChunkAt(order.assigned.pos())
                || !(MetaMachine.getMachine(level, order.assigned.pos()) instanceof HvGroundMachine pad) || !pad.isFormed()
                || !TelemetryAssets.controls(level, order.assigned.pos(), route.owner)) {
            state(route, "carrier_offline");
            return;
        }
        if (order.phase != Phase.RESERVED) {
            if (pad.craft() == null && pad.freightMissing(order.ship)) {
                if (order.phase == Phase.FLYING && order.fromOrbit) {
                    order.phase = Phase.REFUND;
                    setDirty();
                } else close(route, order, "flight_failed");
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
            var ready = station(server, route, ports.get(order.source), ports.get(order.route), order.assigned);
            if (ready == null || !ready.id.equals(order.station)) {
                order.phase = Phase.REFUND;
                setDirty();
                return;
            }
            var ship = pad.craft();
            if (ship == null) ship = pad.assembleFreight(route.owner, order.station);
            else if (!route.owner.equals(ship.owner()) || !order.station.equals(ship.stationId())
                    || ship.missionPurpose() != cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose.FREIGHT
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

    private void runElevator(MinecraftServer server, Route route, Order order) {
        if (!dispatchEnabled(route, order) && order.phase == Phase.RESERVED && order.lane < 0) {
            state(route, "paused");
            return;
        }
        var station = StationData.get(server).station(order.station);
        if (station == null || !station.isElevator() || !station.owns(route.owner) || station.status != StationData.Status.READY) {
            state(route, "carrier_offline");
            return;
        }
        var trips = ElevatorTrips.get(server);
        var ground = server.overworld();
        var from = order.fromOrbit ? ElevatorTrips.Dock.ORBIT : ElevatorTrips.Dock.GROUND;
        var to = order.fromOrbit ? ElevatorTrips.Dock.GROUND : ElevatorTrips.Dock.ORBIT;
        if (order.lane < 0) {
            order.lane = trips.reserveFreight(station, order.id, from);
            if (order.lane < 0) {
                state(route, "carrier_busy");
                return;
            }
            setDirty();
        }
        if (order.phase == Phase.RESERVED) {
            if (trips.freightAt(ground, station, order.lane, order.id, from)) {
                if (dispatchEnabled(route, order) && trips.moveFreight(server, station, order.lane, order.id, from)) {
                    order.phase = Phase.FLYING;
                    state(route, "in_transit");
                    setDirty();
                }
            } else if (dispatchEnabled(route, order) && trips.freightAt(ground, station, order.lane, order.id, to)) {
                trips.moveFreight(server, station, order.lane, order.id, to);
            }
        } else if (trips.freightAt(ground, station, order.lane, order.id, to)
                && (order.phase == Phase.DELIVERED || deliver(server, route, order))) {
            trips.releaseFreight(station, order.lane, order.id);
            close(route, order, "delivered");
        }
    }

    private Order order(HvRocketEntity rocket) {
        var order = orders.get(byShip.get(rocket.getUUID()));
        return order != null && order.station.equals(rocket.stationId())
                && routes.get(order.route).owner.equals(rocket.owner()) ? order : null;
    }

    public boolean permitsLaunch(MinecraftServer server, HvRocketEntity rocket) {
        var order = order(rocket);
        if (order == null || order.phase != Phase.RESERVED) return false;
        var route = routes.get(order.route);
        var station = station(server, route, ports.get(order.source), ports.get(order.route), order.assigned);
        return dispatchEnabled(route, order) && station != null && station.id.equals(order.station)
                && ports.get(order.source).authorizes(route.owner)
                && online(server, ports.get(order.source)) && online(server, ports.get(order.route));
    }

    public double launchPayload(HvRocketEntity rocket) {
        var order = order(rocket);
        return order == null ? Double.POSITIVE_INFINITY : order.fromOrbit ? HvCargo.BUS_MASS : order.payload();
    }

    public void launched(HvRocketEntity rocket) {
        var order = order(rocket);
        if (order == null) return;
        order.phase = Phase.FLYING;
        state(routes.get(order.route), "in_transit");
        setDirty();
    }

    public void held(HvRocketEntity rocket) {
        var order = order(rocket);
        if (order != null && order.phase == Phase.FLYING && !rocket.computer().verifiedFlight()
                && rocket.transfers() == 0) {
            order.phase = Phase.RESERVED;
            setDirty();
        }
    }

    /** Called at the existing hard dock, on the server, while this C-20 is in orbit. */
    public boolean docked(MinecraftServer server, HvRocketEntity rocket) {
        var order = order(rocket);
        if (order == null) return true;
        var route = routes.get(order.route);
        if (order.phase == Phase.FLYING) {
            if (order.fromOrbit) {
                var source = ports.get(order.source);
                if (!online(server, source) || !source.authorizes(route.owner)
                        || !rocket.computer().hasReturnReserve(order.payload())) {
                    state(route, "returning_without_cargo");
                    return true;
                }
                var destination = ports.get(order.route);
                if (destination != null && destination.authorizes(route.owner) && destination.address.dimension().equals(Level.OVERWORLD)) {
                    var dock = ReturnDock.find(destination.address.level(server), destination, route.owner, null);
                    if (dock != null) rocket.selectFreightDock(dock.getPos(), dock.landing());
                }
                order.phase = Phase.RETURNING;
                cn.minerealms.ImmersiveAstra.hv.HvProgramData.get(server).completeOperation(rocket.missionId());
                state(route, "returning");
                setDirty();
            } else {
                if (!deliver(server, route, order)) return false;
                cn.minerealms.ImmersiveAstra.hv.HvProgramData.get(server).completeOperation(rocket.missionId());
            }
        }
        if (order.phase == Phase.RETURNING || order.phase == Phase.DELIVERED) {
            rocket.computer().setOrbitalCargo(order.phase == Phase.RETURNING ? order.payload() : HvCargo.BUS_MASS);
        }
        return true;
    }

    public boolean recovered(MinecraftServer server, HvRocketEntity rocket) {
        var order = order(rocket);
        if (order == null) return true;
        var route = routes.get(order.route);
        if (order.phase == Phase.RETURNING) {
            boolean unloaded = rocket.freightDock() == null ? deliver(server, route, order) : unloadAtDock(server, rocket);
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

    public boolean unloadAtDock(MinecraftServer server, HvRocketEntity rocket) {
        var order = order(rocket);
        if (order == null || order.phase == Phase.DELIVERED) return true;
        if (order.phase != Phase.RETURNING || !rocket.landedAtFreightDock()) return false;
        var route = routes.get(order.route);
        var port = ports.get(order.route);
        ReturnDockMachine dock = null;
        if (port != null && port.authorizes(route.owner)) {
            dock = ReturnDock.find(port.address.level(server), port, route.owner, rocket.freightDock());
        }
        if (dock == null || !rocket.blockPosition().equals(dock.landing())) {
            state(route, "return_dock_waiting");
            return false;
        }
        return deliver(server, route, order, dock);
    }

    public void lost(HvRocketEntity rocket) {
        var order = order(rocket);
        if (order == null) return;
        var route = routes.get(order.route);
        if (order.phase == Phase.RESERVED || order.phase == Phase.FLYING && order.fromOrbit) {
            order.phase = Phase.REFUND;
            refund(route, order);
            setDirty();
        } else close(route, order, "flight_failed");
    }

    private boolean deliver(MinecraftServer server, Route route, Order order) {
        return deliver(server, route, order, null);
    }

    private boolean deliver(MinecraftServer server, Route route, Order order, ReturnDockMachine dock) {
        var destination = ports.get(order.route);
        if (!online(server, destination) || !order.fits(destination)) {
            state(route, "waiting_unload");
            return false;
        }
        if (dock != null && !dock.payForUnload()) {
            state(route, "return_dock_waiting");
            return false;
        }
        order.deposit(destination);
        var request = shipments.get(order.id);
        if (request != null) request.received = true;
        route.delivered += order.amount();
        route.trips++;
        order.phase = Phase.DELIVERED;
        state(route, "received");
        setDirty();
        return true;
    }

    private void refund(Route route, Order order) {
        var source = ports.get(order.source);
        if (source == null || !source.present || !order.fits(source)) {
            state(route, "waiting_refund");
            return;
        }
        order.deposit(source);
        close(route, order, "returned_to_source");
    }

    private void close(Route route, Order order, String status) {
        orders.remove(order.route, order);
        if (order.ship != null) byShip.remove(order.ship);
        var request = shipments.get(order.id);
        if (request != null) closeShipment(request, status);
        state(route, status);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var portList = new ListTag();
        for (var port : ports.values()) portList.add(port.save());
        var routeList = new ListTag();
        for (var route : routes.values()) routeList.add(route.save());
        var orderList = new ListTag();
        for (var order : orders.values()) orderList.add(order.save());
        tag.put("Ports", portList);
        tag.put("Routes", routeList);
        tag.put("Orders", orderList);
        var receipts = new ListTag();
        shipments.values().forEach(shipment -> receipts.add(shipment.save()));
        tag.put("Shipments", receipts);
        return tag;
    }

    private static FreightData load(CompoundTag tag) {
        var data = new FreightData();
        for (Tag entry : tag.getList("Ports", Tag.TAG_COMPOUND)) {
            var port = FreightPort.read((CompoundTag) entry, data::setDirty);
            if (port == null) continue;
            data.ports.put(port.id, port);
            if (port.present) data.byAddress.put(port.address, port.id);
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
            route.transport = "ELEVATOR".equals(node.getString("Transport")) ? Transport.ELEVATOR : Transport.ROCKET;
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
            route.waitSeconds = Math.max(0, node.getInt("Wait"));
            route.shortageSince = node.getLong("ShortageSince");
            route.delivered = node.getLong("Delivered");
            route.trips = node.getLong("Trips");
            route.replenishing = node.getBoolean("Replenishing");
            route.requireSignal = node.getBoolean("RequireSignal");
            route.enabled = node.getBoolean("Enabled");
            route.status = node.getString("Status");
            if (node.hasUUID("LastOrder")) route.lastOrder = node.getUUID("LastOrder");
            data.routes.put(route.destination, route);
        }
        for (Tag entry : tag.getList("Orders", Tag.TAG_COMPOUND)) {
            var node = (CompoundTag) entry;
            if (!node.hasUUID("Id") || !node.hasUUID("Route") || !node.hasUUID("Source") || !node.hasUUID("Station")) continue;
            var route = node.getUUID("Route");
            if (!data.routes.containsKey(route)) continue;
            var cargo = node.getList("Cargo", Tag.TAG_COMPOUND).stream()
                    .map(n -> ItemStack.of((CompoundTag) n)).filter(stack -> !stack.isEmpty()).toList();
            var order = new Order(node.getUUID("Id"), route, node.getUUID("Source"), node.getUUID("Station"),
                    node.getBoolean("FromOrbit"), cargo, FluidStack.loadFluidStackFromNBT(node.getCompound("Fluid")));
            order.assigned = node.contains("AssignedPad") ? FreightAddress.read(node.getCompound("AssignedPad")) : data.routes.get(route).carrier;
            try { order.phase = Phase.valueOf(node.getString("Phase")); }
            catch (IllegalArgumentException invalid) { order.phase = Phase.REFUND; }
            order.lane = node.getInt("Lane");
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
