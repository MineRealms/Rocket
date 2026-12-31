package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.AlienFace;
import cn.minerealms.ImmersiveAstra.civilization.ResidentWeaponLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ProximaRenderer<T extends Mob> extends MobRenderer<T, ProximaRenderer.Body<T>> {
    private final ResourceLocation texture;

    private ProximaRenderer(EntityRendererProvider.Context context, String name, boolean upright) {
        super(context, new Body<>(upright, name), .34f);
        texture = ResourceLocation.fromNamespaceAndPath(IA.MODID, "textures/entity/proxima_" + name + ".png");
        if (upright) {
            model.expressions(model.feeler != null ? AlienFace.Style.ANT
                    : model.cap != null ? AlienFace.Style.FUNGUS : AlienFace.Style.CANOPY, texture);
            addLayer(new ResidentWeaponLayer<>(this, context.getItemInHandRenderer()));
        }
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ProximaFrontier.GROWER.get(), c -> new ProximaRenderer<>(c, "grove_tender", true));
        event.registerEntityRenderer(ProximaFrontier.GUIDE.get(), c -> new ProximaRenderer<>(c, "night_guide", true));
        event.registerEntityRenderer(ProximaFrontier.DEER.get(), c -> new ProximaRenderer<>(c, "veil_deer", false));
        event.registerEntityRenderer(ProximaFrontier.LIZARD.get(), c -> new ProximaRenderer<>(c, "suncrest", false));
        event.registerEntityRenderer(ProximaFrontier.ANT_GROWER.get(), c -> new ProximaRenderer<>(c, "ant_grower", true));
        event.registerEntityRenderer(ProximaFrontier.ANT_SCOUT.get(), c -> new ProximaRenderer<>(c, "ant_scout", true));
        event.registerEntityRenderer(ProximaFrontier.ANT_WATCH.get(), c -> new ProximaRenderer<>(c, "ant_watch", true));
        event.registerEntityRenderer(ProximaFrontier.ANT_QUEEN.get(), c -> new ProximaRenderer<>(c, "ant_queen", true));
        event.registerEntityRenderer(ProximaFrontier.FUNGAL_GUARD.get(), c -> new ProximaRenderer<>(c, "fungal_guard", true));
        event.registerEntityRenderer(ProximaFrontier.FUNGAL_KING.get(), c -> new ProximaRenderer<>(c, "fungal_king", true));
        event.registerEntityRenderer(ProximaFrontier.MUSHROOM_FOLLOWER.get(), c -> new ProximaRenderer<>(c, "mushroom_follower", true));
    }

    @Override public ResourceLocation getTextureLocation(T entity) { return texture; }

    @Override protected void scale(T entity, PoseStack pose, float tick) {
        if (entity instanceof MushroomFollower) pose.scale(.69f, .69f, .69f);
    }

    static final class Body<T extends Mob> extends AlienFace.Model<T> implements ArmedModel {
        private final ModelPart root, head, tail;
        private final ModelPart feeler, otherFeeler, jaw, otherJaw, cap, crest;
        private final ModelPart[] legs = new ModelPart[4];
        private final boolean upright;

        Body(boolean upright, String name) {
            this.upright = upright;
            boolean deer = name.equals("veil_deer");
            var mesh = new MeshDefinition();
            var base = mesh.getRoot();
            if (upright) {
                boolean ant = name.startsWith("ant_");
                boolean mushroom = name.startsWith("fungal_") || name.equals("mushroom_follower");
                var head = CubeListBuilder.create().texOffs(0,0).addBox(-4,-8,-4,8,8,8);
                var skull = base.addOrReplaceChild("head", head, PartPose.offset(0,1,0));
                var body = CubeListBuilder.create().texOffs(0,20).addBox(-4,0,-3,8,14,6);
                if (ant) {
                    for (int s : new int[]{-1, 1}) {
                        skull.addOrReplaceChild("feeler" + s, CubeListBuilder.create().texOffs(78,0)
                                .addBox(-1,-6,-1,2,6,2), PartPose.offset(s*4,-7,-1));
                        skull.addOrReplaceChild("jaw" + s, CubeListBuilder.create().texOffs(34,0)
                                .addBox(-1,0,-4,2,3,4), PartPose.offset(s*3,-4,-3));
                    }
                    body.texOffs(88,24).addBox(-4,6,3,8,8,6).texOffs(32,20).addBox(-6,0,-3,12,4,7);
                } else if (mushroom) {
                    int brim = name.equals("fungal_king") ? 16 : 14;
                    skull.addOrReplaceChild("cap", CubeListBuilder.create()
                            .texOffs(34,0).addBox(-brim/2f,-2,-6,brim,2,12)
                            .texOffs(78,0).addBox(-5,-5,-4,10,3,8), PartPose.offset(0,-8,0));
                    body.texOffs(32,20).addBox(-6,0,-4,12,4,8).texOffs(0,44).addBox(-4,11,-4,8,5,8);
                } else {
                    skull.addOrReplaceChild("crest", CubeListBuilder.create()
                            .texOffs(34,0).addBox(-6,-2,-5,12,2,10)
                            .texOffs(78,0).addBox(-4,-5,-1,2,3,3).addBox(2,-5,-1,2,3,3),
                            PartPose.offset(0,-8,0));
                    body.texOffs(32,20).addBox(-6,0,-4,12,4,8).texOffs(0,44).addBox(-5,11,-4,10,5,8)
                            .texOffs(74,20).addBox(-5,8,-5,4,4,2);
                }
                base.addOrReplaceChild("body", body, PartPose.offset(0,1,0));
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
            feeler = head.hasChild("feeler-1") ? head.getChild("feeler-1") : null;
            otherFeeler = feeler == null ? null : head.getChild("feeler1");
            jaw = feeler == null ? null : head.getChild("jaw-1");
            otherJaw = feeler == null ? null : head.getChild("jaw1");
            cap = head.hasChild("cap") ? head.getChild("cap") : null;
            crest = head.hasChild("crest") ? head.getChild("crest") : null;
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
                crown(entity, time);
            }
            if (upright && entity instanceof MushroomFollower follower && follower.isInSittingPose()) {
                legs[2].xRot = -1.25f;
                legs[3].xRot = -1.25f;
            }
            if (tail != null) tail.yRot = Mth.cos(time*.16f)*(.14f+amount*.35f);
        }

        private void crown(T entity, float time) {
            float breath = acting.near() && !entity.isSleeping()
                    ? Mth.sin(time * .13f + (entity.getUUID().hashCode() & 31)) : 0;
            float open = acting.spread();
            float orient = acting.orient();
            float accent = acting.accent();
            if (feeler != null) {
                float sweep = .37f * open + .045f * breath + .073f*accent
                        + .21f*acting.intake() - .13f*acting.acknowledge();
                float turn = .16f * acting.gaze() + .12f * orient;
                feeler.zRot = -sweep + turn;
                otherFeeler.zRot = sweep + turn;
                float bend = .28f * acting.tension() - .25f * open + .24f*acting.acknowledge();
                // The leading feeler tracks a glance. Its partner stays
                // tucked for the catch in the throat, opening on release.
                float trail = acting.trailing();
                feeler.xRot = bend + .115f*orient - .28f*trail*Math.max(0, orient);
                otherFeeler.xRot = bend - .115f*orient + .28f*trail*Math.min(0, orient);
                jaw.yRot = .16f * acting.speech() + .1f * acting.tension();
                otherJaw.yRot = -jaw.yRot;
            } else if (cap != null) {
                float unfurl = .14f * open + .018f * breath + .021f*accent
                        + .08f*acting.intake() - .061f*acting.acknowledge();
                cap.zRot = (.054f + .09f*acting.trailing())*orient;
                cap.xScale = cap.zScale = 1 + unfurl;
                cap.yScale = 1 - .58f * unfurl;
                cap.y = -8 + Math.max(0, -.64f * open);
            } else {
                crest.zRot = acting.gaze() * .075f + .064f*orient;
                crest.xRot = -.12f * open + .016f * breath - .046f*accent - .13f*acting.trailing()
                        + .17f*acting.acknowledge() - .14f*acting.intake();
            }
        }
    }
}
