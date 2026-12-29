package cn.minerealms.ImmersiveAstra.belt.vessel;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselMath.*;

/** Standalone deterministic tests. No Minecraft classes are needed. */
public final class VesselMathAssertions {
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    private static void near(double value,double expected,double epsilon,String name){
        check(Math.abs(value-expected)<=epsilon,name+": "+value+" / "+expected);
    }

    private static void inertiaAndMomentum(){
        var single=inertia(List.of(new Part(0,0,0,3)));
        near(single.tensor().m00,.5,1e-12,"intrinsic cube inertia");
        var body=inertia(List.of(new Part(0,0,0,1),new Part(2,-2,1,2),new Part(0,3,0,1)));
        near(body.mass(),4,0,"mass");
        near(body.center().distance(1,-.25,.5),0,1e-12,"center");
        near(body.tensor().m01,7,1e-12,"product of inertia");
        var spin=new Vector3d(.01,.02,-.015);
        var q=new Quaterniond().rotateXYZ(-1,.4,.3);
        var initial=q.transform(body.tensor().transform(new Vector3d(spin)));
        double energy=spin.dot(body.tensor().transform(new Vector3d(spin)));
        for(int i=0;i<20000;i++){
            q=advance(body,q,spin,new Vector3d());
            near(q.lengthSquared(),1,1e-12,"unit quaternion");
        }
        near(q.transform(body.tensor().transform(new Vector3d(spin))).distance(initial),0,1e-9,"free angular momentum");
        double after=spin.dot(body.tensor().transform(new Vector3d(spin)));
        near(after/energy,1,.002,"spin energy drift");
        var torque=new Vector3d(body.center()).negate().cross(0,0,.05);
        var still=new Vector3d();
        var moved=advance(body,new Quaterniond(),still,torque);
        var impulse=moved.transform(body.tensor().transform(new Vector3d(still)));
        near(impulse.length(),torque.length(),1e-10,"eccentric thrust magnitude");
        check(impulse.angle(torque)<.005,"eccentric thrust direction");
    }

    private static double hit(Node moving,Box target,Vector3d from,Vector3d to,Quaterniond a,Quaterniond b){
        var sweep=new Sweep(a,b,from,to,new Vector3d(),moving.box.radius(new Vector3d()));
        sweep.visit(moving,target);
        return sweep.safe;
    }
    private static Node hull(Box... parts){return new Node(parts,0,parts.length);}
    private static void obstacles(){
        var unit=hull(new Box(0,0,0,.5,.5,.5));
        var wall=new Box(0,0,0,.0001,3,3);
        var origin=new Vector3d();
        var q=new Quaterniond();
        near(hit(unit,wall,new Vector3d(-2,0,0),new Vector3d(1.6,0,0),q,q),1.4999/3.6,1e-6,"thin wall");
        near(hit(unit,wall,new Vector3d(-.5001,0,0),new Vector3d(-.5001,1,0),q,q),1,0,"tangent");
        near(hit(unit,wall,new Vector3d(-.5001,0,0),new Vector3d(-.51,0,0),q,q),1,0,"retreat");
        var doorway=hull(new Box(-1,0,0,.5,2,.5),new Box(1,0,0,.5,2,.5));
        near(hit(doorway,new Box(0,0,0,.3,.9,.3),new Vector3d(0,0,-2),new Vector3d(0,0,2),q,q),1,0,"passage");
        near(hit(unit,new Box(0,-1,0,4,.5,4),origin,origin,q,new Quaterniond().rotateY(.1)),1,0,"yaw on pad");
        var panel=hull(new Box(7,0,0,.01,.01,.01));
        var obstacle=new Box(7,0,0,.001,.02,.001);
        var a=new Quaterniond().rotateY(-.05);
        var b=new Quaterniond().rotateY(.05);
        near(hit(panel,obstacle,origin,origin,a,a),1,0,"clear start");
        near(hit(panel,obstacle,origin,origin,b,b),1,0,"clear end");
        near(hit(panel,obstacle,origin,origin,a,b),.5-Math.atan(.011/7)/.1,.001,"rotation-only impact");
        var diagonal=new Quaterniond().rotateZ(Math.PI/4);
        var bar=hull(new Box(0,0,0,4,.1,.1));
        near(hit(bar,new Box(2,-2,0,.2,.2,.2),origin,origin,diagonal,diagonal),1,0,"hollow AABB corner");
        near(hit(bar,new Box(2,2,0,.2,.2,.2),origin,origin,diagonal,diagonal),0,0,"diagonal contact");
    }

    private static Vector3d random(Random rng,double scale){
        return new Vector3d(rng.nextDouble()-.5,rng.nextDouble()-.5,rng.nextDouble()-.5).mul(scale);
    }
    private static void arcs(){
        Random rng=new Random(67902433);
        for(int i=0;i<4000;i++){
            var offset=random(rng,14);
            var local=random(rng,14);
            var axis=random(rng,2).normalize();
            var q0=new Quaterniond().rotateXYZ(rng.nextDouble(),rng.nextDouble(),rng.nextDouble());
            var q1=new Quaterniond(q0).rotateAxis(.1,axis);
            var p0=random(rng,58_000_000);
            var p1=random(rng,3.6).add(p0);
            var part=hull(new Box(local.x,local.y,local.z,.001,.002,.001));
            var sweep=new Sweep(q0,q1,p0,p1,offset,part.box.radius(offset));
            double t=rng.nextDouble();
            var point=new Quaterniond(q0).slerp(q1,t).normalize().transform(new Vector3d(local).sub(offset));
            point.add(new Vector3d(p0).lerp(p1,t));
            sweep.visit(part,new Box(point.x,point.y,point.z,.00001,.00001,.00001));
            check(sweep.safe<t,"missed sub-tick contact "+i+" hit="+sweep.safe+" t="+t);
        }
    }

