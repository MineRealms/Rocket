package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.station.StationLunarPort;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=ExampleMod.MODID,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class StationCollarRenderer {
    private StationCollarRenderer() {}

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(StationLunarPort.COLLAR.get(), context -> (collar, partial, pose, buffers, light, overlay) -> {
            String model = "lunar/s0_lunar_berth";
            if (LaunchMeshes.available() && NativeLaunchRenderer.drawResource(model, pose, buffers, light, partial)) return;
            for (var batch : SpacecraftMesh.batches(model)) batch.draw(pose.last(),buffers,light);
        });
    }
}
