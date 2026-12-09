package cn.minerealms.ImmersiveAstra.station;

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
import java.util.UUID;

/** The GT hatches hold the resources. The world save holds only the directed connections. */
public final class StationHatchRelay extends SavedData {
    private static final String SOURCE_TAG = "ImmersiveAstraRelaySource";
    private static final String DATA_ID = "immersiveastra_hatch_relays";
    private static final int MAX_LINKS = 2048;
    private static final int MAX_LINKS_PER_OWNER = 64;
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
        StationHatchRelay data = get(level.getServer());
        ItemStack stick = event.getItemStack();
        Endpoint oldSource = pendingSource(stick);
        Link existing = data.occupied.get(port.endpoint().address());
        if (existing != null) {
            if (oldSource == null && existing.owner().equals(player.getUUID())
                    && existing.network().equals(port.authority().relayNetwork())) {
                data.remove(existing);
                message(player, "removed");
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
        if (data.occupied.containsKey(oldSource.address())) {
            message(player, "busy");
            return;
        }
        if (data.links.size() >= MAX_LINKS || data.links.values().stream()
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

    @SubscribeEvent
    public static void transfer(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        int now = server.getTickCount();
        boolean logisticsTick = now % LOGISTICS_INTERVAL == 0;
        StationHatchRelay data = get(server);
        if (now % 20 == 0) {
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
            Port target = port(server, link.target());
            if (target == null || !target.enabled() || target.direction() != IO.OUT || target.kind() != link.kind()
                    || !target.authority().relayActive() || !link.owner().equals(target.authority().relayOwner())
                    || !link.network().equals(target.authority().relayNetwork())) continue;
            if (now % 20 == 0 && link.groundCenter() != null && crossDimensionEnergy(link.source(), target)) {
                loadGround(server.overworld(), link.groundCenter(), GROUND_TICKET, link.source().address().position());
            }
            Port source = port(server, link.source());
            if (source == null || !source.enabled()
                    || source.kind() != link.kind() || !link.owner().equals(source.authority().relayOwner())
                    || !link.network().equals(source.authority().relayNetwork()) || !allows(source, target)) continue;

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
        return crossDimensionEnergy(source.endpoint(), target) && source.authority().relayGroundTicketCenter() != null;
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
        if (controllers.size() != 1 || direction != IO.IN && direction != IO.OUT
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
                        && !data.occupied.containsKey(target)) data.add(link);
            } catch (IllegalArgumentException | ResourceLocationException ignored) {
                // A malformed entry must not prevent unrelated station links from loading.
            }
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root) {
        ListTag entries = new ListTag();
        for (Link link : links.values()) entries.add(link.save());
        root.put("Links", entries);
        return root;
    }
}
