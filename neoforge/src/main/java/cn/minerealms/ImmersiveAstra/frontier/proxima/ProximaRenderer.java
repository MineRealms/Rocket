package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.AlienFace;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class ProximaRenderer<T extends Mob> extends MobRenderer<T, ProximaRenderer.Body<T>> {
    private final ResourceLocation texture;

    private ProximaRenderer(EntityRendererProvider.Context context, String name, boolean upright) {
        super(context, new Body<>(upright, name.equals("veil_deer")), .34f);
        texture = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "textures/entity/proxima_" + name + ".png");
        if (upright) {
            model.expressions(AlienFace.Style.CANOPY, texture);
            addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
        }
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ProximaFrontier.GROWER.get(), c -> new ProximaRenderer<>(c, "grove_tender", true));
        event.registerEntityRenderer(ProximaFrontier.GUIDE.get(), c -> new ProximaRenderer<>(c, "night_guide", true));
        event.registerEntityRenderer(ProximaFrontier.DEER.get(), c -> new ProximaRenderer<>(c, "veil_deer", false));
        event.registerEntityRenderer(ProximaFrontier.LIZARD.get(), c -> new ProximaRenderer<>(c, "suncrest", false));
    }

    @Override public ResourceLocation getTextureLocation(T entity) { return texture; }

    static final class Body<T extends Mob> extends AlienFace.Model<T> implements ArmedModel {
        private final ModelPart root, head, tail;
        private final ModelPart[] legs = new ModelPart[4];
        private final boolean upright;

        Body(boolean upright, boolean deer) {
            this.upright = upright;
            var mesh = new MeshDefinition();
            var base = mesh.getRoot();
            if (upright) {
                // A hood with a bifurcated crown, a poncho and a slung seed pouch.
                var skull = base.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0,0)
                        .addBox(-4,-8,-4,8,8,8), PartPose.offset(0,1,0));
                skull.addOrReplaceChild("crest", CubeListBuilder.create()
                        .texOffs(34,0).addBox(-6,-2,-5,12,2,10)
                        .texOffs(78,0).addBox(-4,-5,-1,2,3,3).addBox(2,-5,-1,2,3,3),
                        PartPose.offset(0,-8,0));
                base.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0,20).addBox(-4,0,-3,8,14,6)
                        .texOffs(32,20).addBox(-6,0,-4,12,4,8)
                        .texOffs(0,44).addBox(-5,11,-4,10,5,8)
                        .texOffs(74,20).addBox(-5,8,-5,4,4,2), PartPose.offset(0,1,0));
                for (int i=0; i<4; i++) {
                    int s = (i%2==0 ? -1 : 1);
                    boolean arm = i < 2;
                    base.addOrReplaceChild("limb"+i, CubeListBuilder.create().texOffs(arm?48:66,40)
                            .addBox(-1.5f,0,-1.5f,3,arm?12:8,3), PartPose.offset(s*(arm?5.5f:2),arm?3:16,0));
                }
            } else {
                int y = deer ? 13 : 18;
                var headMesh = CubeListBuilder.create().texOffs(0,0).addBox(-3,-3,-6,6,5,6)
                        .texOffs(28,0).addBox(-2,-1,-8,4,2,3);
                if (deer) {
                    headMesh.texOffs(42,0).addBox(-5,-6,-3,2,5,2).addBox(3,-6,-3,2,5,2)
                            .texOffs(52,0).addBox(-6,-7,-3,2,2,2).addBox(4,-7,-3,2,2,2);
                } else {
                    headMesh.texOffs(44,0).addBox(-1,-6,-4,2,4,5)
                            .texOffs(64,0).addBox(-5,-4,-2,10,6,1);
                }
                base.addOrReplaceChild("head", headMesh, PartPose.offset(0,y-(deer?3:0),-5));
                var body = CubeListBuilder.create().texOffs(0,16).addBox(-4,-3,-6,8,6,13);
                if (deer) body.texOffs(48,16).addBox(-2,-6,-7,4,5,5);
                else body.texOffs(48,16).addBox(-1,-5,-5,2,3,11);
                base.addOrReplaceChild("body", body, PartPose.offset(0,y,0));
                base.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(0,40)
                        .addBox(-1.5f,-1,0,3,2,deer?4:12), PartPose.offset(0,y-1,7));
                for (int i=0;i<4;i++) {
                    int s = i%2==0 ? -1 : 1;
                    base.addOrReplaceChild("limb"+i,CubeListBuilder.create().texOffs(44,40)
                            .addBox(-1,0,-1.5f,2,23-y,3), PartPose.offset(s*(deer?3:4),y+1,i<2?-4:4));
                }
            }
            root = LayerDefinition.create(mesh,128,64).bakeRoot();
            head = root.getChild("head");
            tail = upright ? null : root.getChild("tail");
            for(int i=0;i<4;i++) legs[i]=root.getChild("limb"+i);
        }

        @Override public ModelPart root() { return root; }
        @Override public void translateToHand(HumanoidArm arm, PoseStack pose) {
            legs[arm == HumanoidArm.RIGHT ? 0 : 1].translateAndRotate(pose);
        }

        @Override public void setupAnim(T entity, float swing, float amount, float time, float yaw, float pitch) {
            if (upright) resetPosture(root.getChild("body"), legs[0], legs[1]);
            head.xRot = pitch * Mth.DEG_TO_RAD * .65f;
            head.yRot = yaw * Mth.DEG_TO_RAD;
            for (int i=0;i<4;i++) {
                float gait = Mth.cos(swing*.72f + (i==0 || i==3 ? 0 : Mth.PI)) * amount;
                legs[i].xRot = upright && i < 2 ? gait*.4f-.26f : gait*.9f;
            }
            if (upright) {
                legs[entity.getMainArm() == HumanoidArm.RIGHT ? 0 : 1].xRot -= attackTime * 1.8f;
                acting.apply(entity, time, head, root.getChild("body"), legs[0], legs[1],
                        attackTime > 0 || AlienFace.busy(entity));
                var crest = head.getChild("crest");
                float breath = acting.near() && !entity.isSleeping()
                        ? Mth.sin(time * .13f + (entity.getUUID().hashCode() & 31)) : 0;
                crest.zRot = acting.gaze() * .075f + .064f*acting.orient();
                crest.xRot = -.12f * acting.spread() + .016f * breath - .046f*acting.accent()
                        + .17f*acting.acknowledge() - .14f*acting.intake();
            }
            if (tail != null) tail.yRot = Mth.cos(time*.16f)*(.14f+amount*.35f);
        }
    }
}
