package cn.minerealms.ImmersiveAstra.belt.vessel;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** All geometry uses double precision, even when the network pose is a float quaternion. */
final class VesselMath {
    private VesselMath() {}
    record Part(double x,double y,double z,double mass) {}
    record Inertia(double mass,Vector3d center,Matrix3d tensor,Matrix3d inverse) {}
    static Inertia inertia(List<Part> parts) {
        double mass=0;
        var c=new Vector3d();
        for(var p:parts){
            c.add(p.mass*p.x,p.mass*p.y,p.mass*p.z);
            mass+=p.mass;
        }
        if(mass==0)return new Inertia(0,c,new Matrix3d(),new Matrix3d());
        c.div(mass);
        // A unit cube has intrinsic inertia m/6 on every principal axis.
        double xx=mass/6,yy=xx,zz=xx,xy=0,xz=0,yz=0;
        for(var p:parts){
            double x=p.x-c.x,y=p.y-c.y,z=p.z-c.z;
            xx+=p.mass*(y*y+z*z); yy+=p.mass*(x*x+z*z); zz+=p.mass*(x*x+y*y);
            xy-=p.mass*x*y; xz-=p.mass*x*z; yz-=p.mass*y*z;
        }
        var tensor=new Matrix3d(xx,xy,xz,xy,yy,yz,xz,yz,zz);
        return new Inertia(mass,c,tensor,new Matrix3d(tensor).invert());
    }
    // Integrate body angular momentum in world space. A midpoint orientation captures
    // precession of a non-principal axis without applying a fictitious damping torque.
    static Quaterniond advance(Inertia body,Quaterniond q,Vector3d spin,Vector3d moment) {
        if(spin.lengthSquared()==0 && moment.lengthSquared()==0)return q;
        var world=q.transform(body.tensor.transform(new Vector3d(spin)));
        var mid=new Vector3d(spin);
        var torque=new Vector3d();
        for(int i=0;i<4;i++){
            var half=rotate(q,mid,.5);
            half.transform(torque.set(moment));
            half.transformInverse(mid.set(world).fma(.5,torque));
            body.inverse.transform(mid);
        }
        var next=rotate(q,mid,1);
        body.inverse.transform(next.transformInverse(world.add(torque)),spin);
        return next;
    }
    private static Quaterniond rotate(Quaterniond start,Vector3d w,double tick) {
        double length=w.length();
        if(length<1e-12)return new Quaterniond(start);
        return new Quaterniond(start).rotateAxis(length*tick,w.x/length,w.y/length,w.z/length).normalize();
    }

    record Box(double x,double y,double z,double hx,double hy,double hz) {
        static Box of(double x0,double y0,double z0,double x1,double y1,double z1){
            return new Box((x0+x1)*.5,(y0+y1)*.5,(z0+z1)*.5,(x1-x0)*.5,(y1-y0)*.5,(z1-z0)*.5);
        }
        Box union(Box b){
            return of(Math.min(x-hx,b.x-b.hx),Math.min(y-hy,b.y-b.hy),Math.min(z-hz,b.z-b.hz),
                      Math.max(x+hx,b.x+b.hx),Math.max(y+hy,b.y+b.hy),Math.max(z+hz,b.z+b.hz));
        }
        double radius(Vector3d c) {
            return Vector3d.length(Math.abs(x-c.x)+hx,Math.abs(y-c.y)+hy,Math.abs(z-c.z)+hz);
        }
        double extent(Vector3d axis) {
            return hx*Math.abs(axis.x)+hy*Math.abs(axis.y)+hz*Math.abs(axis.z);
        }
        double projection(Vector3d axis){return x*axis.x+y*axis.y+z*axis.z;}
        Box transformed(Quaterniond q,Vector3d origin) {
            var p=q.transform(new Vector3d(x,y,z)).add(origin);
            return new Box(p.x,p.y,p.z,extent(q.transformInverse(new Vector3d(1,0,0))),
                    extent(q.transformInverse(new Vector3d(0,1,0))),extent(q.transformInverse(new Vector3d(0,0,1))));
        }
    }
    /** A local immutable hierarchy rebuilt only after a hull edit. */
    static final class Node {
        final Box box;
        final Node left,right;
        Node(Box[] boxes,int start,int end) {
            Box bounds=boxes[start];
            for(int i=start+1;i<end;i++)bounds=bounds.union(boxes[i]);
            box=bounds;
            if(end-start==1){left=right=null;return;}
            Comparator<Box> split=box.hx>=box.hy && box.hx>=box.hz ? Comparator.comparingDouble(Box::x)
                    : box.hy>=box.hz ? Comparator.comparingDouble(Box::y) : Comparator.comparingDouble(Box::z);
            Arrays.sort(boxes,start,end,split);
            int mid=(start+end)>>>1;
            left=new Node(boxes,start,mid);
            right=new Node(boxes,mid,end);
        }
    }

