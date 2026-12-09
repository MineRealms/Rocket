package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.*;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Mod.EventBusSubscriber(modid=ExampleMod.MODID,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class HvRenderers {
    record Part(String id,Vec3 origin,int bit){}
    private static final Map<HvVehicle,List<Part>> PARTS=new EnumMap<>(HvVehicle.class);
    private HvRenderers(){}
    static void clear(){PARTS.clear();}
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event){event.registerEntityRenderer(HvEntities.ROCKET.get(),Rocket::new);event.registerEntityRenderer(HvEntities.PAD.get(),Pad::new);event.registerEntityRenderer(HvEntities.CONTROL.get(),SiteControlRenderer::new);}
    static List<Part> parts(HvVehicle vehicle){return PARTS.computeIfAbsent(vehicle,v->{
        try(var stream=Minecraft.getInstance().getResourceManager().open(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID,"spacecraft/"+v.assetDirectory+"/manifest.json"));var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)){
            JsonObject root=JsonParser.parseReader(reader).getAsJsonObject();List<Part> list=new ArrayList<>();int rocketBit=1;
            for(JsonElement e:root.getAsJsonArray("parts")){JsonObject p=e.getAsJsonObject();var o=p.getAsJsonArray("origin_minecraft");String id=p.get("id").getAsString();boolean rocket=id.startsWith(v==HvVehicle.C20?"c20_":v==HvVehicle.P01?"p01_":"l10_");list.add(new Part(id,new Vec3(o.get(0).getAsDouble(),o.get(1).getAsDouble(),o.get(2).getAsDouble()),rocket?rocketBit:0));if(rocket)rocketBit<<=1;}
            return List.copyOf(list);
        }catch(Exception error){com.mojang.logging.LogUtils.getLogger().error("HV render manifest unavailable {}",v,error);return List.of();}
    });}
    static void draw(HvVehicle vehicle,Part part,PoseStack pose,MultiBufferSource buffers,int light,float partial){
        String asset=vehicle.assetDirectory+"/"+part.id();
        boolean drawn=cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.available()&&NativeLaunchRenderer.drawResource(asset,pose,buffers,light,partial);
        if(!drawn)for(var batch:SpacecraftMesh.batches(asset))batch.draw(pose.last(),buffers,light);
    }
    public static final class Rocket extends EntityRenderer<HvRocketEntity>{
        public Rocket(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
        @Override public ResourceLocation getTextureLocation(HvRocketEntity entity){return RocketRenderer.WHITE;}
        @Override public void render(HvRocketEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
            HvVehicle vehicle=entity.vehicle();pose.pushPose();pose.mulPose(entity.visualRotation());
            pose.translate(0,-vehicle.payloadOrigin,0);
            for(Part part:parts(vehicle))if(part.bit()!=0&&(entity.parts()&part.bit())!=0){pose.pushPose();pose.translate(part.origin().x,part.origin().y,part.origin().z);draw(vehicle,part,pose,buffers,light,partial);pose.popPose();}
            if(entity.throttle()>.001&&!entity.isDebris()){
                String phase=entity.state().getString("Phase");double nozzle=phase.equals("ASCENT2")||phase.equals("DEORBIT")?(vehicle==HvVehicle.C20?25.22:19.22):0;
                pose.pushPose();pose.translate(0,nozzle,0);RocketEffects.renderHv(pose,buffers,vehicle==HvVehicle.P01?.83f:phase.equals("ASCENT2")?.8f:1.1f,(float)entity.throttle(),entity.state().getDouble("Altitude")>70_000,entity.tickCount+partial);pose.popPose();
            }
            pose.popPose();
        }
    }
    public static final class Pad extends EntityRenderer<HvPadEntity>{
        public Pad(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
        @Override public ResourceLocation getTextureLocation(HvPadEntity entity){return RocketRenderer.WHITE;}
        @Override public void render(HvPadEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
            if(!entity.state().getBoolean("Active"))return;pose.pushPose();pose.mulPose(new Quaternionf().rotationY((float)Math.toRadians(180-entity.state().getFloat("Yaw"))));
            for(Part part:parts(entity.vehicle()))if(part.bit()==0){pose.pushPose();Vec3 point=part.origin().add(entity.partOffset(part.id(),partial));pose.translate(point.x,point.y,point.z);draw(entity.vehicle(),part,pose,buffers,light,partial);pose.popPose();}pose.popPose();
        }
    }
}
