package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.telemetry.WallFeed;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid=ExampleMod.MODID,value=Dist.CLIENT)
public final class WallPresentation {
    private record Frame(CompoundTag data,long received,Object world){}
    private static final Map<UUID,Frame> frames=new HashMap<>();
    private static boolean listening;
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || !net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) return;
        if(!listening){
            WallFeed.receiver=t->frames.put(t.getUUID("id"),new Frame(t,System.nanoTime(),Minecraft.getInstance().level));
            listening=true;
        }
        var mc=Minecraft.getInstance(); var camera=e.getCamera().getPosition(); var pose=e.getPoseStack();
        frames.values().removeIf(f->System.nanoTime()-f.received>2200000000L || f.world!=mc.level);
        for(var f:frames.values()){
            var t=f.data; var a=BlockPos.of(t.getLong("anchor")); boolean east=t.getBoolean("east");
            int w=t.getInt("width"), h=t.getInt("height");
            boolean positive=east?camera.z>a.getZ()+.5:camera.x>a.getX()+.5;
            double x=a.getX()+(east?(positive?1:w-1):(positive?1.006:-.006));
            double z=a.getZ()+(east?(positive?1.006:-.006):(positive?w-1:1));
            var lines=t.getList("lines",Tag.TAG_STRING);
            float scale=Math.min((h-2f)/(12*(lines.size()+2)),(w-2f)/162);
            pose.pushPose();pose.translate(x-camera.x,a.getY()+h-1-camera.y,z-camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(east?(positive?0:180):(positive?90:-90)));
            pose.scale(scale,-scale,scale);
            for(int i=0;i<lines.size();i++){
                var c=Component.Serializer.fromJson(lines.getString(i)); if(c==null) continue;
                String s=mc.font.plainSubstrByWidth(c.getString(),(int)((w-2)/scale)-4);
                mc.font.drawInBatch(s,2,2+12*i,i==0?0xff78e3f5:0xffd4e8e9,false,pose.last().pose(),mc.renderBuffers().bufferSource(),Font.DisplayMode.NORMAL,0,LightTexture.FULL_BRIGHT);
            }
            int footerY=(int)((h-2)/scale)-10;
            mc.font.drawInBatch("‹ PREV     FOCUS     NEXT ›",2,footerY,0xff78e3f5,false,
                pose.last().pose(),mc.renderBuffers().bufferSource(),Font.DisplayMode.NORMAL,0,LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
    }
}
