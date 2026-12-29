package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvFlightComputer;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A presentation of the authoritative vehicle and mission states. */
public record FlightProcedure(String title, List<Step> steps, int current, int incomplete, State state) {
    public static final FlightProcedure EMPTY = new FlightProcedure("none", List.of(), 0, -1, State.WAITING);

    public enum State {
        WAITING(0xff6e8696), RUNNING(0xff63d7ff), COMPLETE(0xff7cdda6), FAILED(0xffff8f83), HELD(0xffffc47b);
        public final int color;
        State(int color) { this.color = color; }
        public Component label() { return Component.translatable("immersiveastra.procedure.state." + key(name())); }
    }

    public enum Step {
        ASSEMBLE, FUEL, COUNTDOWN, ASCENT, UPPER, ORBIT, CONSTRUCTION, CREW_DOCK, TEST_ORBIT,
        SUPPLY, REPAIR, FREIGHT, RETURN, LAND, RECOVER, SURVEY;
        public Component label() { return Component.translatable("immersiveastra.procedure.step." + key(name())); }
    }

    public Component label() { return Component.translatable("immersiveastra.procedure.plan." + title); }
    public State at(int index) {
        if (index == incomplete) return State.FAILED;
        return index < current ? State.COMPLETE : index == current ? state : State.WAITING;
    }

    public FlightProcedure recovered() {
        return new FlightProcedure(title, steps, steps.size(), incomplete, State.COMPLETE);
    }

    public int completed() { return current - (incomplete >= 0 ? 1 : 0); }

    static FlightProcedure live(FlightRocket ship, HvFlightComputer.Snapshot flight) {
        boolean fueled = flight.propellant1() > 0 || flight.propellant2() > 0;
        if (ship instanceof RocketEntity heavy) return heavy(heavy.stage().name(),true,fueled,"ready");
        boolean arrived = ship.docked() || ship.transfers() > 1;
        boolean done = switch (ship.missionPurpose()) {
            case UNCREWED_TEST -> flight.orbitVerified();
            case FREIGHT -> flight.payloadReleased() || ship.transfers() > 1;
            default -> arrived;
        };
        return hv(ship.vehicle(),ship.missionPurpose(),flight.phase().name(),flight.phase().name(),
                true,fueled,"ready",ship.docked(),flight.orbitVerified(),done,false);
    }

    public static FlightProcedure hv(HvVehicle vehicle, HvMissionPurpose purpose, String phase, String lastPhase,
                                     boolean assembled, boolean fueled, String ground, boolean docked, boolean orbited, boolean operationComplete, boolean recovered) {
        var steps = new ArrayList<>(List.of(Step.ASSEMBLE, Step.FUEL, Step.COUNTDOWN, Step.ASCENT));
        if (vehicle != HvVehicle.P01) steps.add(Step.UPPER);
        if (vehicle == HvVehicle.P01) steps.add(Step.SURVEY);
        else steps.add(Step.ORBIT);
        Step operation = vehicle != HvVehicle.C20 ? null : switch (purpose == null ? HvMissionPurpose.CREW : purpose) {
            case CREW -> Step.CREW_DOCK;
            case CONSTRUCTION -> Step.CONSTRUCTION;
            case UNCREWED_TEST -> Step.TEST_ORBIT;
            case SUPPLY, TANKER -> Step.SUPPLY;
            case REPAIR -> Step.REPAIR;
            case FREIGHT -> Step.FREIGHT;
        };
        if (operation != null) steps.add(operation);
        steps.addAll(List.of(Step.RETURN, Step.LAND, Step.RECOVER));
        String title = operation == null ? key(vehicle.name()) : key(operation.name());
        boolean failed = phase.equals("FAILED");
        String actual = failed ? lastPhase : phase;
        Step current = switch (actual) {
            case "COUNTDOWN", "IGNITION" -> Step.COUNTDOWN;
            case "ASCENT1" -> Step.ASCENT;
            case "SEPARATION", "ASCENT2" -> Step.UPPER;
            case "COAST" -> vehicle == HvVehicle.P01 ? Step.SURVEY : orbited ? Step.RETURN : Step.ORBIT;
            case "ORBIT" -> operation == null ? Step.ORBIT : operation;
            case "DEORBIT", "REENTRY" -> Step.RETURN;
            case "PARACHUTE" -> Step.LAND;
            case "LANDED" -> Step.RECOVER;
            default -> !assembled ? Step.ASSEMBLE : !fueled ? Step.FUEL : Step.COUNTDOWN;
        };
        State state = failed ? State.FAILED : State.RUNNING;
        if (actual.equals("PAD") && !failed) state = (ground.equals("holding") || ground.equals("held")) ? State.HELD
                : ground.equals("loading") || ground.equals("retracting") ? State.RUNNING : State.WAITING;
        if (actual.equals("LANDED")) state = State.WAITING;
        if (recovered) {
            return new FlightProcedure(title, List.copyOf(steps), steps.size(),
                    operation != null && !operationComplete ? steps.indexOf(operation) : -1, State.COMPLETE);
        }
        if (!failed && docked && current == Step.CREW_DOCK) {
            current = Step.RETURN;
            state = State.WAITING;
        }
        int index = Math.max(0, steps.indexOf(current));
        int missed = operation == null ? -1 : steps.indexOf(operation);
        return new FlightProcedure(title, List.copyOf(steps), index,
                index > missed && !operationComplete && !docked ? missed : -1, state);
    }

