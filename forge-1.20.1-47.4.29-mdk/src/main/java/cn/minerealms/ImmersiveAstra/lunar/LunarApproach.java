package cn.minerealms.ImmersiveAstra.lunar;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Relative flight in the local orbital scene. Speeds are in blocks and radians per second. */
final class LunarApproach {
    enum Stage { TURN, APPROACH, CAPTURE, LOCKED }
    static final double ENTRY_RANGE = 30, MATE_GAP = .025;
    private final Quaternionf attitude = new Quaternionf();
    private Vec3 velocity = Vec3.ZERO, angularVelocity = Vec3.ZERO;
    private Stage stage = Stage.TURN;
    private double captureTime;
    private int firing;

    record Step(Vec3 root, double impulse) {}

    Quaternionf attitude() { return new Quaternionf(attitude); }
    Stage stage() { return stage; }
    int firing() { return firing; }

    void reset() {
        attitude.identity();
        velocity = angularVelocity = Vec3.ZERO;
        stage = Stage.TURN;
        captureTime = 0;
        firing = 0;
    }

    void lock(DockingPose target) {
        attitude.set(target.landerAttitude());
        stage = Stage.LOCKED;
        velocity = angularVelocity = Vec3.ZERO;
        firing = 0;
    }

    Step navigate(Vec3 root, DockingPose target, Vec3 socket, double dt, boolean powered) {
        var goalRotation = target.landerAttitude();
        var turn = rotationError(goalRotation);
        double angle = turn.length();
        if (stage == Stage.TURN && angle < Math.toRadians(2) && angularVelocity.length() < .06) stage = Stage.APPROACH;
        double gap = stage == Stage.TURN ? ENTRY_RANGE : MATE_GAP;
        var targetRoot = target.landerRoot(socket, goalRotation, gap);
        var error = targetRoot.subtract(root);
        var inward = target.outward().scale(-1);
        double axial = error.dot(inward);
        var lateral = error.subtract(inward.scale(axial));
        double approachSpeed = stage == Stage.TURN ? 3.0 : Math.max(.10, Math.min(3, axial * .55));
        if (stage != Stage.TURN && (angle > Math.toRadians(4) || lateral.length() > 1)) approachSpeed = .10;
        var demand = inward.scale(Math.max(-1, Math.min(approachSpeed, axial * .7)))
                .add(limit(lateral.scale(.9), 2));
        var flight = fly(root, demand, turn, dt, powered);
        var next = flight.root();
        if (stage != Stage.TURN) {
            // Abort an overshoot at the physical port plane, without pushing either ship into the other.
            var plane = next.add(DockingPose.rotate(attitude, socket)).subtract(target.center());
            double distance = plane.dot(target.outward());
            if (distance < MATE_GAP && lateral.length() < 1.2) {
                next = next.add(target.outward().scale(MATE_GAP - distance));
                double speed = velocity.dot(inward);
                if (speed > 0) velocity = velocity.subtract(inward.scale(speed));
            }
            boolean aligned = next.distanceTo(targetRoot) < .11 && angle < Math.toRadians(1.25)
                    && velocity.length() < .16 && angularVelocity.length() < .06;
            if (aligned && powered) {
                stage = Stage.CAPTURE;
                captureTime += dt;
                if (captureTime >= 1.25) {
                    lock(target);
                    next = targetRoot;
                }
            } else {
                stage = Stage.APPROACH;
                captureTime = 0;
            }
        }
        return new Step(next, flight.impulse());
    }

    Step retreat(Vec3 root, Vec3 destination, Quaternionf direction, double dt, boolean powered) {
        return fly(root, limit(destination.subtract(root).scale(.65), 2.5), rotationError(direction), dt, powered);
    }

    boolean settled(Vec3 root, Vec3 destination, Quaternionf direction) {
        return root.distanceTo(destination) < .10 && velocity.length() < .12
                && rotationError(direction).length() < Math.toRadians(1.5) && angularVelocity.length() < .06;
    }

    private Vec3 rotationError(Quaternionf target) {
        var error = attitude().conjugate().mul(target);
        if (error.w < 0) error.set(-error.x, -error.y, -error.z, -error.w);
        var axis = new Vec3(error.x, error.y, error.z);
        return axis.normalize().scale(2 * Math.atan2(axis.length(), error.w));
    }

    private Step fly(Vec3 root, Vec3 desiredVelocity, Vec3 turn, double dt, boolean powered) {
        var spin = limit(turn.scale(2), .88);
        var output = powered ? LunarRcs.allocate(
                DockingPose.rotate(attitude().conjugate(), desiredVelocity.subtract(velocity).scale(1.4)),
                spin.subtract(angularVelocity).scale(2.7)) : LunarRcs.allocate(Vec3.ZERO, Vec3.ZERO);
        firing = output.firing();
        velocity = velocity.add(DockingPose.rotate(attitude, output.force()).scale(dt * 1.35));
        angularVelocity = angularVelocity.add(output.torque().scale(dt * 2.3));
        double spinSpeed = angularVelocity.length();
        if (spinSpeed > 1e-6) {
            var axis = angularVelocity.scale(1 / spinSpeed);
            attitude.rotateAxis((float) (spinSpeed * dt), (float) axis.x, (float) axis.y, (float) axis.z).normalize();
        }
        return new Step(root.add(velocity.scale(dt)), output.load() * dt);
    }

    private static Vec3 limit(Vec3 value, double max) {
        return value.lengthSqr() <= max * max ? value : value.normalize().scale(max);
    }

    void write(CompoundTag tag) {
        tag.putString("Capture", stage.name());
        tag.putFloat("AttitudeX", attitude.x);
        tag.putFloat("AttitudeY", attitude.y);
        tag.putFloat("AttitudeZ", attitude.z);
        tag.putFloat("AttitudeW", attitude.w);
        tag.putInt("Jets", firing);
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        write(tag);
        put(tag, "Velocity", velocity);
        put(tag, "Spin", angularVelocity);
        tag.putDouble("CaptureTime", captureTime);
        return tag;
    }

    static Quaternionf readAttitude(CompoundTag tag) {
        if (!tag.contains("AttitudeW")) return new Quaternionf();
        var q = new Quaternionf(tag.getFloat("AttitudeX"), tag.getFloat("AttitudeY"),
                tag.getFloat("AttitudeZ"), tag.getFloat("AttitudeW"));
        return Float.isFinite(q.lengthSquared()) && q.lengthSquared() > .5f ? q.normalize() : new Quaternionf();
    }

    void load(CompoundTag tag) {
        if (!tag.contains("Capture")) return;
        attitude.set(readAttitude(tag));
        stage = Stage.valueOf(tag.getString("Capture"));
        velocity = read(tag, "Velocity");
        angularVelocity = read(tag, "Spin");
        captureTime = tag.getDouble("CaptureTime");
        if (!Double.isFinite(captureTime) || captureTime < 0 || captureTime > 2) captureTime = 0;
    }

    private static void put(CompoundTag tag, String name, Vec3 v) {
        tag.putDouble(name + "X", v.x);
        tag.putDouble(name + "Y", v.y);
        tag.putDouble(name + "Z", v.z);
    }

    private static Vec3 read(CompoundTag tag, String name) {
        var v = new Vec3(tag.getDouble(name + "X"), tag.getDouble(name + "Y"), tag.getDouble(name + "Z"));
        return Double.isFinite(v.lengthSqr()) && v.lengthSqr() < 25 ? v : Vec3.ZERO;
    }
}
