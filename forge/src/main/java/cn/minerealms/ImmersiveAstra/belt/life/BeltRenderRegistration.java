package cn.minerealms.ImmersiveAstra.belt.life;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BeltRenderRegistration {
    private BeltRenderRegistration() {}

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        for (var kind : BeltSpecies.values())
            event.registerEntityRenderer(BeltLife.type(kind), context -> new BeltRenderer(context, kind));
    }
}
