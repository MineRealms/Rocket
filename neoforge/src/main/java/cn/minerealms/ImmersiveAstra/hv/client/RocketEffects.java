package cn.minerealms.ImmersiveAstra.hv.client;

import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.client.render.OrbitShaders;
import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import cn.minerealms.ImmersiveAstra.client.render.EarthOrbitVisuals;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.flight.AscentProfile;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;



import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class RocketEffects extends RenderType {
    private static final RenderType PACK_EXHAUST = create("rocket_pack_exhaust", DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS, 65536, false, true, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                    .setTextureState(new TextureStateShard(ResourceLocation.fromNamespaceAndPath("immersiveastra", "textures/effect/exhaust.png"), false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                    .setLightmapState(LIGHTMAP).setOverlayState(OVERLAY)
                    // The late atmosphere pass distinguishes foreground effects by their depth.
                    .setWriteMaskState(COLOR_DEPTH_WRITE).createCompositeState(false));
    private static final RenderType EXHAUST = create("rocket_exhaust", DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS, 65536, false, true, CompositeState.builder()
                    .setShaderState(new ShaderStateShard(OrbitShaders::plume))
                    .setTransparencyState(ADDITIVE_TRANSPARENCY).setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    private RocketEffects(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                          boolean crumbling, boolean sorted, Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sorted, setup, clear);
    }
    static void renderHv(PoseStack pose,MultiBufferSource buffers,float radius,float throttle,boolean vacuum,float time){
        if(ShaderpackBridge.isActive()||OrbitShaders.plume()==null)texturedPlume(pose,buffers.getBuffer(PACK_EXHAUST),radius,Math.min(1,throttle),vacuum?1:0,false,false,time);
        else plume(pose,buffers.getBuffer(EXHAUST),radius,Math.min(1,throttle),vacuum?1:0,false,false);
    }

    static void renderDockingJet(PoseStack pose,MultiBufferSource buffers,float throttle,float time){
        if(ShaderpackBridge.isActive()||OrbitShaders.plume()==null)texturedPlume(pose,buffers.getBuffer(PACK_EXHAUST),.11f,throttle,.3f,false,true,time);
        else plume(pose,buffers.getBuffer(EXHAUST),.11f,throttle,.3f,false,true);
    }

    static void flush(MultiBufferSource buffers) {
        if (buffers instanceof MultiBufferSource.BufferSource source) {
            source.endBatch(EXHAUST);
            source.endBatch(PACK_EXHAUST);
        }
    }

    private static void texturedPlume(PoseStack pose, VertexConsumer out, float nozzle, float throttle,
                                     float vacuum, boolean kerosene, boolean rcs, float time) {
        float length = nozzle * (rcs ? 9 : 19) * (.25f + .75f * throttle);
        int frame = Math.floorMod((int) Math.floor(time * .8f), 16);
        for (int layer = 0; layer < 2; layer++) {
            for (int section = 0; section < 12; section++) {
                float a = section / 12f, b = (section + 1) / 12f;
                for (int side = 0; side < 12; side++) {
                    texturedVertex(out, pose, nozzle, length, vacuum, side / 12f, a, layer, frame, time, kerosene, throttle);
                    texturedVertex(out, pose, nozzle, length, vacuum, (side + 1) / 12f, a, layer, frame, time, kerosene, throttle);
                    texturedVertex(out, pose, nozzle, length, vacuum, (side + 1) / 12f, b, layer, frame, time, kerosene, throttle);
                    texturedVertex(out, pose, nozzle, length, vacuum, side / 12f, b, layer, frame, time, kerosene, throttle);
                }
            }
        }
    }

    private static void texturedVertex(VertexConsumer out, PoseStack pose, float nozzle, float length, float vacuum,
                                       float u, float v, int layer, int frame, float time, boolean kerosene, float throttle) {
        double angle = u * Math.PI * 2;
        float ripple = 1 + v * .055f * (float) Math.sin(v * 38 - time * .5 + angle * 3);
        float radius = nozzle * (layer == 0 ? 1 : .42f) * (1 + (1.1f + vacuum * 2.8f) * v)
                * (1 - .75f * v * v) * ripple;
        float heat = (float) Math.exp(-v * 5) * .8f + (layer == 1 ? .5f : 0);
        float red = kerosene ? 1 : .4f + .6f * heat;
        float green = kerosene ? .48f + .5f * heat : .7f + .3f * heat;
        float blue = kerosene ? .12f + .85f * heat : 1;
        // ENTITY carries overlay, light and normal attributes required by Oculus's entity shader.
        out.addVertex(pose.last().pose(), (float) Math.cos(angle) * radius, -v * length - .04f,
                        (float) Math.sin(angle) * radius)
                .setColor(red, green, blue, throttle * (layer == 0 ? .82f : .92f))
                .setUv(u, (frame * 128 + .5f + v * 127) / 2048f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose.last(), (float) Math.cos(angle), 0, (float) Math.sin(angle));
    }

    private static void plume(PoseStack pose, VertexConsumer out, float nozzle, float throttle,
                              float vacuum, boolean kerosene, boolean rcs) {
        float length = nozzle * (rcs ? 9 : 19) * (.25f + .75f * throttle);
        float expansion = rcs ? 2.4f : 1.5f + vacuum * 4;
        for (int shell = 0; shell < 3; shell++) {
            float shellRadius = 1 - shell * .28f;
            for (int section = 0; section < 8; section++) {
                float a = section / 8f, b = (section + 1) / 8f;
                for (int side = 0; side < 16; side++) {
                    vertex(out, pose, nozzle, length, expansion, shellRadius, side / 16f, a, kerosene, throttle, shell);
                    vertex(out, pose, nozzle, length, expansion, shellRadius, (side + 1) / 16f, a, kerosene, throttle, shell);
                    vertex(out, pose, nozzle, length, expansion, shellRadius, (side + 1) / 16f, b, kerosene, throttle, shell);
                    vertex(out, pose, nozzle, length, expansion, shellRadius, side / 16f, b, kerosene, throttle, shell);
                }
            }
        }
    }

    private static void vertex(VertexConsumer out, PoseStack pose, float nozzle, float length, float expansion,
                               float shell, float u, float v, boolean kerosene, float throttle, int layer) {
        double angle = u * Math.PI * 2;
        float ripple=1+.045f*(float)Math.sin(v*48+u*18);
        float radius = nozzle * shell * (1 + expansion * v)*(1-.45f*v*v)*ripple;
        out.addVertex(pose.last().pose(), (float) Math.cos(angle)*radius, -v*length-.04f, (float) Math.sin(angle)*radius)
                .setUv(u,v).setColor(kerosene ? 1 : .35f, kerosene ? .48f : .62f, kerosene ? .12f : 1,
                        throttle * (.38f - layer * .07f));
    }
}
