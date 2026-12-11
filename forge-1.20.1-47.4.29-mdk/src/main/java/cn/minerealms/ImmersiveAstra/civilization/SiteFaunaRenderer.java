package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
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
public final class SiteFaunaRenderer<T extends Mob> extends MobRenderer<T, HierarchicalModel<T>> {
    private final ResourceLocation skin;

    private SiteFaunaRenderer(EntityRendererProvider.Context context, String id, HierarchicalModel<T> model, float shadow) {
        super(context, model, shadow);
        skin = ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "textures/entity/" + id + ".png");
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Civilization.SALT_SWARM.get(), ctx -> new SiteFaunaRenderer<>(ctx, "salt_swarm", new SwarmModel(), .18f));
        event.registerEntityRenderer(Civilization.ICE_PACK_BEAST.get(), ctx -> new SiteFaunaRenderer<>(ctx, "ice_pack_beast", new BeastModel(), .56f));
        event.registerEntityRenderer(Civilization.ARCHIVE_GUARDIAN.get(), ctx -> new SiteFaunaRenderer<>(ctx, "archive_guardian", new GuardianModel(), .6f));
    }

    @Override public ResourceLocation getTextureLocation(T mob) { return skin; }

    @Override protected void scale(T mob, PoseStack pose, float partialTick) {
        if (mob instanceof IcePackBeast beast && beast.isBaby()) pose.scale(.5f, .5f, .5f);
    }

    private abstract static class Rig<T extends Mob> extends HierarchicalModel<T> {
        final ModelPart root;
        Rig(ModelPart root) { this.root = root; }
        @Override public ModelPart root() { return root; }
    }

    private static final class SwarmModel extends Rig<SaltSwarm> {
        final ModelPart[][] legs = new ModelPart[2][3];
        final ModelPart head, tail, leftFeeler, rightFeeler;
        SwarmModel() {
            super(SiteFaunaMeshes.saltSwarm().bakeRoot());
            head = root.getChild("head");
            tail = root.getChild("tail");
            leftFeeler = head.getChild("feel0");
            rightFeeler = head.getChild("feel2");
            for (int side = 0; side < 2; side++)
                for (int i = 0; i < 3; i++) legs[side][i] = root.getChild("leg" + i + "_" + side * 2);
        }
        @Override public void setupAnim(SaltSwarm swarm, float swing, float amount, float age, float yaw, float pitch) {
            float twitch = Mth.sin(age * (swarm.isAgitated() ? .72f : .16f));
            head.yRot = yaw * Mth.DEG_TO_RAD * .5f;
            tail.xRot = swarm.isAgitated() ? -.25f : .05f;
            leftFeeler.yRot = .28f + twitch * .15f;
            rightFeeler.yRot = -leftFeeler.yRot;
            for (int side = 0; side < 2; side++)
                for (int i = 0; i < 3; i++) legs[side][i].yRot = Mth.cos(swing * 1.6f + (side+i) * Mth.PI) * amount * .8f;
        }
    }

    private static final class BeastModel extends Rig<IcePackBeast> {
        final ModelPart head, tail, pack;
        final ModelPart[][] legs = new ModelPart[2][2];
        BeastModel() {
            super(SiteFaunaMeshes.icePackBeast().bakeRoot());
            head = root.getChild("head");
            tail = root.getChild("tail");
            pack = root.getChild("pack");
            for (int side = 0; side < 2; side++)
                for (int i = 0; i < 2; i++) legs[side][i] = root.getChild("leg" + i + "_" + side * 2);
        }
        @Override public void setupAnim(IcePackBeast beast, float swing, float amount, float age, float yaw, float pitch) {
            head.xRot = pitch * Mth.DEG_TO_RAD + (beast.isGuarding() ? .48f : 0);
            head.yRot = yaw * Mth.DEG_TO_RAD * .7f;
            tail.zRot = .17f * Mth.sin(age * .12f);
            pack.visible = beast.isLaden();
            for (int side = 0; side < 2; side++)
                for (int i = 0; i < 2; i++) legs[side][i].xRot = Mth.cos(swing * .7f + (i+side) * Mth.PI) * amount * .95f;
        }
    }

    private static final class GuardianModel extends Rig<ArchiveGuardian> {
        final ModelPart core, crown, leftShield, rightShield, leftArm, rightArm;
        GuardianModel() {
            super(SiteFaunaMeshes.archiveGuardian().bakeRoot());
            core = root.getChild("core");
            crown = root.getChild("crown");
            leftShield = root.getChild("shield0");
            rightShield = root.getChild("shield2");
            leftArm = root.getChild("arm0");
            rightArm = root.getChild("arm2");
        }
        @Override public void setupAnim(ArchiveGuardian guardian, float swing, float amount, float age, float yaw, float pitch) {
            boolean open = guardian.isExposed();
            leftShield.x = open ? -5 : -1;
            rightShield.x = -leftShield.x;
            leftShield.zRot = open ? -.34f : 0;
            rightShield.zRot = -leftShield.zRot;
            crown.yRot = .10f * Mth.sin(age * .07f);
            core.yRot = open ? age * .075f : 0;
            leftArm.zRot = open ? -.30f : -.04f;
            rightArm.zRot = -leftArm.zRot;
        }
    }
}
