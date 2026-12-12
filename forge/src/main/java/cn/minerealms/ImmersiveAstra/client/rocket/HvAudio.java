package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.rocket.RocketSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Unmanned engines are audible through the atmosphere, with the source at the active nozzle. */
final class HvAudio {
    private static final Map<Integer, Burn> LOOPS = new HashMap<>();

    private HvAudio() {}

    static void reload() {
        LOOPS.values().forEach(Burn::finish);
        LOOPS.clear();
    }

    private static boolean audible(HvRocketEntity rocket) {
        return !rocket.isRemoved() && !rocket.isDebris() && rocket.throttle() > .005
                && rocket.level().dimension().equals(Level.OVERWORLD)
                && rocket.state().getDouble("Altitude") < 90_000;
    }

    static void tick(Minecraft mc) {
        Set<Integer> active = new HashSet<>();
        for (HvRocketEntity rocket : mc.level.getEntitiesOfClass(HvRocketEntity.class,
                mc.player.getBoundingBox().inflate(320))) {
            if (!audible(rocket)) continue;
            active.add(rocket.getId());
            Burn loop = LOOPS.get(rocket.getId());
            if (loop == null || loop.isStopped()) {
                loop = new Burn(rocket);
                LOOPS.put(rocket.getId(), loop);
                mc.getSoundManager().play(loop);
            }
        }
        LOOPS.entrySet().removeIf(entry -> {
            if (active.contains(entry.getKey())) return false;
            entry.getValue().finish();
            return true;
        });
    }

    private static final class Burn extends AbstractTickableSoundInstance {
        private final HvRocketEntity rocket;

        Burn(HvRocketEntity rocket) {
            super(RocketSounds.BURN.get(), SoundSource.BLOCKS, RandomSource.create());
            this.rocket = rocket;
            looping = true;
            delay = 0;
            attenuation = Attenuation.LINEAR;
            tick();
        }

        void finish() { stop(); }

        @Override public void tick() {
            if (!audible(rocket) || rocket.level() != Minecraft.getInstance().level) {
                stop();
                return;
            }
            boolean secondStage = rocket.state().getString("Phase").equals("ASCENT2");
            double nozzle = secondStage ? 19.22 : 0;
            Vector3f offset = new Vector3f(0, (float) (nozzle - rocket.vehicle().payloadOrigin), 0);
            rocket.visualRotation().transform(offset);
            x = rocket.getX() + offset.x;
            y = rocket.getY() + offset.y;
            z = rocket.getZ() + offset.z;
            volume = (float) (rocket.throttle() * (rocket.vehicle() == HvVehicle.P01 ? 6 : 12));
            pitch = secondStage ? 1.05f : .85f;
        }
    }
}
