package cn.minerealms.ImmersiveAstra.hv;

public final class HvFlightAssertions {
    private static int assertions;
    private static void check(boolean result,String message){assertions++;if(!result)throw new AssertionError(message);}
    public static void main(String[] args){
        for(HvVehicle vehicle:HvVehicle.values()){
            HvFlightComputer f=new HvFlightComputer(vehicle);check(f.begin(),"begin");check(!f.begin(),"duplicate begin");
            HvFlightComputer.Phase previous=f.phase();
            for(int step=0;step<48_100&&!f.terminal();step++){
                f.step(.05);
                if(f.phase()!=previous){System.out.printf("HV %s t=%.1f %s h=%.0f v=%.0f pe=%.0f ap=%.0f fuel=%.0f%n",vehicle,f.snapshot().elapsed(),f.phase(),f.altitude(),f.speed(),f.periapsis(),f.apoapsis(),vehicle.propellantMass()-f.usedPropellant());previous=f.phase();}
                if(step%997==0){var saved=f.snapshot();f=HvFlightComputer.restore(saved);check(f.snapshot().equals(saved),"snapshot roundtrip");}
                check(f.usedPropellant()<=vehicle.propellantMass()+1e-6,"finite propellant budget");
                check(f.energyUsed()<=vehicle.batteryEu,"finite battery budget");
            }
            check(f.phase()==HvFlightComputer.Phase.LANDED,"successful recovery: "+f.snapshot());
            check(f.verifiedFlight(),"crossed atmosphere and separated");
            check(f.snapshot().peakAltitude()<500_000,"bounded mission altitude");
            check(f.usedPropellant()>0,"consumes actual fuel");
            check(f.verifiedOrbit()==(vehicle==HvVehicle.L10),"only L10 certifies orbit");
        }
        System.out.println("HV flight assertions passed: "+assertions);
    }
}
