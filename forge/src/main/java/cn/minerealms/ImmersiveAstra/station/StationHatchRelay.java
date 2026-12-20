package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.ResourceLocationException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The GT hatches hold the resources. The world save holds only the directed connections. */
public final class StationHatchRelay extends SavedData {
    private static final String SOURCE_TAG = "ImmersiveAstraRelaySource";
    private static final String CONTROLLER_TAG = "ImmersiveAstraRelayController";
    private static final String DATA_ID = "immersiveastra_hatch_relays";
    private static final int MAX_LINKS = 2048;
    private static final int MAX_LINKS_PER_OWNER = 64;
    private static final int PORTS_PER_CONTROLLER = 32;
    private static final int LOGISTICS_INTERVAL = 4;
    private static final int PAIRING_TICKS = 2400;
    // Distance two keeps the 3x3 chunks of the ground terminal block-ticking.
    private static final int TICKET_DISTANCE = 2;
    private static final TicketType<UUID> PAIRING_TICKET =
            TicketType.create("immersiveastra_relay_pairing", Comparator.<UUID>naturalOrder(), PAIRING_TICKS);
    private static final TicketType<BlockPos> GROUND_TICKET =
            TicketType.create("immersiveastra_relay_ground", Comparator.<BlockPos>naturalOrder(), 80);

    private final Map<Address, Link> links = new LinkedHashMap<>();
    private final Map<Address, Link> occupied = new LinkedHashMap<>();
    private final Map<UUID, Pairing> pairings = new LinkedHashMap<>();
    private final Map<Address, FreightCargo> freight = new LinkedHashMap<>();
    private final Map<Address, Endpoint> wallPorts = new LinkedHashMap<>();
    private final Map<Address, Endpoint> servicePorts = new LinkedHashMap<>();

    private enum Kind { ITEM, FLUID, ENERGY }

    private record Address(ResourceKey<Level> dimension, BlockPos position) {
        private void save(CompoundTag tag) {
            tag.putString("Dimension", dimension.location().toString());
            tag.putLong("Hatch", position.asLong());
        }

        private static Address read(CompoundTag tag) {
            if (!tag.contains("Hatch", Tag.TAG_LONG)) throw new IllegalArgumentException("Missing hatch position");
            return new Address(ResourceKey.create(Registries.DIMENSION,
                    ResourceLocation.parse(tag.getString("Dimension"))), BlockPos.of(tag.getLong("Hatch")));
        }
    }

    private record Endpoint(Address address, BlockPos controller, ResourceLocation definition) {
        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            address.save(tag);
            tag.putLong("Controller", controller.asLong());
            tag.putString("Definition", definition.toString());
            return tag;
        }

