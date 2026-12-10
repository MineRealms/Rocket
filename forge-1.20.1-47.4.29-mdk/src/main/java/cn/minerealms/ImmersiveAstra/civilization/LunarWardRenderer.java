package cn.minerealms.ImmersiveAstra.civilization;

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

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class LunarWardRenderer extends MobRenderer<LunarWard, LunarWardRenderer.Model> {
    private static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "textures/entity/lunar_ward.png");

    private LunarWardRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), 0.45f);
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Civilization.LUNAR_WARD.get(), LunarWardRenderer::new);
    }

    @Override public ResourceLocation getTextureLocation(LunarWard ward) {
        return SKIN;
    }

    static final class Model extends HierarchicalModel<LunarWard> {
        private final ModelPart root;
        private final ModelPart core;
        private final ModelPart[] petals = new ModelPart[3];

        Model() {
            MeshDefinition mesh = new MeshDefinition();
            var base = mesh.getRoot();
            base.addOrReplaceChild("plinth", CubeListBuilder.create().texOffs(0, 32)
                    .addBox(-7, -4, -7, 14, 4, 14), PartPose.offset(0, 24, 0));
            base.addOrReplaceChild("core", CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-3, -5, -3, 6, 9, 6), PartPose.offset(0, 8, 0));
            for (int i = 0; i < petals.length; i++) {
                var pivot = base.addOrReplaceChild("pivot"+i, CubeListBuilder.create(),
                        PartPose.offsetAndRotation(0, 21, 0, 0, i * Mth.TWO_PI / 3, 0));
                pivot.addOrReplaceChild("petal", CubeListBuilder.create().texOffs(26, 0)
                        .addBox(-3, -12, -1, 6, 12, 3).texOffs(26, 17)
                        .addBox(-2, -16, -1, 4, 4, 3), PartPose.offset(0, 0, -4));
            }
            root = LayerDefinition.create(mesh, 64, 64).bakeRoot();
            core = root.getChild("core");
            for (int i = 0; i < petals.length; i++) petals[i] = root.getChild("pivot"+i).getChild("petal");
        }

        @Override public ModelPart root() { return root; }

        @Override public void setupAnim(LunarWard ward, float swing, float amount, float age, float yaw, float pitch) {
            boolean open = ward.isOpen();
            core.y = open ? 7 + Mth.sin(age*0.15f)*0.75f : 12;
            core.yRot = open ? age*0.08f : 0;
            for (ModelPart petal : petals) petal.xRot = open ? 0.31f : -0.08f;
        }
    }
}
