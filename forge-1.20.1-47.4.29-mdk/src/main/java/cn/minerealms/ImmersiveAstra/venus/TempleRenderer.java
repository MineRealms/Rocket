package cn.minerealms.ImmersiveAstra.venus;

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
public final class TempleRenderer extends MobRenderer<TempleHorror, TempleRenderer.Rig> {
    private final ResourceLocation texture;

    private TempleRenderer(EntityRendererProvider.Context ctx, boolean oracle) {
        super(ctx, new Rig(oracle), oracle ? .38f : .6f);
        texture = VenusContent.id("textures/entity/venus_" + (oracle ? "ash_oracle" : "chime_crawler") + ".png");
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TempleHorror.ORACLE.get(), ctx -> new TempleRenderer(ctx, true));
        event.registerEntityRenderer(TempleHorror.CRAWLER.get(), ctx -> new TempleRenderer(ctx, false));
    }

    @Override public ResourceLocation getTextureLocation(TempleHorror mob) { return texture; }

    static final class Rig extends HierarchicalModel<TempleHorror> {
        private final boolean oracle;
        private final ModelPart root;
        private final ModelPart[] limbs;

        Rig(boolean oracle) {
            this.oracle = oracle;
            var mesh = new MeshDefinition();
            var frame = mesh.getRoot();
            int h = oracle ? 8 : 13;
            frame.addOrReplaceChild("core", CubeListBuilder.create().texOffs(0,0)
                    .addBox(-5,-5,-4,10,10,8), PartPose.offset(0,h,0));
            frame.addOrReplaceChild("face", CubeListBuilder.create().texOffs(0,18)
                    .addBox(-3,-3,-3,6,6,6), PartPose.offset(0,oracle ? h : h+2,-5));
            limbs = new ModelPart[oracle ? 4 : 6];
            for (int i=0; i<limbs.length; i++) {
                int side = i%2==0 ? -1 : 1;
                float z = oracle ? (i/2)*6-3 : (i/2)*5-5;
                frame.addOrReplaceChild("limb"+i, CubeListBuilder.create().texOffs(24,18)
                        .addBox(-2,0,-2,4,12,4), PartPose.offset(side*4,oracle ? 10 : 13,z));
            }
            for (int s : new int[]{-1,1}) {
                frame.addOrReplaceChild("fin"+s, CubeListBuilder.create().texOffs(40,18)
                        .addBox(-1,-9,-3,2,9,6),
                        PartPose.offsetAndRotation(s*5,h,1,oracle ? -.2f : -1.1f,0,s*.46f));
                frame.addOrReplaceChild("thorn"+s, CubeListBuilder.create().texOffs(36,0)
                        .addBox(-1,-10,-1,2,10,2), PartPose.offsetAndRotation(s*3,h,-3,
                                oracle ? .15f : 1.25f,0,s*.24f));
            }
            root = LayerDefinition.create(mesh,64,64).bakeRoot();
            for (int i=0; i<limbs.length; i++) limbs[i]=root.getChild("limb"+i);
        }

        @Override public ModelPart root() { return root; }

        @Override public void setupAnim(TempleHorror actor, float swing, float amount, float age, float yaw, float pitch) {
            boolean chanting=actor.chanting();
            root.y = oracle ? Mth.sin(age*.12f)*1.4f - (chanting ? 2 : 0) : chanting ? -1.5f : 0;
            var face=root.getChild("face");
            face.yRot = yaw*Mth.DEG_TO_RAD*.6f;
            face.xRot = pitch*Mth.DEG_TO_RAD*.6f;
            face.zRot = oracle && chanting ? age*.15f : 0;
            for (int i=0; i<limbs.length; i++) {
                int side=i%2==0 ? -1 : 1;
                float wave=Mth.sin(swing*.86f+(i/2)*Mth.PI)*amount*side;
                limbs[i].zRot = -side*(oracle ? .26f+Mth.sin(age*.1f+i)*.14f : .52f+wave*.2f);
                limbs[i].xRot = oracle ? Mth.sin(age*.12f+i)*.15f : wave*.54f;
                root.getChild("fin"+side).zRot=side*(chanting ? 1.16f : .46f+Mth.sin(age*.08f)*.09f);
            }
        }
    }
}
