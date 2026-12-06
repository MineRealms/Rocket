package com.example.examplemod.client.rocket;

import com.example.examplemod.client.flight.ClientFlightState;
import com.example.examplemod.client.render.OrbitShaders;
import com.example.examplemod.compat.immptl.ImmersivePortalsBackend;
import com.example.examplemod.flight.AscentProfile;
import com.example.examplemod.flight.FlightMath;
import com.example.examplemod.rocket.MissionPhase;
import com.example.examplemod.rocket.RocketEntity;
import com.example.examplemod.rocket.RocketParts;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class RocketEffects extends RenderType {
    private static final RenderType EXHAUST = create("rocket_exhaust", DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS, 65536, false, true, CompositeState.builder()
                    .setShaderState(new ShaderStateShard(OrbitShaders::plume))
                    .setTransparencyState(ADDITIVE_TRANSPARENCY).setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    private RocketEffects(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                          boolean crumbling, boolean sorted, Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sorted, setup, clear);
    }

    static void render(RocketEntity rocket, PoseStack pose, MultiBufferSource buffers, float partial) {
        if (OrbitShaders.plume() == null) return;
        MissionPhase phase = rocket.phase();
        String active = switch (phase) {
            case COUNTDOWN, ASCENT1 -> "s1";
            case ASCENT2 -> "s2";
            case ASCENT3 -> "s3";
            case DEORBIT -> "sm";
            default -> "";
        };
        float throttle = rocket.engineThrottle(partial);
        double altitude = FlightMath.altitude(rocket.getY(), rocket.level().dimension().equals(ImmersivePortalsBackend.SPACE_DIMENSION), ClientFlightState.transitionAltitude());
        float vacuum = (float) AscentProfile.progress(altitude, ClientFlightState.transitionAltitude());
        Vec3 torque = rocket.rcsDemand();
        for (SpacecraftMesh.Hardpoint point : SpacecraftMesh.hardpoints()) {
            if ((rocket.parts() & RocketParts.bit(point.part())) == 0) continue;
            boolean rcs = point.engine().endsWith("rcs");
            if (rcs) {
                Vec3 moment = point.position().cross(point.direction().scale(-1)).normalize();
                if (moment.dot(torque) <= 0.15 || (rocket.tickCount / 3) % 3 == 0) continue;
            } else if (!point.part().equals(active) || throttle < .01) continue;
            pose.pushPose();
            pose.translate(point.position().x, point.position().y, point.position().z);
            Vec3 direction = point.direction().normalize();
            pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0,-1,0), new Vector3f((float) direction.x, (float) direction.y, (float) direction.z)));
            plume(pose, buffers.getBuffer(EXHAUST), point.radius(), rcs ? 0.5f : throttle,
                    rcs ? 0.2f : vacuum, point.engine().equals("f1"), rcs);
            pose.popPose();
        }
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
        float radius = nozzle * shell * (1 + expansion * v);
        out.vertex(pose.last().pose(), (float) Math.cos(angle)*radius, -v*length-.04f, (float) Math.sin(angle)*radius)
                .uv(u,v).color(kerosene ? 1 : .35f, kerosene ? .48f : .62f, kerosene ? .12f : 1,
                        throttle * (.38f - layer * .07f)).endVertex();
    }
}
