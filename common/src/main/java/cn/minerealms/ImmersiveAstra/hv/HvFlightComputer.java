package cn.minerealms.ImmersiveAstra.hv;

import org.hipparchus.ode.ODEState;
import org.hipparchus.ode.OrdinaryDifferentialEquation;
import org.hipparchus.ode.ExpandableODE;
import org.hipparchus.ode.nonstiff.ClassicalRungeKuttaIntegrator;

/** Server-authoritative unmanned guidance. SI state is independent of the compressed scene. */
public final class HvFlightComputer {
    public enum Phase { PAD, COUNTDOWN, IGNITION, ASCENT1, SEPARATION, ASCENT2, COAST,
        ORBIT, DEORBIT, REENTRY, PARACHUTE, LANDED, FAILED }
    public static final double RADIUS=6_371_000, MU=3.986004418e14, G0=9.80665;
    public record Burn(double thrust, double radialFraction) {}
    public record Snapshot(HvVehicle vehicle, Phase phase, double elapsed, double phaseTime,
        double altitude, double radialSpeed, double tangentSpeed, double propellant1,
        double propellant2, double usedPropellant, double jettisonedPropellant, double peakAltitude, double maxDynamicPressure,
        double heatLoad, double energyUsed, int separations, boolean firstStageDropped,
        boolean fairingDropped, boolean payloadReleased, boolean orbitVerified,
        boolean flightVerified, String failure, double payloadMass, HvPropulsion propulsion, Burn burn, boolean refueled) {
        // Also accept legacy snapshots and external telemetry producers.
        public Snapshot(HvVehicle vehicle, Phase phase, double elapsed, double phaseTime,
        double altitude, double radialSpeed, double tangentSpeed, double propellant1,
        double propellant2, double usedPropellant, double jettisonedPropellant, double peakAltitude, double maxDynamicPressure,
        double heatLoad, double energyUsed, int separations, boolean firstStageDropped,
        boolean fairingDropped, boolean payloadReleased, boolean orbitVerified,
        boolean flightVerified, String failure, double payloadMass, HvPropulsion propulsion) {
            this(vehicle,phase,elapsed,phaseTime,altitude,radialSpeed,tangentSpeed,propellant1,propellant2,usedPropellant,jettisonedPropellant,peakAltitude,maxDynamicPressure,heatLoad,energyUsed,separations,firstStageDropped,fairingDropped,payloadReleased,orbitVerified,flightVerified,failure,payloadMass,propulsion,null,false);
        }
    }
    private final HvVehicle vehicle;
    private final HvPropulsion propulsion;
    private Phase phase=Phase.PAD;
    private double time, phaseTime, altitude, vr, vt, p1, p2, used, jettisoned, peak, qMax, heat, energy;
    private int separations;
    private boolean stage1Dropped, fairingDropped, payloadReleased, orbitVerified, flightVerified;
    private String failure="";
    private double thrust, radialFraction=1;
    private double payloadMass;
    private boolean refueled;

    boolean refuel() {
        if (phase != Phase.ORBIT || vehicle != HvVehicle.C20 || !orbitVerified || refueled
                || p2 + TankerDepot.MASS > vehicle.secondStagePropellant()) return false;
        p2 += TankerDepot.MASS;
        refueled = true;
        return true;
    }
    private final ClassicalRungeKuttaIntegrator integrator=new ClassicalRungeKuttaIntegrator(.025);

