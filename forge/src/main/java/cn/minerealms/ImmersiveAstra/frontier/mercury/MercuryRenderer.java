package cn.minerealms.ImmersiveAstra.frontier.mercury;

import static cn.minerealms.ImmersiveAstra.frontier.mercury.MercuryFrontier.*;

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
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MercuryRenderer extends MobRenderer<DeltaMob, MercuryRenderer.Body> {
    private enum Form { CLERK, DRILL, BEETLE, SPIDER }
    private final ResourceLocation texture;
    private static final ResourceLocation SERVICE = id("textures/entity/mercury_drill_walker_serviced.png");

    private MercuryRenderer(EntityRendererProvider.Context context, Form form, String name, float shadow) {
        super(context, new Body(form), shadow);
        texture = id("textures/entity/" + name + ".png");
        if (form == Form.CLERK || form == Form.DRILL && AlienFace.supports(SERVICE))
            model.expressions(AlienFace.Style.MERCURY, texture);
        if (form == Form.CLERK) addLayer(new ResidentWeaponLayer<>(this, context.getItemInHandRenderer()));
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(CLERK.get(), ctx -> new MercuryRenderer(ctx, Form.CLERK, CLERK.getId().getPath(), .4f));
        event.registerEntityRenderer(DRILL.get(), ctx -> new MercuryRenderer(ctx, Form.DRILL, DRILL.getId().getPath(), .69f));
        event.registerEntityRenderer(BEETLE.get(), ctx -> new MercuryRenderer(ctx, Form.BEETLE, BEETLE.getId().getPath(), .27f));
        event.registerEntityRenderer(SPIDER.get(), ctx -> new MercuryRenderer(ctx, Form.SPIDER, SPIDER.getId().getPath(), .43f));
    }

    @Override public ResourceLocation getTextureLocation(DeltaMob actor) { return actor.serviced() ? SERVICE : texture; }

    static final class Body extends AlienFace.Model<DeltaMob> implements ArmedModel {
        private final Form form;
        private final ModelPart root, head, tool;
        private final ModelPart[] legs;

        Body(Form form) {
            this.form = form;
            var mesh = new MeshDefinition();
            var r = mesh.getRoot();
            int count;
            switch (form) {
                case CLERK -> {
                    box(r, "chassis", 0, 0, 0, 11, 0, 8, 10, 6);
                    var head = box(r, "head", 0, 16, 0, 3, -.5f, 8, 6, 6);
                    box(head, "tool", 18, 25, -3, -4, 1.5f, 1, 4, 1);
                    for (int side : new int[]{-1, 1}) {
                        box(r, "shoulder" + side, 0, 16, side * 5, 9, 0, 3, 4, 5);
                        box(r, "arm" + side, 18, 17, side * 5, 14, -1, 2, 7, 3);
                        box(r, "panel" + side, 0, 0, side * 4, 9, 4, 7, 10, 1);
                    }
                    count = 2;
                }
                case DRILL -> {
                    box(r, "chassis", 0, 0, 0, 12, 0, 8, 8, 8);
                    box(r, "head", 0, 16, 0, 6, -2, 8, 6, 6);
                    for (int side : new int[]{-1, 1}) {
                        box(r, "tank" + side, 0, 0, side * 7, 12, 0, 6, 8, 8);
                        box(r, "fin" + side, 19, 16, side * 7, 6, 1, 2, 6, 4);
                    }
                    var bit = box(r, "tool", 0, 0, 0, 13, -7, 7, 7, 6);
                    box(bit, "flute", 0, 16, 0, 0, -4, 5, 5, 3);
                    box(bit, "tip", 20, 20, 0, 0, -6, 2, 2, 2);
                    count = 4;
                }
                case BEETLE, SPIDER -> {
                    boolean beetle = form == Form.BEETLE;
                    box(r, "chassis", 0, 0, 0, beetle ? 20 : 18, 2, 8, beetle ? 5 : 7, 8);
                    box(r, "head", 0, 16, 0, beetle ? 21 : 19, -4, 6, 4, 4);
                    box(r, "tool", 16, 22, 0, beetle ? 18 : 14, 2, 4, 2, 4);
                    for (int s : new int[]{-1, 1})
                        box(r, "fang" + s, 0, 27, 1.5f * s, beetle ? 21 : 20, -7, 1, 2, 3);
                    count = beetle ? 6 : 8;
                }
                default -> throw new IllegalStateException();
            }
            for (int i = 0; i < count; i++) {
                int side = i % 2 == 0 ? -1 : 1;
                String name = "leg" + i;
                if (form == Form.CLERK) box(r, name, 19, 16, 2 * side, 20, 0, 3, 8, 3);
                else if (form == Form.DRILL) box(r, name, 0, 0, 6 * side, 20, i < 2 ? -4 : 4, 5, 8, 6);
                else {
                    boolean spider = form == Form.SPIDER;
                    var limb = box(r, name, 0, 26, 5 * side, spider ? 19 : 21, i / 2 * 2 - 3, spider ? 6 : 4, 2, 1);
                    box(limb, "shin", 19, 16, (spider ? 2.5f : 1.5f) * side, spider ? 2 : 1, 0, 1, spider ? 6 : 4, 1);
                }
            }
            root = LayerDefinition.create(mesh, 32, 32).bakeRoot();
            head = root.getChild("head");
            tool = (form == Form.CLERK ? head : root).getChild("tool");
            legs = new ModelPart[count];
            for (int i = 0; i < count; i++) legs[i] = root.getChild("leg" + i);
        }

        private static PartDefinition box(PartDefinition r, String key, int u, int v,
                float x, float y, float z, int w, int h, int d) {
            return r.addOrReplaceChild(key, CubeListBuilder.create().texOffs(u, v).addBox(
                    -w * .5f, -h * .5f, -d * .5f, w, h, d), PartPose.offset(x, y, z));
        }

        @Override public ModelPart root() { return root; }

        @Override public void translateToHand(HumanoidArm arm, PoseStack pose) {
            root.getChild(arm == HumanoidArm.RIGHT ? "arm-1" : "arm1").translateAndRotate(pose);
            pose.translate(0, .2, 0);
        }

        @Override public void setupAnim(DeltaMob mob, float motion, float speed, float age, float yaw, float pitch) {
            head.yRot = yaw * Mth.DEG_TO_RAD * .72f;
            head.xRot = pitch * Mth.DEG_TO_RAD * .38f;
            if (form == Form.DRILL) {
                tool.zRot = age * (mob.winding() ? .85f : mob.serviced() ? 0 : .055f);
                acting.apply(mob, age, head, null, null, null, true);
                float bias = .12f * acting.orient();
                root.getChild("fin1").zRot = .24f * acting.spread()+bias;
                root.getChild("fin-1").zRot = -.24f * acting.spread()+bias;
            } else {
                tool.zRot = .08f * Mth.sin(age * .16f);
                if (form == Form.CLERK) {
                    var right = root.getChild("arm-1");
                    var left = root.getChild("arm1");
                    var body = root.getChild("chassis");
                    resetPosture(body, right, left);
                    (mob.getMainArm() == HumanoidArm.RIGHT ? right : left).xRot = -attackTime * 1.8f;
                    acting.apply(mob, age, head, body, right, left, attackTime > 0 || AlienFace.busy(mob));
                    tool.zRot += .42f * acting.spread();
                    float signal = .28f*acting.tension()+.09f*acting.accent()+.22f*acting.intake();
                    root.getChild("panel-1").yRot = -signal;
                    root.getChild("panel1").yRot = signal;
                }
            }
            for (int i = 0; i < legs.length; i++) {
                float stride = Mth.cos(motion * .85f + (i / 2 + i % 2) * Mth.PI) * speed;
                legs[i].xRot = stride * (form == Form.CLERK ? .95f : .38f);
                if (legs.length > 4) legs[i].yRot = stride * .4f;
            }
        }
    }
}
