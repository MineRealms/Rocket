package cn.minerealms.ImmersiveAstra.core.celestial;

import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;

import java.util.Objects;

/** Body-relative SI position and inertial-to-local rotation; local axes are MC east/up/south. */
public record ObserverFrame(String bodyId, Vector3D position, Rotation inertialToLocal) {
    public ObserverFrame {
        Objects.requireNonNull(bodyId); Objects.requireNonNull(position); Objects.requireNonNull(inertialToLocal);
        if (position.isNaN() || position.isInfinite() || position.getNormSq() == 0)
            throw new IllegalArgumentException("Invalid observer position");
        for (double q : new double[]{inertialToLocal.getQ0(), inertialToLocal.getQ1(),
                inertialToLocal.getQ2(), inertialToLocal.getQ3()})
            if (!Double.isFinite(q)) throw new IllegalArgumentException("Invalid observer attitude");
        double norm = Math.sqrt(inertialToLocal.getQ0() * inertialToLocal.getQ0()
                + inertialToLocal.getQ1() * inertialToLocal.getQ1() + inertialToLocal.getQ2() * inertialToLocal.getQ2()
                + inertialToLocal.getQ3() * inertialToLocal.getQ3());
        if (Math.abs(norm - 1) > 1e-10) throw new IllegalArgumentException("Unnormalised observer attitude");
    }

    public static Rotation basis(Vector3D east, Vector3D up, Vector3D south) {
        return new Rotation(new double[][]{east.toArray(), up.toArray(), south.toArray()}, 1e-10);
    }

    public static ObserverFrame radial(String id, Vector3D position, Vector3D velocity) {
        Vector3D up = position.normalize();
        Vector3D east = velocity.subtract(up.scalarMultiply(Vector3D.dotProduct(up, velocity))).normalize();
        Vector3D south = Vector3D.crossProduct(east, up).normalize();
        return new ObserverFrame(id, position, basis(east, up, south));
    }
}
