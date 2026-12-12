package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvCargo;
import cn.minerealms.ImmersiveAstra.hv.HvFlightComputer;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth;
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
    private static final int MAX_CARRIERS = 8;
    private static final int BATCH_LIMIT = HvCargo.MAX_CONSTRUCTION_ITEMS;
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

    public enum Transport { ROCKET, ELEVATOR }
    private enum Phase { RESERVED, FLYING, RETURNING, RETURN_TO_SOURCE, DELIVERED, REFUND }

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
        long unloadDeadline;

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

        void deposit(FreightPort port) {
            if (fluid.isEmpty()) port.receive(cargo);
            else port.tank.fill(fluid, FluidAction.EXECUTE);
        }

        CompoundTag save(net.minecraft.core.HolderLookup.Provider registries) {
            var n = new CompoundTag();
            n.putUUID("Id", id);
            n.putUUID("Route", route);
            n.putUUID("Source", source);
            n.putUUID("Station", station);
            n.putBoolean("FromOrbit", fromOrbit);
            n.putString("Phase", phase.name());
            n.putInt("Lane", lane);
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

    FreightPort port(FreightAddress address) {
        return ports.get(byAddress.get(address));
    }

    FreightPort port(UUID id) {
        return ports.get(id);
    }

    FreightPort place(FreightAddress address, UUID owner, boolean sending) {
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
        var port = ports.get(byAddress.remove(address));
        if (port == null) return;
        port.present = false;
        port.accessEpoch++;
        setDirty();
        if (port.sealed) return;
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
        if (factoryStock(hatch, level) != null) remove(level, address);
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
                || !(level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile)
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
        if (orders.values().stream().anyMatch(order -> order.source.equals(port.id) || order.route.equals(port.id))) return true;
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
        var red = new java.util.LinkedHashSet<BlockPos>();
        var green = new java.util.LinkedHashSet<BlockPos>();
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
            FreightSignal.inspect(level, bus.address.pos(), FreightBlocks.RED_WIRE.get(), red, endpoint);
            if (!bus.sending) FreightSignal.inspect(level, bus.address.pos(), FreightBlocks.GREEN_WIRE.get(), green, endpoint);
        }
        red.stream().filter(pos -> pos.closerThan(origin, 96)).forEach(pos -> mark.accept(pos, "red"));
        green.stream().filter(pos -> pos.closerThan(origin, 96)).forEach(pos -> mark.accept(pos, "green"));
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

    /** Reads a receipt recorded by an old save without performing another stock transfer. */
    @Deprecated(forRemoval = true)
    public String handoff(MinecraftServer server, UUID center, UUID actor, UUID operation, UUID sourceId,
                          UUID targetId, String material, int amount) {
        var filter = FreightFilter.parse(material);
        if (filter == null || amount < 1 || amount > FreightPort.TANK) return "handoff_invalid";
        var previous = handoffs.get(operation);
        if (previous == null) return "physical_transport_required";
        return previous.equals(new HandoffReceipt(center, actor, sourceId, targetId, filter.toString(), amount,
                previous.completedAt)) ? "accepted" : "handoff_invalid";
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
        return station(server, candidate, source, destination, carrier) != null;
    }

    boolean link(FreightPort source, FreightPort destination, UUID owner, FreightAddress carrier, Transport transport) {
        return link(source, destination, owner, carrier, transport, false);
    }

    boolean link(FreightPort source, FreightPort destination, UUID owner, FreightAddress carrier, Transport transport, boolean backup) {
        if (source == null || destination == null || !source.present || !destination.present || !source.sending
                || destination.sending || !source.authorizes(owner) || !destination.owner.equals(owner)
                || !routePortsMatch(source, destination)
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
        var destination = ports.get(receiver);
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
        var shipment = new Shipment(operation, route, amount,
                server.overworld().getGameTime() + Math.max(20, Math.min(ttl, 72_000)));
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
        if (order != null && order.phase != Phase.RESERVED) return false;
        closeShipment(request, reason);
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
        return new ShipmentView(shipment.status, shipment.amount, shipment.received, shipment.closed, shipment.vehicle);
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
                receipt.received && owner.equals(receipt.owner) && vehicle.equals(receipt.vehicle));
    }

    private static int capacity(MinecraftServer server, Route route, List<FreightAddress> carriers) {
        if (route.transport == Transport.ELEVATOR) return route.filter.fluid() ? FreightPort.TANK : BATCH_LIMIT;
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
            if (!port.present || !port.authorizes(actor) || !port.address.dimension().equals(cn.minerealms.ImmersiveAstra.space.SpaceRuntime.SPACE)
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
        if (event.getServer().getTickCount() % 20 == 0) {
            get(event.getServer()).update(event.getServer());
        }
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
        if (request != null && (order == null || order.phase == Phase.RESERVED)
                && (now >= request.expires || route.transport != request.transport
                || !Objects.equals(route.filter, request.filter) || route.carrier == null
                || destination == null || !destination.present)) {
            stopDispatch(server, route, request, now >= request.expires ? "request_expired" : "configuration_changed");
            return;
        }
        if (destination == null || !destination.present && order == null) {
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
            if (source == null || !source.present || !source.authorizes(route.owner) || !routePortsMatch(source, destination)) continue;
            lease(server, route.destination, source.address, 2);
            if (!online(server, source)) continue;
            if (!FreightIntegration.available(server, source)) {
                networkOffline = true;
                continue;
            }
            if (FreightIntegration.sameNetwork(server, source, destination)) continue;
            var candidates = new ArrayList<FreightAddress>();
            StationService station = null;
            for (var pad : route.carriers()) {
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
            if (station == null) continue;
            int wanted = request == null
                    ? (int) Math.min(capacity(server, route, candidates), Math.min(route.maxBatch, route.target - count)) : request.amount;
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
                    && now - route.shortageSince < route.waitSeconds * 20L) continue;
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
                && MetaMachine.getMachine(level, address.pos()) instanceof LaunchComplexMachine pad
                && pad.freightCarrier() && pad.isFormed()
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
                        || !(MetaMachine.getMachine(level, carrier.pos()) instanceof LaunchComplexMachine machine)) yield 0;
                yield machine.freightFuel();
            }
        };
    }

    private static boolean online(MinecraftServer server, FreightPort port) {
        if (port == null || !port.present) return false;
        var level = port.address.level(server);
        if (level == null || !level.hasChunkAt(port.address.pos())) return false;
        if (port.industrial.isEmpty()) return level.getBlockEntity(port.address.pos()) instanceof FreightPortBlockEntity;
        return MetaMachine.getMachine(level, port.address.pos()) instanceof StationCustodyHatch hatch
                && port.industrial.equals(hatch.materialPort()) && hatch.eligible(port.owner);
    }

    private static void lease(MinecraftServer server, UUID route, FreightAddress address, int radius) {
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

    private static StationService station(MinecraftServer server, Route route, FreightPort source, FreightPort destination, FreightAddress carrier) {
        if (source == null || destination == null || carrier == null
                || !carrier.dimension().equals(Level.OVERWORLD)) return null;
        boolean fromOrbit = !source.address.dimension().equals(Level.OVERWORLD);
        FreightAddress orbit = fromOrbit ? source.address : destination.address;
        FreightAddress ground = fromOrbit ? destination.address : source.address;
        if (!ground.dimension().equals(Level.OVERWORLD) || !orbit.dimension().equals(cn.minerealms.ImmersiveAstra.space.SpaceRuntime.SPACE)) return null;
        if (!ground.pos().closerThan(carrier.pos(), 96)) return null;
        var station = stationAt(server, orbit);
        if (station == null || !station.canAccessCargo(route.owner) || !station.orbiting("earth")
                || !station.ready() || !orbit.pos().closerThan(station.anchor(), 128)) return null;
        if (route.transport == Transport.ELEVATOR) {
            return station.owns(route.owner) && ElevatorRoutes.paired(server, station, carrier.pos()) ? station : null;
        }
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

    private void runRocket(MinecraftServer server, Route route, Order order) {
        var level = order.assigned == null ? null : order.assigned.level(server);
        if (level == null || !level.hasChunkAt(order.assigned.pos())
                || !(MetaMachine.getMachine(level, order.assigned.pos()) instanceof LaunchComplexMachine pad) || !pad.isFormed()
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

    private void runElevator(MinecraftServer server, Route route, Order order) {
        if (!dispatchEnabled(route, order) && order.phase == Phase.RESERVED) {
            state(route, "paused");
            return;
        }
        var station = StationSystems.byId(server, order.station);
        if (station == null || !station.owns(route.owner) || !station.ready() || !station.orbiting("earth")
                || order.assigned == null || !ElevatorRoutes.paired(server, station, order.assigned.pos())) {
            state(route, "carrier_offline");
            return;
        }
        if (order.phase == Phase.RESERVED) {
            order.lane = ElevatorRoutes.dispatchOrder(server, station, order.assigned.pos(), order.id, !order.fromOrbit);
            if (order.lane < 0) {
                state(route, "carrier_busy");
                return;
            }
            if (!ElevatorRoutes.loadedLeg(server, order.id, !order.fromOrbit)) {
                state(route, "carrier_busy");
                setDirty();
                return;
            }
            order.phase = Phase.FLYING;
            state(route, "in_transit");
            setDirty();
        } else if (ElevatorRoutes.arrived(server, station, order.id, order.lane, !order.fromOrbit)
                && (order.phase == Phase.DELIVERED || deliver(server, route, order))) {
            ElevatorRoutes.releaseOrder(server, order.id);
            close(route, order, "delivered");
        }
    }

    private Order order(FlightRocket rocket) {
        var order = orders.get(byShip.get(rocket.getUUID()));
        return order != null && order.station.equals(rocket.stationId())
                && routes.get(order.route).owner.equals(rocket.owner()) ? order : null;
    }

    public boolean permitsLaunch(MinecraftServer server, FlightRocket rocket) {
        var order = order(rocket);
        if (order == null || order.phase != Phase.RESERVED) return false;
        var route = routes.get(order.route);
        var station = station(server, route, ports.get(order.source), ports.get(order.route), order.assigned);
        var shipment = shipments.get(order.id);
        return (shipment == null || !shipment.closed && server.overworld().getGameTime() < shipment.expires)
                && dispatchEnabled(route, order) && station != null && station.id.equals(order.station)
                && ports.get(order.source).authorizes(route.owner)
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
        if (order.phase != Phase.RETURNING || !rocket.landedAtFreightDock()) return false;
        var route = routes.get(order.route);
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
        if (order.phase == Phase.RESERVED || order.phase == Phase.FLYING && order.fromOrbit) {
            order.phase = Phase.REFUND;
            refund(route, order);
            setDirty();
        } else close(route, order, "flight_failed");
    }

    private boolean deliver(MinecraftServer server, Route route, Order order) {
        return deliver(server, route, order, null, null);
    }

    private boolean deliver(MinecraftServer server, Route route, Order order, ReturnDockMachine dock, UUID mission) {
        var destination = ports.get(order.route);
        if (!online(server, destination) || !order.fits(destination)) {
            state(route, !online(server, destination) ? "destination_offline" : "destination_full");
            return false;
        }
        if (dock != null && !dock.payForUnload()) {
            state(route, "return_dock_waiting");
            return false;
        }
        order.deposit(destination);
        if (mission != null) receipt(mission, route.owner, true);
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
        tag.put("Routes", routeList);
        tag.put("Orders", orderList);
        var receipts = new ListTag();
        shipments.values().forEach(shipment -> receipts.add(shipment.save()));
        tag.put("Shipments", receipts);
        var handoffList = new ListTag();
        handoffs.forEach((operation, receipt) -> handoffList.add(receipt.save(operation)));
        tag.put("Handoffs", handoffList);
        return tag;
    }

    private static FreightData load(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        var data = new FreightData();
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
                    .map(n -> ItemStack.parseOptional(registries, (CompoundTag) n)).filter(stack -> !stack.isEmpty()).toList();
            var order = new Order(node.getUUID("Id"), route, node.getUUID("Source"), node.getUUID("Station"),
                    node.getBoolean("FromOrbit"), cargo, FluidStack.parseOptional(registries, node.getCompound("Fluid")));
            order.assigned = node.contains("AssignedPad") ? FreightAddress.read(node.getCompound("AssignedPad")) : data.routes.get(route).carrier;
            try { order.phase = Phase.valueOf(node.getString("Phase")); }
            catch (IllegalArgumentException invalid) { order.phase = Phase.REFUND; }
            order.lane = node.getInt("Lane");
            order.unloadDeadline = node.getLong("UnloadDeadline");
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
