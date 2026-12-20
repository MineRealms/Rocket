package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.launch.physics.HatchClearance;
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
import org.joml.Matrix4f;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Mod.EventBusSubscriber(modid=IA.MODID,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class HvRenderers {
    record Part(String id,Vec3 origin,int bit){}
    private static final Map<HvVehicle,List<Part>> PARTS=new EnumMap<>(HvVehicle.class);
    private HvRenderers(){}
    static void clear(){PARTS.clear();}
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event){event.registerEntityRenderer(HvEntities.ROCKET.get(),Rocket::new);event.registerEntityRenderer(HvEntities.PAD.get(),Pad::new);event.registerEntityRenderer(HvEntities.CONTROL.get(),SiteControlRenderer::new);}
    static List<Part> parts(HvVehicle vehicle){return PARTS.computeIfAbsent(vehicle,v->{
        try(var stream=Minecraft.getInstance().getResourceManager().open(ResourceLocation.fromNamespaceAndPath(IA.MODID,"spacecraft/"+v.assetDirectory+"/manifest.json"));var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)){
            JsonObject root=JsonParser.parseReader(reader).getAsJsonObject();List<Part> list=new ArrayList<>();int rocketBit=1;
            for(JsonElement e:root.getAsJsonArray("parts")){JsonObject p=e.getAsJsonObject();var o=p.getAsJsonArray("origin_minecraft");String id=p.get("id").getAsString();boolean rocket=HvMeshData.isRocketPart(v,id);list.add(new Part(id,new Vec3(o.get(0).getAsDouble(),o.get(1).getAsDouble(),o.get(2).getAsDouble()),rocket?rocketBit:0));if(rocket)rocketBit<<=1;}
            return List.copyOf(list);
        }catch(Exception error){com.mojang.logging.LogUtils.getLogger().error("HV render manifest unavailable {}",v,error);return List.of();}
    });}
    public static void stationHardware(String name, PoseStack pose, MultiBufferSource buffers, float partial) {
        String asset="cockpit/"+name;
        int light=0xF00080;
        if(cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.available()
                &&NativeLaunchRenderer.drawResource(asset,pose,buffers,light,partial))return;
        for(var batch:SpacecraftMesh.batches(asset))batch.draw(pose.last(),buffers,light);
    }
    static void draw(HvVehicle vehicle,Part part,PoseStack pose,MultiBufferSource buffers,int light,float partial){
        String asset=vehicle.assetDirectory+"/"+part.id();
        boolean drawn=cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.available()&&NativeLaunchRenderer.drawResource(asset,pose,buffers,light,partial);
        if(!drawn)for(var batch:SpacecraftMesh.batches(asset))batch.draw(pose.last(),buffers,light);
        if (part.id().equals("c20_stage2")) {
            String adapter="cockpit/c20_adapter";
            if (!drawn || !NativeLaunchRenderer.drawResource(adapter,pose,buffers,light,partial))
                for (var batch:SpacecraftMesh.batches(adapter)) batch.draw(pose.last(),buffers,light);
        }
    }
    public static final class Rocket extends EntityRenderer<HvRocketEntity>{
        public Rocket(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
        @Override public ResourceLocation getTextureLocation(HvRocketEntity entity){return RocketRenderer.WHITE;}
        @Override public void render(HvRocketEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
            // Above the build limit an unobstructed craft has sky light even where
            // vanilla packs a high scene Y back into a negative BlockPos.
            if (entity.getY()>entity.level().getMaxBuildHeight()+64 && entity.level().dimensionType().hasSkyLight())
                light = (light & 0xffff) | 0x00f00000;
            HvVehicle vehicle=entity.vehicle();
            pose.pushPose();
            if (entity.isDebris()) {
                Vec3 delta=entity.separationCorrection(partial);
                pose.translate(delta.x,delta.y,delta.z);
            }
            pose.mulPose(entity.visualRotation());
            pose.translate(0,-vehicle.payloadOrigin,0);
            for(Part part:parts(vehicle))if (HvMeshData.visible(entity, part.id(), part.bit())) {
                if (part.id().equals("c20_hatch") && CrewDeck.flightSkin(entity)
                        && cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.available()) continue;
                var origin = HvMeshData.partOrigin(entity, part.id(), part.origin());
                pose.pushPose();pose.translate(origin.x,origin.y,origin.z);
                draw(vehicle,part,pose,buffers,light,partial);
                if (vehicle == HvVehicle.C20) CrewDeck.medium(entity, part.id(), pose, buffers, light, partial);
                pose.popPose();
            }
            if(entity.throttle()>.001&&!entity.isDebris()){
                String phase=entity.state().getString("Phase");double nozzle=phase.equals("ASCENT2")||phase.equals("DEORBIT")?vehicle.upperEngineHeight():0;
                float scale = vehicle == HvVehicle.P01 ? .83f : phase.equals("ASCENT2") ? .8f : 1.1f;
                if (vehicle == HvVehicle.H40 && nozzle == 0) {
                    for (int x = -2; x <= 2; x += 4) for (int z = -2; z <= 2; z += 4)
                        enginePlume(entity, pose, buffers, partial, x, 0, z, 1);
                }
                if (vehicle == HvVehicle.C20 && nozzle == 0 && (entity.parts() & 1) != 0) {
                    RocketEffects.renderC20Cluster(pose, buffers, (float) entity.throttle(),
                            entity.state().getDouble("Altitude") > 70_000, entity.tickCount + partial);
                    LaunchVapor.c20Trail(entity, pose, partial);
                    RocketEffects.flush(buffers);
                } else enginePlume(entity, pose, buffers, partial, 0, nozzle, 0, scale);
            }
            if(vehicle.orbitalDelivery()&&entity.state().getInt("Docking")==1)renderDockingJets(entity,pose,buffers,partial);
            pose.popPose();
        }

        private void enginePlume(HvRocketEntity entity, PoseStack pose, MultiBufferSource buffers,
                                 float partial, int x, double y, int z, float scale) {
            pose.pushPose();
            pose.translate(x, y, z);
            RocketEffects.renderHv(pose, buffers, scale, (float) entity.throttle(),
                    entity.state().getDouble("Altitude") > 70_000, entity.tickCount + partial);
            pose.popPose();
        }

        private void renderDockingJets(HvRocketEntity entity, PoseStack pose, MultiBufferSource buffers, float partial) {
            var translation=entity.dockingForce();
            var rotation=entity.dockingTorque();
            if(translation.lengthSqr()+rotation.lengthSqr()<.0025)return;
            if (entity.vehicle() == HvVehicle.H40) {
                renderJetRing(67.8, 3.42, HvVehicle.H40.payloadOrigin, translation, rotation, entity.tickCount + partial, pose, buffers);
            } else {
                renderJetRing(42.20, 2.45, HvVehicle.C20.payloadOrigin, translation, rotation, entity.tickCount + partial, pose, buffers);
                renderJetRing(46.30, 2.28, HvVehicle.C20.payloadOrigin, translation, rotation, entity.tickCount + partial, pose, buffers);
            }
        }

        private void renderJetRing(double height,double radius,double origin,Vec3 translation,Vec3 rotation,float time,
                                   PoseStack pose,MultiBufferSource buffers) {
            // These are the two thruster rings authored by build_c20_assets.py.
            for(int x=-1;x<=1;x+=2)for(int z=-1;z<=1;z+=2){
                renderJet(new Vec3(x*(radius+.47),height,z*radius),new Vec3(x,0,0),origin,translation,rotation,time,pose,buffers);
                if (origin == HvVehicle.C20.payloadOrigin) {
                    int sign = height > origin ? 1 : -1;
                    renderJet(new Vec3(x*radius,height+.35*sign,z*radius),new Vec3(0,sign,0),origin,translation,rotation,time,pose,buffers);
                }
                renderJet(new Vec3(x*radius,height,z*(radius+.47)),new Vec3(0,0,z),origin,translation,rotation,time,pose,buffers);
            }
        }

        private void renderJet(Vec3 outlet,Vec3 exhaust,double origin,Vec3 translation,Vec3 rotation,float time,
                               PoseStack pose,MultiBufferSource buffers) {
            var thrust=exhaust.scale(-1);
            var lever=outlet.subtract(0,origin+1,0);
            double command=translation.dot(thrust)*.55+rotation.dot(lever.cross(thrust))*.22;
            if(command<=.025)return;
            // 150 ms cycle. Opposing quads fire in pairs. Command controls pulse width.
            double phase = (time + (outlet.x * outlet.z < 0 ? 1.5 : 0)) % 3;
            double width = .62 + .65 * Math.min(1,command);
            if (phase >= width) return;
            double pulse = Math.min(1, (width - phase) * 4);
            pose.pushPose();
            pose.translate(outlet.x,outlet.y,outlet.z);
            pose.mulPose(new Quaternionf().rotationTo(0,-1,0,(float)exhaust.x,(float)exhaust.y,(float)exhaust.z));
            RocketEffects.renderDockingJet(pose,buffers,(float)(pulse * Math.min(1,.45 + command)),time);
            pose.popPose();
        }
    }
    public static final class Pad extends EntityRenderer<HvPadEntity>{
        public Pad(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
        @Override public ResourceLocation getTextureLocation(HvPadEntity entity){return RocketRenderer.WHITE;}
        @Override public void render(HvPadEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
            if (!entity.active()) return;
            if (entity.vehicle() == HvVehicle.C20) LaunchVapor.lp2(entity, pose, partial);
            var facing = entity.orientation();
            var hatches = HatchClearance.local(entity.hatchClearance(), entity.position(), facing, new Vec3(1, 1, 1));
            pose.pushPose();
            pose.mulPose(facing);
            for (var part : parts(entity.vehicle())) {
                if (part.bit() != 0) continue;
                Vec3 point = part.origin().add(entity.partOffset(part.id(), partial));
                var transform = new Matrix4f().translation((float) point.x, (float) point.y, (float) point.z);
                String asset = entity.vehicle().assetDirectory + "/" + part.id();
                pose.pushPose();
                pose.translate(point.x, point.y, point.z);
                if (!LaunchMeshes.available() || !NativeLaunchRenderer.drawPad(entity, asset, transform, hatches, pose, buffers, light, partial)) {
                    for (var batch : SpacecraftMesh.batches(asset)) batch.drawPad(entity, transform, hatches, pose.last(), buffers, light);
                }
                pose.popPose();
            }
            pose.popPose();
        }
    }
}
