package cn.minerealms.ImmersiveAstra.hv.client;

import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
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
@net.neoforged.fml.common.EventBusSubscriber(modid="immersiveastra", value=net.neoforged.api.distmarker.Dist.CLIENT)
public final class HvAudio {
    @net.neoforged.bus.api.SubscribeEvent
    public static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { if (!LOOPS.isEmpty()) reload(); }
        else if (!mc.isPaused()) tick(mc);
    }
    private static final Map<Integer, Burn> LOOPS = new HashMap<>();

    private HvAudio() {}

    static void reload() {
        LOOPS.values().forEach(Burn::finish);
        LOOPS.clear();
    }

    private static boolean audible(FlightRocket rocket) {
        return !rocket.isRemoved() && rocket.throttle() > .005
                && rocket.level().dimension().equals(Level.OVERWORLD)
                && rocket.flightAltitude() < 90_000;
    }

    static void tick(Minecraft mc) {
        Set<Integer> active = new HashSet<>();
        for (FlightRocket rocket : mc.level.getEntitiesOfClass(FlightRocket.class,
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
        private final FlightRocket rocket;

        Burn(FlightRocket rocket) {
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
            boolean secondStage = rocket.phase() == cn.minerealms.ImmersiveAstra.hv.HvFlightComputer.Phase.ASCENT2;
            x = rocket.getX();
            y = rocket.getY();
            z = rocket.getZ();
            volume = (float) (rocket.throttle() * (rocket.vehicle() == HvVehicle.P01 ? 6 : 12));
            pitch = secondStage ? 1.05f : .85f;
        }
    }
}
