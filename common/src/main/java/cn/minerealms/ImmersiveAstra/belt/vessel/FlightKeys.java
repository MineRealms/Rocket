package cn.minerealms.ImmersiveAstra.belt.vessel;

/** Bit assignments shared with the pilot console. Local +Z is forward, +X is left. */
record FlightKeys(int mask) {
    static final int FORWARD=1, AFT=2, LEFT=4, RIGHT=8, UP=16, DOWN=32,
        PITCH_UP=64, PITCH_DOWN=128, YAW_LEFT=256, YAW_RIGHT=512, ROLL_LEFT=1024, ROLL_RIGHT=2048,
        BRAKE=4096, FINE=8192;
    boolean valid(){return mask>=0 && mask<16384;}
    boolean held(int key){return (mask&key)!=0;}
    int axis(int positive,int negative){return (held(positive)?1:0)-(held(negative)?1:0);}
    int x(){return axis(LEFT,RIGHT);}
    int y(){return axis(UP,DOWN);}
    int z(){return axis(FORWARD,AFT);}
    int pitch(){return axis(PITCH_DOWN,PITCH_UP);}
    int yaw(){return axis(YAW_LEFT,YAW_RIGHT);}
    int roll(){return axis(ROLL_RIGHT,ROLL_LEFT);}
    boolean brake(){return !valid()||held(BRAKE)||(x()==0&&y()==0&&z()==0&&pitch()==0&&yaw()==0&&roll()==0);}
    double gain(){return held(FINE)?.22:1;}
}
