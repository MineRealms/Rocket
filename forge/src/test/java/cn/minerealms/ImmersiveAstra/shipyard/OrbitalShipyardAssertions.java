package cn.minerealms.ImmersiveAstra.shipyard;

import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import cn.minerealms.ImmersiveAstra.freight.FerryFlight;

/** Checks the block pattern and the scale of the departure path without starting Minecraft. */
public final class OrbitalShipyardAssertions {
    public static void main(String[] args) {
        checkFerry();
        check(OrbitalShipyardTier.ASSEMBLY_RACK, 15, 9, 21);
        check(OrbitalShipyardTier.LAUNCH_PORT, 25, 15, 35);
        check(OrbitalShipyardTier.DRY_DOCK, 41, 25, 65);
    }

    private static void checkFerry() {
        require(FerryFlight.DURATION == 1200 && FerryFlight.CROSS == 600, "timing of the two local legs");
        require(FerryFlight.elevation(0) == 0 && FerryFlight.elevation(FerryFlight.DURATION) == 0, "berth alignment");
        require(FerryFlight.elevation(FerryFlight.CROSS) == 6000, "transfer altitude");
        require(FerryFlight.elevation(-1) == 0 && FerryFlight.elevation(FerryFlight.DURATION + 1) == 0, "flight bounds");
        require(FerryFlight.duration("earth","gcyr:earth")==1200, "shared orbit");
        require(FerryFlight.duration("gcyr:moon","earth")==2400, "earth moon time");
        require(FerryFlight.duration("earth","mars")==6000, "deep transfer time");
        require(TransitPlan.duration("earth","moon",5)==320, "warp retains two port legs");
        require(TransitPlan.duration("earth","moon",4)==2400, "lunar schedule");
        require(TransitPlan.duration("earth","proxima_centauri_b",0)==18000, "interstellar limit");
        require(TransitPlan.window(10L*TransitPlan.DAY,"earth","mars")==0, "DE430 best sample");
        require(TransitPlan.window(22L*TransitPlan.DAY,"mars","earth")==1, "DE430 worst sample");
        require(Math.abs(TransitPlan.lunarPhase(.5,true)-.6199987033)<1e-8,"72-hour lunar profile");
        double prior=0;
        for(int i=0;i<=2400;i++){
            double t=i/2400d;
            double out=TransitPlan.lunarPhase(t,true);
            require(out>=prior && out<=1, "monotone lunar clearance");
            require(Math.abs(out+TransitPlan.lunarPhase(1-t,false)-1)<1e-10, "reciprocal clearance");
            prior=out;
        }
        for(int tier=0;tier<=5;tier++){
            for(long t=-1;t<=TransitPlan.CYCLE;t+=331){
                int quote=TransitPlan.charge(tier,"earth","mars",t,true);
                require(quote==TransitPlan.charge(tier,"earth","mars",t+TransitPlan.CYCLE,true), "cycle seam");
                require(quote<=1000 && (tier==0?quote==0:quote>0),"always affordable per batch");
                require(TransitPlan.duration("earth","barnarda_c",tier)<=18000,"15 minute limit");
            }
        }
        for (int duration:new int[]{320,1200,2400,6000,18000}) {
            var a=new net.minecraft.world.phys.Vec3(-13,132,0);
            var b=new net.minecraft.world.phys.Vec3(13,154,0);
            int half=duration/2;
            var left=FerryFlight.position(a,half,duration,false);
            var right=FerryFlight.position(b,half,duration,true);
            var before=left.subtract(FerryFlight.position(a,half-1,duration,false));
            var after=FerryFlight.position(b,half+1,duration,true).subtract(right);
            require(before.distanceToSqr(after)<1e-10 && left.y==6000 && right.y==6000, "seam velocity");
            require(FerryFlight.position(a,0,duration,false).equals(a) &&
                    FerryFlight.position(b,duration,duration,true).equals(b), "asymmetric berth heights");
            require(FerryFlight.progress(half,duration)==.5, "midpoint");
            for (int i=0;i<=half;i++) {
                double t=FerryFlight.progress(i,duration);
                require(Math.abs(t + FerryFlight.progress(duration-i,duration)-1)<1e-10, "reverse ephemeris");
                var local=FerryFlight.position(a,i,duration,false);
                require(local.y>=a.y && local.y<=6000 && (local.y>320 || local.z==a.z), "departure lane");
            }
        }
        double previous = 0;
        for (int tick = 1; tick <= FerryFlight.CROSS; tick++) {
            double height = FerryFlight.elevation(tick);
            double inbound = FerryFlight.elevation(FerryFlight.DURATION - tick);
            require(height == inbound, "matching local frames");
            require(height >= previous && height - previous < 38, "bounded ascent and descent");
            previous = height;
        }
    }

    private static void check(OrbitalShipyardTier yard, int width, int height, int length) {
        require(yard.width() == width && yard.height() == height && yard.length() == length, "yard dimensions");
        int controllerCount = 0;
        int[] imports = new int[3];
        int trusses = 0;
        for (int z = 0; z < length; z++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    char symbol = yard.symbol(x, y, z);
                    switch (symbol) {
                        case 'S' -> controllerCount++;
                        case 'I' -> imports[0]++;
                        case 'E' -> imports[1]++;
                        case 'F' -> imports[2]++;
                        case 'T' -> trusses++;
                        case 'A', ' ', 'C' -> { }
                        default -> throw new AssertionError("unexpected symbol: " + symbol);
                    }
                    if (Math.abs(x - width / 2) <= yard.clearanceHalfWidth() && y > 0 && y < height - 1)
                        require(symbol == 'A', "clear flight corridor");
                }
            }
        }
        require(yard.symbol(width / 2, 0, 0) == 'S' && controllerCount == 1, "controller alignment");
        require(imports[0] == 1 && imports[1] == 1 && imports[2] == 2, "independent propellant and oxygen hatches");
        require(trusses > length * 4 && trusses < width * height * length / 4, "open frame");
        require(yard.flightDistance(0) == 0 && yard.flightClimb(0) == 0 && yard.flightPitch(0) == 0, "departure origin");
        require(yard.flightDistance(1) > length && yard.flightClimb(1) > 0 && yard.flightPitch(1) < 0, "departure exit");
        double prev = 0;
        for (int tick = 0; tick <= OrbitalShipyardTier.DEPARTURE_TICKS; tick++) {
            double progress = (double) tick / OrbitalShipyardTier.DEPARTURE_TICKS;
            require(yard.flightDistance(progress) >= prev, "departure moves forward");
            prev = yard.flightDistance(progress);
        }
        for (var hull : yard.hulls()) {
            double scale = yard.modelScale();
            require(hull.halfWidth * scale < yard.clearanceHalfWidth() + .5, "hull width");
            require(height * .5 - hull.halfHeight * scale > 1, "keel over bottom truss");
            require(height * .5 + hull.halfHeight * scale < height - 1, "hull below top truss");
            require(21 * scale > (length - 1) * .5 + hull.aft * scale, "pitch after stern clears rear truss");
        }
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
