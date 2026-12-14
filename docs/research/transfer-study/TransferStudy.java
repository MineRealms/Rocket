import cn.minerealms.ImmersiveAstra.core.celestial.CelestialEngine;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.linear.*;
import org.hipparchus.ode.*;
import org.hipparchus.ode.nonstiff.DormandPrince853Integrator;
import org.orekit.bodies.CelestialBody;
import org.orekit.data.*;
import org.orekit.estimation.iod.IodLambert;
import org.orekit.time.AbsoluteDate;
import java.util.Locale;

/** Offline feasibility study. No server hooks or gameplay registration. Units: m, s, TT. */
public final class TransferStudy {
    static final double DAY = 86400;
    final LazyLoadedDataContext ctx = new LazyLoadedDataContext();
    final CelestialEngine engine;
    final CelestialBody earth, moon, sun, mars;
    TransferStudy() throws Exception {
        engine = CelestialEngine.bundled();
        ctx.getDataProvidersManager().addProvider(new ClasspathCrawler(
                TransferStudy.class.getClassLoader(),engine.definitions().ephemeris().resource()));
        var bodies = ctx.getCelestialBodies();
        earth = bodies.getEarth(); moon = bodies.getMoon();
        sun = bodies.getSun(); mars = bodies.getMars();
    }
    void survey() {
        var frame = sun.getInertiallyOrientedFrame();
        var solver = new IodLambert(sun.getGM());
        System.out.println("departure_tt,best_days,short_arc,vinf_depart_kms,vinf_arrive_kms,score_kms,moon_shift_km,mars_shift_mkm,valid");
        for (int i=0; i<26; i++) {
            var t = new AbsoluteDate(2026+i/12,1+i%12,1,ctx.getTimeScales().getTT());
            var a = earth.getPVCoordinates(t,frame);
            double best=Double.POSITIVE_INFINITY, out=0, in=0;
            int days=0,valid=0;
            boolean arc=false;
            for (int d=120; d<=360; d+=30) {
                var end = t.shiftedBy(d*DAY);
                var b = mars.getPVCoordinates(end,frame);
                for (boolean shortArc : new boolean[]{true,false}) {
                    var orbit = solver.estimate(frame,shortArc,0,a.getPosition(),t,b.getPosition(),end);
                    if (orbit==null) continue;
                    var reached = orbit.shiftedBy(d*DAY).getPVCoordinates();
                    if (!(reached.getPosition().distance(b.getPosition())<1000)) continue;
                    // Conservative filter on osculating perihelion, not a full obstacle test.
                    if (!(orbit.getA()*(1-orbit.getE())>7e8)) continue;
                    valid++;
                    double v1 = orbit.getPVCoordinates().getVelocity().distance(a.getVelocity());
                    double v2 = reached.getVelocity().distance(b.getVelocity());
                    if (v1+v2<best) {
                        best=v1+v2; out=v1; in=v2; days=d; arc=shortArc;
                    }
                }
            }
            double lunarShift=drift(moon,earth,t,3*DAY,180);
            double marsShift=drift(mars,sun,t,240*DAY,240);
            if (valid==0) throw new IllegalStateException("No screening solution");
            System.out.printf(Locale.ROOT,"%d-%02d-01,%d,%s,%.4f,%.4f,%.4f,%.1f,%.3f,%d%n",
                    2026+i/12,1+i%12,days,arc,out/1000,in/1000,best/1000,lunarShift/1e3,marsShift/1e9,valid);
        }
    }
    double drift(CelestialBody target, CelestialBody central, AbsoluteDate t, double physical, double play) {
        var frame=central.getInertiallyOrientedFrame();
        return target.getPosition(t.shiftedBy(physical),frame).distance(target.getPosition(t.shiftedBy(play),frame));
    }
    static Vector3D accel(Vector3D p, double mu) {
        return p.scalarMultiply(mu/(p.getNormSq()*p.getNorm()));
    }
    class Lunar implements OrdinaryDifferentialEquation {
        final AbsoluteDate epoch;
        final Vector3D start, target;
        final double span=3*DAY;
        double strength;
        double minEarth, minMoon, arrivalMismatch;
        Vector3D site(String body, double t, double altitude, boolean velocity) {
            String id = "immersiveastra:"+body;
            var orbit = engine.referenceOrbit(id,t,altitude,Math.toRadians(51.6));
            var dir = velocity ? orbit.inertialToLocal().applyInverseTo(Vector3D.PLUS_I)
                    .scalarMultiply(Math.sqrt(engine.mu(id)/orbit.position().getNorm())) : orbit.position();
            return ctx.getFrames().getICRF().getStaticTransformTo(earth.getInertiallyOrientedFrame(),
                    AbsoluteDate.J2000_EPOCH.shiftedBy(t)).transformVector(dir);
        }
        Lunar(double t0) {
            epoch=AbsoluteDate.J2000_EPOCH.shiftedBy(t0);
            start=site("earth",t0,400000,false);
            target=moon.getPosition(epoch.shiftedBy(span),earth.getInertiallyOrientedFrame())
                    .add(site("moon",t0+span,100000,false));
        }
        public int getDimension(){return 6;}
        public double[] computeDerivatives(double t,double[] y) {
            Vector3D r=new Vector3D(y[0],y[1],y[2]);
            Vector3D a=accel(r,-earth.getGM());
            for (var body:new CelestialBody[]{moon,sun}) {
                var p=body.getPosition(epoch.shiftedBy(t),earth.getInertiallyOrientedFrame());
                a=a.add(strength,accel(p.subtract(r),body.getGM()).subtract(accel(p,body.getGM())));
            }
            return new double[]{y[3],y[4],y[5],a.getX(),a.getY(),a.getZ()};
        }
        Vector3D residual(Vector3D v,boolean audit) {
            var s=new ODEState(0,new double[]{start.getX(),start.getY(),start.getZ(),v.getX(),v.getY(),v.getZ()});
            var dp=new DormandPrince853Integrator(1e-5,audit?120:1800,1e-6,audit?1e-13:1e-11);
            dp.setMaxEvaluations(50000);
            if(audit){
                minEarth=start.getNorm(); minMoon=Double.POSITIVE_INFINITY;
                int[] hour={0};
                dp.addStepHandler(step->{
                    while(Boolean.getBoolean("profile") && hour[0]<=72 && step.getCurrentState().getTime()>=hour[0]*3600d){
                        double t=hour[0]*3600d;
                        var y=step.getInterpolatedState(t).getPrimaryState();
                        var craft=new Vector3D(y[0],y[1],y[2]);
                        var luna=moon.getPosition(epoch.shiftedBy(t),earth.getInertiallyOrientedFrame());
                        double a=craft.getNorm()-start.getNorm();
                        double b=craft.distance(luna)-site("moon",3000+span,100000,false).getNorm();
                        System.out.printf(Locale.ROOT,"%d,%.10f%n",hour[0]++,a/(a+b));
                    }
                    var x=step.getCurrentState();
                    var p=x.getPrimaryState();
                    var r=new Vector3D(p[0],p[1],p[2]);
                    var m=moon.getPosition(epoch.shiftedBy(x.getTime()),earth.getInertiallyOrientedFrame());
                    minEarth=Math.min(minEarth,r.getNorm());
                    minMoon=Math.min(minMoon,m.distance(r));
                });
            }
            var p=dp.integrate(new ExpandableODE(this),s,span).getPrimaryState();
            if (audit) {
                var mv = moon.getPVCoordinates(epoch.shiftedBy(span),earth.getInertiallyOrientedFrame()).getVelocity();
                arrivalMismatch = mv.add(site("moon",epoch.durationFrom(AbsoluteDate.J2000_EPOCH)+span,100000,true))
                        .distance(new Vector3D(p[3],p[4],p[5]));
            }
            return new Vector3D(p[0],p[1],p[2]).subtract(target);
        }
        void run(boolean shortArc) {
            var seed=new IodLambert(earth.getGM()).estimate(earth.getInertiallyOrientedFrame(),
                    shortArc,0,start,epoch,target,epoch.shiftedBy(span));
            if(seed==null) {System.err.println("no seed short="+shortArc); return;}
            var v=seed.getPVCoordinates().getVelocity();
            strength=1;
            double initial=residual(v,false).getNorm();
            int it=0;
            for(int j=1;j<=5;j++){
                strength=j/5d;
                for(int k=0;k<10;k++){
                    var miss=residual(v,false);
                    if(miss.getNorm()<1)break;
                    it++;
                    var jac=new Array2DRowRealMatrix(3,3);
                    for(int i=0;i<3;i++){
                        var dv=new double[3]; dv[i]=.0001;
                        var shift=new Vector3D(dv);
                        var diff=residual(v.add(shift),false).subtract(residual(v.subtract(shift),false));
                        jac.setColumn(i,diff.scalarMultiply(.5/dv[i]).toArray());
                    }
                    var dx=new QRDecomposition(jac).getSolver().solve(new ArrayRealVector(miss.toArray()));
                    v=v.subtract(new Vector3D(dx.toArray()));
                }
            }
            double error=residual(v,true).getNorm();
            double earthAlt=minEarth-engine.definitions().body("immersiveastra:earth").radius();
            double moonAlt=minMoon-engine.definitions().body("immersiveastra:moon").radius();
            System.err.printf(Locale.ROOT,"short=%s initial_km=%.1f final_m=%.3f iterations=%d minEarth_km=%.2f minMoon_km=%.2f arrival_mismatch_kms=%.4f departure_mismatch_kms=%.4f%n",
                    shortArc,initial/1000,error,it,earthAlt/1000,moonAlt/1000,arrivalMismatch/1000,
                    v.distance(site("earth",epoch.durationFrom(AbsoluteDate.J2000_EPOCH),400000,true))/1000);
        }
    }
    public static void main(String[] args) throws Exception {
        var study=new TransferStudy();
        if(Boolean.getBoolean("profile")){
            study.new Lunar(3000).run(true);
            return;
        }
        study.survey();
        for (int minute = 0; minute < 90; minute += 10) {
            for (boolean shortArc : new boolean[]{true,false}) {
                System.err.print("minute="+minute+" ");
                try {
                    study.new Lunar(minute*60.0).run(shortArc);
                } catch (RuntimeException ex) {
                    System.err.println("failed "+shortArc+" "+ex);
                }
            }
        }
    }
}
