import cn.minerealms.ImmersiveAstra.launch.physics.SweptBox;
import cn.minerealms.ImmersiveAstra.launch.physics.SweptBox.*;
import java.util.List;

public class SweptBoxChecks {
    static V v(double x,double y,double z) { return new V(x,y,z); }
    static Box box(V center,V half) { return new Box(center,half,v(1,0,0),v(0,1,0),v(0,0,1),"deck"); }
    static void near(double a,double b) { if(Math.abs(a-b)>1e-5) throw new AssertionError(a+" != "+b); }
    public static void main(String[] args) {
        V half=v(.3,.9,.3);
        Box deck=box(v(0,-.25,0),v(5,.25,5));
        Motion landing=SweptBox.clip(v(0,10,0),half,v(0,-30,0),List.of(deck));
        near(landing.delta().y(),-9.1);
        if(landing.support()==null) throw new AssertionError("lost ground contact");
        Motion walking=SweptBox.clip(v(0,.9,0),half,v(2,-.08,0),List.of(deck));
        near(walking.delta().x(),2); near(walking.delta().y(),0);
        Motion jump=SweptBox.clip(v(0,.9,0),half,v(0,.42,0),List.of(deck));
        near(jump.delta().y(),.42);
        // A rotated thin wall must not occupy its large enclosing AABB's empty corners.
        double s=Math.sqrt(.5);
        Box diagonal=new Box(v(0,0,0),v(5,3,.1),v(s,0,s),v(0,1,0),v(-s,0,s),"wall");
        Motion empty=SweptBox.clip(v(-3,0,3),half,v(.1,0,0),List.of(diagonal));
        near(empty.delta().x(),.1);
        Motion wall=SweptBox.clip(v(0,0,-4),half,v(0,0,10),List.of(diagonal));
        if(wall.delta().z()>8) throw new AssertionError("tunnelled through rotated wall");
        Box left=box(v(-2,0,0),v(.2,10,2)),right=box(v(2,0,0),v(.2,10,2));
        Motion shaft=SweptBox.clip(v(0,0,0),half,v(0,7,0),List.of(left,right));
        near(shaft.delta().y(),7);
        Motion invalid=SweptBox.clip(v(0,0,0),half,v(Double.NaN,0,0),List.of(deck));
        near(invalid.delta().lengthSquared(),0);
        V push=SweptBox.penetration(v(0,.7,0),half,deck);
        if(push==null||push.y()<.199)throw new AssertionError("moving floor did not push upward");
        if(SweptBox.penetration(v(0,.9,0),half,deck)!=null)throw new AssertionError("touching floor is not penetration");
        V wallPush=SweptBox.penetration(v(0,0,0),half,diagonal);
        if(wallPush==null||SweptBox.penetration(wallPush,half,diagonal)!=null)throw new AssertionError("rotated depenetration failed");
        System.out.println("Swept mesh collision checks passed");
    }
}
