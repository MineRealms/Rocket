package cn.minerealms.ImmersiveAstra.orbitalmagic.rift.client;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.orbitalmagic.rift.OrbitalRift;
import cn.minerealms.ImmersiveAstra.orbitalmagic.rift.RiftGateVisual;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class RiftGateRenderer implements BlockEntityRenderer<RiftGateVisual> {
    private static final RenderType RIFT = GlowLayer.forSprite("rift");
    private static final RenderType RING = GlowLayer.forSprite("rift_ring");

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(OrbitalRift.GATE_VISUAL.get(), context -> new RiftGateRenderer());
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox(RiftGateVisual gate) {
        return gate.getRenderBoundingBox();
    }

    @Override
    public void render(RiftGateVisual gate, float partialTick, PoseStack poses, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        if (gate.getLevel() == null || !gate.getBlockState().getValue(BlockStateProperties.LIT)) {
            return;
        }

        float time = (gate.getLevel().getGameTime() % 240L) + partialTick;
        float pulse = Mth.sin(time * Mth.TWO_PI / 40.0f);
        poses.pushPose();
        poses.translate(0.5, 1.73 + 0.06 * pulse, 0.5);
        poses.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        quad(buffers.getBuffer(RIFT), poses.last(), 0.61f + 0.04f * pulse, 0.65f);
        poses.popPose();

        VertexConsumer runes = buffers.getBuffer(RING);
        ring(runes, poses, 1.10, time * 1.5f, 0.92f);
        ring(runes, poses, 1.29, -time * 3.0f + 45.0f, 0.61f);
    }

    private static void ring(VertexConsumer vertices, PoseStack poses, double height, float angle, float radius) {
        poses.pushPose();
        poses.translate(0.5, height, 0.5);
        poses.mulPose(Axis.YP.rotationDegrees(angle));
        poses.mulPose(Axis.XP.rotationDegrees(-90.0f));
        quad(vertices, poses.last(), radius, radius);
        poses.popPose();
    }

    private static void quad(VertexConsumer vertices, PoseStack.Pose pose, float halfWidth, float halfHeight) {
        vertex(vertices, pose, -halfWidth, -halfHeight, 0, 1);
        vertex(vertices, pose, halfWidth, -halfHeight, 1, 1);
        vertex(vertices, pose, halfWidth, halfHeight, 1, 0);
        vertex(vertices, pose, -halfWidth, halfHeight, 0, 0);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float u, float v) {
        vertices.addVertex(pose.pose(), x, y, 0)
                .setColor(208, 208, 208, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, 0, 1);
    }

    private static final class GlowLayer extends RenderType {
        private GlowLayer(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                          boolean crumbling, boolean sorted, Runnable setup, Runnable clear) {
            super(name, format, mode, bufferSize, crumbling, sorted, setup, clear);
        }

        private static RenderType forSprite(String sprite) {
            ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(
                    Astra.MOD_ID, "textures/effect/orbital_magic/" + sprite + ".png");
            return create("astra_" + sprite, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                    256, false, true, CompositeState.builder()
                            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                            .setTextureState(new TextureStateShard(texture, false, false))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setCullState(NO_CULL)
                            .setLightmapState(LIGHTMAP)
                            .setOverlayState(OVERLAY)
                            // Keep the effect in front of the late orbit sky pass.
                            .setWriteMaskState(COLOR_DEPTH_WRITE)
                            .createCompositeState(false));
        }
    }
}