    public HvFlightComputer(HvVehicle vehicle) { this(vehicle,HvPropulsion.CHEMICAL); }
    public HvFlightComputer(HvVehicle vehicle,HvPropulsion propulsion) {
        if(!propulsion.supports(vehicle))throw new IllegalArgumentException("Propulsion is incompatible with the vehicle");
        this.vehicle=vehicle;this.propulsion=propulsion;
        p1=propulsion.firstStagePropellant(vehicle);p2=propulsion.propellantMass(vehicle)-p1;payloadMass=vehicle.payloadMass;
    }
    public HvVehicle vehicle() { return vehicle; }
    public HvPropulsion propulsion() { return propulsion; }
    public double propellantRemaining() { return p1+p2; }
    public Phase phase() { return phase; }
    public double altitude() { return altitude; }
    public double verticalSpeed() { return vr; }
    public double speed() { return Math.hypot(vr,vt); }
    public double thrust() { return thrust; }
    public double pitchDegrees() { return Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,radialFraction)))); }
    public double usedPropellant() { return used; }
    public double energyUsed() { return energy; }
    public double totalMass() { return mass(); }
    public int separations() { return separations; }
    public boolean payloadReleased() { return payloadReleased; }
    public boolean firstStageDropped() { return stage1Dropped; }
    public boolean fairingDropped() { return fairingDropped; }
    public boolean verifiedOrbit() { return orbitVerified; }
    public boolean verifiedFlight() { return flightVerified; }
    public boolean terminal() { return phase==Phase.LANDED||phase==Phase.FAILED; }
    public void loadPayload(double kilograms) {
        double maximum = vehicle == HvVehicle.L10 ? 1_000 : HvCargo.limit(vehicle);
        if((!vehicle.orbitalDelivery() && vehicle != HvVehicle.L10)||phase!=Phase.PAD||!Double.isFinite(kilograms)||kilograms<=0||kilograms>maximum)
            throw new IllegalArgumentException("Invalid launch payload");
        payloadMass=kilograms;
    }
    public void unloadPayload(double kilograms) {
        if((!vehicle.orbitalDelivery() && vehicle != HvVehicle.L10)||phase!=Phase.ORBIT||!Double.isFinite(kilograms)||kilograms<=0)
            throw new IllegalArgumentException("Invalid orbital payload");
        payloadMass=Math.min(payloadMass,kilograms);
    }

    public void setOrbitalCargo(double kilograms) {
        if (!vehicle.orbitalDelivery() || phase != Phase.ORBIT || !Double.isFinite(kilograms)
                || kilograms < HvCargo.busMass(vehicle) || kilograms > HvCargo.limit(vehicle))
            throw new IllegalArgumentException("Invalid orbital cargo mass");
        payloadMass = kilograms;
    }

    public boolean hasReturnReserve(double kilograms) {
        if (phase != Phase.ORBIT) return false;
        var projection = restore(snapshot());
        projection.setOrbitalCargo(kilograms);
        projection.returnFromOrbit();
        for (int i = 0; i < 1200 && projection.phase == Phase.DEORBIT; i++) projection.step(.25);
        return projection.phase == Phase.COAST;
    }
    public boolean begin() { if(phase!=Phase.PAD)return false;enter(Phase.COUNTDOWN);return true; }
    public boolean returnFromOrbit() { if(phase!=Phase.ORBIT)return false;enter(Phase.DEORBIT);return true; }
    public void hold() { if(phase==Phase.COUNTDOWN||phase==Phase.IGNITION){enter(Phase.PAD);thrust=0;} }
    public void fail(String reason) { failure=reason;enter(Phase.FAILED);thrust=0; }

    public void step(double dt) {
        if(!Double.isFinite(dt)||dt<=0||dt>.25)throw new IllegalArgumentException("Flight step outside (0,.25]");
        thrust=0;
        if(phase==Phase.PAD||terminal())return;
        time+=dt;phaseTime+=dt;
        energy+=dt*switch (vehicle) { case P01 -> 80; case L10 -> 280; case C20 -> 1120; case H40 -> 3800; };
        if(energy>vehicle.batteryEu){energy=vehicle.batteryEu;fail("battery_empty");return;}
        if(time>7200){fail("mission_timeout");return;}
        if(phase==Phase.COUNTDOWN){if(phaseTime>=5)enter(Phase.IGNITION);return;}
        if(phase==Phase.IGNITION){thrust=propulsion.firstStageThrust(vehicle)*.35;consume(dt,thrust,propulsion.firstStageIsp(vehicle),false);if(phaseTime>=2)enter(Phase.ASCENT1);return;}
        if(phase==Phase.ASCENT1){
            thrust=propulsion.firstStageThrust(vehicle);radialFraction=vehicle==HvVehicle.P01?1:Math.cos(Math.toRadians(Math.min(48,Math.max(0,(phaseTime-12)*.63))));
            integrate(dt,thrust,propulsion.firstStageIsp(vehicle),false,false);
            if(vehicle==HvVehicle.P01&&(ballisticApogee()>125_000||p1<=.001)){
                thrust=0;enter(Phase.COAST);
            } else if(vehicle!=HvVehicle.P01&&p1<=.001){stage1Dropped=true;separations++;thrust=0;enter(Phase.SEPARATION);}
        }else if(phase==Phase.SEPARATION){integrate(dt,0,350,true,false);if(phaseTime>=3)enter(Phase.ASCENT2);
        }else if(phase==Phase.ASCENT2){
            double radius=RADIUS+altitude;
            double desiredVr=Math.max(-80,Math.min(1100,(200_000-altitude)*.014));
            double acceleration=propulsion.secondStageThrust(vehicle)/mass();
            radialFraction=Math.max(-.35,Math.min(.99,(MU/(radius*radius)-vt*vt/radius+(desiredVr-vr)*.06)/acceleration));
            thrust=propulsion.secondStageThrust(vehicle);integrate(dt,thrust,propulsion.secondStageIsp(),true,false);
            if(!fairingDropped&&altitude>85_000){fairingDropped=true;separations+=2;}
            if(periapsis()>155_000&&apoapsis()<450_000&&speed()>7000){orbitVerified=true;thrust=0;enter(Phase.ORBIT);}
            else if(p2<250){fail("orbit_not_achieved");return;}
        }else if(phase==Phase.COAST){integrate(dt,0,220,false,false);
            if(vehicle==HvVehicle.P01&&!payloadReleased&&altitude>70_000){payloadReleased=true;separations++;jettisoned+=p1;p1=0;}
            if(vr<0&&altitude<95_000)enter(Phase.REENTRY);
        }else if(phase==Phase.ORBIT){integrate(dt,0,350,true,false);if(phaseTime>=30&&!vehicle.orbitalDelivery())enter(Phase.DEORBIT);
        }else if(phase==Phase.DEORBIT){
            radialFraction=0;
            thrust=switch (vehicle) { case C20 -> 220_000; case H40 -> 726_000; default -> 55_000; };
            integrate(dt,thrust,320,true,true);
            if(periapsis() < -350_000){payloadReleased=true;separations++;jettisoned+=p2;p2=0;thrust=0;enter(Phase.COAST);}
            else if(p2<=.001){fail("return_reserve_empty");return;}
        }else if(phase==Phase.REENTRY){
            integrate(dt,0,220,false,false);if(altitude<1000&&vr<0&&speed()<350)enter(Phase.PARACHUTE);
        }else if(phase==Phase.PARACHUTE){integrate(dt,0,220,false,false);}
        peak=Math.max(peak,altitude);
        double density=density(altitude);qMax=Math.max(qMax,.5*density*speed()*speed());
        heat+=Math.sqrt(density)*Math.pow(Math.min(12_000,speed()),3)*1e-8*dt;
        flightVerified|=peak>=100_000&&separations>0;
        if(!finite()){fail("invalid_navigation");return;}
        if(altitude<=0&&time>10){altitude=0;if(phase==Phase.PARACHUTE&&Math.abs(vr)<25){vr=0;vt=0;enter(Phase.LANDED);}else fail("impact");}
    }

    private void integrate(double dt, double requestedThrust, double isp, boolean second, boolean retrograde) {
        double available=second?p2:p1;
        double burn= Math.min(available,requestedThrust/(isp*G0)*dt);
        double actualThrust=burn/dt*isp*G0;
        if(requestedThrust==0)actualThrust=0;
        final double force=actualThrust, oldMass=mass(), cf=radialFraction;
        final double tangentialSign=retrograde?-1:1;
        final boolean chute=phase==Phase.PARACHUTE;
        OrdinaryDifferentialEquation ode=new OrdinaryDifferentialEquation(){
            @Override public int getDimension(){return 3;}
            @Override public double[] computeDerivatives(double t,double[] s){
                double r=RADIUS+Math.max(-1000,s[0]),v=Math.hypot(s[1],s[2]);
                double scale=switch (vehicle) { case C20 -> 4; case H40 -> 12; default -> 1; };
                double area=payloadReleased?(chute?(vehicle==HvVehicle.P01?24:70*scale):(vehicle==HvVehicle.P01?.8:2.8*scale)):(vehicle==HvVehicle.P01?4.8:17*scale);
                double cd=chute?1.65:payloadReleased?1.15:.3;
                double drag=.5*density(s[0])*v*cd*area/Math.max(1,oldMass-burn*.5);
                return new double[]{s[1],s[2]*s[2]/r-MU/(r*r)+force*cf/oldMass-drag*s[1],
                        tangentialSign*force*Math.sqrt(Math.max(0,1-cf*cf))/oldMass-s[1]*s[2]/r-drag*s[2]};
            }
        };
        double[] state=integrator.integrate(new ExpandableODE(ode),new ODEState(0,new double[]{altitude,vr,vt}),dt).getPrimaryState();
        altitude=state[0];vr=state[1];vt=state[2];
        if(second)p2=Math.max(0,p2-burn);else p1=Math.max(0,p1-burn);used+=burn;
        thrust=actualThrust;
    }
    private void consume(double dt,double force,double isp,boolean second){double burn=Math.min(second?p2:p1,force/(isp*G0)*dt);if(second)p2-=burn;else p1-=burn;used+=burn;}
    private double mass(){return payloadMass+(payloadReleased?0:(stage1Dropped?0:vehicle.dryStage1+p1)+vehicle.secondStageDryMass()+p2);}
    private static double density(double altitude){return altitude>140_000?0:1.225*Math.exp(-Math.max(0,altitude)/8500);}
    private double ballisticApogee(){double inv=1/(RADIUS+altitude)-vr*vr/(2*MU);return inv>0?1/inv-RADIUS:Double.POSITIVE_INFINITY;}
    private double[] apsides(){double r=RADIUS+altitude,v2=vr*vr+vt*vt,e=v2/2-MU/r;if(e>=0)return new double[]{-RADIUS,Double.POSITIVE_INFINITY};double a=-MU/(2*e),h=r*vt,ec=Math.sqrt(Math.max(0,1-h*h/(MU*a)));return new double[]{a*(1-ec)-RADIUS,a*(1+ec)-RADIUS};}
    public double periapsis(){return apsides()[0];}
    public double apoapsis(){return apsides()[1];}
    private boolean finite(){return Double.isFinite(altitude)&&Double.isFinite(vr)&&Double.isFinite(vt)&&Double.isFinite(energy)&&p1>=0&&p2>=0&&used>=0;}
    private void enter(Phase value){phase=value;phaseTime=0;}
    public Snapshot snapshot(){return new Snapshot(vehicle,phase,time,phaseTime,altitude,vr,vt,p1,p2,used,jettisoned,peak,qMax,heat,energy,separations,stage1Dropped,fairingDropped,payloadReleased,orbitVerified,flightVerified,failure,payloadMass,propulsion,new Burn(thrust,radialFraction),refueled);}
    public static HvFlightComputer restore(Snapshot s){
        HvFlightComputer f=new HvFlightComputer(s.vehicle(),s.propulsion()==null?HvPropulsion.CHEMICAL:s.propulsion());f.phase=s.phase();f.time=s.elapsed();f.phaseTime=s.phaseTime();f.altitude=s.altitude();f.vr=s.radialSpeed();f.vt=s.tangentSpeed();f.p1=s.propellant1();f.p2=s.propellant2();f.used=s.usedPropellant();f.jettisoned=s.jettisonedPropellant();f.peak=s.peakAltitude();f.qMax=s.maxDynamicPressure();f.heat=s.heatLoad();f.energy=s.energyUsed();f.separations=s.separations();f.stage1Dropped=s.firstStageDropped();f.fairingDropped=s.fairingDropped();f.payloadReleased=s.payloadReleased();f.orbitVerified=s.orbitVerified();f.flightVerified=s.flightVerified();f.failure=s.failure();
        // The initial tracker packet after a level change precedes the next integration step.
        if(s.burn()!=null) {
            Burn burn=s.burn();
            if(!Double.isFinite(burn.thrust()) || burn.thrust()<0
                    || !Double.isFinite(burn.radialFraction()) || Math.abs(burn.radialFraction())>1)
                throw new IllegalArgumentException("Invalid HV thrust vector");
            f.thrust=burn.thrust();
            f.radialFraction=burn.radialFraction();
        }
        // Older snapshots omit the component and deserialize it as zero.
        if(!Double.isFinite(s.payloadMass())||s.payloadMass()<0)throw new IllegalArgumentException("Invalid HV payload mass");
        if(s.payloadMass()>0)f.payloadMass=s.payloadMass();
        f.refueled = s.refueled();
        if (f.refueled && (f.vehicle != HvVehicle.C20 || !f.orbitVerified
                || f.p2 > f.vehicle.secondStagePropellant())) throw new IllegalArgumentException("Invalid orbital refill");
        if(!f.finite()||!Double.isFinite(f.jettisoned)||f.jettisoned<0||f.time<0||f.phaseTime<0||Math.abs(f.used+f.jettisoned+f.p1+f.p2-f.propulsion.propellantMass(f.vehicle)-(f.refueled ? TankerDepot.MASS : 0))>.001||f.separations<0||f.separations>5)throw new IllegalArgumentException("Invalid HV navigation save");
        return f;
    }
}