        private static Endpoint read(CompoundTag tag) {
            if (!tag.contains("Controller", Tag.TAG_LONG)) throw new IllegalArgumentException("Missing controller position");
            return new Endpoint(Address.read(tag), BlockPos.of(tag.getLong("Controller")),
                    ResourceLocation.parse(tag.getString("Definition")));
        }
    }

    private record Link(UUID owner, UUID network, Endpoint source, Endpoint target, Kind kind, BlockPos groundCenter) {
        private boolean crossesOrbit() {
            return !source.address().dimension().equals(target.address().dimension());
        }

        private UUID manifestId() {
            return UUID.nameUUIDFromBytes((network + " " + source.address()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Owner", owner);
            tag.putUUID("Network", network);
            tag.put("Source", source.save());
            tag.put("Target", target.save());
            tag.putString("Kind", kind.name());
            if (groundCenter != null) tag.putLong("GroundCenter", groundCenter.asLong());
            return tag;
        }

        private static Link read(CompoundTag tag) {
            return new Link(tag.getUUID("Owner"), tag.getUUID("Network"),
                    Endpoint.read(tag.getCompound("Source")), Endpoint.read(tag.getCompound("Target")),
                    Kind.valueOf(tag.getString("Kind")), tag.contains("GroundCenter", Tag.TAG_LONG)
                            ? BlockPos.of(tag.getLong("GroundCenter")) : null);
        }
    }

    private record Port(Endpoint endpoint, StationRelayController authority, Kind kind, IO direction,
                        MetaMachine machine, boolean enabled) {
        private long voltage() {
            if (!(machine instanceof EnergyHatchPartMachine hatch)) return 0;
            return direction == IO.IN ? hatch.energyContainer.getInputVoltage() : hatch.energyContainer.getOutputVoltage();
        }
    }

    private record Pairing(UUID owner, UUID network, Endpoint source, BlockPos groundCenter, int deadline) {}

    static boolean inTransit(MinecraftServer server, UUID network) {
        var data = get(server);
        return data.links.values().stream().anyMatch(link -> network.equals(link.network())
                && data.freight.containsKey(link.source().address()));
    }

    private static StationHatchRelay get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                StationHatchRelay::load, StationHatchRelay::new, DATA_ID);
    }

    static void init() {
        // Installed from StationMachines only when GTCEu is available.
        MinecraftForge.EVENT_BUS.register(StationHatchRelay.class);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void bind(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || event.getHand() != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()
                || !event.getItemStack().is(GTItems.TOOL_DATA_STICK.get())) return;
        ServerLevel level = player.serverLevel();
        StationHatchRelay data = get(level.getServer());
        ItemStack stick = event.getItemStack();
        var clicked = MetaMachine.getMachine(level, event.getPos());
        if (clicked instanceof StationRelayController authority && authority.relayActive()
                && player.getUUID().equals(authority.relayOwner())) {
            var selected = new CompoundTag();
            new Address(level.dimension(), event.getPos()).save(selected);
            stick.getOrCreateTag().put(CONTROLLER_TAG, selected);
            stick.removeTagKey(SOURCE_TAG);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            message(player, "controller_saved");
            return;
        }
        CompoundTag selected = stick.getTagElement(CONTROLLER_TAG);
        if (selected != null && supported(clicked)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            data.assignWallPort(level, event.getPos(), clicked, selected, player);
            stick.removeTagKey(CONTROLLER_TAG);
            return;
        }
        Port port = port(level, event.getPos());
        if (port == null) return;

        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (!player.getUUID().equals(port.authority().relayOwner())) {
            message(player, "not_owner");
            return;
        }
        if (!port.authority().relayActive() || port.authority().relayNetwork() == null) {
            message(player, "inactive");
            return;
        }
        if (player.getOffhandItem().is(cn.minerealms.ImmersiveAstra.lunar.LunarContent.SUPPLY_CARTRIDGE.get())) {
            data.toggleServicePort(player, port);
            return;
        }
        if (data.servicePorts.containsKey(port.endpoint().address())) {
            message(player, "service_only");
            return;
        }
        Endpoint oldSource = pendingSource(stick);
        Link existing = data.occupied.get(port.endpoint().address());
        if (existing != null) {
            if (oldSource == null && existing.owner().equals(player.getUUID())
                    && existing.network().equals(port.authority().relayNetwork())) {
                if (data.freight.containsKey(existing.source().address())) {
                    message(player, "freight_pending");
                } else {
                    data.remove(existing);
                    message(player, "removed");
                }
            } else {
                message(player, "busy");
            }
            return;
        }
        if (port.direction() == IO.IN) {
            stick.getOrCreateTag().put(SOURCE_TAG, port.endpoint().save());
            data.clearPairing(level.getServer(), player.getUUID());
            BlockPos groundCenter = port.authority().relayGroundTicketCenter();
            if (port.kind() == Kind.ENERGY && level.dimension().equals(Level.OVERWORLD) && groundCenter != null) {
                Pairing pairing = new Pairing(player.getUUID(), port.authority().relayNetwork(),
                        port.endpoint(), groundCenter, level.getServer().getTickCount() + PAIRING_TICKS);
                data.pairings.put(pairing.owner(), pairing);
                loadGround(level, pairing.groundCenter(), PAIRING_TICKET, pairing.owner());
            }
            message(player, "source_saved");
            return;
        }
        if (oldSource == null) {
            message(player, "source_first");
            return;
        }
        Port source = port(level.getServer(), oldSource);
        if (source == null && !oldSource.address().dimension().equals(level.dimension())
                && data.requestRemotePort(level.getServer(), oldSource, port.authority().relayNetwork(), player.getUUID())) {
            message(player, "source_loading");
            return;
        }
        if (source == null && crossDimensionEnergy(oldSource, port)) {
            Pairing pairing = data.pairings.get(player.getUUID());
            if (pairing != null && pairing.source().equals(oldSource)
                    && pairing.network().equals(port.authority().relayNetwork())
                    && pairing.deadline() - level.getServer().getTickCount() > 0) {
                loadGround(level.getServer().overworld(), pairing.groundCenter(), PAIRING_TICKET, pairing.owner());
                message(player, "source_loading");
            } else if (data.prepareRegisteredGround(level.getServer(), player.getUUID(), oldSource,
                    port.authority().relayNetwork())) {
                message(player, "source_loading");
            } else {
                message(player, "source_unloaded");
            }
            return;
        }
        if (source == null || !player.getUUID().equals(source.authority().relayOwner())
                || !allows(source, port)) {
            message(player, "incompatible");
            return;
        }
        if (data.occupied.containsKey(oldSource.address()) || data.servicePorts.containsKey(oldSource.address())) {
            message(player, "busy");
            return;
        }
        if (data.links.size() >= MAX_LINKS || !data.withinPortLimit(oldSource, port.endpoint()) || data.links.values().stream()
                .filter(link -> link.owner().equals(player.getUUID())).count() >= MAX_LINKS_PER_OWNER) {
            message(player, "limit");
            return;
        }
        BlockPos groundCenter = crossDimensionEnergy(oldSource, port) ? source.authority().relayGroundTicketCenter() : null;
        data.add(new Link(player.getUUID(), port.authority().relayNetwork(), oldSource, port.endpoint(), port.kind(), groundCenter));
        data.setDirty();
        if (groundCenter != null) {
            loadGround(level.getServer().overworld(), groundCenter, GROUND_TICKET, oldSource.address().position());
        }
        data.clearPairing(level.getServer(), player.getUUID());
        stick.removeTagKey(SOURCE_TAG);
        message(player, "bound");
    }

    private Set<Address> configuredPorts(Endpoint endpoint) {
        Set<Address> addresses = new java.util.HashSet<>();
        wallPorts.values().stream().filter(port -> sameController(port, endpoint)).map(Endpoint::address).forEach(addresses::add);
        servicePorts.values().stream().filter(port -> sameController(port, endpoint)).map(Endpoint::address).forEach(addresses::add);
        for (var link : links.values()) {
            if (sameController(link.source(), endpoint)) addresses.add(link.source().address());
            if (sameController(link.target(), endpoint)) addresses.add(link.target().address());
        }
        return addresses;
    }

    private void toggleServicePort(ServerPlayer player, Port port) {
        var endpoint = port.endpoint();
        var station = StationData.get(player.server).station(port.authority().relayNetwork());
        if (station == null || station.archived || !station.isElevator() || port.direction() != IO.IN
                || !endpoint.address().dimension().equals(StationService.host(player.server))
                || occupied.containsKey(endpoint.address())) {
            message(player, "service_invalid");
            return;
        }
        if (servicePorts.remove(endpoint.address()) != null) {
            setDirty();
            message(player, "service_removed");
            return;
        }
        var configured = configuredPorts(endpoint);
        configured.add(endpoint.address());
        if (configured.size() > PORTS_PER_CONTROLLER) {
            message(player, "limit");
            return;
        }
        servicePorts.put(endpoint.address(), endpoint);
        setDirty();
        message(player, "service_bound");
    }

    private boolean withinPortLimit(Endpoint first, Endpoint second) {
        var ports = configuredPorts(first);
        ports.add(first.address());
        if (sameController(first, second)) {
            ports.add(second.address());
            return ports.size() <= PORTS_PER_CONTROLLER;
        }
        var targets = configuredPorts(second);
        targets.add(second.address());
        return ports.size() <= PORTS_PER_CONTROLLER && targets.size() <= PORTS_PER_CONTROLLER;
    }

    private static boolean supported(MetaMachine machine) {
        return machine != null && (machine.getClass() == ItemBusPartMachine.class || machine.getClass() == FluidHatchPartMachine.class
                || machine.getClass() == EnergyHatchPartMachine.class);
    }

    private void assignWallPort(ServerLevel level, BlockPos pos, MetaMachine hatch, CompoundTag selection, ServerPlayer player) {
        Address controller;
        try {
            controller = Address.read(selection);
        } catch (IllegalArgumentException | ResourceLocationException malformed) {
            message(player, "incompatible");
            return;
        }
        if (!level.dimension().equals(controller.dimension()) || !level.hasChunkAt(controller.position())
                || !(MetaMachine.getMachine(level, controller.position()) instanceof StationRelayController authority)
                || !player.getUUID().equals(authority.relayOwner()) || !authority.acceptsWallPort(pos)) {
            message(player, "incompatible");
            return;
        }
        var address = new Address(level.dimension(), pos.immutable());
        var old = wallPorts.get(address);
        if (old != null || occupied.containsKey(address)) {
            if (old != null && old.controller().equals(controller.position())
                    && !occupied.containsKey(address) && !servicePorts.containsKey(address)) {
                wallPorts.remove(address);
                setDirty();
                message(player, "wall_removed");
            } else {
                message(player, "busy");
            }
            return;
        }
        if (!((IMultiPart) hatch).getControllers().isEmpty() || !inWall(level, pos, hatch.getFrontFacing())) {
            message(player, "wall_required");
            return;
        }
        var port = new Endpoint(address, controller.position(), hatch.getDefinition().getId());
        if (configuredPorts(port).size() >= PORTS_PER_CONTROLLER || wallPorts.size() >= MAX_LINKS * 2) {
            message(player, "limit");
            return;
        }
        wallPorts.put(address, port);
        setDirty();
        message(player, "wall_bound");
    }

    /** Registers a same-station route between preinstalled, standalone material hatches. */
    static boolean linkWallPair(ServerLevel level, ServerPlayer player, StationMachine core, BlockPos from, BlockPos to) {
        if (!core.relayActive() || !player.getUUID().equals(core.relayOwner()) || core.relayNetwork() == null) return false;
        var data = get(level.getServer());
        var source = standaloneMaterialPort(level, core, from);
        var target = standaloneMaterialPort(level, core, to);
        if (source == null || target == null || !allows(source, target)) return false;

        var input = source.endpoint().address();
        var output = target.endpoint().address();
        var link = new Link(player.getUUID(), core.relayNetwork(), source.endpoint(), target.endpoint(), source.kind(), null);
        if (link.equals(data.links.get(input))) return true;
        if (data.occupied.containsKey(input) || data.occupied.containsKey(output)
                || data.servicePorts.containsKey(input) || data.servicePorts.containsKey(output)
                || data.wallPorts.containsKey(input) || data.wallPorts.containsKey(output)
                || data.wallPorts.size() + 2 > MAX_LINKS * 2 || data.links.size() >= MAX_LINKS
                || !data.withinPortLimit(source.endpoint(), target.endpoint())
                || data.links.values().stream().filter(existing -> existing.owner().equals(player.getUUID())).count() >= MAX_LINKS_PER_OWNER) {
            return false;
        }
        data.wallPorts.put(input, source.endpoint());
        data.wallPorts.put(output, target.endpoint());
        data.add(link);
        data.setDirty();
        return true;
    }

    private static Port standaloneMaterialPort(ServerLevel level, StationMachine core, BlockPos position) {
        if (!level.hasChunkAt(position) || !core.acceptsWallPort(position)) return null;
        var machine = MetaMachine.getMachine(level, position);
        if (!supported(machine) || !((IMultiPart) machine).getControllers().isEmpty()
                || !inWall(level, position, machine.getFrontFacing())) return null;
        var endpoint = new Endpoint(new Address(level.dimension(), position.immutable()),
                core.getPos().immutable(), machine.getDefinition().getId());
        if (machine instanceof ItemBusPartMachine bus) {
            return new Port(endpoint, core, Kind.ITEM, bus.getInventory().getHandlerIO(), bus, bus.isWorkingEnabled());
        }
        if (machine instanceof FluidHatchPartMachine hatch) {
            return new Port(endpoint, core, Kind.FLUID, hatch.tank.getHandlerIO(), hatch, hatch.isWorkingEnabled());
        }
        return null;
    }

    private static boolean inWall(ServerLevel level, BlockPos pos, net.minecraft.core.Direction front) {
        int adjacent = 0;
        for (var side : net.minecraft.core.Direction.values()) {
            if (side.getAxis() == front.getAxis()) continue;
            var neighbor = pos.relative(side);
            if (cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal.seals(level, neighbor, side.getOpposite())) adjacent++;
        }
        return adjacent >= 2;
    }

    private static boolean sameController(Endpoint a, Endpoint b) {
        return a.address().dimension().equals(b.address().dimension()) && a.controller().equals(b.controller());
    }

    private boolean requestRemotePort(MinecraftServer server, Endpoint endpoint, UUID network, UUID owner) {
        var station = StationData.get(server).station(network);
        if (station == null || !station.owns(owner) || station.elevatorGround() == null) return false;
        var dimension = endpoint.address().dimension();
        boolean ground = dimension.equals(Level.OVERWORLD) && endpoint.controller().equals(station.elevatorGround());
        boolean orbit = dimension.equals(StationService.host(server)) && station.contains(endpoint.controller().getX(), endpoint.controller().getZ());
        if (!ground && !orbit) return false;
        keepPort(server, endpoint);
        return true;
    }

    private static void keepPort(MinecraftServer server, Endpoint endpoint) {
        var level = server.getLevel(endpoint.address().dimension());
        if (level == null) return;
        loadGround(level, endpoint.controller(), GROUND_TICKET, endpoint.address().position());
        loadGround(level, endpoint.address().position(), GROUND_TICKET, endpoint.address().position());
        level.resetEmptyTime();
    }

    @SubscribeEvent
    public static void transfer(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        int now = server.getTickCount();
        boolean logisticsTick = now % LOGISTICS_INTERVAL == 0;
        StationHatchRelay data = get(server);
        if (now % 20 == 0) {
            data.supplyStations(server);
            var pairs = data.pairings.values().iterator();
            while (pairs.hasNext()) {
                Pairing pairing = pairs.next();
                if (pairing.deadline() - now <= 0) {
                    releasePairing(server, pairing);
                    pairs.remove();
                }
            }
        }
        for (Link link : data.links.values()) {
            if (link.kind() != Kind.ENERGY && !logisticsTick) continue;
            if (link.crossesOrbit() && now % 20 == 0) {
                data.requestRemotePort(server, link.source(), link.network(), link.owner());
                data.requestRemotePort(server, link.target(), link.network(), link.owner());
            }
            Port target = port(server, link.target());
            Port source = port(server, link.source());
            if (!matches(link, target, IO.OUT)) target = null;
            if (!matches(link, source, IO.IN)) source = null;
            if (link.crossesOrbit() && link.kind() != Kind.ENERGY) {
                data.transferFreight(server, link, source, target);
                continue;
            }
            if (target != null && now % 20 == 0 && link.groundCenter() != null && crossDimensionEnergy(link.source(), target)) {
                loadGround(server.overworld(), link.groundCenter(), GROUND_TICKET, link.source().address().position());
            }
            if (source == null || target == null || !allows(source, target)) continue;

            switch (link.kind()) {
                case ITEM -> HatchRelayTransfer.items(((ItemBusPartMachine) source.machine()).getInventory(),
                        ((ItemBusPartMachine) target.machine()).getInventory());
                case FLUID -> HatchRelayTransfer.fluid(((FluidHatchPartMachine) source.machine()).tank,
                        ((FluidHatchPartMachine) target.machine()).tank);
                case ENERGY -> HatchRelayTransfer.energy(((EnergyHatchPartMachine) source.machine()).energyContainer,
                        ((EnergyHatchPartMachine) target.machine()).energyContainer);
            }
        }
    }

    private void supplyStations(MinecraftServer server) {
        var stations = StationData.get(server);
        for (var endpoint : servicePorts.values()) {
            var port = port(server, endpoint);
            if (port == null || !port.enabled() || port.direction() != IO.IN || !port.authority().relayActive()) continue;
            var station = stations.station(port.authority().relayNetwork());
            if (station == null || station.archived || !station.isElevator() || station.status != StationData.Status.READY) continue;
            switch (port.kind()) {
                case ENERGY -> {
                    var energy = ((EnergyHatchPartMachine) port.machine()).energyContainer;
                    station.energy += energy.removeEnergy(Math.max(0, (long) Math.min(10_000, station.capacity() - station.energy)));
                }
                case FLUID -> {
                    var tank = ((FluidHatchPartMachine) port.machine()).tank;
                    var oxygen = com.gregtechceu.gtceu.common.data.GTMaterials.Oxygen.getFluid(
                            Math.max(0, (int) Math.min(2_000, 18_000 - station.oxygen)));
                    if (!oxygen.isEmpty()) station.oxygen += tank.drainInternal(oxygen, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE).getAmount();
                }
                case ITEM -> {
                    var inventory = ((ItemBusPartMachine) port.machine()).getInventory();
                    for (int i = 0; i < inventory.getSlots() && StationService.canSupplyCartridge(station); i++) {
                        if (!inventory.getStackInSlot(i).is(cn.minerealms.ImmersiveAstra.lunar.LunarContent.SUPPLY_CARTRIDGE.get())) continue;
                        var cartridge = inventory.extractItemInternal(i, 1, false);
                        StationService.supplyCartridge(station, cartridge);
                        break;
                    }
                }
            }
            stations.setDirty();
        }
    }

    private static boolean matches(Link link, Port port, IO direction) {
        return port != null && port.enabled() && port.direction() == direction && port.kind() == link.kind()
                && port.authority().relayActive() && link.owner().equals(port.authority().relayOwner())
                && link.network().equals(port.authority().relayNetwork());
    }

    private void transferFreight(MinecraftServer server, Link link, Port source, Port target) {
        var station = StationData.get(server).station(link.network());
        if (station == null || station.status != StationData.Status.READY || !station.orbiting("earth")
                || !station.owns(link.owner())) return;
        var trips = ElevatorTrips.get(server);
        var manifestId = link.manifestId();
        var ground = server.overworld();
        var from = link.source().address().dimension().equals(Level.OVERWORLD) ? ElevatorTrips.Dock.GROUND : ElevatorTrips.Dock.ORBIT;
        var to = from == ElevatorTrips.Dock.GROUND ? ElevatorTrips.Dock.ORBIT : ElevatorTrips.Dock.GROUND;
        var cargo = freight.get(link.source().address());
        if (cargo == null) {
            if (source == null || target == null || !allows(source, target) || !FreightCargo.waiting(source.machine())) return;
            int lane = trips.reserveFreight(server, station, manifestId, from);
            if (lane < 0) return;
            cargo = new FreightCargo(lane);
            freight.put(link.source().address(), cargo);
            setDirty();
        }
        if (!trips.validFreightLane(station, cargo.lane, manifestId)) return;
        if (trips.freightAt(ground, station, cargo.lane, manifestId, from)) {
            if (cargo.returning) {
                if (source != null && cargo.deliver(source.machine())) setDirty();
                if (cargo.empty()) releaseFreight(trips, station, link, cargo);
                return;
            }
            if (cargo.empty()) {
                if (source != null && target != null && allows(source, target)) cargo.load(source.machine());
                if (cargo.empty()) {
                    releaseFreight(trips, station, link, cargo);
                    return;
                }
                setDirty();
            }
            if (source != null && target != null && allows(source, target)) trips.moveFreight(server, station, cargo.lane, manifestId, from);
            else { cargo.returning = true; setDirty(); }
        } else if (trips.freightAt(ground, station, cargo.lane, manifestId, to)) {
            if (cargo.empty()) {
                if (source != null && target != null && allows(source, target)) trips.moveFreight(server, station, cargo.lane, manifestId, to);
                else releaseFreight(trips, station, link, cargo);
                return;
            }
            long now = ground.getGameTime();
            if (cargo.unloadDeadline == 0) { cargo.unloadDeadline = now + 2400; setDirty(); }
            if (cargo.returning || now >= cargo.unloadDeadline) {
                if (!cargo.returning) { cargo.returning = true; setDirty(); }
                trips.moveFreight(server, station, cargo.lane, manifestId, to);
                return;
            }
            if (target != null && cargo.deliver(target.machine())) setDirty();
            if (cargo.empty()) releaseFreight(trips, station, link, cargo);
        }
    }

    private void releaseFreight(ElevatorTrips trips, StationData.Station station, Link link, FreightCargo cargo) {
        trips.releaseFreight(station, cargo.lane, link.manifestId());
        freight.remove(link.source().address());
        setDirty();
    }

    private static boolean allows(Port source, Port target) {
        if (source.direction() != IO.IN || target.direction() != IO.OUT || source.kind() != target.kind()
                || source.endpoint().address().equals(target.endpoint().address())
                || !source.authority().relayActive() || !target.authority().relayActive()) return false;
        UUID owner = source.authority().relayOwner();
        UUID network = source.authority().relayNetwork();
        if (owner == null || network == null || !owner.equals(target.authority().relayOwner())
                || !network.equals(target.authority().relayNetwork())) return false;
        if (source.kind() == Kind.ENERGY && (source.voltage() <= 0 || source.voltage() != target.voltage())) return false;
        var sourceDimension = source.endpoint().address().dimension();
        var targetDimension = target.endpoint().address().dimension();
        if (sourceDimension.equals(targetDimension)) return source.endpoint().controller().equals(target.endpoint().controller());
        var ground = sourceDimension.equals(Level.OVERWORLD) ? source : target;
        return sourceDimension.equals(Level.OVERWORLD) != targetDimension.equals(Level.OVERWORLD)
                && ground.authority().relayGroundTicketCenter() != null;
    }

    private static boolean crossDimensionEnergy(Endpoint source, Port target) {
        return target.kind() == Kind.ENERGY && target.direction() == IO.OUT
                && source.address().dimension().equals(Level.OVERWORLD)
                && !target.endpoint().address().dimension().equals(Level.OVERWORLD);
    }

    private static <T> void loadGround(ServerLevel ground, BlockPos center, TicketType<T> type, T key) {
        ground.getChunkSource().addRegionTicket(type, new ChunkPos(center), TICKET_DISTANCE, key);
    }

    private boolean prepareRegisteredGround(MinecraftServer server, UUID owner, Endpoint source, UUID network) {
        var station = StationData.get(server).station(network);
        if (station == null || !station.owns(owner) || !source.controller().equals(station.elevatorGround())) {
            return false;
        }
        var ground = server.overworld();
        BlockPos center = station.elevatorGround();
        if (ground.hasChunkAt(center)
                && MetaMachine.getMachine(ground, center) instanceof StationRelayController controller
                && owner.equals(controller.relayOwner()) && network.equals(controller.relayNetwork())) {
            BlockPos ticketCenter = controller.relayGroundTicketCenter();
            if (ticketCenter != null) center = ticketCenter;
        }
        clearPairing(server, owner);
        Pairing pairing = new Pairing(owner, network, source, center, server.getTickCount() + PAIRING_TICKS);
        pairings.put(owner, pairing);
        loadGround(ground, pairing.groundCenter(), PAIRING_TICKET, owner);
        return true;
    }

    private void clearPairing(MinecraftServer server, UUID owner) {
        Pairing pairing = pairings.remove(owner);
        if (pairing != null) releasePairing(server, pairing);
    }

    private static void releasePairing(MinecraftServer server, Pairing pairing) {
        var chunks = server.overworld().getChunkSource();
        chunks.removeRegionTicket(PAIRING_TICKET, new ChunkPos(pairing.groundCenter()), TICKET_DISTANCE, pairing.owner());
    }

    private static Port port(MinecraftServer server, Endpoint endpoint) {
        ServerLevel level = server.getLevel(endpoint.address().dimension());
        if (level == null || !level.hasChunkAt(endpoint.controller())) return null;
        Port result = port(level, endpoint.address().position());
        return result != null && endpoint.equals(result.endpoint()) ? result : null;
    }

    private static Port port(ServerLevel level, BlockPos position) {
        if (!level.hasChunkAt(position)) return null;
        MetaMachine machine = MetaMachine.getMachine(level, position);
        if (machine == null) return null;

        Kind kind;
        IO direction;
        boolean enabled;
        // Bind ordinary GT buffer hatches. Proxies such as AE stocking buses have separate transfer rules.
        if (machine.getClass() == ItemBusPartMachine.class) {
            var hatch = (ItemBusPartMachine) machine;
            kind = Kind.ITEM;
            direction = hatch.getInventory().getHandlerIO();
            enabled = hatch.isWorkingEnabled();
        } else if (machine.getClass() == FluidHatchPartMachine.class) {
            var hatch = (FluidHatchPartMachine) machine;
            kind = Kind.FLUID;
            direction = hatch.tank.getHandlerIO();
            enabled = hatch.isWorkingEnabled();
        } else if (machine.getClass() == EnergyHatchPartMachine.class) {
            var hatch = (EnergyHatchPartMachine) machine;
            kind = Kind.ENERGY;
            direction = hatch.energyContainer.getInputVoltage() > 0 ? IO.IN : IO.OUT;
            enabled = hatch.isWorkingEnabled();
        } else {
            return null;
        }
        var part = (IMultiPart) machine;
        var controllers = part.getControllers();
        if (direction != IO.IN && direction != IO.OUT) return null;
        if (controllers.isEmpty()) {
            var endpoint = get(level.getServer()).wallPorts.get(new Address(level.dimension(), position));
            if (endpoint == null || !level.hasChunkAt(endpoint.controller())
                    || !machine.getDefinition().getId().equals(endpoint.definition())
                    || !(MetaMachine.getMachine(level, endpoint.controller()) instanceof StationRelayController authority)
                    || !authority.acceptsWallPort(position) || !inWall(level, position, machine.getFrontFacing())) return null;
            return new Port(endpoint, authority, kind, direction, machine, enabled);
        }
        if (controllers.size() != 1
                || !(controllers.first() instanceof MultiblockControllerMachine controller)
                || !(controller instanceof StationRelayController authority)
                || controller.getLevel() != level || !controller.isFormed() || !controller.getParts().contains(part)
                || !level.hasChunkAt(controller.getPos())) return null;
        return new Port(new Endpoint(new Address(level.dimension(), position.immutable()),
                controller.getPos().immutable(), machine.getDefinition().getId()), authority, kind, direction, machine, enabled);
    }

    private static Endpoint pendingSource(ItemStack stick) {
        CompoundTag tag = stick.getTagElement(SOURCE_TAG);
        if (tag == null) return null;
        try {
            return Endpoint.read(tag);
        } catch (IllegalArgumentException | ResourceLocationException invalid) {
            stick.removeTagKey(SOURCE_TAG);
            return null;
        }
    }

    private static void message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("immersiveastra.relay." + key), true);
    }

    private void add(Link link) {
        links.put(link.source().address(), link);
        occupied.put(link.source().address(), link);
        occupied.put(link.target().address(), link);
    }

    private void remove(Link link) {
        links.remove(link.source().address());
        occupied.remove(link.source().address());
        occupied.remove(link.target().address());
        setDirty();
    }

    private static StationHatchRelay load(CompoundTag root) {
        StationHatchRelay data = new StationHatchRelay();
        for (Tag entry : root.getList("Links", Tag.TAG_COMPOUND)) {
            if (data.links.size() >= MAX_LINKS) break;
            try {
                Link link = Link.read((CompoundTag) entry);
                Address source = link.source().address();
                Address target = link.target().address();
                if (!source.equals(target) && !data.occupied.containsKey(source)
                        && !data.occupied.containsKey(target)) {
                    data.add(link);
                    if (link.crossesOrbit() && link.kind() != Kind.ENERGY && ((CompoundTag) entry).contains("Freight", Tag.TAG_COMPOUND)) {
                        data.freight.put(source, FreightCargo.read(((CompoundTag) entry).getCompound("Freight")));
                    }
                }
            } catch (IllegalArgumentException | ResourceLocationException ignored) {
                // A malformed entry must not prevent unrelated station links from loading.
            }
        }
        for (Tag entry : root.getList("WallPorts", Tag.TAG_COMPOUND)) {
            if (data.wallPorts.size() >= MAX_LINKS * 2) break;
            try {
                var port = Endpoint.read((CompoundTag) entry);
                data.wallPorts.putIfAbsent(port.address(), port);
            } catch (IllegalArgumentException | ResourceLocationException ignored) {
                // Other ports remain available when one saved attachment cannot be read.
            }
        }
        for (Tag entry : root.getList("ServicePorts", Tag.TAG_COMPOUND)) {
            if (data.servicePorts.size() >= MAX_LINKS * 2) break;
            try {
                var port = Endpoint.read((CompoundTag) entry);
                if (!data.occupied.containsKey(port.address())) data.servicePorts.putIfAbsent(port.address(), port);
            } catch (IllegalArgumentException | ResourceLocationException ignored) {
                // The original hatch still owns its inventory.
            }
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root) {
        ListTag entries = new ListTag();
        for (Link link : links.values()) {
            CompoundTag saved = link.save();
            var cargo = freight.get(link.source().address());
            if (cargo != null) saved.put("Freight", cargo.save());
            entries.add(saved);
        }
        root.put("Links", entries);
        ListTag ports = new ListTag();
        for (var port : wallPorts.values()) ports.add(port.save());
        root.put("WallPorts", ports);
        var services = new ListTag();
        for (var port : servicePorts.values()) services.add(port.save());
        root.put("ServicePorts", services);
        return root;
    }
}
