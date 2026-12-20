package cn.minerealms.ImmersiveAstra.expedition;

import java.util.*;
import static cn.minerealms.ImmersiveAstra.expedition.BeltField.*;

/** Bounded, worker-local index. Pure records only, never retain world, chunk or server handles. */
final class BeltTiles {
    private record Key(long seed,int x,int z){}
    private BeltField.Layout layout;
    private final LinkedHashMap<Key,Map<Integer,List<Rock>>> tiles=new LinkedHashMap<>(16,.75f,true);
    private static final ThreadLocal<BeltTiles> LOCAL=ThreadLocal.withInitial(BeltTiles::new);
    static List<Rock> chunk(Layout layout,long seed,int x,int z){
        var cache=LOCAL.get();
        if(cache.layout!=layout){cache.tiles.clear();cache.layout=layout;}
        var key=new Key(seed,x>>8,z>>8);
        var tile=cache.tiles.computeIfAbsent(key,k->build(layout,k));
        if(cache.tiles.size()>12)cache.tiles.remove(cache.tiles.keySet().iterator().next());
        return tile.getOrDefault((x&240)|((z>>4)&15),List.of());
    }
    private static Map<Integer,List<Rock>> build(Layout layout,Key key){
        var map=new HashMap<Integer,List<Rock>>();
        int bx=key.x<<8,bz=key.z<<8;
        for(var r:layout.nearby(key.seed,bx+128,bz+128,128)){
            // Debris can extend 37+6 blocks beyond the rock, arc chips 33+11.
            int d=r.range()+44;
            int minX=Math.max(0,(r.x()-d-bx)>>4),maxX=Math.min(15,(r.x()+d-bx)>>4);
            int minZ=Math.max(0,(r.z()-d-bz)>>4),maxZ=Math.min(15,(r.z()+d-bz)>>4);
            for(int i=minX;i<=maxX;i++)for(int j=minZ;j<=maxZ;j++)
                map.computeIfAbsent((i<<4)|j,ignored->new ArrayList<>()).add(r);
        }
        map.replaceAll((slot,rocks)->List.copyOf(rocks));
        return map;
    }
}
