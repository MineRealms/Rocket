package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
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
    private final ModelPart turret = turret().bakeRoot();
    private final ModelPart barrel = turret.getChild("barrel");
    private final ModelPart collar = turret.getChild("collar");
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
        var mc = Minecraft.getInstance();
        if (mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() != null
                && mc.getCameraEntity().getVehicle() == entity) return;
        suspension.visible = entity.springTank();
        for (int i = 0; i < rollers.length; i++) rollers[i].xRot = entity.treadAngle(i / 4, partialTick);
        pose.pushPose();
        pose.translate(0, 2, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())));
        pose.scale(1, -1, 1);
        hull.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        var rider = entity.getFirstPassenger();
        collar.visible = rider != null;
        float azimuth = rider == null ? Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())
                : rider.getViewYRot(partialTick);
        float pitch = rider == null ? 0 : Mth.clamp(rider.getViewXRot(partialTick),
                -ArmoredVehicle.MAX_ELEVATION, ArmoredVehicle.MAX_DEPRESSION);
        float delay = entity.readyAt() - entity.level().getGameTime() - partialTick;
        // ModelPart uses down-positive Y. Pitch and recoil are relative to the turntable, not the hull.
        barrel.xRot = -pitch * Mth.DEG_TO_RAD;
        barrel.z = -1.6f * Mth.clamp(delay / ArmoredVehicle.RELOAD_TICKS, 0, 1) * Mth.cos(barrel.xRot);
        barrel.y = -barrel.z * Mth.sin(barrel.xRot);
        pose.pushPose();
        pose.translate(0, ArmoredVehicle.GUN_HEIGHT - (rider == null ? ArmoredVehicle.TURRET_LIFT : 0), 0);
        pose.mulPose(Axis.YP.rotationDegrees(-azimuth));
        pose.scale(1, -1, 1);
        turret.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    private static LayerDefinition model() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        box(root, "frame", 0, 66, 0, 15, -21, -13, 0, 0, 26, 12, 42);
        box(root, "cabin_base", 0, 93, 0, 14, -10, -10, 0, 0, 20, 3, 22);
        box(root, "cabin", 0, 78, 0, 9, -10, -10, 0, 0, 20, 5, 22);
        box(root, "deck", 0, 121, 0, 8, -11, -11, 0, 0, 22, 1, 24);
        for (int side : new int[]{-1, 1}) {
            box(root, "skirt_" + side, 0, 95, side * 11, 11, -9, -1, 0, 0, 2, 4, 21);
            box(root, "viewport_" + side, 0, 200, side * 10, 9, 2, -.5f, 0, 0, 1, 1, 7);
        }
        box(root, "nose", 0, 139, 0, 20, 20, -15, 0, 0, 30, 7, 4);
        box(root, "bumper", 0, 3, 0, 23, 23, -8, 0, 0, 16, 3, 1.5f);
        for (int slat = 0; slat < 5; slat++)
            box(root, "grille_" + slat, 0, 16, 0, 14.5f, -19 + 1.5f * slat, -8, 0, 0, 16, .5f, 1);
        box(root, "rear", 0, 157, 0, 18, -22, -12, 0, 0, 24, 9, 4);
        box(root, "windshield", 0, 203, 0, 9, 12, -8, 0, 0, 16, 2, 1);
        box(root, "pillar", 0, 148, 0, 9, 12, -1, 0, 0, 2, 2, 1.25f);
        box(root, "vent", 0, 139, 0, 12, -12, -7, 0, 0, 14, 3, 2);
        for (int side = 0; side < 2; side++) {
            int sign = side == 0 ? -1 : 1;
            box(root, "track_" + side, 0, 0, sign * 12, 23, -23.9f, -3.5f, 0, 0, 7, 8, 47.8f);
            box(root, "light_case_" + side, 0, 139, sign * 11, 15, 19, -2.5f, 0, 0, 5, 5, 2);
            for (int panel = 0; panel < 3; panel++)
                box(root, "armor_" + side + "_" + panel, 0, 105, sign * 15.75f, 19.5f, -19 + 13 * panel,
                        -.5f, 0, 0, 1, 4, 12);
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

    private static LayerDefinition turret() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        var collar = root.addOrReplaceChild("collar", CubeListBuilder.create(), PartPose.ZERO);
        box(collar, "turntable", 0, 140, 0, 8, -8, -8, 0, 0, 16, 2, 16);
        box(collar, "bearing", 0, 4, 0, 7, -7, -7, 0, 0, 14, 1, 14);
        box(collar, "lift", 0, 90, 0, 2, -8, -8, 0, 0, 16, 5, 16);
        for (int side : new int[]{-1, 1}) {
            box(collar, "apron_" + side, 0, 110, side * 8, 2, -7, -1, 0, 0, 2, 4, 13);
            box(collar, "pin_" + side, 0, 165, side * 9, 3, 1, -.5f, 0, 0, 1, 2, 2);
        }
        box(collar, "port", 0, 202, 0, 3, 8, -5, 0, 0, 10, 2, .5f);
        box(root, "ring", 0, 139, 0, 1, -7, -7, 0, 0, 14, 1, 14);
        box(root, "housing", 0, 85, 0, -4, -9, -7, 0, 0, 14, 5, 16);
        box(root, "lid", 0, 110, 0, -5, -7, -6, 0, 0, 12, 1, 12);
        box(root, "hatch", 0, 142, 0, -6, -6, -4, 0, 0, 7, 1, 6);
        box(root, "sight", 0, 8, 4, -6, 2, -1.5f, 0, 0, 3, 3, 4);
        box(root, "lens", 0, 203, 4, -5.5f, 6, -1, 0, 0, 2, 2, .5f);
        box(root, "stowage", 0, 137, 0, -3, -11, -6, 0, 0, 12, 4, 2);
        for (int side : new int[]{-1, 1}) {
            box(root, "cheek_" + side, 0, 110, side * 6, -3, 6, -2, 0, 0, 4, 5, 3);
            box(root, "plate_" + side, 0, 100, side * 8, -3, -7, -1, 0, 0, 2, 4, 12);
            box(root, "stripe_" + side, 0, 222, side * 9, -2, 1, -.25f, 0, 0, .5f, 2, 3);
        }
        for (int side : new int[]{-1, 1}) {
            box(root, "lifting_eye_" + side, 0, 12, side*4, -5.6f, -2, -1, 0, 0, 2, 1, 1);
            box(root, "rail_" + side, 0, 144, side*7, -4, -6, -.5f, 0, 0, 1, 1, 9);
            for (int i=0; i<4; i++)
                box(root, "vent_" + side + "_" + i, 0, 4, side*9, -2.5f, -6 + i*1.5f, -.25f, 0, 0, .5f, 2, .65f);
        }
        var gun = root.addOrReplaceChild("barrel", CubeListBuilder.create(), PartPose.ZERO);
        box(gun, "mantlet", 0, 140, 0, 0, 5, -3, -2, 0, 6, 4, 6);
        box(gun, "sleeve", 0, 165, 0, 0, 11, -2, -1.75f, 0, 4, 3.5f, 6);
        box(gun, "tube", 0, 3, 0, 0, 17, -1, -1, 0, 2, 2, 13);
        box(gun, "collar", 0, 220, 0, 0, 25, -1.25f, -1.25f, 0, 2.5f, 2.5f, 1.5f);
        box(gun, "brake", 0, 143, 0, 0, 30, -1.75f, -1.5f, 0, 3.5f, 3, 4);
        box(gun, "bore", 0, 0, 0, 0, 34, -1, -1, 0, 2, 2, .1f);
        return LayerDefinition.create(mesh, 256, 256);
    }

    private static void box(PartDefinition root, String name, int u, int v, float x, float y, float z,
                            float dx, float dy, float dz, float width, float height, float length) {
        root.addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v)
                .addBox(dx, dy, dz, width, height, length), PartPose.offset(x, y, z));
    }
}
