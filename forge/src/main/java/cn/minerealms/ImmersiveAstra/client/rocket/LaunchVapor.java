package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState;
import cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity;
import cn.minerealms.ImmersiveAstra.hv.HvPadEntity;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.rocket.MissionPhase;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Analytic puffs. No particle entities, camera-distance spawning or per-frame RNG. */
@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT)
public final class LaunchVapor {
    // Preserve the renderer's exact interpolation and attitude. Oculus also renders entities
    // in its shadow pass, so start afresh at the main sky and keep just one draw per entity.
    private static final Map<Entity, Runnable> pending = new LinkedHashMap<>();
    private static final MultiBufferSource.BufferSource vaporBuffers =
            MultiBufferSource.immediate(new BufferBuilder(131072));

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) pending.clear();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || pending.isEmpty()) return;
        try {
            pending.values().forEach(Runnable::run);
            // One sorted batch across the moving trail and the stationary ducts.
            vaporBuffers.endBatch();
        } finally {
            pending.clear();
        }
    }

    private static PoseStack snapshot(PoseStack stack) {
        PoseStack copy = new PoseStack();
        copy.last().pose().set(stack.last().pose());
        copy.last().normal().set(stack.last().normal());
        return copy;
    }

    private final VertexConsumer out;
    private final PoseStack.Pose pose;
    private final Vector3f right, up, center = new Vector3f();

    private LaunchVapor(PoseStack stack, Quaternionf camera) {
        pose = stack.last();
        out = vaporBuffers.getBuffer(RocketEffects.VAPOR);
        right = camera.transform(new Vector3f(1, 0, 0));
        up = camera.transform(new Vector3f(0, 1, 0));
    }

    static void pad(LaunchPadEntity pad, PoseStack stack, MultiBufferSource buffers, float partial) {
        var tag = pad.state();
        if (!pad.active() || !tag.contains("VentStart")) return;
        PoseStack copy = snapshot(stack);
        pending.put(pad, () -> drawPad(pad, copy, partial));
    }

    private static void drawPad(LaunchPadEntity pad, PoseStack stack, float partial) {
        var tag = pad.state();
        long now = pad.level().getGameTime();
        long ticks = now - tag.getLong("VentStart");
        if (ticks < 0 || ticks > 244 || tag.contains("VentStop") && now - tag.getLong("VentStop") > 151) return;
        float age = ticks + partial;
        int last = tag.contains("VentStop") ? (int)(tag.getLong("VentStop") - tag.getLong("VentStart")) : 92;
        vent(stack, pad.orientation(), age, last, false);
    }

    // The LP-2 has no VentStart tag. Track the nearby vehicle's actual firing interval
    // once per client tick, keeping the steam anchored to the deck after liftoff.
    private static final Map<HvPadEntity, Vent> vents = new WeakHashMap<>();
    private static final class Vent {
        int checked = -1, start = -1000, last = -1000;
    }

    static void lp2(HvPadEntity pad, PoseStack stack, float partial) {
        Vent vent = vents.computeIfAbsent(pad, key -> new Vent());
        int now = pad.tickCount;
        if (vent.checked != now) {
            vent.checked = now;
            var engine = pad.position().add(0, 5.3 + HvVehicle.C20.payloadOrigin, 0);
            AABB zone = new AABB(engine, engine.add(0, 23, 0)).inflate(2);
            for (var ship : pad.level().getEntitiesOfClass(HvRocketEntity.class, zone)) {
                if (ship.vehicle() != HvVehicle.C20 || ship.isDebris() || ship.throttle() < .01
                        || !zone.contains(ship.position())) continue;
                String phase = ship.state().getString("Phase");
                if (!phase.equals("IGNITION") && !phase.equals("ASCENT1")) continue;
                if (now - vent.last > 5) vent.start = now;
                vent.last = now;
                break;
            }
        }
        if (now - vent.last > 150) return;
        PoseStack copy = snapshot(stack);
        pending.put(pad, () -> vent(copy, pad.orientation(), now - vent.start + partial,
                vent.last - vent.start, true));
    }

    private static void vent(PoseStack stack, Quaternionf facing, float age, int last, boolean lp2) {
        var batch = new LaunchVapor(stack, Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        for (int born = Math.max(0, (int)age - 150); born <= Math.min(age,last); born++) {
            float t = age - born;
            float power = smooth(born / 38f);
            for (int i = 0; i < 5; i++) {
                int seed = 7 * born + i;
                float lateral = noise(seed,1), buoyancy = noise(seed,2), spread = noise(seed,3);
                float life = 115 + 34 * buoyancy;
                if (t >= life) continue;
                // Rear (+Z) duct, 19.4 m clear width. Follow the deflector down to its lip.
                float along = t * (1.42f + .36f * spread) * (.69f + .31f * power);
                float exit = Math.max(0, along - (lp2 ? 12.5f : 25));
                float drift = (float)Math.sqrt(exit + 9) - 3;
                float expansion = smooth(exit / 40);
                float x = lateral * (6.1f + drift * 5.1f) + expansion * (t*.10f + 3*Mth.sin(t*.085f+seed));
                float z = Math.min(25,along) + drift * (5.3f + 1.9f*spread);
                float y = 6.4f - Math.min(25,along)*.115f + 1.25f*buoyancy
                        + drift*(1.45f+buoyancy) + expansion*t*t*.0014f;
                float size = (2.2f + .075f*Math.min(25,along) + drift*1.36f) * (.92f+.25f*spread);
                float opacity = (.38f + .40f*power) * smooth(t/4) * smooth((life-t)/49);
                // Some water boils over the trench cheeks and washes across the deck.
                if (i == 4) {
                    float side = (born & 1) == 0 ? 1 : -1;
                    x = side*(5 + .41f*t) + 3*lateral;
                    z = 4 + 10*spread + .23f*t;
                    y = 7 + (.12f+.07f*buoyancy)*t;
                    size = 2 + .14f*t;
                    opacity *= power * .74f;
                }
                if (lp2) {
                    // LP-2 runs toward -Z between x=+/-4, dropping to y=.40 at z=-12.5.
                    if (i == 4) {
                        x *= .68f;
                        z = -z;
                        y -= 1.5f;
                        size *= .75f;
                    } else {
                        float duct = Math.min(12.5f, along);
                        x = lateral * (2.6f + drift * 4.2f) + expansion * (t*.08f + 2*Mth.sin(t*.09f+seed));
                        z = -duct - drift * (6.5f + 1.9f*spread);
                        y = 4.3f - .21f*duct + .65f*buoyancy
                                + drift*(1.5f + .86f*buoyancy) + expansion*t*t*.0012f;
                        size = (1.3f + .08f*duct + drift*1.27f) * (.95f + .26f*spread);
                    }
                }
                facing.transform(batch.center.set(x,y,z));
                float hot = Math.max(0,1-along/16)*power;
                batch.puff(seed, size*1.16f, size, .37f*lateral + t*.012f*spread,
                        1, .99f-hot*.36f, .99f-hot*.61f, opacity);
            }
        }
    }

    static void trail(RocketEntity rocket, PoseStack stack,
                      float partial, float throttle, float vacuum) {
        if (rocket.phase() != MissionPhase.ASCENT1) return;
        PoseStack copy = snapshot(stack);
        pending.put(rocket, () -> drawTrail(rocket, copy, partial, throttle, vacuum));
    }

    private static void drawTrail(RocketEntity rocket, PoseStack stack, float partial, float throttle, float vacuum) {
        float height = rocket.telemetry().getInt("PhaseTicks") * 2.18f;
        Quaternionf camera = rocket.renderAttitude(partial).conjugate()
                .mul(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        wake(stack, camera, rocket.tickCount, partial, throttle * (1-vacuum), height, 113, 1);
    }

    static void c20Trail(HvRocketEntity rocket, PoseStack stack, float partial) {
        if (!rocket.state().getString("Phase").equals("ASCENT1")) return;
        float altitude = (float) rocket.state().getDouble("Altitude");
        float intensity = (float) rocket.throttle() * (1 - smooth(altitude/18000));
        if (intensity <= .01f) return;
        PoseStack copy = snapshot(stack);
        Quaternionf camera = rocket.visualRotation().conjugate()
                .mul(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        float height = altitude * (float) (ClientFlightState.transitionAltitude() / 100000.0);
        pending.put(rocket, () -> wake(copy, camera, rocket.tickCount, partial, intensity, height, 0, .64f));
    }

    private static void wake(PoseStack stack, Quaternionf camera, int tick, float partial,
                             float intensity, float height, float offset, float scale) {
        var batch = new LaunchVapor(stack, camera);
        // A hot turbulent skirt around the bells, merging into one cooling wake.
        for (int j = 0; j < 150; j++) {
            int born = tick - j/5;
            int seed = born*5+j%5;
            float age = j/5 + partial;
            float d = age * (3.9f + .46f*noise(seed,1));
            if (d*scale > height + 4) continue;
            float angle = seed*2.39996f + .12f*age;
            float r = (3.8f + .074f*d) * (.83f + .42f*noise(seed,2));
            float width = (1.25f + .147f*d) * (1+.26f*noise(seed,3));
            batch.center.set(r*scale*Mth.cos(angle),-offset-d*scale,r*scale*Mth.sin(angle));
            float alpha = intensity*smooth(age/3)*smooth((30-age)/11);
            if (offset == 0) alpha *= smooth((d * scale - 7) / 11);
            float cool = smooth((d-8)/32);
            batch.puff(seed,width*scale,width*scale*1.45f,angle*.14f,1,.48f+.49f*cool,
                    .11f+.84f*cool,(.39f+.2f*cool)*alpha);
        }
    }

    private static float noise(int seed,int axis) {
        int h = (seed*31+axis)*0x9e3779b9;
        h = (h ^ (h >>> 16))*0x85ebca6b;
        return (h >>> 8) / 8388608f - 1;
    }

    private static float smooth(float f) {
        f = Mth.clamp(f,0,1);
        return f*f*(3-2*f);
    }

    private void puff(int seed,float w,float h,float angle,float red,float green,float blue,float a) {
        if (a < .012f) return;
        float u = (seed & 3)*.25f, v = ((seed>>>2)&3)*.25f;
        float c = Mth.cos(angle), s = Mth.sin(angle);
        for(int n=0;n<4;n++) {
            boolean left = n==0 || n==3, bottom = n<2;
            float x = left ? -w : w, y = bottom ? -h : h;
            float dx = c*x-s*y, dy = s*x+c*y;
            out.vertex(pose.pose(),center.x+right.x*dx+up.x*dy,center.y+right.y*dx+up.y*dy,
                            center.z+right.z*dx+up.z*dy)
                    .color(red,green,blue,a).uv(u+(left?0:.25f), v+(bottom?0:.25f))
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(pose.normal(),0,1,0).endVertex();
        }
    }
}
