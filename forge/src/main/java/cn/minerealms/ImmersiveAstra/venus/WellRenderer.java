package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.AlienFace;
import cn.minerealms.ImmersiveAstra.civilization.ResidentWeaponLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IA.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class WellRenderer extends MobRenderer<VenusActor, WellRenderer.Rig> {
    private final ResourceLocation texture;

    private WellRenderer(EntityRendererProvider.Context ctx, DeepVenus.Kind kind) {
        super(ctx, new Rig(kind), kind.wild() ? .38f : .45f);
        texture = VenusContent.id("textures/entity/" + kind.id + ".png");
        if (!kind.wild()) model.expressions(switch (kind) {
            case WELL_PATROL -> AlienFace.Style.PATROL;
            case LIGHT_GATHERER -> AlienFace.Style.GATHERER;
            case SILENT_PRIEST -> AlienFace.Style.PRIEST;
            case ECHO_GUARD -> AlienFace.Style.ECHO;
            case BLIND_PRELATE -> AlienFace.Style.PRELATE;
            default -> throw new IllegalArgumentException(kind.id);
        }, texture);
        if (kind.focus != null) addLayer(new ResidentWeaponLayer<>(this, ctx.getItemInHandRenderer(), true));
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        for (var kind : DeepVenus.Kind.values())
            event.registerEntityRenderer(kind.type.get(), ctx -> new WellRenderer(ctx, kind));
    }

    @Override public ResourceLocation getTextureLocation(VenusActor actor) { return texture; }

    @Override protected void scale(VenusActor actor, PoseStack pose, float delta) {
        if (actor.kind == DeepVenus.Kind.BLIND_PRELATE) pose.scale(1.24f, 1.24f, 1.24f);
    }

    @Override public void render(VenusActor actor, float yaw, float delta, PoseStack pose, MultiBufferSource buffers, int light) {
        super.render(actor, yaw, delta, pose, buffers, light);
        if (actor.kind == DeepVenus.Kind.MIRROR_MOTH && actor.casting() && !actor.exposed()) {
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(side * .92, .24, .25);
                pose.scale(.72f,.72f,.72f);
                super.render(actor, yaw, delta, pose, buffers, light);
                pose.popPose();
            }
        }
    }

    static final class Rig extends AlienFace.Model<VenusActor> implements ArmedModel {
        private final ModelPart root;
        private final ModelPart[] segments;

        Rig(DeepVenus.Kind kind) {
            root = WellMeshes.layer(kind).bakeRoot();
            int count = switch (kind) {
                case RIFT_BORER -> 5;
                case WELL_LISTENER -> 4;
                default -> 0;
            };
            segments = new ModelPart[count];
            for (int i=0; i<count; i++)
                segments[i] = root.getChild((kind == DeepVenus.Kind.RIFT_BORER ? "segment" : "shell") + i);
        }

        @Override public ModelPart root() { return root; }

        @Override public void translateToHand(HumanoidArm arm, PoseStack pose) {
            root.getChild(arm == HumanoidArm.LEFT ? "left_arm" : "right_arm").translateAndRotate(pose);
        }

        @Override public void setupAnim(VenusActor actor, float swing, float amount, float age, float yaw, float pitch) {
            boolean casting = actor.casting();
            switch (actor.kind) {
                case MIRROR_MOTH -> {
                    root.y = Mth.sin(age*.15f)*1.6f;
                    float beat = actor.exposed() ? .08f : Mth.sin(age*.56f)*.44f - .30f;
                    root.xRot = -.25f;
                    root.getChild("left").zRot = beat;
                    root.getChild("right").zRot = -beat;
                }
                case RIFT_BORER -> {
                    for (int i=0; i<segments.length; i++) {
                        segments[i].x = Mth.sin(age*.22f-i*.84f)*(1+amount);
                        segments[i].y = 20 - (casting ? (5-i)*.85f : 0);
                    }
                }
                case WELL_LISTENER -> {
                    root.y = Mth.sin(age*.1f);
                    root.getChild("crown").yRot = age*.036f;
                    for (int i=0; i<segments.length; i++) {
                        segments[i].yRot = i*Mth.HALF_PI + Mth.PI/4 + Mth.sin(age*.05f)*.12f;
                        segments[i].xRot = casting || actor.exposed() ? -.68f : -.09f;
                        segments[i].zRot = .08f * Mth.sin(age*.12f + i*Mth.HALF_PI);
                    }
                }
                default -> {
                    float stride = Mth.cos(swing*.66f)*amount;
                    var head = root.getChild("head");
                    var body = root.getChild("body");
                    var right = root.getChild("right_arm");
                    var left = root.getChild("left_arm");
                    resetPosture(body, right, left);
                    head.yRot = yaw*Mth.DEG_TO_RAD;
                    head.xRot = pitch*Mth.DEG_TO_RAD;
                    right.xRot = casting ? -1.38f : -.42f-stride*.72f;
                    left.xRot = casting ? -1.14f : stride*.72f;
                    acting.apply(actor, age, head, body, right, left, casting || AlienFace.busy(actor));
                    if (casting) {
                        head.yRot = yaw*Mth.DEG_TO_RAD;
                        head.xRot = pitch*Mth.DEG_TO_RAD;
                    }
                    root.getChild("right_leg").xRot = stride;
                    root.getChild("left_leg").xRot = -stride;
                    if (actor.kind == DeepVenus.Kind.BLIND_PRELATE) {
                        root.getChild("halo").zRot = age*(actor.exposed() ? .018f : .045f);
                        root.getChild("halo").visible = !actor.exposed() || casting;
                    }
                }
            }
        }
    }
}
