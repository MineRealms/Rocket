package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.shipyard.DriveBayMachine;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardMachine;
import cn.minerealms.ImmersiveAstra.shipyard.shared.YardScene;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import java.util.*;

public final class ShipyardRenderer {
    private static final Set<OrbitalShipyardMachine> LOADED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<DriveBayMachine> DRIVES = Collections.newSetFromMap(new WeakHashMap<>());
    public static void track(DriveBayMachine bay){ Minecraft.getInstance().execute(() -> DRIVES.add(bay)); }
    public static void init() { MinecraftForge.EVENT_BUS.register(ShipyardRenderer.class); }
    public static void track(OrbitalShipyardMachine yard) {
        if (LaunchMeshes.available()) Minecraft.getInstance().execute(() -> LOADED.add(yard));
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { LOADED.clear(); DRIVES.clear(); }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || (LOADED.isEmpty() && DRIVES.isEmpty())) return;
        var client=Minecraft.getInstance();
        var level=client.level;
        if(level==null)return;
        var camera=event.getCamera().getPosition();
        var p=event.getPoseStack();
        var buffers=client.renderBuffers().bufferSource();
        boolean drawn=false;
        for(var bay:DRIVES){
            if(bay.getLevel()!=level || !bay.renderFormed() || bay.model()==0)continue;
            var pos=bay.getPos();
            var origin=Vec3.atCenterOf(pos);
            if(origin.distanceToSqr(camera)>128*128 || !level.hasChunkAt(pos) || MetaMachine.getMachine(level,pos)!=bay)continue;
            p.pushPose();
            p.translate(origin.x-camera.x,origin.y-camera.y,origin.z-camera.z);
            p.mulPose(Axis.YP.rotationDegrees(180-bay.getFrontFacing().toYRot()));
            p.translate(0,0,2.5);
            // The shipyard GLB convention maps the exhaust axis to local -Z.
            p.mulPose(Axis.YP.rotationDegrees(180));
            drawn=true;
            draw("drive_"+bay.model(),p,buffers,LevelRenderer.getLightColor(level,pos));
            p.popPose();
        }
        for(var yard:LOADED) {
            if(yard.getLevel()!=level || !yard.renderFormed())continue;
            var pos=yard.getPos();
            var facing=yard.getFrontFacing();
            var origin=Vec3.atBottomCenterOf(pos);
            var end=origin.add(Vec3.atLowerCornerOf(facing.getNormal()).scale(-yard.yard().length()));
            var bounds=new AABB(origin,end).inflate(yard.yard().width()*.55);
            if(yard.isDeparting())bounds=bounds.expandTowards(end.subtract(origin).scale(3)).expandTowards(0,180,0);
            if(bounds.distanceToSqr(camera)>192*192 || !level.hasChunkAt(pos)
                    || event.getFrustum()!=null && !event.getFrustum().isVisible(bounds)
                    || MetaMachine.getMachine(level,pos)!=yard)continue;
            float partial=event.getPartialTick();
            p.pushPose();
            p.translate(origin.x-camera.x,origin.y-camera.y,origin.z-camera.z);
            p.mulPose(Axis.YP.rotationDegrees(180-facing.toYRot()));
            drawn=true;
            YardScene.render(yard,p,(id,pose,l)->draw(id,pose,buffers,l),LevelRenderer.getLightColor(level,pos),
                    level.getGameTime()%100000+partial,partial);
            p.popPose();
        }
        if(drawn)buffers.endBatch(RenderType.entityCutoutNoCull(YardScene.PALETTE));
    }

    // Keep optional native types out of the loading path on plain GT clients.
    public static void draw(String key,PoseStack poses,MultiBufferSource buffers,int light) {
        if(LaunchMeshes.available()) Native.draw(key,poses,buffers,light);
    }
    private static final class Native {
        static void draw(String key,PoseStack poses,MultiBufferSource buffers,int light) {
            var asset=ResourceLocation.fromNamespaceAndPath("immersiveastra","shipyard/"+key+".glb");
            var scene=NativeLaunchRenderer.yard(asset);
            if(scene==null)return;
            var dest=buffers.getBuffer(RenderType.entityCutoutNoCull(YardScene.PALETTE));
            // Blender bakes all link geometry at the hinge; no bone or node transform per vertex.
            var frame=poses.last();
            for(var mesh:scene.getMeshes()) {
                int index=mesh.getMaterialIndex();
                if(index<0 || index>=scene.getMaterials().size())continue;
                float u=YardScene.paletteU(scene.getMaterials().get(index).getName());
                int packed=YardScene.luminous(u)?LightTexture.FULL_BRIGHT:light;
                var v=mesh.getVertices();
                var n=mesh.getNormals();
                var uv=mesh.getTexCoords();
                int[] indices=mesh.getIndices();
                if(n==null || n.length!=v.length)continue;
                for(int i=0;i+2<indices.length;i+=3)for(int j=0;j<4;j++){
                    int k=3*indices[i+Math.min(j,2)];
                    dest.vertex(frame.pose(),v[k],v[k+1],v[k+2]).color(255,255,255,255)
                            .uv(uv==null?u:u+(uv[k/3*2]-.5f)/32f,uv==null?.5f:uv[k/3*2+1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packed)
                            .normal(frame.normal(),n[k],n[k+1],n[k+2]).endVertex();
                }
            }
        }
    }
}
