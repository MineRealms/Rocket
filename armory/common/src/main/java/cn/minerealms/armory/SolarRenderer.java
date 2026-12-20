package cn.minerealms.armory;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.RenderType;

/** The controller supports a three-block solar projection with a moving collar. */
public final class SolarRenderer implements BlockEntityRenderer<SolarPlant.Collector> {
    private static final ResourceLocation CROWN = ResourceLocation.fromNamespaceAndPath(Armory.ID,"models/solar_crown.glb");
    private static final ResourceLocation COLLAR = ResourceLocation.fromNamespaceAndPath(Armory.ID,"textures/entity/optics/collar.png");
    private static Method nativeDraw = discover();
    SolarRenderer(BlockEntityRendererProvider.Context context) {}

    // One mesh and one texture for the entire fallback.
    private static final class Collar {
        static final ModelPart MODEL = create();

        static ModelPart create() {
            MeshDefinition mesh = new MeshDefinition();
            for(int i=0;i<12;i++) {
                CubeListBuilder part=CubeListBuilder.create().texOffs(0,i%3==0 ? 24 : 0)
                        .addBox(-5,0,19,10,6,10);
                if(i%3==0)part.texOffs(0,48).addBox(-4,6,21,8,2,6);
                mesh.getRoot().addOrReplaceChild("segment_"+i,part,
                        PartPose.offsetAndRotation(0,0,0,0,i*(float)Math.PI/6,0));
            }
            return LayerDefinition.create(mesh,64,64).bakeRoot();
        }
    }

    private static Method discover() {
        if (!Platform.loaded("immersiveastra") || !Platform.loaded("assimploader")) return null;
        try {
            return Class.forName("cn.minerealms.ImmersiveAstra.client.rocket.NativeLaunchRenderer",false,
                    SolarRenderer.class.getClassLoader()).getMethod("drawAsset",ResourceLocation.class,
                    PoseStack.class,MultiBufferSource.class,int.class,float.class);
        } catch (ReflectiveOperationException | LinkageError e) { return null; }
    }

    private final net.minecraft.world.item.ItemStack tower =
            new net.minecraft.world.item.ItemStack(Armory.item(Gear.UV_HELIOSTAT));

    @Override public boolean shouldRenderOffScreen(SolarPlant.Collector tile) { return true; }

    @Override public void render(SolarPlant.Collector tile,float partial,PoseStack pose,MultiBufferSource out,int light,int overlay) {
        int mode=tile.getBlockState().getValue(WorkshopBlock.POWER);
        if(mode==0 || tile.getLevel()==null)return;
        // Sample open air at the collector instead of the opaque controller inside the platform.
        light=net.minecraft.client.renderer.LevelRenderer.getLightColor(tile.getLevel(),tile.getBlockPos().above(2));
        pose.pushPose();
        try {
            pose.translate(.5,2.5,.5);
            pose.scale(3,3,3);
            Minecraft.getInstance().getItemRenderer().renderStatic(tower,net.minecraft.world.item.ItemDisplayContext.NONE,
                    light,OverlayTexture.NO_OVERLAY,pose,out,tile.getLevel(),0);
            pose.translate(-.5,-.5,-.5);
            draw(pose,out,light,partial,mode);
        } finally { pose.popPose(); }
    }

    private static void draw(PoseStack pose,MultiBufferSource out,int light,float partial,int mode) {
        var client=Minecraft.getInstance();
        if(client.level==null)return;
        float t=mode==1 ? 0 : (client.level.getGameTime()%240)+partial;
        pose.pushPose();
        try {
            pose.translate(.5,.725+.014*Math.sin(t*Math.PI/60),.5);
            pose.mulPose(Axis.YP.rotationDegrees(t*1.5f));
            if(nativeDraw!=null) {
                try {
                    if(Boolean.TRUE.equals(nativeDraw.invoke(null,CROWN,pose,out,light,partial)))return;
                } catch (ReflectiveOperationException | LinkageError e) { nativeDraw=null; }
            }
            pose.scale(.125f,.125f,.125f);
            Collar.MODEL.render(pose,out.getBuffer(RenderType.entityCutoutNoCull(COLLAR)),light,OverlayTexture.NO_OVERLAY);
        } finally { pose.popPose(); }
    }
}
