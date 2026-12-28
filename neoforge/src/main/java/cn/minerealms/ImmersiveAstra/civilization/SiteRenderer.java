package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.DeferredHolder;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class SiteRenderer extends MobRenderer<SiteInhabitant, SiteRenderer.Model> {
    private enum Shape {
        ENGINEER(Civilization.ENGINEER, AlienFace.Style.SITE),
        PORTER(Civilization.PORTER, AlienFace.Style.SITE),
        ICE_FACTOR(Civilization.ICE_FACTOR, AlienFace.Style.SITE),
        VENT_MECHANIC(Civilization.VENT_MECHANIC, AlienFace.Style.VENT),
        MENDER(Civilization.MENDER, AlienFace.Style.MENDER),
        SENTRY(Civilization.SENTRY, AlienFace.Style.SENTRY),
        LURKER(Civilization.LURKER, null);

        final DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> type;
        final AlienFace.Style face;

        Shape(DeferredHolder<EntityType<?>, EntityType<SiteInhabitant>> type, AlienFace.Style face) {
            this.type = type;
            this.face = face;
        }
    }

    private final ResourceLocation texture;

    private SiteRenderer(EntityRendererProvider.Context context, Shape shape) {
        super(context, new Model(shape), 0.4f);
        texture = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "textures/entity/" + shape.type.getId().getPath() + ".png");
        if (shape.face != null) model.expressions(shape.face, texture);
        if (model.rightArm != null) addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        for (var shape : Shape.values())
            event.registerEntityRenderer(shape.type.get(), ctx -> new SiteRenderer(ctx, shape));
    }

    @Override public ResourceLocation getTextureLocation(SiteInhabitant entity) {
        return texture;
    }

    static final class Model extends AlienFace.Model<SiteInhabitant> implements ArmedModel {
        private final ModelPart root;
        private final ModelPart head;
        private final ModelPart rightArm, leftArm;
        private final ModelPart[] legs;

        Model(Shape shape) {
            var mesh = new MeshDefinition();
            var base = mesh.getRoot();
            boolean upright = switch (shape) {
                case ENGINEER, PORTER, ICE_FACTOR, VENT_MECHANIC -> true;
                default -> false;
            };
            boolean sentry = shape == Shape.SENTRY;
            int hip = upright ? 13 : sentry ? 16 : 20;
            int height = upright ? 10 : sentry ? 8 : 5;
            int depth = upright ? 5 : 10;
            part(base, "body", 0, 16, 0, hip, 0, 10, height, depth);
            var skull = part(base, "head", 0, 0, 0, hip-height, upright ? 0 : -2, sentry ? 12 : 8, upright ? 7 : 4, 7);
            if (upright) {
                base.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(32, 16)
                        .addBox(-1.5f, 0, -2, 3, 9, 4), PartPose.offset(6, hip-10, 0));
                base.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(32, 16)
                        .addBox(-1.5f, 0, -2, 3, 9, 4), PartPose.offset(-6, hip-10, 0));
            }
            if (shape == Shape.PORTER) part(base, "cargo", 32, 0, 0, hip+1, 5, 11, 10, 6);
            if (shape == Shape.ENGINEER) part(skull, "antenna", 48, 16, 3, -5, 1, 2, 5, 2);
            if (shape == Shape.ICE_FACTOR) {
                part(base, "insulated_collar", 0, 47, 0, hip-height+3, 0, 12, 3, 7);
                part(base, "dispatch_satchel", 38, 43, -3, hip+1, -3, 6, 5, 3);
            }
            if (shape == Shape.VENT_MECHANIC) {
                part(base, "air_filter_left", 0, 45, -3, hip, 4, 4, 9, 4);
                part(base, "air_filter_right", 0, 45, 3, hip, 4, 4, 9, 4);
                part(skull, "respirator", 32, 44, 0, -1, -4, 6, 3, 3);
            }
            if (shape == Shape.LURKER) part(base, "tail", 32, 0, 0, hip, 7, 5, 3, 9);
            int count = upright ? 2 : 4;
            for (int i = 0; i < count; i++) {
                base.addOrReplaceChild("leg"+i, CubeListBuilder.create().texOffs(16,32)
                        .addBox(-1.5f,0,-2,3,24-hip,4), PartPose.offset(i%2==0 ? -3 : 3, hip, upright ? 0 : i<2 ? -4 : 4));
            }
            root = LayerDefinition.create(mesh,64,64).bakeRoot();
            head = root.getChild("head");
            rightArm = upright ? root.getChild("right_arm") : null;
            leftArm = upright ? root.getChild("left_arm") : null;
            legs = new ModelPart[count];
            for (int i=0; i<count; i++) legs[i]=root.getChild("leg"+i);
        }

        private static PartDefinition part(PartDefinition parent, String id, int u, int v, int x, int y, int z, int w, int h, int d) {
            return parent.addOrReplaceChild(id, CubeListBuilder.create().texOffs(u,v).addBox(-w/2f,-h,-d/2f,w,h,d),PartPose.offset(x,y,z));
        }

        @Override public ModelPart root() { return root; }
        @Override public void translateToHand(HumanoidArm arm, PoseStack pose) {
            var part = arm == HumanoidArm.RIGHT ? rightArm : leftArm;
            if (part != null) part.translateAndRotate(pose);
        }

        @Override public void setupAnim(SiteInhabitant mob,float swing,float amount,float age,float yaw,float pitch) {
            head.yRot = yaw * Mth.DEG_TO_RAD;
            head.xRot = pitch * Mth.DEG_TO_RAD;
            for (int i=0; i<legs.length; i++)
                legs[i].xRot=Mth.cos(swing*0.66f + (i==0 || i==3 ? 0 : Mth.PI))*amount;
            if (rightArm != null) {
                var body = root.getChild("body");
                resetPosture(body, rightArm, leftArm);
                rightArm.xRot = legs[0].xRot * .5f;
                leftArm.xRot = legs[1].xRot * .5f;
                var hand = mob.getMainArm() == HumanoidArm.RIGHT ? rightArm : leftArm;
                hand.xRot -= attackTime * 1.8f;
                acting.apply(mob, age, head, body, rightArm, leftArm, attackTime > 0 || AlienFace.busy(mob));
                if (head.hasChild("antenna")) head.getChild("antenna").zRot =
                        .36f*acting.spread() + .14f*acting.orient() - .19f*acting.acknowledge();
                if (head.hasChild("respirator"))
                    head.getChild("respirator").y = acting.active() ?
                            -.75f + .25f*acting.speech() - .19f*acting.intake() : -1;
            } else if (!root.hasChild("tail")) {
                acting.apply(mob, age, head, null, null, null, true);
            }
        }
    }
}
