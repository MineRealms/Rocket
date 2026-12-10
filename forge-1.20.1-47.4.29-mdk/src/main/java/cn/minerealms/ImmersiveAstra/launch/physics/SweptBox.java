package cn.minerealms.ImmersiveAstra.launch.physics;

import java.util.List;

/** Continuous SAT for a translating world-aligned player box and rigid mesh-fit boxes. */
public final class SweptBox {
    private static final double EPS = 1e-8;
    public record V(double x, double y, double z) {
        public V add(V b) { return new V(x+b.x,y+b.y,z+b.z); }
        public V sub(V b) { return new V(x-b.x,y-b.y,z-b.z); }
        public V mul(double s) { return new V(x*s,y*s,z*s); }
        public double dot(V b) { return x*b.x+y*b.y+z*b.z; }
        public V cross(V b) { return new V(y*b.z-z*b.y,z*b.x-x*b.z,x*b.y-y*b.x); }
        public double lengthSquared() { return dot(this); }
        public boolean finite() { return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z); }
    }
    public interface Obstacle {
        Hit sweep(V center, V half, V motion);
        V penetration(V center, V half);
    }

    public record Box(V center, V half, V x, V y, V z, Object owner) implements Obstacle {
        public Box {
            if (!center.finite()||!half.finite()||!x.finite()||!y.finite()||!z.finite()
                    ||half.x<=0||half.y<=0||half.z<=0) throw new IllegalArgumentException("Invalid rigid box");
        }
        public double radius(V axis) {
            return Math.abs(axis.dot(x))*half.x+Math.abs(axis.dot(y))*half.y+Math.abs(axis.dot(z))*half.z;
        }
        @Override public Hit sweep(V player, V extent, V motion) { return SweptBox.sweep(player, extent, motion, this); }
        @Override public V penetration(V player, V extent) { return SweptBox.penetration(player, extent, this); }
    }
    public record Hit(double time, V normal, Object owner) {}
    public record Motion(V delta, Hit support) {}
    private static final V X=new V(1,0,0), Y=new V(0,1,0), Z=new V(0,0,1);
    private SweptBox() {}

    public static Hit sweep(V center,V half,V motion,Box obstacle) {
        if (!center.finite()||!half.finite()||!motion.finite()) return null;
        V relative=center.sub(obstacle.center);
        V[] axes={X,Y,Z,obstacle.x,obstacle.y,obstacle.z,
                X.cross(obstacle.x),X.cross(obstacle.y),X.cross(obstacle.z),
                Y.cross(obstacle.x),Y.cross(obstacle.y),Y.cross(obstacle.z),
                Z.cross(obstacle.x),Z.cross(obstacle.y),Z.cross(obstacle.z)};
        double enter=-Double.MAX_VALUE, exit=Double.MAX_VALUE;
        V normal=null;
        for (V candidate:axes) {
            double size=candidate.lengthSquared();
            if (size<1e-12) continue;
            V axis=candidate.mul(1/Math.sqrt(size));
            double radius=Math.abs(axis.x)*half.x+Math.abs(axis.y)*half.y+Math.abs(axis.z)*half.z+obstacle.radius(axis);
            double distance=relative.dot(axis), speed=motion.dot(axis);
            if (Math.abs(speed)<EPS) {
                // Tangential contact is not a blocking volume.
                if (Math.abs(distance)>=radius-EPS) return null;
                continue;
            }
            double first=(-radius-distance)/speed, last=(radius-distance)/speed;
            if (first>last) { double swap=first; first=last; last=swap; }
            if (first>enter) {
                enter=first;
                normal=axis.mul(speed>0?-1:1);
            }
            exit=Math.min(exit,last);
            if (enter>exit+EPS) return null;
        }
        // Existing penetration must permit escape; never pin a teleported player in a hull.
        if (normal==null||enter < -1e-6||exit<0||enter>1||motion.dot(normal)>=-EPS) return null;
        return new Hit(Math.max(0,enter),normal,obstacle.owner);
    }

    public static V penetration(V center,V half,Box obstacle) {
        V relative=center.sub(obstacle.center);
        V[] axes={X,Y,Z,obstacle.x,obstacle.y,obstacle.z,
                X.cross(obstacle.x),X.cross(obstacle.y),X.cross(obstacle.z),
                Y.cross(obstacle.x),Y.cross(obstacle.y),Y.cross(obstacle.z),
                Z.cross(obstacle.x),Z.cross(obstacle.y),Z.cross(obstacle.z)};
        V push=null;double smallest=Double.POSITIVE_INFINITY;
        for(V candidate:axes) {
            double length=candidate.lengthSquared();if(length<1e-12)continue;
            V axis=candidate.mul(1/Math.sqrt(length));
            double radius=Math.abs(axis.x)*half.x+Math.abs(axis.y)*half.y+Math.abs(axis.z)*half.z+obstacle.radius(axis);
            double distance=relative.dot(axis),depth=radius-Math.abs(distance);
            if(depth<=1e-6)return null;
            if(depth<smallest){smallest=depth;push=axis.mul((distance<0?-1:1)*(depth+1e-5));}
        }
        return push;
    }

    public static Motion clip(V center,V half,V desired,List<? extends Obstacle> obstacles) {
        if (!desired.finite()) return new Motion(new V(0,0,0),null);
        V moved=new V(0,0,0),remaining=desired;
        Hit support=null;
        for (int iteration=0;iteration<4&&remaining.lengthSquared()>1e-16;iteration++) {
            Hit nearest=null;
            for (Obstacle obstacle:obstacles) {
                Hit hit=obstacle.sweep(center.add(moved),half,remaining);
                if (hit!=null&&(nearest==null||hit.time<nearest.time)) nearest=hit;
            }
            if (nearest==null) { moved=moved.add(remaining); break; }
            double fraction=Math.max(0,nearest.time-1e-7/Math.max(1,Math.sqrt(remaining.lengthSquared())));
            moved=moved.add(remaining.mul(fraction));
            remaining=remaining.mul(1-fraction);
            remaining=remaining.sub(nearest.normal.mul(Math.min(0,remaining.dot(nearest.normal))));
            if (nearest.normal.y>.55&&desired.y<=0) support=nearest;
        }
        return new Motion(moved,support);
    }
}
