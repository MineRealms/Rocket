package cn.minerealms.ImmersiveAstra.rocket;

import net.minecraft.nbt.CompoundTag;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.orekit.frames.FramesFactory;
import org.orekit.frames.LOFType;
import org.orekit.attitudes.LofOffset;
import org.orekit.forces.maneuvers.ConstantThrustManeuver;
import org.orekit.orbits.OrbitType;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.analytical.KeplerianPropagator;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.hipparchus.ode.nonstiff.ClassicalRungeKuttaIntegrator;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.PVCoordinates;

/** SI inertial navigation, independent of the compressed Minecraft flight path. */
public final class OrbitalNavigation {
    public static final double EARTH_RADIUS = 6_371_000;
    public static final double MU = 3.986004418e14;
    private Vector3D position = new Vector3D(EARTH_RADIUS, 0, 0);
    private Vector3D velocity = Vector3D.ZERO;
    private double elapsed;
    private static final double SERVICE_MASS = 20_000;
    private double mass = SERVICE_MASS;
    private NumericalPropagator maneuver;
    private boolean maneuverRetrograde;
    private double maneuverAcceleration;
    private boolean valid=true;

    public double altitude() { return position.getNorm() - EARTH_RADIUS; }
    public double speed() { return velocity.getNorm(); }
    public double verticalSpeed() { return Vector3D.dotProduct(position.normalize(), velocity); }
    public double periapsis() { return elements()[0]; }
    public double apoapsis() { return elements()[1]; }
    public boolean finiteState() {
        return valid&&Double.isFinite(position.getNorm())&&position.getNorm()>=EARTH_RADIUS*.8
                &&Double.isFinite(velocity.getNorm())&&Double.isFinite(elapsed)&&elapsed>=0&&Double.isFinite(mass)&&mass>0;
    }
    public boolean hasOrbitElements() {
        if(!finiteState()||velocity.getNormSq()<1)return false;
        double[] orbit=elements();
        return Double.isFinite(orbit[0])&&Double.isFinite(orbit[1]);
    }
    public boolean safeOrbit() { return hasOrbitElements()&&periapsis() > 150_000 && apoapsis() < 1_500_000 && speed() > 6_500; }

    public void ascent(double altitude, double horizontalSpeed, double radialSpeed) {
        maneuver=null;
        position = new Vector3D(EARTH_RADIUS + altitude, 0, 0);
        velocity = new Vector3D(radialSpeed, horizontalSpeed, 0);
        valid=true;
    }

    public void circularOrbit(double altitude) {
        ascent(altitude, Math.sqrt(MU / (EARTH_RADIUS + altitude)), 0);
    }

    public void coast(double seconds) {
        maneuver=null;
        if (!finiteState()||!Double.isFinite(seconds)||seconds<=0||velocity.getNormSq() < 1 || position.getNorm() <= EARTH_RADIUS) return;
        CartesianOrbit orbit = new CartesianOrbit(new PVCoordinates(position, velocity), FramesFactory.getEME2000(), AbsoluteDate.J2000_EPOCH.shiftedBy(elapsed), MU);
        PVCoordinates next = new KeplerianPropagator(orbit).propagate(orbit.getDate().shiftedBy(seconds)).getPVCoordinates();
        position = next.getPosition();
        velocity = next.getVelocity();
        elapsed += seconds;
    }

    /** Orekit finite maneuver in a velocity-aligned local orbital frame, including mass flow. */
    public void burn(double seconds, double acceleration, boolean retrograde) {
        if(!finiteState()||!Double.isFinite(seconds)||seconds<=0||!Double.isFinite(acceleration)||acceleration<=0)return;
        var frame=FramesFactory.getEME2000();
        AbsoluteDate date=AbsoluteDate.J2000_EPOCH.shiftedBy(elapsed);
        if(maneuver==null || maneuverRetrograde!=retrograde || maneuverAcceleration!=acceleration){
            CartesianOrbit orbit=new CartesianOrbit(new PVCoordinates(position,velocity),frame,date,MU);
            maneuver=new NumericalPropagator(new ClassicalRungeKuttaIntegrator(0.025));
            maneuver.setOrbitType(OrbitType.CARTESIAN);
            var attitude=new LofOffset(frame,LOFType.TNW);
            maneuver.setAttitudeProvider(attitude);
            maneuver.setInitialState(new SpacecraftState(orbit,mass));
            // Thrust is rated at initial service mass, independent of save/reload during a burn.
            maneuver.addForceModel(new ConstantThrustManeuver(date.shiftedBy(-0.001),3600,acceleration*SERVICE_MASS,314,attitude,retrograde?Vector3D.MINUS_I:Vector3D.PLUS_I));
            maneuverRetrograde=retrograde;maneuverAcceleration=acceleration;
        }
        SpacecraftState result=maneuver.propagate(date.shiftedBy(seconds));
        position=result.getPVCoordinates().getPosition();velocity=result.getPVCoordinates().getVelocity();mass=result.getMass();elapsed+=seconds;
    }

    private double[] elements() {
        double r = position.getNorm(), v2 = velocity.getNormSq();
        double energy = v2 / 2 - MU / r;
        if (energy >= 0) return new double[]{-EARTH_RADIUS, Double.POSITIVE_INFINITY};
        double a = -MU / (2 * energy);
        double h2 = Vector3D.crossProduct(position, velocity).getNormSq();
        double e = Math.sqrt(Math.max(0, 1 - h2 / (MU * a)));
        return new double[]{a * (1 - e) - EARTH_RADIUS, a * (1 + e) - EARTH_RADIUS};
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("X", position.getX()); tag.putDouble("Y", position.getY()); tag.putDouble("Z", position.getZ());
        tag.putDouble("VX", velocity.getX()); tag.putDouble("VY", velocity.getY()); tag.putDouble("VZ", velocity.getZ()); tag.putDouble("Time", elapsed);tag.putDouble("Mass",mass);tag.putBoolean("Valid",valid);
        return tag;
    }

    public void load(CompoundTag tag) {
        if (!tag.contains("X")) return;
        position = new Vector3D(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
        velocity = new Vector3D(tag.getDouble("VX"), tag.getDouble("VY"), tag.getDouble("VZ")); elapsed = tag.getDouble("Time");mass=tag.contains("Mass")?tag.getDouble("Mass"):20_000;maneuver=null;
        valid=!tag.contains("Valid")||tag.getBoolean("Valid");
        if(!finiteState()){
            position=new Vector3D(EARTH_RADIUS,0,0);velocity=Vector3D.ZERO;elapsed=0;mass=20_000;valid=false;
            com.mojang.logging.LogUtils.getLogger().warn("Invalid spacecraft navigation save; orbital guidance disabled");
        }
    }
}
