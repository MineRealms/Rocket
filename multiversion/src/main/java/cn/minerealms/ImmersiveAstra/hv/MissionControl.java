package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.ground.GroundSystems;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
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

public final class MissionControl {
    private MissionControl() {}
    public static final int OPEN = 0, TEST = 1, CREW = 2, UNLOAD = 3;
    public record Panel(BlockPos console, int rocket, String vehicle, String engine, boolean crew)
            implements CustomPacketPayload {
        static final Type<Panel> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:panel"));
        static final StreamCodec<RegistryFriendlyByteBuf, Panel> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Panel::console, ByteBufCodecs.VAR_INT, Panel::rocket,
                ByteBufCodecs.STRING_UTF8, Panel::vehicle, ByteBufCodecs.STRING_UTF8, Panel::engine,
                ByteBufCodecs.BOOL, Panel::crew, Panel::new);
        public Type<Panel> type() { return TYPE; }
    }
    public record Order(BlockPos console, int rocket, int mode) implements CustomPacketPayload {
        static final Type<Order> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:order"));
        static final StreamCodec<RegistryFriendlyByteBuf, Order> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Order::console, ByteBufCodecs.VAR_INT, Order::rocket,
                ByteBufCodecs.VAR_INT, Order::mode, Order::new);
        public Type<Order> type() { return TYPE; }
    }

    public static void init(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> {
            var channel = event.registrar("1");
            channel.playToClient(Panel.TYPE, Panel.CODEC,
                    (panel, context) -> cn.minerealms.ImmersiveAstra.hv.client.LaunchScreen.open(panel));
            channel.playToServer(Order.TYPE, Order.CODEC, (order, context) -> {
                if (context.player() instanceof ServerPlayer player && order.mode >= TEST && order.mode <= UNLOAD)
                    execute(player, order.console, order.rocket, order.mode);
            });
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> event.getDispatcher().register(
                Commands.literal("astra").then(Commands.literal("return").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    return returnToEarth(player) ? 1 : 0;
                }))));
    }

    public static boolean returnToEarth(ServerPlayer player) {
        if (player.getVehicle() instanceof FlightRocket ship) return ship.depart(player);
        var level = player.serverLevel();
        if (player.isPassenger() || !player.isAlive() || player.isSpectator()
                || !StationSystems.breathable(level, player.blockPosition()))
            return false;
        var center = StationSystems.station(player, level);
        if (center == null || !center.closerThan(player.blockPosition(), 5)) return false;
        var berth = new AABB(center.west(13)).inflate(2, 3, 3);
        for (var ship : level.getEntitiesOfClass(FlightRocket.class, berth))
            if (ship.docked() && ship.ownedBy(player) && ship.depart(player)) return true;
        return false;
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
                            engine.name().replace("_V1", "").replace('_', ' '), vehicle == HvVehicle.C20));
                    return true;
                }
                if (mode == UNLOAD) {
                    ItemStack stack = new ItemStack(Propulsion.flightKit(vehicle, engine));
                    ship.discard();
                    if (!player.hasInfiniteMaterials() && !player.addItem(stack)) player.drop(stack, false);
                    return true;
                }
                if (mode != TEST && mode != CREW) return false;
                if (!SpaceRuntime.rocketTravelEnabled() || level.getServer().getLevel(SpaceRuntime.SPACE) == null)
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
