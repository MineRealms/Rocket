package cn.minerealms.ImmersiveAstra.station;

/** Mixed banks persist the lowest common tier in Battery for old readers. */
final class CabinCells {
    private final int[] slots=new int[4];

    int tier(int index,int base){return Math.max(base,slots[index]);}
    long capacity(int base){
        long total=0;
        for(int i=0;i<4;i++)total+=1_000_000L << (2*(tier(i,base)-1));
        return total;
    }
    int[] save(int base){
        var result=slots.clone();
        for(int i=0;i<4;i++)result[i]=tier(i,base);
        return result;
    }
    void load(int[] data,int base,int limit){
        for(int i=0;i<4;i++)slots[i]=data.length==4?Math.max(base,Math.min(data[i],limit)):base;
    }
    int upgrade(int slot,int base){
        int min=Integer.MAX_VALUE;
        for(int i=0;i<4;i++){
            if(i==slot || slot<0 && tier(i,base)==base) slots[i]=tier(i,base)+1;
            min=Math.min(min,tier(i,base));
        }
        return min;
    }
}
