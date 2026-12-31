package cn.minerealms.ImmersiveAstra.frontier.mars;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.AlienFace;
import cn.minerealms.ImmersiveAstra.civilization.ResidentWeaponLayer;
import cn.minerealms.ImmersiveAstra.frontier.banking.Banking;
import cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear;
import cn.minerealms.ImmersiveAstra.frontier.raid.Pursuer;
import cn.minerealms.ImmersiveAstra.frontier.raid.Raiders;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class RedvaultRenderer<T extends Mob> extends MobRenderer<T, RedvaultRenderer.Suit<T>> {
    private static final ModelLayerLocation CITIZEN = layer("mars_city_citizen");
    private static final ModelLayerLocation EVA = layer("frontier_eva");
    private static final java.util.Set<String> SUITS = java.util.Set.of("interstellar_raider",
            "elite_interstellar_raider", "star_pilot", "grand_judge", "interstellar_assassin", "exchange_guard");
    private static final ModelLayerLocation WARDEN = layer("mars_city_warden");
    private final ResourceLocation texture;
    private final boolean machine;

    private static ModelLayerLocation layer(String key) {
        return new ModelLayerLocation(MarsFrontier.id(key), "main");
    }

    private RedvaultRenderer(EntityRendererProvider.Context context, String key, boolean machine) {
        super(context, new Suit<>(context.bakeLayer(machine ? WARDEN : SUITS.contains(key) ? EVA : CITIZEN)),
                machine ? .72f : .44f);
        this.texture = MarsFrontier.id("textures/entity/" + key + ".png");
        this.machine = machine;
        // Keep the banker's original face intact. Suit.setupAnim still poses the body.
        if (!key.equals("interstellar_banker")) model.expressions(switch (key) {
            case "interstellar_trader", "exchange_guard" -> AlienFace.Style.EXCHANGE;
            case "ceres_black_marketeer" -> AlienFace.Style.BROKER;
            case "star_pilot" -> AlienFace.Style.PILOT;
            default -> machine ? AlienFace.Style.WARDEN
                    : SUITS.contains(key) ? AlienFace.Style.EVA : AlienFace.Style.MARS;
        }, texture);
        if (!machine) addLayer(new ResidentWeaponLayer<>(this, context.getItemInHandRenderer()));
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(CITIZEN, () -> Suit.mesh(false, false));
        event.registerLayerDefinition(EVA, () -> Suit.mesh(false, true));
        event.registerLayerDefinition(WARDEN, () -> Suit.mesh(true, false));
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        for (var raider : java.util.List.of(Raiders.REGULAR, Raiders.ELITE))
            event.registerEntityRenderer(raider.get(), ctx -> new RedvaultRenderer<>(ctx, raider.getId().getPath(), false));
        for (var hunter : java.util.List.of(Raiders.ASSASSIN, Raiders.JUDGE))
            event.registerEntityRenderer(hunter.get(), ctx -> new RedvaultRenderer<>(ctx, hunter.getId().getPath(), false));
        event.registerEntityRenderer(cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles.PILOT.get(),
                ctx -> new RedvaultRenderer<>(ctx, "star_pilot", false));
        for (var citizen : MarsFrontier.GUILDS)
            event.registerEntityRenderer(citizen.get(), ctx -> new RedvaultRenderer<>(ctx, citizen.getId().getPath(), false));
        event.registerEntityRenderer(MarsFrontier.WARDEN.get(),
                ctx -> new RedvaultRenderer<>(ctx, "mars_city_warden", true));
        event.registerEntityRenderer(Banking.BANKER.get(),
                ctx -> new RedvaultRenderer<>(ctx, "interstellar_banker", false));
        event.registerEntityRenderer(cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange.GUARD.get(),
                ctx -> new RedvaultRenderer<>(ctx, "exchange_guard", false));
        event.registerEntityRenderer(cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange.TRADER.get(),
                ctx -> new RedvaultRenderer<>(ctx, "interstellar_trader", false));
        event.registerEntityRenderer(cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange.BROKER.get(),
                ctx -> new RedvaultRenderer<>(ctx, "ceres_black_marketeer", false));
    }

    public static net.minecraft.client.model.EntityModel<cn.minerealms.ImmersiveAstra.frontier.vehicle.StarPilot>
    cockpitPilot(EntityRendererProvider.Context context) {
        var pilot = new Suit<cn.minerealms.ImmersiveAstra.frontier.vehicle.StarPilot>(context.bakeLayer(EVA));
        pilot.expressions(AlienFace.Style.PILOT, MarsFrontier.id("textures/entity/star_pilot.png"));
        return pilot;
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return texture;
    }

    @Override
    protected void scale(T entity, PoseStack pose, float partialTick) {
        if (machine) pose.scale(1.1f, 1.1f, 1.1f);
    }

    static final class Suit<T extends Mob> extends AlienFace.Model<T> implements ArmedModel {
        private final ModelPart root, head, leftLeg, rightLeg, leftArm, rightArm;

        Suit(ModelPart root) {
            this.root = root;
            head = root.getChild("head");
            leftLeg = root.getChild("left_leg");
            rightLeg = root.getChild("right_leg");
            leftArm = root.getChild("left_arm");
            rightArm = root.getChild("right_arm");
        }

        static LayerDefinition mesh(boolean bot, boolean eva) {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            int hip = bot ? 12 : 14;
            int shoulder = bot ? 0 : 3;
            var head = CubeListBuilder.create().texOffs(0, 0);
            var body = CubeListBuilder.create().texOffs(0, 19);
            if (bot) {
                head.addBox(-6, -8, -5, 12, 8, 10).texOffs(48, 10).addBox(-3, -5, -6, 6, 3, 1);
                body.addBox(-7, 0, -4, 14, 12, 8).texOffs(48, 16).addBox(-3, 3, -5, 6, 6, 1);
            } else {
                head.addBox(-5, -9, -4, 10, 9, 8).texOffs(48, 10).addBox(-2, -4, -6, 4, 3, 2)
                        .texOffs(48, 0).addBox(-2, -10, -3, 4, 1, 4);
                body.addBox(-5, 0, -3, 10, 11, 6).texOffs(40, 24).addBox(-4, 1, 3, 8, 9, 3);
            }
            if (eva) {
                head.texOffs(9, 8).addBox(-4.5f, -8.4f, -4.5f, 9, 1, 1);
                body.texOffs(10, 26).addBox(-3, -.3f, -3.4f, 6, 1, 1);
                for (int side : new int[]{-1, 1}) {
                    head.texOffs(48, 10).addBox(side * 5 - .5f, -6, -2, 1, 4, 4)
                            .texOffs(48, 0).addBox(side * 5.5f - .5f, -5, -1, 1, 2, 2);
                    body.texOffs(48, 10).addBox(side * 3 - 1, 2, 5.6f, 2, 7, 1.5f)
                            .texOffs(48, 0).addBox(side * 3 - 1, 8, 5.6f, 2, 1, 1.6f);
                }
            }
            root.addOrReplaceChild("head", head, PartPose.offset(0, shoulder, bot ? -1 : 0));
            root.addOrReplaceChild("body", body, PartPose.offset(0, shoulder, 0));
            for (int side : new int[]{-1, 1}) {
                String prefix = side < 0 ? "right_" : "left_";
                var leg = CubeListBuilder.create().texOffs(0, 40);
                var arm = CubeListBuilder.create().texOffs(25, 40);
                if (bot) {
                    leg.addBox(-2.5f, 0, -3.5f, 5, 12, 7);
                    arm.addBox(-2.5f, -1, -3, 5, 12, 6).texOffs(48, 33).addBox(-3, -2, -3, 6, 4, 2);
                } else {
                    leg.addBox(-2, 0, -2, 4, 10, 5);
                    arm.addBox(-2, -1, -2, 4, 10, 5);
                }
                root.addOrReplaceChild(prefix + "leg", leg, PartPose.offset(side * (bot ? 4 : 2.1f), hip, 0));
                root.addOrReplaceChild(prefix + "arm", arm, PartPose.offset(side * (bot ? 9.5f : 7), shoulder + 2, 0));
            }
            return LayerDefinition.create(mesh, 64, 64);
        }

        @Override
        public ModelPart root() {
            return root;
        }

        @Override
        public void translateToHand(HumanoidArm arm, PoseStack pose) {
            (arm == HumanoidArm.RIGHT ? rightArm : leftArm).translateAndRotate(pose);
        }

        @Override
        public void setupAnim(T entity, float time, float motion, float age, float yaw, float pitch) {
            var body = root.getChild("body");
            resetPosture(body, rightArm, leftArm);
            head.yRot = yaw * Mth.DEG_TO_RAD;
            head.xRot = pitch * Mth.DEG_TO_RAD;
            leftLeg.xRot = Mth.cos(time * .66f) * motion * .85f;
            rightLeg.xRot = -leftLeg.xRot;
            leftArm.xRot = rightLeg.xRot * .65f;
            rightArm.xRot = leftLeg.xRot * .65f;
            leftArm.zRot = -.065f + .025f * Mth.cos(age * .08f);
            rightArm.zRot = -leftArm.zRot;
            var hand = entity.getMainArm() == HumanoidArm.RIGHT ? rightArm : leftArm;
            leftArm.yRot = rightArm.yRot = 0;
            boolean aiming = entity instanceof Pursuer && entity.getMainHandItem().is(FrontierGear.LASER.get());
            boolean trading = entity instanceof GuildTrader trader && trader.isTrading();
            acting.apply(entity, age, head, body, rightArm, leftArm,
                    aiming || trading || attackTime > 0 || AlienFace.busy(entity));
            if (aiming) {
                head.yRot = yaw * Mth.DEG_TO_RAD;
                head.xRot = pitch * Mth.DEG_TO_RAD;
                var support = hand == rightArm ? leftArm : rightArm;
                float side = hand == rightArm ? 1 : -1;
                hand.xRot = head.xRot - Mth.HALF_PI - .16f * Mth.sin(attackTime * Mth.PI);
                hand.yRot = head.yRot - .12f * side;
                support.xRot = head.xRot - 1.34f;
                support.yRot = head.yRot + .55f * side;
            } else hand.xRot -= attackTime * 1.8f;
            if (trading) leftArm.xRot = -1.2f;
            if (entity.getVehicle() instanceof cn.minerealms.ImmersiveAstra.frontier.vehicle.Aircraft) {
                leftLeg.xRot = rightLeg.xRot = -1.32f;
                leftArm.xRot = rightArm.xRot = -1.1f;
                leftArm.zRot = -.21f;
                rightArm.zRot = .21f;
            }
        }
    }
}
