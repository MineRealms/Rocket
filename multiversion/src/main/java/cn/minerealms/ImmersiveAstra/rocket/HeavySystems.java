package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class HeavySystems {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<RocketEntity>> ROCKET =
            TYPES.register("rocket", () -> EntityType.Builder.of(RocketEntity::new, MobCategory.MISC)
                    .sized(8, 3).clientTrackingRange(24).updateInterval(1).build("immersiveastra:rocket"));

    public record Control(int entity, int bits) implements CustomPacketPayload {
        static final Type<Control> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:heavy_control"));
        static final StreamCodec<RegistryFriendlyByteBuf, Control> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Control::entity, ByteBufCodecs.VAR_INT, Control::bits, Control::new);
        @Override public Type<Control> type() { return TYPE; }
    }

    public static void init(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").playToServer(
                Control.TYPE, Control.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer pilot && pilot.getVehicle() instanceof RocketEntity rocket
                            && rocket.getId() == packet.entity()) rocket.control(pilot, packet.bits());
                }));
        NeoForge.EVENT_BUS.addListener((EntityMountEvent event) -> {
            if (event.isDismounting() && event.getEntityBeingMounted() instanceof RocketEntity rocket
                    && event.getEntityMounting() instanceof ServerPlayer pilot && pilot.isAlive()
                    && pilot.isShiftKeyDown() && !rocket.isRemoved() && !rocket.releasing && !rocket.landed()) {
                event.setCanceled(true);
            }
        });
    }
}
