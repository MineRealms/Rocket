package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ArmoredVehicleRenderer extends EntityRenderer<ArmoredVehicle> {
    private static final ResourceLocation TEXTURE = ArmoredVehicles.id("textures/entity/armored_vehicle.png");
    private final ModelPart hull;
    private final ModelPart suspension;
    private final ModelPart[] rollers = new ModelPart[8];

    private ArmoredVehicleRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 1.35f;
        hull = model().bakeRoot();
        suspension = hull.getChild("spring_suspension");
        for (int i = 0; i < rollers.length; i++) rollers[i] = hull.getChild("roller_" + i);
    }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ArmoredVehicles.VEHICLE.get(), ArmoredVehicleRenderer::new);
        event.registerEntityRenderer(ArmoredVehicles.SPRING_TANK.get(), ArmoredVehicleRenderer::new);
    }

    @Override public ResourceLocation getTextureLocation(ArmoredVehicle entity) { return TEXTURE; }

    @Override public void render(ArmoredVehicle entity, float yaw, float partialTick, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        suspension.visible = entity.springTank();
        for (int i = 0; i < rollers.length; i++) rollers[i].xRot = entity.treadAngle(i / 4, partialTick);
        pose.pushPose();
        pose.translate(0, 2, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())));
        pose.scale(1, -1, 1);
        hull.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    private static LayerDefinition model() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        box(root, "frame", 0, 66, 0, 15, -21, -13, 0, 0, 26, 12, 42);
        box(root, "cabin_base", 0, 93, 0, 14, -10, -10, 0, 0, 20, 3, 22);
        box(root, "cabin_rear", 0, 93, 0, 3, -10, -10, 0, 0, 20, 11, 3);
        box(root, "roof_rear", 0, 123, 0, 0, -8, -9, 0, 0, 18, 3, 6);
        for (int side : new int[]{-1, 1}) {
            box(root, "cabin_wall_" + side, 0, 93, side * 9, 3, -7, -1, 0, 0, 2, 11, 19);
            box(root, "hatch_rim_" + side, 0, 123, side * 9, 0, -3, -1, 0, 0, 2, 3, 14);
        }
        box(root, "nose", 0, 139, 0, 20, 20, -15, 0, 0, 30, 8, 4);
        box(root, "rear", 0, 157, 0, 18, -22, -12, 0, 0, 24, 9, 4);
        box(root, "windshield", 0, 203, 0, 7, 12, -8, 0, 0, 16, 4, 1);
        box(root, "vent", 0, 139, 0, 12, -12, -7, 0, 0, 14, 3, 2);
        for (int side = 0; side < 2; side++) {
            int sign = side == 0 ? -1 : 1;
            box(root, "track_" + side, 0, 0, sign * 12, 23, -24, -3.5f, 0, 0, 7, 8, 48);
            box(root, "guard_" + side, 0, 92, sign * 12, 19, -21, -4, 0, 0, 8, 4, 42);
            box(root, "lamp_" + side, 0, 222, sign * 11, 16, 21, -1.5f, 0, 0, 3, 3, 1);
            for (int link = 0; link < 12; link++) {
                box(root, "link_" + side + "_" + link, 0, 54, sign * 12, 31, -24 + link * 4, -4, 0, 0, 8, 1, 3);
            }
            for (int index = 0; index < 4; index++) {
                box(root, "roller_" + (side * 4 + index), 0, 170, sign * 15.15f, 27, -16 + index * 10,
                        -.65f, -2.8f, -2.8f, 1.3f, 5.6f, 5.6f);
            }
        }
        var springs = root.addOrReplaceChild("spring_suspension", CubeListBuilder.create(), PartPose.ZERO);
        for (int side : new int[]{-1, 1}) for (int index = 0; index < 3; index++) {
            int z = -12 + index * 12;
            float x = side * 13.5f;
            var coil = CubeListBuilder.create().texOffs(0, 203)
                    .addBox(-.7f, 0, -.7f, 1.4f, 7, 1.4f);
            for (int ring = 0; ring < 4; ring++) {
                coil.texOffs(0, 222).addBox(-1.6f, ring * 1.75f, -2, 3.2f, .8f, 4);
            }
            springs.addOrReplaceChild("coil_" + side + "_" + index, coil, PartPose.offset(x, 15, z));
        }
        return LayerDefinition.create(mesh, 256, 256);
    }

    private static void box(PartDefinition root, String name, int u, int v, float x, float y, float z,
                            float dx, float dy, float dz, float width, float height, float length) {
        root.addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v)
                .addBox(dx, dy, dz, width, height, length), PartPose.offset(x, y, z));
    }
}
