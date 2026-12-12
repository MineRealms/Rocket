package cn.minerealms.ImmersiveAstra.frontier.orbit;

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
public final class CoronaRenderer extends MobRenderer<CoronaJelly, CoronaRenderer.Body> {
    private static final ResourceLocation SKIN = ResourceLocation.parse("immersiveastra:textures/entity/corona_jelly.png");

    private CoronaRenderer(EntityRendererProvider.Context context) {
        super(context, new Body(), .34F);
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(OrbitalSalvage.JELLY.get(), CoronaRenderer::new);
    }

    @Override public ResourceLocation getTextureLocation(CoronaJelly jelly) { return SKIN; }

    /** 64x64 logical UV grid, drawn at two pixels per model unit in the 128x128 atlas. */
    static final class Body extends HierarchicalModel<CoronaJelly> {
        private final ModelPart root, bell;
        private final ModelPart[] arms = new ModelPart[8];

        Body() {
            var mesh = new MeshDefinition();
            var crown = mesh.getRoot().addOrReplaceChild("bell", CubeListBuilder.create()
                    .texOffs(0,0).addBox(-7,-5,-7,14,7,14)
                    .texOffs(0,22).addBox(-5,-8,-5,10,3,10)
                    .texOffs(0,36).addBox(-8,2,-8,16,2,16)
                    .texOffs(40,22).addBox(-3,4,-3,6,6,6), PartPose.offset(0,9,0));
            for (int i=0; i<8; i++) {
                float angle=i*Mth.PI/4;
                var arm = crown.addOrReplaceChild("arm"+i, CubeListBuilder.create()
                        .texOffs(0,55).addBox(-1,0,-1,2,6,2),
                        PartPose.offsetAndRotation(6*Mth.sin(angle),4,6*Mth.cos(angle),0,angle,0));
                arm.addOrReplaceChild("tip",CubeListBuilder.create()
                        .texOffs(10,55).addBox(-.5F,0,-.5F,1,5,1)
                        .texOffs(16,55).addBox(-1,5,-1,2,2,2), PartPose.offset(0,6,0));
            }
            root=LayerDefinition.create(mesh,64,64).bakeRoot();
            bell=root.getChild("bell");
            for (int i=0;i<8;i++) arms[i]=bell.getChild("arm"+i);
        }
        @Override public ModelPart root() { return root; }

        @Override public void setupAnim(CoronaJelly jelly,float swing,float amount,float age,float yaw,float pitch) {
            bell.y = 8 + Mth.sin(age*.1f);
            bell.yRot = age*.018f;
            bell.xRot = Mth.sin(age*.07f)*.065f;
            for (int i=0;i<8;i++) {
                arms[i].xRot=.3F+.22F*Mth.sin(age*.12F+i*.7854F);
                arms[i].getChild("tip").xRot=.38F*Mth.sin(age*.12F+i*.7854F-1.1F);
            }
        }
    }
}
