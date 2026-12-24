package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.client.rocket.HvRenderers;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationTemplate;
import cn.minerealms.ImmersiveAstra.hv.HvBlocks;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/** Deployable photovoltaic blankets on the station's existing electrical roots.
 * The truss and the blankets only cost one atlas batch, no additional world cells. */
@Mod.EventBusSubscriber(modid=IA.MODID,value=Dist.CLIENT)
public final class StationSolarWings {
    private static final int ALLOY=0xD7DCDF, GRAPHITE=0x536275, BUS=0xC79753;
    private static final ResourceLocation ATLAS = ResourceLocation.fromNamespaceAndPath(IA.MODID,"dynamic/array_cells");
    private static DynamicTexture texture;
    private record Point(float x,float y,float z,float u,float v,int rgb,float nx,float ny,float nz) {
        void emit(PoseStack.Pose pose, VertexConsumer out) {
            out.vertex(pose.pose(),x,y,z).color(rgb>>16&255,rgb>>8&255,rgb&255,255)
                    .uv(u,v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF00080)
                    .normal(pose.normal(),nx,ny,nz).endVertex();
        }
    }
    private static final List<Point> MODEL = build();

    private static void atlas(Minecraft game) {
        if (texture!=null) return;
        var pixels = new NativeImage(256,128,false);
        for(int y=0;y<128;y++) for(int x=0;x<256;x++) {
            int a=x%32,b=y%16;
            int k=((x/32)*37+(y/16)*43)%23;
            int rgb=0x102E62 + k*0x010203;
            if(a==0||b==0) rgb=0x071529;
            else if (a==1||a==30) rgb=0x66819A;
            else if (b==8) rgb=0x536F92;
            else if ((a&3)==0) rgb+=0x070908;
            if(x>=128) rgb=0xffffff;
            pixels.setPixelRGBA(x,y,0xff000000 | Integer.reverseBytes(rgb<<8));
        }
        texture = new DynamicTexture(pixels);
        game.getTextureManager().register(ATLAS,texture);
    }

