package cn.minerealms.ImmersiveAstra.expedition;

import java.util.*;
import static cn.minerealms.ImmersiveAstra.expedition.BeltField.*;

public final class BeltSamplingAudit {
    private static void check(boolean flag,String message){if(!flag)throw new AssertionError(message);}
    private static double median(List<Double> values){
        Collections.sort(values);return values.get(values.size()/2);
    }
    private static long distance(Rock a,Rock b){
        long x=a.x()-b.x(),y=a.y()-b.y(),z=a.z()-b.z();return x*x+y*y+z*z;
    }
    private static void sample(Layout layout){
        var near=new ArrayList<Double>();var large=new ArrayList<Double>();
        int min=999,max=-1,sites=0;
        for(int seed=0;seed<12;seed++){
            var all=layout.nearby(seed,0,0,16384);
            for(var a:all){
                if(Math.abs(a.x())>12000||Math.abs(a.z())>12000||Math.abs(a.x())<2000&&Math.abs(a.z())<2000)continue;
                min=Math.min(min,a.y());max=Math.max(max,a.y());
                if(a.site()!=NONE)sites++;
                if(layout==NEW)check(a.y()-a.range()>0&&a.y()+a.range()<HEIGHT,"height clipped");
                long next=Long.MAX_VALUE,big=Long.MAX_VALUE;
                for(var b:all)if(a!=b){
                    long d=distance(a,b);next=Math.min(next,d);
                    if(b.r()>=LARGE)big=Math.min(big,d);
                }
                near.add(Math.sqrt(next));
                if(a.r()>=LARGE)large.add(Math.sqrt(big));
            }
        }
        System.out.printf(Locale.ROOT,"%s count=%d large=%d sites=%d Y=%d..%d nearest=%.1f largeNearest=%.1f min=%.1f largeMin=%.1f%n",
          layout==NEW?"new":"old",near.size(),large.size(),sites,min,max,median(near),median(large),near.get(0),large.get(0));
        if(layout==NEW){
            check(near.get(0)>=320&&large.get(0)>=1800,"3D separation");
            check(median(near)>400&&median(near)<950&&median(large)>2000,"spacing");
            check(min<65&&max>440&&sites>25,"missing height range or sites");
        }
    }
    private static int run(boolean indexed,boolean verify){
        int count=0;
        for(int bx=-2048;bx<2048;bx+=256)for(int bz=-2048;bz<2048;bz+=256)
            for(int x=bx;x<bx+256;x+=16)for(int z=bz;z<bz+256;z+=16){
                List<Rock> found=indexed?BeltTiles.chunk(NEW,77,x,z):NEW.nearby(77,x+8,z+8,8);
                if(verify){
                    var exact=new ArrayList<Rock>();
                    for(var r:NEW.nearby(77,x+8,z+8,8)){
                        int d=r.range()+44;
                        if(r.x()+d>=x&&r.z()+d>=z&&r.x()-d<x+16&&r.z()-d<z+16)exact.add(r);
                    }
                    check(exact.equals(found),"tile mismatch "+x+","+z);
                }
                if(!found.isEmpty())count++;
            }
        return count;
    }
    public static void main(String[] args){
        sample(LEGACY);sample(NEW);
        var frozen=new Layout(Set.of(Layout.region(-1,1)));
        for(int seed=0;seed<64;seed++)for(int x=-2;x<=0;x++)for(int z=2;z<=4;z++)
            check(Objects.equals(LEGACY.at(seed,x,z),frozen.at(seed,x,z)),"legacy seam");
        check(rock(123,0,0).site()==RELAY&&rock(123,1,0).site()==RAIDERS&&rock(123,-1,0).site()==MINE,"tutorial");
        run(true,true);run(false,false);
        for(boolean index:new boolean[]{false,true}){
            var ms=new ArrayList<Double>();int active=0;
            for(int t=0;t<5;t++){
                long start=System.nanoTime();active=run(index,false);ms.add((System.nanoTime()-start)/1e6);
            }
            System.out.printf(Locale.ROOT,"indexed=%s chunks=65536 candidates=%d median=%.2f ms%n",index,active,median(ms));
        }
    }
}
