package cn.minerealms.ImmersiveAstra.lunar;

import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class LunarRcs {
    public record Jet(Vec3 nozzle, Vec3 thrust) {}
    public record Output(Vec3 force, Vec3 torque, int firing, double load) {}

    private static final Vec3[] AXES = {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};
    private static final Vec3 CENTER = new Vec3(0, 1.82, 0);
    private static final double ARM = 2.28;
    private static final List<Jet> JETS = LunarMeshData.jets();

    private LunarRcs() {}

    public static List<Jet> jets() { return JETS; }

    static Output allocate(Vec3 linear, Vec3 angular) {
        Vec3 force = Vec3.ZERO, torque = Vec3.ZERO;
        int mask = 0;
        double load = 0;
        for (int axis = 0; axis < 3; axis++) {
            for (int mode = 0; mode < 2; mode++) {
                double command = (mode == 0 ? linear : angular).dot(AXES[axis]);
                double throttle = Math.min(1, Math.abs(command));
                if (throttle < .004) continue;
                int first = axis * 8 + mode * 4 + (command < 0 ? 2 : 0);
                for (int id = first; id < first + 2; id++) {
                    var jet = JETS.get(id);
                    var applied = jet.thrust().scale(throttle / 2);
                    force = force.add(applied);
                    torque = torque.add(jet.nozzle().subtract(CENTER).cross(applied));
                    mask |= 1 << id;
                }
                load += throttle;
            }
        }
        return new Output(force, torque.scale(1 / ARM), mask, load);
    }
}
