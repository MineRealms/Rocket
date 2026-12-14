package cn.minerealms.ImmersiveAstra.belt.vessel;

import static cn.minerealms.ImmersiveAstra.belt.vessel.FlightKeys.*;

public final class FlightKeysAudit {
    public static void main(String[] args){
        var a=new FlightKeys(FORWARD|LEFT|UP|PITCH_UP|YAW_LEFT|ROLL_LEFT);
        assert a.x()==1&&a.y()==1&&a.z()==1&&a.pitch()==-1&&a.yaw()==1&&a.roll()==-1;
        var b=new FlightKeys(AFT|RIGHT|DOWN|PITCH_DOWN|YAW_RIGHT|ROLL_RIGHT|FINE);
        assert b.x()==-1&&b.y()==-1&&b.z()==-1&&b.pitch()==1&&b.yaw()==-1&&b.roll()==1;
        assert a.gain()>b.gain()&&new FlightKeys(a.mask()|b.mask()).brake();
        assert !new FlightKeys(16384).valid()&&!new FlightKeys(-1).valid();
        for(int mask=0;mask<16384;mask++){
            var input=new FlightKeys(mask);
            assert input.valid()&&new FlightKeys(mask|BRAKE).brake();
            assert input.brake()==(input.held(BRAKE)||(input.x()==0&&input.y()==0&&input.z()==0&&input.pitch()==0&&input.yaw()==0&&input.roll()==0));
        }
        System.out.println("PASS flight key masks 16384");
    }
}
