package cn.minerealms.ImmersiveAstra.belt.vessel;

import java.util.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaternionf;

/**
 * Rigid basis, shared by all merged boxes at a given orientation. Continuous separating-axis
 * tests use world, ship and edge-cross axes. Never replace a tilted hull with its world AABB.
 */
final class VesselFrame {
    private static final double EPS=1e-7;
    private static final Vec3[] WORLD={new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1)};
    private final Vec3 x,y,z;
    private final Axis[] axes;

    VesselFrame(Quaternionf q) {
        var m=new Matrix3d().rotation(new Quaterniond(q).normalize());
        x=new Vec3(m.m00,m.m01,m.m02);
        y=new Vec3(m.m10,m.m11,m.m12);
        z=new Vec3(m.m20,m.m21,m.m22);
        var work=new ArrayList<Axis>(15);
        for (var d:WORLD) add(work,d);
        for (var d:List.of(x,y,z)) {
            add(work,d);
            for (var w:WORLD) add(work,w.cross(d));
        }
        axes=work.toArray(Axis[]::new);
    }

    private record Axis(Vec3 world,Vec3 local) {}
    private void add(List<Axis> work,Vec3 a) {
        if (a.lengthSqr()<1e-16) return;
        var n=a.scale(1/a.length());
        for (var v:work) if (Math.abs(v.world.dot(n))>1-1e-14) return;
        work.add(new Axis(n,local(n)));
    }

    Vec3 local(Vec3 d) {return new Vec3(x.dot(d),y.dot(d),z.dot(d));}
    private Vec3 world(Vec3 d) {return x.scale(d.x).add(y.scale(d.y)).add(z.scale(d.z));}
    private static double radius(Vec3 axis,AABB box) {
        return .5*(Math.abs(axis.x)*box.getXsize()+Math.abs(axis.y)*box.getYsize()+Math.abs(axis.z)*box.getZsize());
    }

    AABB worldBounds(AABB local,Vec3 pos) {
        var c=world(local.getCenter()).add(pos);
        double dx=radius(axes[0].local,local),dy=radius(axes[1].local,local),dz=radius(axes[2].local,local);
        return new AABB(c.x-dx,c.y-dy,c.z-dz,c.x+dx,c.y+dy,c.z+dz);
    }

    private AABB localBounds(AABB box,Vec3 origin) {
        var c=local(box.getCenter().subtract(origin));
        double dx=radius(x,box),dy=radius(y,box),dz=radius(z,box);
        return new AABB(c.x-dx,c.y-dy,c.z-dz,c.x+dx,c.y+dy,c.z+dz);
    }

    boolean intersects(VesselGeometry hull,Vec3 origin,AABB box) {
        var localBox=localBounds(box,origin);
        Vec3 center=box.getCenter().subtract(origin);
        for (var cluster:hull.clusters) {
            if (!cluster.bounds().intersects(localBox)) continue;
            pieces:for (var part:cluster.pieces()) {
                if (!part.intersects(localBox)) continue;
                var c=part.getCenter();
                for (var axis:axes) {
                    double r=radius(axis.world,box)+radius(axis.local,part);
                    if (Math.abs(axis.world.dot(center)-axis.local.dot(c))>=r-EPS) continue pieces;
                }
                return true;
            }
        }
        return false;
    }

    static final class Hit {
        double time=1;
        Vec3 normal;
    }

    void sweep(VesselGeometry hull,Vec3 origin,AABB box,Vec3 velocity,Hit hit) {
        var localSweep=localBounds(box,origin).expandTowards(local(velocity)).inflate(EPS);
        var center=box.getCenter().subtract(origin);
        for (var cluster:hull.clusters) {
            if (!cluster.bounds().intersects(localSweep)) continue;
            pieces:for (var part:cluster.pieces()) {
                if (!part.intersects(localSweep)) continue;
                var c=part.getCenter();
                double enter=Double.NEGATIVE_INFINITY,exit=hit.time,least=Double.POSITIVE_INFINITY;
                Vec3 contact=null,escape=null;
                for (var axis:axes) {
                    double gap=axis.world.dot(center)-axis.local.dot(c);
                    double r=radius(axis.world,box)+radius(axis.local,part);
                    double v=axis.world.dot(velocity);
                    double depth=r-Math.abs(gap);
                    if (depth<least) {
                        least=depth;
                        escape=gap<0?axis.world.scale(-1):axis.world;
                    }
                    if (Math.abs(v)<1e-12) {
                        if (depth<=EPS) continue pieces;
                        continue;
                    }
                    double t0=(-r-gap)/v,t1=(r-gap)/v;
                    double t=Math.min(t0,t1);
                    if (t>enter) {
                        enter=t;
                        contact=v>0?axis.world.scale(-1):axis.world;
                    }
                    exit=Math.min(exit,Math.max(t0,t1));
                    if (exit<=0||enter>=exit) continue pieces;
                }
                if (enter<0) {
                    // Existing overlap (e.g. corrections or world loading) must still allow escape.
                    if (escape==null||escape.dot(velocity)>=-EPS) continue;
                    contact=escape;
                    enter=0;
                }
                if (contact!=null&&enter<hit.time) {
                    hit.time=enter;
                    hit.normal=contact;
                    if (enter==0) return;
                }
            }
        }
    }

    /** Project only the remaining distance, preserving vanilla wall/floor constraints. */
    static Vec3 slide(Vec3 velocity,Vec3 normal) {
        var along=velocity.subtract(normal.scale(velocity.dot(normal)));
        return new Vec3(clamp(velocity.x,along.x),clamp(velocity.y,along.y),clamp(velocity.z,along.z));
    }
    private static double clamp(double limit,double value) {
        return limit<0?Math.max(limit,Math.min(0,value)):Math.min(limit,Math.max(0,value));
    }
}