    public static FlightProcedure heavy(String phase, boolean assembled, boolean fueled, String ground) {
        var steps = List.of(Step.ASSEMBLE, Step.FUEL, Step.COUNTDOWN, Step.ASCENT, Step.UPPER,
                Step.ORBIT, Step.RETURN, Step.LAND, Step.RECOVER);
        int current = switch (phase) {
            case "COUNTDOWN" -> 2;
            case "ASCENT1", "SEPARATION12", "ASCENT2" -> 3;
            case "SEPARATION23", "ASCENT3", "THIRD_STAGE_COAST", "SLA_DEPLOY", "CSM_SEPARATION" -> 4;
            case "COAST", "ORBIT" -> 5;
            case "SPS_SETTLE", "DEORBIT", "SM_SEPARATION", "REENTRY" -> 6;
            case "CHUTES" -> 7;
            case "LANDED" -> 8;
            default -> !assembled ? 0 : !fueled ? 1 : 2;
        };
        var state = switch (phase) {
            case "PAD" -> (ground.equals("holding") || ground.equals("held")) ? State.HELD
                    : ground.equals("loading") || ground.equals("retracting") ? State.RUNNING : State.WAITING;
            case "LANDED" -> State.WAITING;
            default -> State.RUNNING;
        };
        return new FlightProcedure("s50", steps, current, -1, state);
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("Plan", title);
        tag.putIntArray("Steps", steps.stream().mapToInt(Step::ordinal).toArray());
        tag.putInt("Current", current);
        tag.putInt("State", state.ordinal());
        tag.putInt("Incomplete", incomplete);
        return tag;
    }

    public static FlightProcedure read(CompoundTag tag) {
        if (tag == null || !tag.contains("Plan")) return EMPTY;
        var steps = new ArrayList<Step>();
        for (int step : tag.getIntArray("Steps")) {
            if (step >= 0 && step < Step.values().length) steps.add(Step.values()[step]);
        }
        int current = Math.max(0, Math.min(steps.size(), tag.getInt("Current")));
        int state = Math.max(0, Math.min(State.values().length - 1, tag.getInt("State")));
        return new FlightProcedure(tag.getString("Plan"), List.copyOf(steps), current, tag.contains("Incomplete") ? tag.getInt("Incomplete") : -1, State.values()[state]);
    }

    private static String key(String value) { return value.toLowerCase(Locale.ROOT); }
}