    private record Axis(Vector3d normal,Vector3d start,Vector3d end,double offset0,double offset1,double pad) {}
    /**
     * Continuous SAT in the stationary obstacle's axes. The two face triplets and
     * nine edge products are exact for translation at any orientation. During rotation
     * every projected corner deviates from its chord by at most radius*angle²/8.
     * Clip each candidate on those axes first, bisect only unresolved leaf contacts.
     */
    static final class Sweep {
        private static final double EPS=1e-7;
        private final Axis[] axes=new Axis[15];
        private final Quaterniond q0,q1;
        private final Vector3d p0,p1,center,rotationAxis;
        private final double radius,padding,begin,duration;
        private final Sweep root;
        private Sweep left,right;
        private int count;
        double safe=1;
        Sweep(Quaterniond q0,Quaterniond q1,Vector3d com0,Vector3d com1,Vector3d center,double radius) {
            this(q0,q1,com0,com1,center,radius,0,1,null);
        }
        private Sweep(Quaterniond q0,Quaterniond q1,Vector3d com0,Vector3d com1,Vector3d center,double radius,
                      double begin,double duration,Sweep root) {
            this.root=root==null?this:root;
            this.begin=begin;this.duration=duration;
            this.q0=q0;this.q1=q1;this.p0=com0;this.p1=com1;this.center=center;this.radius=radius;
            padding=deviation(q0,q1,radius);
            var turn=new Quaterniond(q1).mul(new Quaterniond(q0).conjugate());
            rotationAxis=new Vector3d(turn.x,turn.y,turn.z);
            if(rotationAxis.lengthSquared()>1e-24)rotationAxis.normalize();
            var x=new Vector3d(1,0,0);
            var y=new Vector3d(0,1,0);
            var z=new Vector3d(0,0,1);
            add(x);add(y);add(z);
            for(var v:new Vector3d[]{x,y,z}){
                var a=q0.transform(new Vector3d(v));
                add(a);
                add(a.cross(x,new Vector3d()));add(a.cross(y,new Vector3d()));add(a.cross(z,new Vector3d()));
            }
        }
        static double deviation(Quaterniond a,Quaterniond b,double radius) {
            double angle=2*Math.acos(Math.min(1,Math.abs(a.dot(b))));
            return radius*angle*angle/8;
        }
        private void add(Vector3d v) {
            if(v.lengthSquared()<1e-22)return;
            v.normalize();
            var start=q0.transformInverse(new Vector3d(v));
            var end=q1.transformInverse(new Vector3d(v));
            // Rotation has no displacement along its own axis, e.g. yaw on a flush landing pad.
            double cosine=rotationAxis.dot(v);
            double margin=padding*Math.sqrt(Math.max(0,1-cosine*cosine));
            axes[count++]=new Axis(v,start,end,v.dot(p0)-start.dot(center),v.dot(p1)-end.dot(center),margin);
        }
        void visit(Node active,Box obstacle){
            if(begin>=root.safe)return;
            var a=active.box;
            double lo=0,hi=1;
            boolean overlapAtStart=true;
            for(int i=0;i<count;i++){
                var k=axes[i];
                double d=obstacle.projection(k.normal),r=obstacle.extent(k.normal)-EPS;
                double x=a.projection(k.start)+k.offset0-d, y=a.projection(k.end)+k.offset1-d;
                double s=a.extent(k.start)+r,t=a.extent(k.end)+r;
                if(Math.abs(x)>=s)overlapAtStart=false;
                double a0=x-s-k.pad,a1=y-t-k.pad;
                if(a0>=0&&a1>=0)return;
                if(a0>=0)lo=Math.max(lo,a0/(a0-a1));
                else if(a1>=0)hi=Math.min(hi,a0/(a0-a1));
                double b0=-x-s-k.pad,b1=-y-t-k.pad;
                if(b0>=0&&b1>=0)return;
                if(b0>=0)lo=Math.max(lo,b0/(b0-b1));
                else if(b1>=0)hi=Math.min(hi,b0/(b0-b1));
                if(lo>=hi || begin+lo*duration>=root.safe)return;
            }
            if(active.left!=null){
                visit(active.left,obstacle);
                visit(active.right,obstacle);
            } else if(overlapAtStart || padding<EPS*.25 || duration<=1.0/4096) {
                root.safe=Math.min(root.safe,begin+lo*duration);
            } else {
                if(left==null){
                    var qm=new Quaterniond(q0).slerp(q1,.5).normalize();
                    var pm=new Vector3d(p0).lerp(p1,.5);
                    left=new Sweep(q0,qm,p0,pm,center,radius,begin,duration*.5,root);
                    right=new Sweep(qm,q1,pm,p1,center,radius,begin+duration*.5,duration*.5,root);
                }
                left.visit(active,obstacle);
                right.visit(active,obstacle);
            }
        }
    }
}
