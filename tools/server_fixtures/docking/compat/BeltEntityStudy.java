package cn.minerealms.ImmersiveAstra.expedition;

import java.util.*;
import static cn.minerealms.ImmersiveAstra.expedition.BeltField.*;

public final class BeltEntityStudy {
    private static int pct(List<Integer> sample,double p){
        sample.sort(Integer::compareTo);return sample.get((int)(p*(sample.size()-1)));
    }
    public static void main(String[] args){
        // Count the same density and fissure as BeltFeature.sculpt, without ruins, debris or subsequent edits.
        var nearest=new TreeMap<Integer,Rock>();
        int[] targets={12,24,45,64,96};
        for(int seed=0;seed<12;seed++)for(var r:nearby(seed,0,0,16384))
            for(int target:targets)if(r.r()==target)nearest.putIfAbsent(target,r);
        for(var r:nearest.values()){
            int cells=0,d=r.range();
            for(int u=-d;u<=d;u++)for(int w=-d;w<=d;w++)for(int v=-d;v<=d;v++){
                double q=r.density(u,v,w);
                if(q>0||r.r()>32&&q<-.42&&Math.abs(v+Math.sin(w*.12)*5)<3&&Math.abs(u-w/3)<5)continue;
                cells++;
            }
            System.out.printf("r=%d shape=%d cells=%d%n",r.r(),r.shape(),cells);
        }
        var distant=new ArrayList<Integer>();var close=new ArrayList<Integer>();var active=new ArrayList<Integer>();
        var random=new SplittableRandom(15);
        for(int i=0;i<4096;i++){
            int x=random.nextInt(-30000,30000),z=random.nextInt(-30000,30000),y=random.nextInt(32,480);
            int n=0,c=0,a=0;
            for(var r:nearby(i%12,x,z,1900)){
                double distance=Math.sqrt(Math.pow(r.x()-x,2)+Math.pow(r.y()-y,2)+Math.pow(r.z()-z,2))-r.range();
                if(distance<=1900)n++;
                if(distance<=384)c++;
                if(distance<=128)a++;
            }
            distant.add(n);close.add(c);active.add(a);
        }
        var distances=new ArrayList<Integer>();
        for(int seed=0;seed<12;seed++){
            var sites=nearby(seed,0,0,23000).stream().filter(r->r.site()!=NONE).toList();
            for(int n=0;n<400;n++){
                int x=random.nextInt(-14000,14001),z=random.nextInt(-14000,14001);
                if(Math.abs(x)<3200&&Math.abs(z)<3200){n--;continue;}
                double best=Double.POSITIVE_INFINITY;
                for(var r:sites)best=Math.min(best,Math.sqrt(Math.pow(r.x()-x,2)+Math.pow(r.y()-176,2)+Math.pow(r.z()+r.range()-z,2)));
                distances.add((int)Math.ceil(best));
            }
        }
        for(int radius:new int[]{1024,2048,3072,4096,6144,8192})
            System.out.println("range="+radius+" found="+distances.stream().filter(d->d<=radius).count()+" / "+distances.size());
        for(var s:List.of(distant,close,active))System.out.printf("sample n=%d median=%d p95=%d max=%d%n",s.size(),pct(s,.5),pct(s,.95),Collections.max(s));
    }
}
