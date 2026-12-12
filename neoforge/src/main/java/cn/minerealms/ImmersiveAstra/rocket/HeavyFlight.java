package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.hv.*;
import net.minecraft.nbt.CompoundTag;

import static cn.minerealms.ImmersiveAstra.rocket.MissionPhase.*;
import static cn.minerealms.ImmersiveAstra.rocket.RocketParts.*;

/** The legacy three-stage guidance profile in SI units. World height is a separate visual projection. */
final class HeavyFlight {
    final OrbitalNavigation navigation = new OrbitalNavigation();
    MissionPhase phase = PAD;
    int ticks, elapsed, parts = STACK;
    double fuel = 1, power = 1, rcs = 1, dv, heat, peak;
    boolean verified;

    void enter(MissionPhase next) {
        phase = next;
        ticks = 0;
    }

    static HvFlightComputer.Phase publicPhase(MissionPhase phase) {
        return HvFlightComputer.Phase.valueOf(switch (phase) {
            case ASCENT3 -> "ASCENT2";
            case SEPARATION12, SEPARATION23, SLA_DEPLOY, CSM_SEPARATION -> "SEPARATION";
            case THIRD_STAGE_COAST -> "COAST";
            case SPS_SETTLE, SM_SEPARATION -> "DEORBIT";
            case CHUTES -> "PARACHUTE";
            case DEBRIS -> "FAILED";
            default -> phase.name();
        });
    }

    void step(boolean crew) {
        if (phase == PAD || phase == LANDED) return;
        ticks++;
        elapsed++;
        power = Math.max(0, power - (phase.thrusting() ? 150 : 12) / 2000000.);
        switch (phase) {
            case COUNTDOWN -> { if (ticks >= 200) enter(ASCENT1); }
            case ASCENT1 -> climb(800, 0, 1800, 0, 1500, 1, .55, SEPARATION12);
            case SEPARATION12 -> {
                parts &= ~S1;
                if (ticks >= 35) parts &= ~INTER12;
                if (ticks >= 60) enter(ASCENT2);
            }
            case ASCENT2 -> {
                if (ticks >= 180) parts &= ~LES;
                climb(2000, 1800, 4200, 1500, 4500, .55, .2, SEPARATION23);
            }
            case SEPARATION23 -> {
                parts &= ~(S2 | INTER23);
                if (ticks >= 60) enter(ASCENT3);
            }
            case ASCENT3 -> climb(2800, 4200, 7900, 4500, 7700, .2, .08, THIRD_STAGE_COAST);
            case THIRD_STAGE_COAST -> { if (ticks >= 40) enter(SLA_DEPLOY); }
            case SLA_DEPLOY -> {
                if (ticks >= 100) parts &= ~PANELS;
                if (ticks >= 120) enter(CSM_SEPARATION);
            }
            case CSM_SEPARATION -> {
                parts = CSM;
                if (ticks >= 60) enter(COAST);
            }
            case COAST -> {
                navigation.coast(.05);
                verified = navigation.safeOrbit();
                if (verified) enter(ORBIT);
                else enter(SPS_SETTLE);
            }
            case ORBIT -> {
                if (ticks % 20 == 0) navigation.coast(1);
                if (!crew && ticks >= 200 || power <= .15) enter(SPS_SETTLE);
            }
            case SPS_SETTLE -> { if (ticks >= 120) enter(DEORBIT); }
            case DEORBIT -> {
                // Integrate in one-second batches; Orekit uses a 25 ms internal step.
                if (ticks % 20 == 0) {
                    navigation.burn(1, 2.5, true);
                    dv += 2.5;
                    fuel = Math.max(0, fuel - .001);
                    if (dv >= 120 && navigation.periapsis() < 80000) enter(SM_SEPARATION);
                }
            }
            case SM_SEPARATION -> {
                if (ticks >= 30) parts = CAPSULE;
                if (ticks >= 120) enter(REENTRY);
            }
            case REENTRY -> {
                double u = ticks / 1000.;
                double height = 350000 - 347000 * u;
                double velocity = 7700 * Math.sqrt(1 - u);
                heat = Math.min(1, Math.exp(-height / 45000) * Math.pow(velocity / 7800, 3) * 40);
                navigation.ascent(height, velocity, -Math.min(750, 70 + velocity / 9));
                if (ticks >= 1000) { parts |= DROGUE; enter(CHUTES); }
            }
            case CHUTES -> {
                if (ticks >= 80) parts |= PILOT;
                if (ticks >= 140) parts = CAPSULE | MAIN;
                heat *= .995;
                double u = 1 - ticks / 800.;
                navigation.ascent(3000 * u * u, 0, -150 * u);
                if (ticks >= 800) { parts = CAPSULE | RECOVERY; enter(LANDED); }
            }
            default -> {}
        }
        peak = Math.max(peak, navigation.altitude());
    }

    private void climb(int duration, int start, int end, double v0, double v1, double f0, double f1, MissionPhase next) {
        double t = Math.min(1., (double) ticks / duration);
        double altitude = (start + (end - start) * t) * (350000. / 7900);
        navigation.ascent(altitude, v0 + t * (v1 - v0), phase == ASCENT3 ? (1 - t) * 500 : 1000);
        fuel = f0 + (f1 - f0) * t;
        if (ticks >= duration) enter(next);
    }

    HvFlightComputer.Snapshot snapshot() {
        double mass = 10000 * .8 + 16000 * 1.14;
        return new HvFlightComputer.Snapshot(HvVehicle.C20, publicPhase(phase), elapsed * .05, ticks * .05,
                navigation.altitude(), navigation.verticalSpeed(),
                Math.sqrt(Math.max(0, navigation.speed() * navigation.speed() - Math.pow(navigation.verticalSpeed(), 2))),
                Math.max(0, fuel - .55) * mass, Math.min(.55, fuel) * mass, (1 - fuel) * mass,
                0, peak, 0, heat, (1 - power) * 2000000, 3 - Integer.bitCount(parts & (S1 | S2 | S3)),
                (parts & S1) == 0, (parts & PANELS) == 0, (parts & S3) == 0, verified,
                verified && phase == LANDED, "", 20000, HvPropulsion.CHEMICAL);
    }

    void save(CompoundTag nbt) {
        nbt.putString("Phase", phase.name());
        nbt.putInt("Ticks", ticks);
        nbt.putInt("Elapsed", elapsed);
        nbt.putInt("Parts", parts);
        nbt.putBoolean("Verified", verified);
        nbt.putDouble("Fuel", fuel);
        nbt.putDouble("Power", power);
        nbt.putDouble("RCS", rcs);
        nbt.putDouble("DV", dv);
        nbt.putDouble("Heat", heat);
        nbt.putDouble("Peak", peak);
        nbt.put("Navigation", navigation.save());
    }

    void load(CompoundTag nbt) {
        phase = MissionPhase.valueOf(nbt.getString("Phase"));
        ticks = nbt.getInt("Ticks");
        elapsed = nbt.getInt("Elapsed");
        parts = nbt.getInt("Parts");
        verified = nbt.getBoolean("Verified");
        fuel = nbt.getDouble("Fuel");
        power = nbt.getDouble("Power");
        rcs = nbt.getDouble("RCS");
        dv = nbt.getDouble("DV");
        heat = nbt.getDouble("Heat");
        peak = nbt.getDouble("Peak");
        navigation.load(nbt.getCompound("Navigation"));
    }
}
