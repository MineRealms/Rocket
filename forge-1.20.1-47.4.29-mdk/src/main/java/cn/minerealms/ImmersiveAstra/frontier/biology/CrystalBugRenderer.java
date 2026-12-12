package cn.minerealms.ImmersiveAstra.frontier.biology;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.client.model.HierarchicalModel;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CrystalBugRenderer extends MobRenderer<CrystalBug, CrystalBugRenderer.Model> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "textures/entity/crystal_bug.png");
    private static final ModelLayerLocation LAYER = new ModelLayerLocation(
            ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "crystal_bug"), "main");

    private CrystalBugRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(context.bakeLayer(LAYER)), .28f);
    }

    @SubscribeEvent public static void registerLayer(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(LAYER, Model::layer);
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BioResources.CRYSTAL_BUG.get(), CrystalBugRenderer::new);
    }

    @Override public ResourceLocation getTextureLocation(CrystalBug mob) { return TEXTURE; }

    static final class Model extends HierarchicalModel<CrystalBug> {
        private final ModelPart root;
        private final ModelPart head;
        private final ModelPart leftMandible;
        private final ModelPart rightMandible;
        private final ModelPart[] legs = new ModelPart[6];

        Model(ModelPart root) {
            this.root = root;
            head = root.getChild("head");
            leftMandible = head.getChild("left_mandible");
            rightMandible = head.getChild("right_mandible");
            for (int i = 0; i < legs.length; i++) legs[i] = root.getChild("leg" + i);
        }

        static LayerDefinition layer() {
            var mesh = new MeshDefinition();
            var parent = mesh.getRoot();
            parent.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-3, -2, -4, 6, 4, 8)
                    .texOffs(0, 13).addBox(-4.2f, -3, -3, 4, 3, 7)
                    .texOffs(0, 24).addBox(.2f, -3, -3, 4, 3, 7), PartPose.offset(0, 21, 0));
            var head = parent.addOrReplaceChild("head", CubeListBuilder.create().texOffs(29, 0)
                    .addBox(-2, -1.4f, -3, 4, 3, 4), PartPose.offset(0, 21, -4));
            var mandible = CubeListBuilder.create().texOffs(46, 0).addBox(-.5f, -.5f, -2.5f, 1, 1, 3);
            head.addOrReplaceChild("left_mandible", mandible, PartPose.offset(-1.5f, .8f, -2.5f));
            head.addOrReplaceChild("right_mandible", mandible, PartPose.offset(1.5f, .8f, -2.5f));

            parent.addOrReplaceChild("crystal_mount", CubeListBuilder.create().texOffs(0, 36)
                    .addBox(-2, 0, -2, 4, 2, 4), PartPose.offset(0, 17, 1));
            parent.addOrReplaceChild("crown", CubeListBuilder.create()
                            .texOffs(24, 14).addBox(-1.5f, -4, -1.5f, 3, 4, 3)
                            .texOffs(24, 22).addBox(-1, -5, -1, 2, 1, 2)
                            .texOffs(24, 26).addBox(-.5f, -6, -.5f, 1, 1, 1),
                    PartPose.offsetAndRotation(0, 17.8f, 1, -.22f, .27f, .11f));
            var shard = CubeListBuilder.create()
                    .texOffs(38, 14).addBox(-1, -3, -1, 2, 3, 2)
                    .texOffs(24, 26).addBox(-.5f, -4, -.5f, 1, 1, 1);
            parent.addOrReplaceChild("left_shard", shard,
                    PartPose.offsetAndRotation(-2.5f, 18.6f, -1, .3f, -.18f, -.46f));
            parent.addOrReplaceChild("right_shard", shard,
                    PartPose.offsetAndRotation(2.5f, 18.8f, 2.5f, -.42f, .45f, .48f));

            for (int i = 0; i < 6; i++) {
                int side = i % 2 == 0 ? -1 : 1;
                int pair = i / 2;
                parent.addOrReplaceChild("leg" + i, CubeListBuilder.create()
                                .texOffs(46, 13).addBox(side < 0 ? -3 : 0, 0, -.5f, 3, 1, 1)
                                .texOffs(46, 17).addBox(side < 0 ? -3.25f : 2.25f, .5f, -.5f, 1, 3, 1),
                        PartPose.offsetAndRotation(side * 2.7f, 20.5f, pair * 2.35f - 2.6f,
                                0, (1 - pair) * side * .26f, 0));
            }
            return LayerDefinition.create(mesh, 64, 64);
        }

        @Override public ModelPart root() { return root; }

        @Override public void setupAnim(CrystalBug bug, float swing, float stride, float age, float yaw, float pitch) {
            head.yRot = Mth.clamp(yaw, -35, 35) * Mth.DEG_TO_RAD;
            head.xRot = Mth.clamp(pitch, -15, 15) * Mth.DEG_TO_RAD;
            float bite = .18f + .1f * Mth.sin(age * .22f);
            leftMandible.yRot = bite;
            rightMandible.yRot = -bite;
            for (int i = 0; i < legs.length; i++) {
                int side = i % 2 == 0 ? -1 : 1;
                float step = swing * 1.4f + (i / 2 + i % 2) * Mth.PI;
                legs[i].yRot = legs[i].getInitialPose().yRot + Mth.cos(step) * stride * .55f;
                legs[i].zRot = -side * Math.max(0, Mth.sin(step)) * stride * .22f;
            }
        }
    }
}
