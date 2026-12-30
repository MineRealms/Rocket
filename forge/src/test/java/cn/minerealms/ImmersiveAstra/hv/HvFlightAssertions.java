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
                if(vehicle.orbitalDelivery()&&f.phase()==HvFlightComputer.Phase.ORBIT&&f.snapshot().phaseTime()>=60){
                    check(f.verifiedOrbit(),"C20 reaches verified orbit before crew command");
                    check(f.returnFromOrbit(),"C20 accepts explicit deorbit command");
                    check(!f.returnFromOrbit(),"duplicate deorbit rejected");commandedReturn=true;
                }
                if(f.phase()!=previous){System.out.printf("HV %s t=%.1f %s h=%.0f v=%.0f pe=%.0f ap=%.0f fuel=%.0f%n",vehicle,f.snapshot().elapsed(),f.phase(),f.altitude(),f.speed(),f.periapsis(),f.apoapsis(),vehicle.propellantMass()-f.usedPropellant());previous=f.phase();}
                if(step%997==0){
                    var saved=f.snapshot();
                    double pitch=f.pitchDegrees(), thrust=f.thrust();
                    f=HvFlightComputer.restore(saved);
                    check(f.snapshot().equals(saved),"snapshot roundtrip");
                    check(f.pitchDegrees()==pitch && f.thrust()==thrust,"first rendered pose after transfer");
                }
                check(f.usedPropellant()<=vehicle.propellantMass()+1e-6,"finite propellant budget");
                check(f.energyUsed()<=vehicle.batteryEu,"finite battery budget");
            }
            check(f.phase()==HvFlightComputer.Phase.LANDED,"successful recovery: "+f.snapshot());
            check(f.verifiedFlight(),"crossed atmosphere and separated");
            check(f.snapshot().peakAltitude()<500_000,"bounded mission altitude");
            check(f.usedPropellant()>0,"consumes actual fuel");
            check(f.verifiedOrbit()==(vehicle!=HvVehicle.P01),"L10 and C20 certify orbit");
            if(vehicle.orbitalDelivery())check(commandedReturn,"C20 waited for explicit return");
        }
        var loaded=new HvFlightComputer(HvVehicle.C20);
        loaded.loadPayload(HvCargo.MAX_PAYLOAD);
        check(loaded.begin(),"loaded C20 launch");
        for(int i=0;i<18_000&&!loaded.terminal()&&loaded.phase()!=HvFlightComputer.Phase.ORBIT;i++)loaded.step(.05);
        check(loaded.verifiedOrbit(),"C20 can orbit at its cargo limit");
        var unloaded=HvFlightComputer.restore(loaded.snapshot());
        double before=unloaded.totalMass();
        unloaded.unloadPayload(HvCargo.BUS_MASS);
        check(Math.abs(before-unloaded.totalMass()-(HvCargo.MAX_PAYLOAD-HvCargo.BUS_MASS))<.001,"cargo unloading updates trajectory mass");
        var partial=new HvFlightComputer(HvVehicle.C20);
        partial.loadPayload(HvCargo.payload(1,0,0));
        check(partial.begin(),"one-item C20 shipment launch");
        for(int i=0;i<18_000&&!partial.terminal()&&partial.phase()!=HvFlightComputer.Phase.ORBIT;i++)partial.step(.05);
        check(partial.verifiedOrbit(),"C20 can orbit with a single delivered item");
        for(var ship:new HvFlightComputer[]{loaded,unloaded,partial}){
            check(ship.returnFromOrbit(),"C20 can abort with all cargo or return unloaded");
            for(int i=0;i<48_100&&!ship.terminal();i++)ship.step(.05);
            check(ship.phase()==HvFlightComputer.Phase.LANDED,"loaded or unloaded cargo return: "+ship.snapshot());
        }
        double crewMass = HvVehicle.C20.payloadMass + 2 * HvCargo.CREW_MASS + HvCargo.C20_LUGGAGE;
        var passengerFlight = new HvFlightComputer(HvVehicle.C20);
        passengerFlight.loadPayload(crewMass);
        check(passengerFlight.begin(), "C20 departs with both seats and maximum luggage occupied");
        for (int step = 0; step < 18_000 && !passengerFlight.terminal()
                && passengerFlight.phase() != HvFlightComputer.Phase.ORBIT; step++) passengerFlight.step(.05);
        check(passengerFlight.verifiedOrbit() && passengerFlight.hasReturnReserve(crewMass),
                "full passenger payload reaches orbit with enough return propellant");
        check(passengerFlight.returnFromOrbit(), "full passenger capsule initiates return");
        for (int step = 0; step < 48_100 && !passengerFlight.terminal(); step++) passengerFlight.step(.05);
        check(passengerFlight.phase() == HvFlightComputer.Phase.LANDED, "full passenger capsule lands");
        check(HvCargo.freightUnits(HvVehicle.C20, false) == 290, "C20 legacy freight capacity");
        check(HvCargo.freightUnits(HvVehicle.H40, false) == 1340, "H40 heavy item capacity");
        var fullHeavy = new HvFlightComputer(HvVehicle.H40);
        fullHeavy.loadPayload(HvCargo.limit(HvVehicle.H40));
        check(fullHeavy.begin(), "H40 launches at the cargo limit");
        for(int i=0;i<24_000&&!fullHeavy.terminal()&&fullHeavy.phase()!=HvFlightComputer.Phase.ORBIT;i++)fullHeavy.step(.05);
        check(fullHeavy.verifiedOrbit(), "H40 can orbit at the cargo limit: " + fullHeavy.snapshot());
        check(fullHeavy.hasReturnReserve(HvCargo.limit(HvVehicle.H40)), "H40 has full-cargo return reserve");
        check(fullHeavy.returnFromOrbit(), "H40 can return at the cargo limit");
        for(int i=0;i<48_100&&!fullHeavy.terminal();i++)fullHeavy.step(.05);
        check(fullHeavy.phase()==HvFlightComputer.Phase.LANDED, "H40 returns at the cargo limit: " + fullHeavy.snapshot());
        for(HvPropulsion profile:HvPropulsion.values()){
            if(!profile.arcane())continue;
            check(!profile.supports(HvVehicle.P01)&&!profile.supports(HvVehicle.C20),"arcane modules only fit the L-10");
            check(profile.oxygenMb(HvVehicle.L10)==0&&profile.fuelMb(HvVehicle.L10)>0,"single-fluid budget");
            var ship=new HvFlightComputer(HvVehicle.L10,profile);
            check(ship.begin(),"arcane launch "+profile);
            for(int step=0;step<48_100&&!ship.terminal();step++){
                ship.step(.05);
                if(step%1000==0){
                    var saved=ship.snapshot();ship=HvFlightComputer.restore(saved);
                    check(saved.equals(ship.snapshot()),"arcane propulsion and fuel are preserved across restart");
                }
            }
            check(ship.verifiedOrbit()&&ship.phase()==HvFlightComputer.Phase.LANDED,"arcane orbital return "+profile);
            check(ship.snapshot().jettisonedPropellant()>=200,"return leaves the conservative reserve "+profile);
            check(Math.abs(ship.usedPropellant()+ship.snapshot().jettisonedPropellant()-profile.propellantMass(HvVehicle.L10))<.001,"arcane fuel conserved");
        }
        cn.minerealms.ImmersiveAstra.hv.L10RelayAssertions.verify();
        cn.minerealms.ImmersiveAstra.rocket.S50SupplyAssertions.verify();
        cn.minerealms.ImmersiveAstra.hv.StationServiceAssertions.verify();
        L10FlightAssertions.verify();
        TankerAssertions.verify();
        System.out.println("HV flight assertions passed: "+assertions);
        cn.minerealms.ImmersiveAstra.lunar.RendezvousAssertions.verify();
    }
}
