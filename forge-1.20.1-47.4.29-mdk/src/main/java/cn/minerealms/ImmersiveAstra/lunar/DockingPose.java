package cn.minerealms.ImmersiveAstra.lunar;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The mating surface and outward normal in world coordinates. */
public record DockingPose(Vec3 center, Vec3 outward, Vec3 clocking) {
    public DockingPose(Vec3 center, Vec3 outward) {
        this(center, outward, Math.abs(outward.y) > .9 ? new Vec3(0,0,1) : new Vec3(0,1,0));
    }
    public DockingPose {
        outward = outward.normalize();
        clocking = clocking.subtract(outward.scale(clocking.dot(outward))).normalize();
        if (outward.lengthSqr() < .9 || clocking.lengthSqr() < .9) throw new IllegalArgumentException("Invalid docking frame");
    }

    public Vec3 outside(double distance) { return center.add(outward.scale(distance)); }

    public Quaternionf landerAttitude() {
        var inward = outward.scale(-1);
        return new Quaternionf().setFromNormalized(new org.joml.Matrix3f()
                .setColumn(0, vector(inward.cross(clocking)))
                .setColumn(1, vector(inward))
                .setColumn(2, vector(clocking)));
    }

    public Vec3 landerRoot(Vec3 localMatingSurface, Quaternionf attitude, double gap) {
        return outside(gap).subtract(rotate(attitude, localMatingSurface));
    }

    private static Vector3f vector(Vec3 point) { return new Vector3f((float) point.x, (float) point.y, (float) point.z); }

    public static Vec3 rotate(Quaternionf attitude, Vec3 local) {
        var point = attitude.transform(new Vector3f((float) local.x, (float) local.y, (float) local.z));
        return new Vec3(point.x, point.y, point.z);
    }
}
