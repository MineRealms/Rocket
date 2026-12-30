package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.ground.GroundSystems;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationPassengerPorts;
import net.minecraft.commands.arguments.EntityArgument;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;
import java.util.UUID;
import java.util.Optional;
import net.minecraft.core.UUIDUtil;

public final class MissionControl {
    private MissionControl() {}
    public static final int OPEN = 0, TEST = 1, CREW = 2, UNLOAD = 3, CONSTRUCTION = 4;
    public record Panel(BlockPos console, int rocket, String vehicle, String engine, boolean crew, List<UUID> elevators)
            implements CustomPacketPayload {
        static final Type<Panel> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:panel"));
        static final StreamCodec<RegistryFriendlyByteBuf, Panel> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Panel::console, ByteBufCodecs.VAR_INT, Panel::rocket,
                ByteBufCodecs.STRING_UTF8, Panel::vehicle, ByteBufCodecs.STRING_UTF8, Panel::engine,
                ByteBufCodecs.BOOL, Panel::crew, UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(16)), Panel::elevators, Panel::new);
        public Type<Panel> type() { return TYPE; }
    }
    public record Order(BlockPos console, int rocket, int mode, Optional<UUID> elevator) implements CustomPacketPayload {
        static final Type<Order> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:order"));
        static final StreamCodec<RegistryFriendlyByteBuf, Order> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Order::console, ByteBufCodecs.VAR_INT, Order::rocket,
                ByteBufCodecs.VAR_INT, Order::mode, UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs::optional), Order::elevator, Order::new);
        public Type<Order> type() { return TYPE; }
    }

    public static void init(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> {
            var channel = event.registrar("2");
            channel.playToClient(Panel.TYPE, Panel.CODEC,
                    (panel, context) -> cn.minerealms.ImmersiveAstra.hv.client.LaunchScreen.open(panel));
            channel.playToServer(Order.TYPE, Order.CODEC, (order, context) -> {
                if (!(context.player() instanceof ServerPlayer player)) return;
                if (order.mode == CONSTRUCTION && order.elevator.isPresent()) {
                    cn.minerealms.ImmersiveAstra.launch.LaunchSystems.execute(player, order.console, order.rocket,
                            order.mode, order.elevator.get());
                } else if (order.mode >= TEST && order.mode <= UNLOAD) execute(player, order.console, order.rocket, order.mode);
            });
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> IaCommands.mount(event.getDispatcher(),
                Commands.literal("flight")
                        .then(Commands.literal("return").executes(ctx -> returnToEarth(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                        .then(Commands.literal("board").then(Commands.argument("pilot", EntityArgument.player()).executes(ctx -> {
                            var player = ctx.getSource().getPlayerOrException();
                            var pilot = EntityArgument.getPlayer(ctx, "pilot");
                            FlightRocket rocket = nearbyShip(player, pilot.getUUID());
                            if (rocket == null || !rocket.boardCrew(player)) return 0;
                            return 1;
                        })))
                        .then(Commands.literal("passenger").then(Commands.argument("guest", EntityArgument.player()).executes(ctx -> {
                            var captain = ctx.getSource().getPlayerOrException();
                            var guest = EntityArgument.getPlayer(ctx, "guest");
                            FlightRocket rocket = captain.getVehicle() instanceof FlightRocket craft ? craft : nearbyShip(captain, captain.getUUID());
                            if (rocket == null || !rocket.invitePassenger(captain, guest.getUUID())) return 0;
                            guest.sendSystemMessage(Component.translatable("astra.flight.passenger_invite", captain.getDisplayName()));
                            return 1;
                        })))
                        .then(Commands.literal("uninvite").then(Commands.argument("guest", EntityArgument.player()).executes(ctx -> {
                            var player = ctx.getSource().getPlayerOrException();
                            var guest = EntityArgument.getPlayer(ctx, "guest");
                            var ship = player.getVehicle() instanceof FlightRocket craft ? craft : nearbyShip(player, player.getUUID());
                            return ship != null && ship.cancelInvitation(player, guest.getUUID()) ? 1 : 0;
                        })))
                        .then(Commands.literal("luggage")
                                .then(Commands.literal("load").executes(ctx -> manageLuggage(ctx.getSource().getPlayerOrException(), true)))
                                .then(Commands.literal("unload").executes(ctx -> manageLuggage(ctx.getSource().getPlayerOrException(), false))))
                        .then(Commands.literal("disembark").executes(ctx -> {
                            var player = ctx.getSource().getPlayerOrException();
                            return player.getVehicle() instanceof FlightRocket ship && ship.leaveCrew(player) ? 1 : 0;
                        }))
                        .then(Commands.literal("berths").executes(ctx -> {
                            var player = ctx.getSource().getPlayerOrException();
                            var station = StationSystems.stationAt(player.serverLevel(), player.blockPosition());
                            if (!StationPassengerPorts.nearConsole(player, station) || !station.dock(player.getUUID())) return 0;
                            var berths = StationBerths.get(player.server);
                            for (var port : StationBerths.Port.values()) {
                                if (port == StationBerths.Port.L1) continue;
                                var claim = berths.claim(station.id, port);
                                String status = claim == null ? "free" : claim.moored() ? "moored" : "reserved_status";
                                if ((port == StationBerths.Port.P2 || port == StationBerths.Port.P3)
                                        && !StationPassengerPorts.installed(player.serverLevel(), station, port)) status = "fixture";
                                String marker = status.equals("fixture") ? StationPassengerPorts.marker(station, port).toShortString() : "";
                                Component message = Component.translatable("astra.flight.berth_status", port.name(),
                                        Component.translatable("astra.flight.berth_" + status), marker);
                                ctx.getSource().sendSuccess(() -> message, false);
                            }
                            return 1;
                        }))));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityMountEvent event) -> {
            if (event.isDismounting() && event.getEntityBeingMounted() instanceof FlightRocket rocket
                    && event.getEntityMounting() instanceof ServerPlayer player && player.isShiftKeyDown()
                    && !rocket.canDismountCrew(player)) event.setCanceled(true);
        });
    }

    public static boolean returnToEarth(ServerPlayer player) {
        if (player.getVehicle() instanceof FlightRocket ship) return ship.depart(player);
        var level = player.serverLevel();
        if (player.isPassenger() || !player.isAlive() || player.isSpectator()
                || !StationSystems.breathable(level, player.blockPosition()))
            return false;
        // Changing the next destination must not strand the crew at its current dock.
        var local = StationSystems.stationAt(level,player.blockPosition());
        if (local == null || !local.anchor().closerThan(player.blockPosition(), 5)) return false;
        var ship = nearbyShip(player, player.getUUID());
        return ship != null && ship.docked() && ship.depart(player);
    }

    private static int manageLuggage(ServerPlayer player, boolean deposit) {
        var ship = player.getVehicle() instanceof FlightRocket craft ? craft : nearbyShip(player, player.getUUID());
        if (ship == null) ship = player.serverLevel().getEntitiesOfClass(FlightRocket.class, player.getBoundingBox().inflate(10),
                craft -> craft.landed() && player.getUUID().equals(craft.owner())).stream().findFirst().orElse(null);
        return ship != null && ship.manageLuggage(player, deposit) ? 1 : 0;
    }

    private static FlightRocket nearbyShip(ServerPlayer player, java.util.UUID pilot) {
        var level = player.serverLevel();
        var station = StationSystems.stationAt(level, player.blockPosition());
        if (StationPassengerPorts.nearConsole(player, station)) {
            var berths = StationBerths.get(player.server);
            for (var port : new StationBerths.Port[]{StationBerths.Port.P1, StationBerths.Port.P2, StationBerths.Port.P3}) {
                var claim = berths.claim(station.id, port);
                if (claim == null || !claim.moored()) continue;
                if (level.getEntity(claim.ship()) instanceof FlightRocket ship && pilot.equals(ship.owner())) return ship;
            }
            // An older parked ship can still be recovered from its original berth.
            for (var ship : level.getEntitiesOfClass(FlightRocket.class, new AABB(station.anchor().west(13)).inflate(7, 5, 3)))
                if (ship.docked() && pilot.equals(ship.owner())) return ship;
        }
        return level.getEntitiesOfClass(FlightRocket.class, player.getBoundingBox().inflate(10, 55, 10),
                ship -> ship.staged() && !ship.isFreight() && pilot.equals(ship.owner()) && ship.nearBoardingPoint(player)).stream().findFirst().orElse(null);
    }

    public static void use(ServerPlayer player, BlockPos console) {
        execute(player, console, -1, OPEN);
    }

    private static boolean deny(ServerPlayer pilot, String key) {
        pilot.displayClientMessage(Component.translatable("astra.flight." + key), true);
        return false;
    }

    public static boolean execute(ServerPlayer player, BlockPos console, int entityId, int mode) {
        var level = player.serverLevel();
        if (mode != OPEN && player.distanceToSqr(console.getCenter()) <= 36 && level.hasChunkAt(console)
                && cn.minerealms.ImmersiveAstra.launch.LaunchSystems.isController(level, console))
            return cn.minerealms.ImmersiveAstra.launch.LaunchSystems.execute(player, console, entityId, mode);
        if (level.dimension() != Level.OVERWORLD || !player.isAlive() || player.isSpectator()
                || !player.mayBuild() || player.distanceToSqr(console.getCenter()) > 36
                || !level.mayInteract(player, console) || !level.getBlockState(console).is(GroundSystems.CONSOLE.get()))
            return false;
        for (var vehicle : HvVehicle.values()) {
            var pad = GroundSystems.pad(level, console, vehicle);
            if (pad == null) continue;
            for (var ship : level.getEntitiesOfClass(FlightRocket.class, new AABB(pad.above()))) {
                if (ship.isFreight() || ship.vehicle() != vehicle || !ship.atPad(pad) || !ship.ownedBy(player)
                        || (mode != OPEN && ship.getId() != entityId)) continue;
                var engine = ship.propulsion();
                if (mode == OPEN) {
                    PacketDistributor.sendToPlayer(player, new Panel(console, ship.getId(), vehicle.display,
                            engine.name().replace("_V1", "").replace('_', ' '), vehicle == HvVehicle.C20, List.of()));
                    return true;
                }
                if (mode == UNLOAD) {
                    if (ship.hasLuggage() || ship.isVehicle()) return deny(player, "luggage_unload");
                    ItemStack stack = new ItemStack(Propulsion.flightKit(vehicle, engine));
                    ship.discard();
                    if (!player.hasInfiniteMaterials() && !player.addItem(stack)) player.drop(stack, false);
                    return true;
                }
                if (mode != TEST && mode != CREW) return false;
                if (!SpaceRuntime.rocketTravelEnabled() || level.getServer().getLevel(SpaceRuntime.host()) == null)
                    return deny(player, "dimension");
                if (engine.arcane() && !Propulsion.enabled(engine.name().startsWith("THAUMIC")))
                    return deny(player, "orbit");
                if ((engine.arcane() || vehicle == HvVehicle.C20) &&
                        !player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(FlightKitItem.ORBITAL))
                    return deny(player, "orbit");
                var air = ship.getBoundingBox().expandTowards(0, level.getMaxBuildHeight()-pad.getY(), 0);
                if (!GroundSystems.ready(level, pad, vehicle) || !level.noCollision(ship, air)) return deny(player, "clear");
                return ship.start(player, mode == CREW);
            }
        }
        return deny(player, "empty");
    }
}
