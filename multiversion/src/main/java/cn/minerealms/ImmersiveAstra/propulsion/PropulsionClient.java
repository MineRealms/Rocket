package cn.minerealms.ImmersiveAstra.propulsion;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

final class PropulsionClient {
    private PropulsionClient() {}

    static void init(IEventBus bus) {
        bus.addListener(PropulsionClient::register);
    }

    private static void register(RegisterClientExtensionsEvent event) {
        event.registerFluidType(new Tint(0xff8f62bc), Propulsion.THAUMIC.type.get());
        event.registerFluidType(new Tint(0xffa8d5ee), Propulsion.STARLIGHT.type.get());
    }

    private record Tint(int color) implements IClientFluidTypeExtensions {
        @Override public ResourceLocation getStillTexture() { return ResourceLocation.withDefaultNamespace("block/water_still"); }
        @Override public ResourceLocation getFlowingTexture() { return ResourceLocation.withDefaultNamespace("block/water_flow"); }
        @Override public int getTintColor() { return color; }
    }
}