    private static List<Point> build() {
        List<Point> mesh=new ArrayList<>();
        for(int side:new int[]{-1,1}) {
            for(int y:new int[]{-1,1}) rod(mesh,side*3.3,y*.50,side*31,y*.50,.18,0,.20,ALLOY);
            for(int x=4;x<31;x++) {
                double y=(x%2==0?.5:-.5);
                rod(mesh,side*x,y,side*(x+1),-y,.09,0,.10,GRAPHITE);
            }
            rod(mesh,side*4,0,side*31,0,.12,.15,.18,BUS);
            for (int root:new int[]{12,25}) {
                double x=side*root;
                rod(mesh,x,-.74,x,.74,1.34,0,1.18,GRAPHITE);
                rod(mesh,x,-.50,x,.50,1.42,0,1.25,ALLOY);
                rod(mesh,x,-.19,x,.19,1.46,0,1.30,BUS);
                for(int d:new int[]{-1,1}) {
                    rod(mesh,x,d*.7,x,d*15,.31,0,.31,ALLOY);
                    rod(mesh,x,d*.88,x,d*1.62,.64,0,.61,GRAPHITE);
                    for(int i:new int[]{-1,1}) {
                        double end=x+i*5.32;
                        rod(mesh,x,d*1.2,end,d*2.38,.073,.07,.10,GRAPHITE);
                        rod(mesh,end,d*2.36,end,d*14.99,.075,0,.085,ALLOY);
                        for(int row=0;row<6;row++) {
                            double y=d*(2.4+row*2.09);
                            rod(mesh,x,y,end,y,.062,0,.14,ALLOY);
                            rod(mesh,x+i*.23,y+d*1.04,end,y+d*1.04,1.98,0,.063,0xffffff,true);
                        }
                        rod(mesh,x,d*14.94,end,d*14.94,.10,0,.14,ALLOY);
                    }
                }
            }
        }
        return List.copyOf(mesh);
    }
    private static void rod(List<Point> mesh,double x,double y,double a,double b,double width,double z,double depth,int color) {
        rod(mesh,x,y,a,b,width,z,depth,color,false);
    }
    private static void rod(List<Point> mesh,double x,double y,double a,double b,double width,double z,double depth,int color,boolean cell) {
        Vec3 axis=new Vec3(a-x,b-y,0);
        Vec3 radius=new Vec3(y-b,a-x,0).normalize().scale(width*.5);
        Vec3 p=new Vec3(x,y,z-depth*.5);
        Vec3[] edge={p.subtract(radius),p.add(axis).subtract(radius),p.add(axis).add(radius),p.add(radius)};
        Vec3 back=new Vec3(0,0,depth);
        quad(mesh,edge[3],edge[2],edge[1],edge[0],color,cell);
        quad(mesh,edge[0].add(back),edge[1].add(back),edge[2].add(back),edge[3].add(back),color,cell);
        for(int j=0;j<4;j++) {
            Vec3 u=edge[j],v=edge[(j+1)%4];
            quad(mesh,u,v,v.add(back),u.add(back),cell?GRAPHITE:color,false);
        }
    }
    private static void quad(List<Point> mesh,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color,boolean cell) {
        Vec3 n=b.subtract(a).cross(d.subtract(a)).normalize();
        Vec3[] points={a,b,c,d};
        for(int k=0;k<4;k++) {
            Vec3 p=points[k];
            mesh.add(new Point((float)p.x,(float)p.y,(float)p.z,cell?(k==1||k==2?.498f:.002f):.75f,
                    k<2?.004f:.996f,color,(float)n.x,(float)n.y,(float)n.z));
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || !ClientStationScene.active())return;
        var anchor=ClientStationScene.arrayOrigin;
        if(anchor==null)return;
        var mc=Minecraft.getInstance();
        var origin=Vec3.atCenterOf(anchor.offset(2,1,ClientStationScene.arrayStart+1));
        var eye=event.getCamera().getPosition();
        if(mc.level==null||eye.distanceToSqr(origin)>352*352
                || !event.getFrustum().isVisible(new AABB(origin,origin).inflate(32,16,9))) return;
        // Disconnect each wing independently when its power root is removed.
        var poses=event.getPoseStack();
        atlas(mc);
        var type=RenderType.entitySolid(ATLAS);
        var buffers=mc.renderBuffers().bufferSource();
        if(ClientStationScene.arrayDrives && !StationTrimRenderer.replacesDock(anchor)) {
            var cap=anchor.offset(2,1,-3);
            if(mc.level.hasChunkAt(cap) && mc.level.getBlockState(cap).is(StationBlocks.BULKHEAD.get())) {
                poses.pushPose();
                poses.translate(cap.getX()+.5-eye.x,cap.getY()+.5-eye.y,cap.getZ()-eye.z);
                poses.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
                HvRenderers.stationHardware("p1_capture",poses,buffers,event.getPartialTick());
                if(!mc.level.getBlockState(cap).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN))
                    HvRenderers.stationHardware("p1_pressure_leaf",poses,buffers,event.getPartialTick());
                poses.popPose();
            }
        }
        int half=MODEL.size()/2;
        for(int side=0;side<2;side++) {
            var root=ClientStationScene.arrayDrives ? anchor.offset(StationTemplate.solarRoot(side==1)) : anchor.offset(side==0?-2:6,1,ClientStationScene.arrayStart+1);
            if(!mc.level.hasChunkAt(root)||!mc.level.getBlockState(root).is(ClientStationScene.arrayDrives
                    ? StationBlocks.SOLAR_BASE.get() : HvBlocks.PHOTOVOLTAIC_PANEL.get()))continue;
            if(ClientStationScene.arrayDrives) {
                var hub=Vec3.atCenterOf(root).subtract(eye);
                poses.pushPose();
                poses.translate(hub.x,hub.y,hub.z);
                HvRenderers.stationHardware("array_drive",poses,buffers,event.getPartialTick());
                poses.popPose();
            }
            poses.pushPose();
            poses.translate(origin.x-eye.x,origin.y-eye.y,origin.z-eye.z);
            var out=buffers.getBuffer(type);
            for(int i=side*half;i<(side+1)*half;i++) MODEL.get(i).emit(poses.last(),out);
            poses.popPose();
        }
        buffers.endBatch(type);
    }
}
