package cn.minerealms.ImmersiveAstra.belt.vessel;
import java.util.Random;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
/** Runs against either loader's development classpath, without a server or client. */
public final class VesselPassageAssertions {
    private static void check(boolean yes){if(!yes)throw new AssertionError("airlock crossing");}
    public static void main(String[] args){
        var rng=new Random(859101L);
        var fore=new Vec3(.37,-.9,-5.63);
        var aft=new Vec3(.37,-.9,-6.05);
        check(DockPassage.crossed(fore,aft,true)&&DockPassage.crossed(aft,fore,false));
        check(!DockPassage.crossed(fore,fore,true)&&!DockPassage.crossed(aft,aft,false));
        check(!DockPassage.crossed(fore,aft.add(0,0,-4),true));
        check(!DockPassage.crossed(fore.add(1,0,0),aft.add(1,0,0),true));
        for(int i=0;i<10000;i++){
            var frame=new VesselFrame(new Quaternionf().rotateXYZ(rng.nextFloat()*6.28f,rng.nextFloat()*6.28f,rng.nextFloat()*6.28f));
            double h=.9;
            var origin=new Vec3(2888.125,224.5,-591.001);
            var p=origin.add(frame.world(aft.add(0,h,0))).subtract(0,h,0);
            var local=frame.local(p.add(0,h,0).subtract(origin)).subtract(0,h,0);
            check(local.distanceToSqr(aft)<1e-18);
            check(DockPassage.crossed(fore,local,true)&&DockPassage.crossed(local,fore,false));
            var outward=DockPassage.aperture(fore,local);
            var inward=DockPassage.aperture(local,fore);
            check(Math.abs(outward.z-DockPassage.PLANE)<1e-12&&outward.distanceToSqr(inward)<1e-20);
            var spin=new Vec3(.003,.01,-.002);
            check(spin.cross(outward).distanceToSqr(spin.cross(inward))<1e-20);
            var look=new Vec3(rng.nextGaussian(),rng.nextGaussian(),rng.nextGaussian()).normalize();
            check(frame.local(frame.world(look)).distanceToSqr(look)<1e-20);
        }
        System.out.println("PASS 10000 tilted frame position, view, in/out and rejection tests");
    }
}
