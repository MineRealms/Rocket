package cn.minerealms.ImmersiveAstra.network;

import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Ordered, single-use notification for an IA flight. Vanilla still owns the transfer and position. */
public record FlightBoundary(ResourceLocation from, ResourceLocation to,
                             double dx, double dy, double dz, boolean cancelled) implements CustomPacketPayload {
    static final Type<FlightBoundary> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:flight_boundary"));
    static final StreamCodec<RegistryFriendlyByteBuf, FlightBoundary> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, FlightBoundary::from, ResourceLocation.STREAM_CODEC, FlightBoundary::to,
            ByteBufCodecs.DOUBLE, FlightBoundary::dx, ByteBufCodecs.DOUBLE, FlightBoundary::dy,
            ByteBufCodecs.DOUBLE, FlightBoundary::dz, ByteBufCodecs.BOOL, FlightBoundary::cancelled,
            FlightBoundary::new);

    @Override public Type<FlightBoundary> type() { return TYPE; }

    public static Entity cross(Entity vehicle, DimensionTransition transition) {
        var from = vehicle.level().dimension();
        var to = transition.newLevel().dimension();
        var host = SpaceRuntime.host();
        if (!(from.equals(Level.OVERWORLD) && to.equals(host) || to.equals(Level.OVERWORLD) && from.equals(host)))
            return vehicle.changeDimension(transition);

        var passengers = vehicle.getSelfAndPassengers()
                .filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast)
                .filter(p -> p.connection != null && NetworkRegistry.hasChannel(p.connection, TYPE.id())).toList();
        if (passengers.isEmpty()) return vehicle.changeDimension(transition);

        Vec3 offset = transition.pos().subtract(vehicle.position());
        var next = new FlightBoundary(from.location(), to.location(), offset.x, offset.y, offset.z, false);
        for (ServerPlayer player : passengers) PacketDistributor.sendToPlayer(player, next);
        try {
            return vehicle.changeDimension(transition);
        } finally {
            // Travel events can veto individual seats. Don't arm the next unrelated respawn.
            for (ServerPlayer player : passengers) {
                if (player.level() != transition.newLevel() && player.connection != null && !player.hasDisconnected())
                    PacketDistributor.sendToPlayer(player, new FlightBoundary(next.from, next.to, 0, 0, 0, true));
            }
        }
    }
}
