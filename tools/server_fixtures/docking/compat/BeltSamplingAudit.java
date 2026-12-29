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
                if(verify)verifyTile(NEW,77,x,z);
                if(!found.isEmpty())count++;
            }
        return count;
    }
    private static void legacyBoundary(){
        int old=0,fresh=0;
        for(int regionX:new int[]{-3,0,2})for(int regionZ:new int[]{-2,0,3}){
            var mixed=new Layout(Set.of(Layout.region(regionX,regionZ)));
            int baseX=regionX*512,baseZ=regionZ*512;
            for(int seed=0;seed<16;seed++){
                for(int i=regionX*2-3;i<=regionX*2+4;i++)for(int j=regionZ*2-3;j<=regionZ*2+4;j++){
                    var actual=mixed.at(seed,i,j);
                    if(mixed.frozen(i,j)){
                        check(Objects.equals(LEGACY.at(seed,i,j),actual),"moved legacy rock "+i+","+j);
                        if(actual!=null)old++;
                    }else if(actual!=null)fresh++;
                }
                for(int edge:new int[]{0,512})for(int t=-32;t<=544;t+=16){
                    for(int offset:new int[]{-16,0}){
                        verifyTile(mixed,seed,baseX+t,baseZ+edge+offset);
                        verifyTile(mixed,seed,baseX+edge+offset,baseZ+t);
                    }
                }
            }
        }
        check(old>0&&fresh>0,"incomplete mixed boundary");
        System.out.println("BELT_LAYOUT PASS mixed boundary old="+old+" new="+fresh);
    }
    private static void verifyTile(Layout layout,long seed,int x,int z){
        var exact=new ArrayList<Rock>();
        for(var r:layout.nearby(seed,x+8,z+8,8)){
            int d=r.range()+44;
            if(r.x()+d>=x&&r.z()+d>=z&&r.x()-d<x+16&&r.z()-d<z+16)exact.add(r);
        }
        check(exact.equals(BeltTiles.chunk(layout,seed,x,z)),"tile mismatch "+x+","+z);
    }

    // Replay a five-tick cadence without sleeping. These are tile query times in
    // a single JVM. Full chunk generation and network delivery need a game server.
    private static void travel(){
        int warmup=5*60*4, rounds=15*60*4;
        for(int run=1;run<=3;run++)for(int players:new int[]{1,4,16})for(boolean split:new boolean[]{false,true}){
            long[] samples=new long[rounds];
            int hits=0;
            for(int tick=-warmup;tick<rounds;tick++){
                long start=System.nanoTime();
                for(int i=0;i<players;i++){
                    int x=(tick*4+(split?i*2048:i))&~15;
                    int z=(tick/4+(split?i*1024:i))&~15;
                    hits+=BeltTiles.chunk(NEW,988720,x,z).size();
                }
                if(tick>=0)samples[tick]=System.nanoTime()-start;
            }
            Arrays.sort(samples);
            check(hits>0,"empty pressure route");
            System.out.printf(Locale.ROOT,"BELT_TILE run=%d observers=%d split=%b samples=%d p50_ns=%d p95_ns=%d hits=%d%n",
                    run,players,split,rounds,samples[rounds/2],samples[rounds*95/100],hits);
        }
    }
    public static void main(String[] args){
        legacyBoundary();
        travel();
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
