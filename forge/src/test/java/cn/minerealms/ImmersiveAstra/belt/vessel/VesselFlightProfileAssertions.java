package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.expedition.BeltKinematics;

import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselFlightProfile.*;

/** Standalone timetable checks. Compatible with both loaders and executable without Minecraft. */
public final class VesselFlightProfileAssertions {
    private static void require(boolean value,String detail){
        if(!value)throw new AssertionError(detail);
    }

    private static void curve(double start,double end,int ticks,double cap){
        require(altitude(start,end,-1,ticks)==start,"clamp before start");
        require(altitude(start,end,0,ticks)==start,"first point");
        require(altitude(start,end,ticks,ticks)==end,"last point");
        require(altitude(start,end,ticks+1,ticks)==end,"clamp after end");
        double previous=start;
        for(int t=1;t<=ticks;t++){
            double next=altitude(start,end,t,ticks);
            require((end>=start?next>=previous:next<=previous),"non-monotonic profile");
            require(Math.abs(next-previous)<=cap,"unsafe peak speed");
            previous=next;
        }
    }

    private static void schedule(int tier,double departure,double arrival,int destinationDelay){
        int lowOut=lowTicks(departure,TRANSITION),lowIn=lowTicks(TRANSITION,arrival);
        int highOut=highTicks(tier,lowOut),highIn=highTicks(tier,lowIn);
        require(lowOut+highOut+lowIn+highIn>=BeltKinematics.duration(tier),"shortened travel window");
        curve(departure,TRANSITION,lowOut,7.5);
        curve(TRANSITION,APEX,highOut,110);
        for(int pending=0;pending<destinationDelay;pending++)
            require(altitude(TRANSITION,APEX,highOut+pending,highOut)==APEX,"handoff wait drift");
        curve(APEX,TRANSITION,highIn,110);
        curve(TRANSITION,arrival,lowIn,7.5);
        curve(APEX,TRANSITION,highOut,110);
        curve(TRANSITION,departure,lowOut,7.5);
    }

    public static void main(String[] args){
        for(int tier=1;tier<=5;tier++){
            for(int wait:new int[]{0,40,LOADING_LIMIT}){
                schedule(tier,128,176,wait);
                schedule(tier,176,128,wait);
            }
            schedule(tier,32,176,1);
        }
        require(approachLimit(8)==.12&&approachLimit(2)<=.025,"near-field speed restrictions");
        require(approachLimit(8.01)<=.12&&approachLimit(2.01)<=.025,"step crossing a speed boundary");
        require(brakingLimit(.28,0,.025)==0,"still at the port");
        require(brakingLimit(.28,.01,.025)<.025,"terminal braking limit");
        require(holdDistance(Math.sqrt(4.5*4.5*2+6.5*6.5))==13,"initial hull queue");
        require(holdDistance(38.4)==42,"maximum hull queue");
        System.out.println("Vessel flight profile assertions passed");
    }
}
