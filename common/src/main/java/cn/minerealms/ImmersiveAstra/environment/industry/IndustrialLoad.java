package cn.minerealms.ImmersiveAstra.environment.industry;

/** One step per loaded game second. Fluxes come from successful work, never block counts. */
public final class IndustrialLoad {
    public enum Mode { EXPLORATION, INDUSTRIAL, SURVIVAL }
    double dust, heat, exhaust, damage, instability, threat, recovery, controls, cooling;
    int warningBand;
    static double clamp(double v) { return Double.isFinite(v) ? Math.min(100,Math.max(0,v)) : 0; }
    static int percent(double v) { return (int)Math.round(clamp(v)); }
    static double approach(double value, double target, double rate) {
        double next = clamp(value + (clamp(target)-value)*rate);
        // A single finished batch starts at 1.5 * .032 = .048. Preserve that first pulse.
        return next < .001 ? 0 : next;
    }

    static final int RANGE = 32;

    static double influence(double distanceSquared) {
        return Math.max(0, 1 - Math.sqrt(distanceSquared) / RANGE);
    }

    /** A source divides its output among nearby operating points. Local concentration also
     * depends on how many points share that space. The metered EU stays at the source. */
    static final class Flux {
        double running, drills, completions, mined, thermal, density;

        void receive(double weight, double totalWeight, int running, int drills, int completions, int mined, int thermal) {
            double share = weight / totalWeight;
            this.running += running * share;
            this.drills += drills * share;
            this.completions += completions * share;
            this.mined += mined * share;
            this.thermal += thermal * share;
            density += weight;
        }

        void step(IndustrialLoad load, boolean mars, boolean moon, int storm, double pollution, Mode mode) {
            load.step(running * density, drills * density, completions * density, mined * density,
                    thermal * density, mars, moon, storm, pollution, mode);
        }
    }

    void step(double running, double drills, double completions, double mined, double thermal, boolean mars, boolean moon,
              int storm, double pollution, Mode mode) {
        boolean controlled = controls > 0, cooled = cooling > 0;
        double scale = mode == Mode.SURVIVAL ? 1.35 : 1;
        double dustFlux = drills*(mars ? 16 : moon ? 19 : 7) + mined*48.0 + completions*1.5;
        dust = approach(dust,scale*(dustFlux*(controlled?.22:1) + (mars ? storm*10 : 0)),.032);
        heat = approach(heat,scale*(thermal*2.6+running*2.0+completions*3)*(cooled?.26:1),.029);
        instability = approach(instability,scale*(drills*11.0+mined*65.0)*(cooled?.66:1),.011);
        // External pollution is sampled once, never emitted a second time. Local fallback is a rate, not another deposit.
        exhaust = pollution >= 0 ? clamp(pollution*4) :
                approach(exhaust,scale*(running*4.0+completions*8)*(controlled?.2:1),.018);
        double exposure = Math.max(Math.max(heat,dust),Math.max(instability,exhaust));
        double over = Math.max(0,exposure-55);
        if (running+completions > 0 && mode!=Mode.EXPLORATION)
            damage=clamp(damage+over*.005*scale*(controlled||cooled?.4:1));
        else damage=clamp(damage-.055);
        double disturbance = running*3.0+drills*6.0+completions*5.0+exposure*.53;
        // Stopping the machines during the warning must work even if the dust takes longer to settle.
        threat = running + completions == 0 ? approach(threat, 0, .04)
                : approach(threat, scale * disturbance * (controlled ? .74 : 1), .012);
        recovery=approach(recovery,Math.max(0,100-exposure),.009);
        if (controls>0) controls=Math.max(0,controls-.20-dustFlux*.002);
        if (cooling>0) cooling=Math.max(0,cooling-.25-thermal*.006);
    }

    int stress() { return stress(dust, heat); }
    int stress(double localDust, double localHeat) {
        return percent(Math.max(Math.max(localDust,localHeat),Math.max(exhaust,Math.max(instability,damage))));
    }
    int relations() { return percent(100-.55*threat-.25*exhaust-.2*(100-recovery)); }
    int reason(int weather) {
        int top=stress();
        if (threat>=60 && threat>=top) return 5;
        if (top<35) return weather>=2?7:0;
        if (percent(damage)==top) return 4;
        if (percent(dust)==top) return 1;
        if (percent(heat)==top) return 2;
        if (percent(exhaust)==top) return 3;
        return 6;
    }
    /** Only the next batch is delayed. Existing reservations and outputs are never touched. */
    int extraDelay(Mode mode) { return extraDelay(mode, stress()); }
    int extraDelay(Mode mode, int stress) {
        if (mode==Mode.EXPLORATION) return 0;
        return (Math.max(0,stress-55)+Math.max(0,percent(damage)-30))*(mode==Mode.SURVIVAL?5:2);
    }
    double cleanliness(Mode mode) { return cleanliness(mode, dust); }
    static double cleanliness(Mode mode, double dust) {
        if (mode==Mode.EXPLORATION) return 1;
        return 1-Math.max(0,dust-12)*(mode==Mode.SURVIVAL?.005:.0035);
    }
    void clean() { controls=100; dust*=.42; }
    void cool() { cooling=100; heat*=.4; }
    /** Keep damaged loaded sites active until wear is below the displayed minimum.
     * The timeout still bounds sampling of persistent external pollution and weather. */
    boolean canRetire(int seconds) {
        return seconds>90 && (idle() || seconds>1800 && percent(damage)==0);
    }

    boolean idle() {
        return stress()==0 && threat<.5 && recovery>99.5 && controls==0 && cooling==0;
    }
}
