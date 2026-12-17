package cn.minerealms.ImmersiveAstra.elevator;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The same measured parts drive the Blender preview and the native Minecraft model. */
final class WarpRenderer {
    private static final String[] SECTIONS={"stator","rotor","iris"};
    private static final String[] SURFACES={"porcelain","basalt","inductor","plasma"};
    private static final ModelPart[][][] MODELS=new ModelPart[2][3][4];
    private static final ModelPart CUBE=cube();
    private static boolean loaded;

    static void reload(){loaded=false;}
    private static ResourceLocation texture(String name){
        return ResourceLocation.fromNamespaceAndPath("immersiveastra","textures/entity/warp/"+name+".png");
    }
    private static CubeListBuilder unit(){
        return CubeListBuilder.create().texOffs(0,0).addBox(-8,-8,-8,16,16,16);
    }
    private static ModelPart cube(){
        MeshDefinition mesh=new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("cube",unit(),PartPose.ZERO);
        return LayerDefinition.create(mesh,64,32).bakeRoot();
    }
    private static boolean small(com.google.gson.JsonArray box){
        return box.get(4).getAsDouble()*box.get(5).getAsDouble()*box.get(6).getAsDouble()<.5;
    }
    private static void load(){
        loaded=true;
        var asset=ResourceLocation.fromNamespaceAndPath("immersiveastra","spacecraft/warp/assembly.json");
        try(var reader=Minecraft.getInstance().getResourceManager().openAsReader(asset)){
            var data=JsonParser.parseReader(reader).getAsJsonObject();
            for(int lod=0;lod<2;lod++)for(int s=0;s<SECTIONS.length;s++){
                var boxes=data.getAsJsonArray(SECTIONS[s]);
                for(int mat=0;mat<SURFACES.length;mat++){
                    var mesh=new MeshDefinition();
                    for(int i=0;i<boxes.size();i++){
                        var b=boxes.get(i).getAsJsonArray();
                        if(b.get(0).getAsInt()!=mat || lod>0 && small(b))continue;
                        float x=b.get(1).getAsFloat(), y=b.get(2).getAsFloat(), z=b.get(3).getAsFloat();
                        double a=Math.toRadians(b.get(7).getAsDouble());
                        float dx=(float)(x*Math.cos(a)-z*Math.sin(a));
                        float dz=(float)(z*Math.cos(a)+x*Math.sin(a));
                        mesh.getRoot().addOrReplaceChild("p"+i,unit(),PartPose.offsetAndRotation(
                                dx*16,y*16,dz*16,(float)-Math.toRadians(b.get(8).getAsDouble()),(float)-a,0));
                    }
                    var part=LayerDefinition.create(mesh,64,32).bakeRoot();
                    for(int i=0;i<boxes.size();i++){
                        var b=boxes.get(i).getAsJsonArray();
                        if(b.get(0).getAsInt()!=mat || lod>0 && small(b))continue;
                        var child=part.getChild("p"+i);
                        child.xScale=b.get(4).getAsFloat();
                        child.yScale=b.get(5).getAsFloat();
                        child.zScale=b.get(6).getAsFloat();
                    }
                    MODELS[lod][s][mat]=part;
                }
            }
        }catch(Exception error){
            MODELS[0][0][0]=null;
            com.mojang.logging.LogUtils.getLogger().error("Unable to bake warp assembly",error);
        }
    }

    static void draw(PoseStack pose,Vec3 camera,Frustum frustum,float partial){
        var mc=Minecraft.getInstance();
        var world=mc.level;
        if(world==null || WarpMachine.CLIENT.isEmpty())return;
        if(!loaded)load();
        if(MODELS[0][0][0]==null)return;
        var out=mc.renderBuffers().bufferSource();
        for(var m:WarpMachine.CLIENT){
            if(m==null || m.getLevel()!=world || !m.assembled)continue;
            var p=m.corner();
            var center=Vec3.atLowerCornerOf(p).add(16,0,16);
            double distance=center.distanceToSqr(camera);
            if(distance>192*192)continue;
            var parts=MODELS[distance>72*72?1:0];
            if(frustum!=null && !frustum.isVisible(new AABB(center.add(-16,0,-16),center.add(16,m.load>0?322:20,16))))continue;
            int light=LevelRenderer.getLightColor(world,m.getPos().above());
            double time=m.phaseStart==0?0:Math.max(0,world.getGameTime()-m.phaseStart+partial);
            // Integrate a linear 200 tick spin-up. Rejoining players see the same angular phase.
            float angle=(float)((time<200?time*time/400:time-100)%3600);
            pose.pushPose();
            try{
                pose.translate(center.x-camera.x,center.y-camera.y,center.z-camera.z);
                for(int mat=0;mat<4;mat++){
                    var buffer=out.getBuffer(RenderType.entityCutoutNoCull(texture(SURFACES[mat])));
                    for(int s=0;s<3;s++){
                        pose.pushPose();
                        if(s!=0)pose.mulPose(Axis.YP.rotationDegrees(angle*(s==1?.8f:-.5f)));
                        parts[s][mat].render(pose,buffer,mat==3 && time>0?LightTexture.FULL_BRIGHT:light,OverlayTexture.NO_OVERLAY);
                        pose.popPose();
                    }
                }
                if(m.load>0){
                    float power=Math.min(1,m.load/80f);
                    float width=.64f+power+.045f*(float)Math.sin(time*.12);
                    pose.translate(0,162,0);
                    for(int i=0;i<6;i++){
                        pose.pushPose();
                        pose.mulPose(Axis.YP.rotationDegrees(i%2*45+angle*.2f));
                        float radius=width*(1+(i/2)*.31f);
                        pose.scale(radius,320,radius);
                        var pass=i<2?RenderType.entityCutoutNoCull(texture("core")):RenderType.entityTranslucent(texture("sheath"));
                        CUBE.render(pose,out.getBuffer(pass),LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
                        pose.popPose();
                    }
                }
            }finally{pose.popPose();}
        }
    }
    private WarpRenderer(){}
}
