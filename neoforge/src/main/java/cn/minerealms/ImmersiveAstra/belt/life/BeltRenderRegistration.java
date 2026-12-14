package cn.minerealms.ImmersiveAstra.belt.life;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class BeltRenderRegistration {
    private BeltRenderRegistration() {}

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        for (var kind : BeltSpecies.values())
            event.registerEntityRenderer(BeltLife.type(kind), context -> new BeltRenderer(context, kind));
    }
}
