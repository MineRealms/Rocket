package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=ExampleMod.MODID,value=Dist.CLIENT)
public final class LaunchMotionClient {
    private LaunchMotionClient() {}

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent event) {
        var client=Minecraft.getInstance();
        if(event.phase!=TickEvent.Phase.END||client.level==null||client.isPaused())return;
        for(var entity:client.level.entitiesForRendering()){
            if(entity instanceof LaunchPadEntity pad)pad.finishClientTick();
            else if(entity instanceof cn.minerealms.ImmersiveAstra.hv.HvPadEntity pad)pad.finishClientTick();
        }
    }
}
