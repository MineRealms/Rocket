package cn.minerealms.ImmersiveAstra.frontier.biology;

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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CrystalBugRenderer extends MobRenderer<CrystalBug, CrystalBugRenderer.Model> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/block/amethyst_block.png");

    private CrystalBugRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), .28f);
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BioResources.CRYSTAL_BUG.get(), CrystalBugRenderer::new);
    }

    @Override public ResourceLocation getTextureLocation(CrystalBug mob) { return TEXTURE; }

    static final class Model extends HierarchicalModel<CrystalBug> {
        private final ModelPart root;
        private final ModelPart head;
        private final ModelPart[] legs = new ModelPart[6];

        Model() {
            var mesh = new MeshDefinition();
            var parent = mesh.getRoot();
            parent.addOrReplaceChild("shell", CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-3, -2, -3, 6, 4, 7), PartPose.offset(0, 21, 0));
            parent.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 12)
                    .addBox(-2, -1.5f, -2, 4, 3, 3), PartPose.offset(0, 21, -3));
            for (int i = 0; i < 3; i++) {
                parent.addOrReplaceChild("crystal" + i, CubeListBuilder.create().texOffs(17, 13)
                        .addBox(-1, -5 + i, -1, 2, 5 - i, 2),
                        PartPose.offsetAndRotation(i - 1, 19, i * 2 - 2, (i - 1) * .27f, 0, (i - 1) * .18f));
            }
            for (int i = 0; i < 6; i++) {
                int side = i % 2 == 0 ? -1 : 1;
                parent.addOrReplaceChild("leg" + i, CubeListBuilder.create().texOffs(12, 18)
                        .addBox(side < 0 ? -3 : 0, 0, -.5f, 3, 1, 1),
                        PartPose.offsetAndRotation(side * 2, 21.5f, i / 2 * 2 - 2, 0, 0, side * .57f));
            }
            root = LayerDefinition.create(mesh, 32, 32).bakeRoot();
            head = root.getChild("head");
            for (int i = 0; i < legs.length; i++) legs[i] = root.getChild("leg" + i);
        }

        @Override public ModelPart root() { return root; }

        @Override public void setupAnim(CrystalBug bug, float swing, float stride, float age, float yaw, float pitch) {
            head.yRot = yaw * Mth.DEG_TO_RAD * .55f;
            for (int i = 0; i < legs.length; i++)
                legs[i].yRot = Mth.cos(swing * 1.3f + i * Mth.PI / 3) * stride * .6f;
        }
    }
}
