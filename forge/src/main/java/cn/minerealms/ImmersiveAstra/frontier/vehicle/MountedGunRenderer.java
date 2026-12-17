package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

final class MountedGunRenderer extends EntityRenderer<MountedGun> {
    private static final ResourceLocation WHITE = ArmoredVehicles.id("textures/entity/aircraft_white.png");
    private static final int STEEL = 0x566675, DARK = 0x202834, BRASS = 0xe5a24a;
    private record Part(ModelPart model, int rgb) {}
    private final List<Part> base = new ArrayList<>(), field = new ArrayList<>(), air = new ArrayList<>();

    private static void box(List<Part> parts, int c, float x, float y, float z, float w, float h, float d) {
        var mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("shell", CubeListBuilder.create().texOffs(0,0)
                .addBox(x-w/2,y-h/2,z-d/2,w,h,d), PartPose.ZERO);
        parts.add(new Part(LayerDefinition.create(mesh, 64,64).bakeRoot(), c));
    }

    MountedGunRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = .7f;
        for (int s : new int[]{-1,1}) {
            box(base, DARK, s*6,1,0, 3,2,17);
            box(base, STEEL, s*6,2,0, 2,1,14);
            box(base, STEEL, 0,3,s*5, 14,2,2);
            box(base, DARK, s*4,17,0, 2,10,5);
            box(base, BRASS, s*5,21,0, 1,3,3);
        }
        box(base, STEEL, 0,4,0, 12,2,12);
        box(base, DARK, 0,9,0, 5,9,5);
        box(base, STEEL, 0,13,0, 11,3,7);
        for (boolean aa : new boolean[]{false,true}) {
            var parts = aa ? air : field;
            int accent = aa ? 0xd84928 : 0xa1ac65;
            box(parts, DARK, 0,0,0, 6,5,10);
            box(parts, accent, 0,2,0, 6.2f,1.4f,7);
            box(parts, STEEL, 0,3.5f,-1, 2,1.8f,5);
            box(parts, 0x59e6ec, 0,3.5f,-3.6f, 1.6f,1.3f,.3f);
            box(parts, accent, 3,-1,-2, 4,5,4);
            for (int x : aa ? new int[]{-2,2} : new int[]{0}) {
                box(parts, STEEL, x,0,10, 2.3f,2.3f,11);
                for (int i=6; i<=12; i+=2) box(parts, DARK, x,0,i, 2.6f,2.6f,.72f);
                box(parts, DARK, x,0,17, 1.45f,1.45f,5);
                box(parts, accent, x,0,19, 2.1f,2.1f,2);
                box(parts, DARK, x,0,20.2f, 1.4f,1.4f,.5f);
            }
        }
    }

    @Override public ResourceLocation getTextureLocation(MountedGun gun) { return WHITE; }
    @Override public void render(MountedGun gun, float yaw, float partial, PoseStack pose, MultiBufferSource buf, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, gun.yRotO, gun.getYRot())));
        pose.scale(.0625f,.0625f,.0625f);
        draw(base, pose, buf, light);
        pose.translate(0,21,0);
        pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(partial, gun.xRotO, gun.getXRot())));
        draw(gun.antiAir() ? air : field, pose, buf, light);
        pose.popPose();
        super.render(gun,yaw,partial,pose,buf,light);
    }

    private static void draw(List<Part> parts, PoseStack pose, MultiBufferSource buf, int light) {
        var out = buf.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for (var p : parts) p.model.render(pose,out,light,OverlayTexture.NO_OVERLAY,
                ((p.rgb >> 16) & 255)/255f, ((p.rgb >> 8) & 255)/255f, (p.rgb & 255)/255f, 1);
    }
}
