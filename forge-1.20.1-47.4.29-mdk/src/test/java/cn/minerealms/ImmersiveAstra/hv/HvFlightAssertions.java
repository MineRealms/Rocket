package cn.minerealms.ImmersiveAstra.hv;

public final class HvFlightAssertions {
    private static int assertions;
    private static void check(boolean result,String message){assertions++;if(!result)throw new AssertionError(message);}
    public static void main(String[] args){
        for(HvVehicle vehicle:HvVehicle.values()){
            HvFlightComputer f=new HvFlightComputer(vehicle);check(f.begin(),"begin");check(!f.begin(),"duplicate begin");
            HvFlightComputer.Phase previous=f.phase();
            boolean commandedReturn=false;
            for(int step=0;step<48_100&&!f.terminal();step++){
                f.step(.05);
                if(vehicle==HvVehicle.C20&&f.phase()==HvFlightComputer.Phase.ORBIT&&f.snapshot().phaseTime()>=60){
                    check(f.verifiedOrbit(),"C20 reaches verified orbit before crew command");
                    check(f.returnFromOrbit(),"C20 accepts explicit deorbit command");
                    check(!f.returnFromOrbit(),"duplicate deorbit rejected");commandedReturn=true;
                }
                if(f.phase()!=previous){System.out.printf("HV %s t=%.1f %s h=%.0f v=%.0f pe=%.0f ap=%.0f fuel=%.0f%n",vehicle,f.snapshot().elapsed(),f.phase(),f.altitude(),f.speed(),f.periapsis(),f.apoapsis(),vehicle.propellantMass()-f.usedPropellant());previous=f.phase();}
                if(step%997==0){var saved=f.snapshot();f=HvFlightComputer.restore(saved);check(f.snapshot().equals(saved),"snapshot roundtrip");}
                check(f.usedPropellant()<=vehicle.propellantMass()+1e-6,"finite propellant budget");
                check(f.energyUsed()<=vehicle.batteryEu,"finite battery budget");
            }
            check(f.phase()==HvFlightComputer.Phase.LANDED,"successful recovery: "+f.snapshot());
            check(f.verifiedFlight(),"crossed atmosphere and separated");
            check(f.snapshot().peakAltitude()<500_000,"bounded mission altitude");
            check(f.usedPropellant()>0,"consumes actual fuel");
            check(f.verifiedOrbit()==(vehicle!=HvVehicle.P01),"L10 and C20 certify orbit");
            if(vehicle==HvVehicle.C20)check(commandedReturn,"C20 waited for explicit return");
        }
        System.out.println("HV flight assertions passed: "+assertions);
    }
}
