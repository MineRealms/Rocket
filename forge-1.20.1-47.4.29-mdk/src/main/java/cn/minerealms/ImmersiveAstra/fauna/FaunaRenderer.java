package cn.minerealms.ImmersiveAstra.fauna;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FaunaRenderer<T extends Mob> extends MobRenderer<T, FaunaRenderer.Model<T>> {
    private enum Shape {
        MOSSBACK("mossback", 0.45f), SKIMMER("redlight_skimmer", 0.14f), STALKER("iceshell_stalker", 0.36f);

        final ResourceLocation texture;
        final float shadow;

        Shape(String name, float shadow) {
            this.texture = PlanetFauna.id("textures/entity/" + name + ".png");
            this.shadow = shadow;
        }
    }

    private FaunaRenderer(EntityRendererProvider.Context context, Shape shape) {
        super(context, new Model<>(shape), shape.shadow);
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(PlanetFauna.MOSSBACK.get(), context -> new FaunaRenderer<>(context, Shape.MOSSBACK));
        event.registerEntityRenderer(PlanetFauna.SKIMMER.get(), context -> new FaunaRenderer<>(context, Shape.SKIMMER));
        event.registerEntityRenderer(PlanetFauna.STALKER.get(), context -> new FaunaRenderer<>(context, Shape.STALKER));
    }

    @Override public ResourceLocation getTextureLocation(T entity) {
        return model.shape.texture;
    }

    static final class Model<T extends Mob> extends HierarchicalModel<T> {
        private final Shape shape;
        private final ModelPart root;
        private final ModelPart torso;
        private final ModelPart head;
        private final ModelPart[] limbs;

        Model(Shape shape) {
            this.shape = shape;
            MeshDefinition mesh = new MeshDefinition();
            var frame = mesh.getRoot().addOrReplaceChild("frame", CubeListBuilder.create(), PartPose.ZERO);

            var body = switch (shape) {
                case MOSSBACK -> CubeListBuilder.create().texOffs(0, 0).addBox(-6, -9, -7, 12, 7, 14)
                        .texOffs(0, 23).addBox(-5, -12, -5, 10, 4, 10)
                        .texOffs(40, 18).addBox(-2, -15, 0, 4, 4, 4);
                case SKIMMER -> CubeListBuilder.create().texOffs(0, 0).addBox(-2, -4, -3, 4, 3, 8)
                        .texOffs(0, 13).addBox(-1, -3, 5, 2, 2, 4);
                case STALKER -> CubeListBuilder.create().texOffs(0, 0).addBox(-6, -6, -6, 12, 5, 12)
                        .texOffs(0, 20).addBox(-4, -9, -4, 8, 4, 9)
                        .texOffs(36, 18).addBox(-1, -10, 4, 2, 4, 6);
            };
            frame.addOrReplaceChild("torso", body, PartPose.offset(0, 22, 0));
            var face = switch (shape) {
                case MOSSBACK -> CubeListBuilder.create().texOffs(0, 42).addBox(-3, -5, -5, 6, 5, 6)
                        .texOffs(24, 44).addBox(-4, -6, -1, 2, 3, 3).addBox(2, -6, -1, 2, 3, 3);
                case SKIMMER -> CubeListBuilder.create().texOffs(24, 0).addBox(-2, -2, -3, 4, 3, 3);
                case STALKER -> CubeListBuilder.create().texOffs(0, 42).addBox(-4, -3, -5, 8, 4, 6)
                        .texOffs(32, 44).addBox(2, 0, -7, 2, 2, 4).addBox(-4, 0, -7, 2, 2, 4);
            };
            frame.addOrReplaceChild("head", face,
                    PartPose.offset(0, shape == Shape.SKIMMER ? 20 : 18, shape == Shape.SKIMMER ? -2 : -5));

            int limbCount = shape == Shape.SKIMMER ? 2 : 4;
            for (int i = 0; i < limbCount; i++) {
                int side = i % 2 == 0 ? -1 : 1;
                if (shape == Shape.SKIMMER) {
                    frame.addOrReplaceChild("limb" + i, CubeListBuilder.create().texOffs(22, 17)
                            .addBox(side < 0 ? -7 : 0, -1, -2, 7, 1, 5)
                            .texOffs(24, 26).addBox(side < 0 ? -6 : 0, -1, 3, 6, 1, 2),
                            PartPose.offset(side * 1.5f, 20, 0));
                } else {
                    frame.addOrReplaceChild("limb" + i, CubeListBuilder.create().texOffs(32, 34)
                            .addBox(-1.5f, 0, -2, 3, 6, 5),
                            PartPose.offset(side * 5, 18, i < 2 ? -4 : 4));
                }
            }
            root = LayerDefinition.create(mesh, 64, 64).bakeRoot();
            var bakedFrame = root.getChild("frame");
            torso = bakedFrame.getChild("torso");
            head = bakedFrame.getChild("head");
            limbs = new ModelPart[limbCount];
            for (int i = 0; i < limbs.length; i++) limbs[i] = bakedFrame.getChild("limb" + i);
        }

        @Override public ModelPart root() {
            return root;
        }

        @Override public void setupAnim(T mob, float swing, float swingAmount, float age, float headYaw, float pitch) {
            boolean coiled = mob instanceof IceshellStalker stalker && stalker.isCoiled();
            torso.y = coiled ? 24 : 22;
            head.y = shape == Shape.SKIMMER || coiled ? 20 : 18;
            head.yRot = headYaw * Mth.DEG_TO_RAD;
            head.xRot = pitch * Mth.DEG_TO_RAD * 0.5f;
            for (int i = 0; i < limbs.length; i++) {
                if (shape == Shape.SKIMMER) {
                    limbs[i].zRot = (i == 0 ? 1 : -1) * (0.25f + Mth.cos(age * 1.65f) * 0.65f);
                } else {
                    float phase = i == 0 || i == 3 ? 0 : Mth.PI;
                    limbs[i].xRot = Mth.cos(swing * 0.76f + phase) * swingAmount * 0.75f;
                    limbs[i].zRot = coiled ? (i % 2 == 0 ? 0.4f : -0.4f) : 0;
                }
            }
        }
    }
}