    private static void budget(){
        List<Box> cells=new ArrayList<>();
        for(int x=-7;x<=7;x++)for(int y=-7;y<=7;y++)for(int z=-7;z<=7;z++)
            if(((x+y+z)&1)==0&&cells.size()<1536)cells.add(new Box(x,y,z,.5,.5,.5));
        Node hull=hull(cells.toArray(Box[]::new));
        var q=new Quaterniond().rotateXYZ(.65,.1,-.3);
        var next=new Quaterniond(q).rotateX(.06);
        var from=new Vector3d();var to=new Vector3d(1,.3,.5);
        var corner=new Box(8,-7,-7,.25,.25,.25);
        long[] nanos=new long[2000];
        double sum=0;
        for(int i=-1000;i<nanos.length;i++){
            long start=System.nanoTime();
            sum+=hit(hull,corner,from,to,q,next);
            if(i>=0)nanos[i]=System.nanoTime()-start;
        }
        Arrays.sort(nanos);
        System.out.printf(Locale.ROOT,"VESSEL_MATH 1536-box sweep / one candidate p50=%.2fus p95=%.2fus checksum=%.3f%n",
                nanos[1000]/1000d,nanos[1900]/1000d,sum);
    }

    private static void weather(){
        var event=new HullWeather();
        event.begin(12,27,390,4);
        event.left=45;
        check(event.claimWave()&&!event.claimWave(),"duplicate wave in same second");
        var restored=new HullWeather();
        restored.load(event.save());
        check(!restored.claimWave(),"duplicate wave after restart");
        restored.left=40;
        check(restored.claimWave(),"next wave blocked");
        restored.begin(12,27,390,4);
        restored.left=45;
        check(restored.claimWave(),"new event wrongly suppressed");
        restored.impact(4,130);
        for(int i=0;i<59;i++)check(!restored.countDown(),"early distress");
        var legacy=java.util.Arrays.copyOf(restored.save(),20);
        legacy[19]=1;
        restored.load(legacy);
        check(restored.emergency==1&&restored.countDown()&&!restored.countDown(),"old ship countdown transition");
        check(restored.distress()&&restored.left==0&&restored.cost(false)==4,"distress did not preserve recovery");
        event.load(restored.save());
        check(event.distress()&&!event.claimWave(),"expired emergency resumed a wave");
        event.repair(false);
        check(!event.disabled()&&event.hull==20&&event.wait>=1200,"field rescue");
        for(int scenario=0;scenario<3;scenario++){
            var w=new HullWeather();
            w.load(new int[0]);
            w.begin(1100,55,42,3);
            int hits=0;
            while(w.left>0){
                if(w.wave()&&(++hits<=3||scenario!=2))w.impact(2,scenario==1?9:18);
                w.left--;
                var resumed=new HullWeather();
                resumed.load(w.save());
                w=resumed;
            }
            check(hits==9&&w.hull==new int[]{0,49,76}[scenario],"wave schedule and damage");
            check(w.plates[0]==30&&w.plates[2]==0&&w.x==1100&&w.direction==3,"persistent local plates");
            if(scenario==0){
                check(w.disabled()&&w.emergency==60&&w.cost(false)==2,"disabled ship");
                w.repair(false);
                check(!w.disabled()&&w.hull==20&&w.plates[2]==30,"emergency seal");
                for(int i=0;i<6;i++)w.repair(false);
                check(w.hull==80&&w.cost(false)==0&&w.cost(true)==2,"field limit");
                w.repair(true);
                check(w.hull==100,"dock repair");
            }
            check(!w.inside(70,70,0)&&w.inside(96,0,0),"3D escape");
        }
    }

    private static void windowDepth(){
        near(WindowDepth.vertexScale(0,0,0),1,0,"camera origin");
        near(WindowDepth.vertexScale(24,0,-32),1,0,"near field includes the boundary");
        // A ray grazes the first body at 260 blocks before reaching a small body at 442.
        // The previous per-body scales placed their surfaces in reverse order.
        check(260*WindowDepth.scale(300,120)>442*WindowDepth.scale(450,8),"overlap fixture");
        check(260*WindowDepth.vertexScale(0,0,-260)<442*WindowDepth.vertexScale(0,0,-442),"occlusion order");
        for(int i=0;i<8;i++){
            var view=new Quaterniond().rotateXYZ(i*.23,-i*.74,.41);
            var direction=view.transform(new Vector3d(.4,-.3,-1).normalize());
            double previous=0;
            for(int d=1;d<=13000;d+=d<2000?1:32){
                var vertex=new Vector3d(direction).mul(d);
                var scale=WindowDepth.vertexScale(vertex.x,vertex.y,vertex.z);
                vertex.mul(scale);
                double depth=vertex.length();
                check(depth>previous&&depth<96,"strict depth ordering and far clip");
                if(d<=40)near(depth,d,1e-10,"close traffic at unit scale");
                near(vertex.normalize().distance(direction),0,1e-12,"angular size independent of camera angle");
                previous=depth;
            }
        }
    }

    public static void main(String[] args){
        windowDepth();
        weather();
        inertiaAndMomentum();
        obstacles();
        arcs();
        budget();
        System.out.println("VESSEL_MATH PASS inertia, 20000 free ticks, translation, rotation, passages, 4000 sub-tick contacts");
    }
}
