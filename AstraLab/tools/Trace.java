import cn.minerealms.ImmersiveAstra.hv.*;
import java.util.Locale;
public class Trace {
  public static void main(String[] args){
    Locale.setDefault(Locale.ROOT);
    System.out.println("window.FLIGHTS={");
    for(HvVehicle v: HvVehicle.values())for(HvPropulsion p:HvPropulsion.values()){
      if(!p.supports(v))continue;
      var f=new HvFlightComputer(v,p);
      System.out.printf("'%s':{v:'%s',fuel:%d,lox:%d,eu:%d,payload:%.0f,data:[",p.arcane()?p.name():v.name(),v.display,p.fuelMb(v),p.oxygenMb(v),v.batteryEu,v.payloadMass);
      f.begin();
      String last="";
      for(int tick=0;tick<60000;tick++){
        var s=f.snapshot();
        if(tick%40==0||!s.phase().name().equals(last)||f.terminal()){
          last=s.phase().name();
          System.out.printf("[%.2f,'%s',%.1f,%.1f,%.1f,%.1f,%.0f,%d],%n",s.elapsed(),last,s.altitude(),f.speed(),s.radialSpeed(),f.propellantRemaining(),s.energyUsed(),s.separations());
        }
        if(f.terminal())break;
        if(v.orbitalDelivery()&&s.phase()==HvFlightComputer.Phase.ORBIT&&s.phaseTime()>=60)f.returnFromOrbit();
        f.step(.05);
      }
      var end=f.snapshot();
      if(end.phase()!=HvFlightComputer.Phase.LANDED||!end.flightVerified())throw new IllegalStateException(end.toString());
      System.out.printf("],peak:%.1f,orbit:%b},%n",end.peakAltitude(),end.orbitVerified());
      System.err.printf("%s %s %.1f s %.2f km %s%n",v,p,end.elapsed(),end.peakAltitude()/1000,end.phase());
    }
    System.out.print("};");
  }
}
