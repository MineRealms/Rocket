package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SiteRenderer extends MobRenderer<SiteInhabitant, SiteRenderer.Model> {
    private enum Shape { ENGINEER, PORTER, ICE_FACTOR, VENT_MECHANIC, MENDER, SENTRY, LURKER }

    private SiteRenderer(EntityRendererProvider.Context context, Shape shape) {
        super(context, new Model(shape), 0.4f);
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Civilization.ENGINEER.get(), ctx -> new SiteRenderer(ctx, Shape.ENGINEER));
        event.registerEntityRenderer(Civilization.PORTER.get(), ctx -> new SiteRenderer(ctx, Shape.PORTER));
        event.registerEntityRenderer(Civilization.ICE_FACTOR.get(), ctx -> new SiteRenderer(ctx, Shape.ICE_FACTOR));
        event.registerEntityRenderer(Civilization.VENT_MECHANIC.get(), ctx -> new SiteRenderer(ctx, Shape.VENT_MECHANIC));
        event.registerEntityRenderer(Civilization.MENDER.get(), ctx -> new SiteRenderer(ctx, Shape.MENDER));
        event.registerEntityRenderer(Civilization.SENTRY.get(), ctx -> new SiteRenderer(ctx, Shape.SENTRY));
        event.registerEntityRenderer(Civilization.LURKER.get(), ctx -> new SiteRenderer(ctx, Shape.LURKER));
    }

    @Override public ResourceLocation getTextureLocation(SiteInhabitant entity) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "textures/entity/" +
                ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()).getPath() + ".png");
    }

    static final class Model extends HierarchicalModel<SiteInhabitant> {
        private final ModelPart root;
        private final ModelPart head;
        private final ModelPart[] legs;

        Model(Shape shape) {
            var mesh = new MeshDefinition();
            var base = mesh.getRoot();
            boolean upright = switch (shape) {
                case ENGINEER, PORTER, ICE_FACTOR, VENT_MECHANIC -> true;
                default -> false;
            };
            boolean sentry = shape == Shape.SENTRY;
            int hip = upright ? 13 : sentry ? 16 : 20;
            int height = upright ? 10 : sentry ? 8 : 5;
            int depth = upright ? 5 : 10;
            part(base, "body", 0, 16, 0, hip, 0, 10, height, depth);
            part(base, "head", 0, 0, 0, hip-height, upright ? 0 : -2, sentry ? 12 : 8, upright ? 7 : 4, 7);
            if (upright) {
                part(base, "left_arm", 32, 16, -6, hip-1, 0, 3, 9, 4);
                part(base, "right_arm", 32, 16, 6, hip-1, 0, 3, 9, 4);
            }
            if (shape == Shape.PORTER) part(base, "cargo", 32, 0, 0, hip+1, 5, 11, 10, 6);
            if (shape == Shape.ENGINEER) part(base, "antenna", 48, 16, 3, hip-height-5, 1, 2, 5, 2);
            if (shape == Shape.ICE_FACTOR) {
                part(base, "insulated_collar", 0, 47, 0, hip-height+3, 0, 12, 3, 7);
                part(base, "dispatch_satchel", 38, 43, -3, hip+1, -3, 6, 5, 3);
            }
            if (shape == Shape.VENT_MECHANIC) {
                part(base, "air_filter_left", 0, 45, -3, hip, 4, 4, 9, 4);
                part(base, "air_filter_right", 0, 45, 3, hip, 4, 4, 9, 4);
                part(base, "respirator", 32, 44, 0, hip-height-1, -4, 6, 3, 3);
            }
            if (shape == Shape.LURKER) part(base, "tail", 32, 0, 0, hip, 7, 5, 3, 9);
            int count = upright ? 2 : 4;
            for (int i = 0; i < count; i++) {
                base.addOrReplaceChild("leg"+i, CubeListBuilder.create().texOffs(16,32)
                        .addBox(-1.5f,0,-2,3,24-hip,4), PartPose.offset(i%2==0 ? -3 : 3, hip, upright ? 0 : i<2 ? -4 : 4));
            }
            root = LayerDefinition.create(mesh,64,64).bakeRoot();
            head = root.getChild("head");
            legs = new ModelPart[count];
            for (int i=0; i<count; i++) legs[i]=root.getChild("leg"+i);
        }

        private static void part(PartDefinition parent, String id, int u, int v, int x, int y, int z, int w, int h, int d) {
            parent.addOrReplaceChild(id, CubeListBuilder.create().texOffs(u,v).addBox(-w/2f,-h,-d/2f,w,h,d),PartPose.offset(x,y,z));
        }

        @Override public ModelPart root() { return root; }
        @Override public void setupAnim(SiteInhabitant mob,float swing,float amount,float age,float yaw,float pitch) {
            head.yRot = yaw * Mth.DEG_TO_RAD;
            head.xRot = pitch * Mth.DEG_TO_RAD;
            for (int i=0; i<legs.length; i++)
                legs[i].xRot=Mth.cos(swing*0.66f + (i==0 || i==3 ? 0 : Mth.PI))*amount;
        }
    }
}
