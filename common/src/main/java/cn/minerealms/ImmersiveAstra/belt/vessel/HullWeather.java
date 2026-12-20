package cn.minerealms.ImmersiveAstra.belt.vessel;

import java.util.Arrays;

/** Crew-time clock. One step per attended second, including after a server restart. */
final class HullWeather {
    static final int WARNING=45, DURATION=90, RADIUS=96;
    final int[] plates={30,30,30,30,30,30};
    int hull=100, grace=600, wait, left, direction, emergency, aid;
    boolean trained, shield, drone;
    int x,y,z;
    long lastSeen=Long.MIN_VALUE, noticeUntil=Long.MIN_VALUE;
    int resume;
    private int waves;
    boolean distress(){return disabled()&&emergency==0;}
    boolean claimWave(){
        if(!wave()||disabled())return false;
        int bit=1<<(left/5-1);
        if((waves&bit)!=0)return false;
        waves|=bit;
        return true;
    }
    // Count only crewed seconds. A rescued hull never resumes a spent volley.
    boolean countDown(){
        if(!disabled()||emergency==0||--emergency>0)return false;
        left=aid=0;
        wait=Math.max(1200,wait);
        drone=false;
        return true;
    }

    boolean disabled(){return hull==0;}
    boolean wave(){return left>0&&left<=45&&left%5==0;}
    boolean inside(double dx,double dy,double dz){return dx*dx+dy*dy+dz*dz<=RADIUS*RADIUS;}

    void begin(int a,int b,int c,int dir){
        x=a;y=b;z=c;direction=dir;left=DURATION;aid=0;waves=0;
    }

    int impact(int face,int amount){
        if(disabled())return 0;
        int transferred=Math.max(0,amount-plates[face]);
        plates[face]=Math.max(0,plates[face]-amount);
        hull=Math.max(0,hull-transferred);
        if(disabled())emergency=60;
        return transferred;
    }

    int weakest(){
        int k=0;
        for(int i=1;i<6;i++)if(plates[i]<plates[k])k=i;
        return k;
    }

    int cost(boolean docked){
        if(disabled())return emergency>0?2:4;
        if(plates[weakest()]<30)return 1;
        return hull<(docked?100:80)?2:0;
    }

    void repair(boolean docked){
        int k=weakest();
        if(disabled()){
            hull=20;emergency=0;plates[k]=30;
        }else if(plates[k]<30)plates[k]=30;
        else if(hull<(docked?100:80))hull=Math.min(docked?100:80,hull+20);
    }

    int[] save(){
        int[] a=Arrays.copyOf(plates,21);
        a[6]=hull;a[7]=grace;a[8]=wait;a[9]=left;a[10]=direction;a[11]=emergency;
        a[12]=aid;a[13]=trained?1:0;a[14]=shield?1:0;a[15]=drone?1:0;
        a[16]=x;a[17]=y;a[18]=z;a[19]=2;a[20]=waves;
        return a;
    }

    void load(int[] a){
        if(a.length==0)return; // old ship
        boolean old=a.length==20&&a[19]==1;
        if(!old&&(a.length!=21||a[19]!=2||a[20]<0||a[20]>511))
            throw new IllegalArgumentException("Invalid hull weather record");
        waves=old?0:a[20];
        int[] limits={30,30,30,30,30,30,100,600,2100,DURATION,5,60,4,1,1,1};
        for(int i=0;i<limits.length;i++)if(a[i]<0||a[i]>limits[i])
            throw new IllegalArgumentException("Invalid hull weather field "+i);
        System.arraycopy(a,0,plates,0,6);
        hull=a[6];grace=a[7];wait=a[8];left=a[9];direction=a[10];emergency=a[11];
        aid=a[12];trained=a[13]!=0;shield=a[14]!=0;drone=a[15]!=0;
        x=a[16];y=a[17];z=a[18];
        if(distress()){left=aid=0;drone=false;wait=Math.max(1200,wait);}
    }
}
