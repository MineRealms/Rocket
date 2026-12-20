package cn.minerealms.ImmersiveAstra.belt.asteroid;

import cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout;
import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import cn.minerealms.ImmersiveAstra.expedition.BeltField.Rock;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;

/** Integer lattice relative to the rock centre, with no MC world reads during sampling. */
public final class AsteroidShape {
    private final Rock rock;
    private final int radius;
    private final List<Piece> debris=new ArrayList<>();
    private final Map<Integer,BitSet> corridors=new HashMap<>();
    final Edits edits;
    record Piece(int x,int y,int z,int radius,int material) {}
    List<Piece> fragments(){return Collections.unmodifiableList(debris);}
    static final class Edits {
        private final Map<Integer,long[]> holes=new ConcurrentHashMap<>();
        volatile int version;
        boolean cut(int x,int y,int z){
            int key=section(x>>4,y>>4,z>>4),idx=cell(x,y,z);
            long[] prior=holes.get(key);
            if(prior!=null&&(prior[idx>>6]&(1L<<idx))!=0)return false;
            long[] bits=prior==null?new long[64]:prior.clone();
            bits[idx>>6]|=1L<<idx;
            holes.put(key,bits);version++;return true;
        }
        // Copy each affected section once. No partial write if any cell was mined meanwhile.
        CompoundTag cutBatch(Collection<BlockPos> cells, Rock origin){
            Map<Integer,long[]> next=new HashMap<>();
            for(var p:cells){
                int x=p.getX()-origin.x(),y=p.getY()-origin.y(),z=p.getZ()-origin.z();
                int key=section(x>>4,y>>4,z>>4),i=cell(x,y,z);
                var bits=next.computeIfAbsent(key,k->holes.containsKey(k)?holes.get(k).clone():new long[64]);
                long mask=1L<<(i&63);
                if((bits[i>>6]&mask)!=0)return null;
                bits[i>>6]|=mask;
            }
            if(next.isEmpty())return null;
            var packet=new CompoundTag();
            next.forEach((k,bits)->packet.putLongArray(Integer.toString(k),bits));
            holes.putAll(next);
            version++;
            return packet;
        }
        void read(CompoundTag tag){
            for(String name:tag.getAllKeys()){
                var bits=tag.getLongArray(name);
                if(bits.length==64)holes.put(Integer.parseInt(name),bits);
            }
            version++;
        }
        // Stream immutable copy-on-write section arrays directly into bounded packets.
        // Avoid building another whole-rock compound on every crew member's resubscribe.
        void batches(java.util.function.Consumer<CompoundTag> send){
            if(holes.isEmpty())return;
            var batch=new CompoundTag();
            for(var entry:holes.entrySet()){
                batch.putLongArray(Integer.toString(entry.getKey()),entry.getValue());
                if(batch.size()==96){send.accept(batch);batch=new CompoundTag();}
            }
            if(!batch.isEmpty())send.accept(batch);
        }
        CompoundTag save(){
            var tag=new CompoundTag();
            holes.forEach((k,v)->tag.putLongArray(Integer.toString(k),v));return tag;
        }
    }
    static int section(int x,int y,int z){return (x&255)<<16|(y&255)<<8|(z&255);}
    static int cell(int x,int y,int z){return (x&15)<<8|(y&15)<<4|(z&15);}
    public Object sectionRevision(int x,int y,int z){return edits.holes.get(section(x,y,z));}
    public Rock rock(){return rock;}
    public int extent(){return radius+44;}
    AsteroidShape(Rock r,Edits edits){
        this.edits=edits;rock=r;radius=r.range();
        // Reproduce both families of chips. Their transforms stay local to the parent.
        var random=new SplittableRandom(r.key());
        int count=random.nextInt(4);
        for(int i=0;i<count;i++){
            int d=radius+random.nextInt(10,38);
            double angle=random.nextDouble()*Math.PI*2;
            int x=(int)(d*Math.sin(angle)),z=(int)(d*Math.cos(angle)),y=random.nextInt(-17,18),size=random.nextInt(1,7);
            if(r.site()!=0&&z>0&&Math.abs(x)<35+size||r.site()==BeltField.VAULT&&Math.abs(z)<6+size)continue;
            debris.add(new Piece(x,y,z,size,r.type()+1));
        }
        for(var c:BeltField.arc(r))debris.add(new Piece(c.x()-r.x(),c.y()-r.y(),c.z()-r.z(),c.radius(),c.type()+1));
        if(r.site()!=0){
            int span=r.site()==BeltField.VAULT?radius:30;
            for(int x=-span;x<=span;x++)for(int z=-21;z<=radius+7;z++){
                int key=column(x,z);
                RuinLayout.write(r,x,z,(y,id)->corridors.computeIfAbsent(key,k->new BitSet()).set(y+128));
            }
        }
    }
    private static int column(int x,int z){return (x<<16)|(z&65535);}
    public boolean mayContainDebris(int x,int y,int z,int a,int b,int c){
        for(var p:debris)if(x<=p.x+p.radius&&y<=p.y+p.radius&&z<=p.z+p.radius
            &&a>=p.x-p.radius&&b>=p.y-p.radius&&c>=p.z-p.radius)return true;
        return false;
    }
    public boolean mayContain(int x,int y,int z,int a,int b,int c){
        return x<=radius&&y<=radius&&z<=radius&&a>=-radius&&b>=-radius&&c>=-radius
            ||mayContainDebris(x,y,z,a,b,c);
    }
    public int material(int x,int y,int z){
        int max=Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z)));
        if(max>extent())return 0;
        if(!edits.holes.isEmpty()){
            long[] bits=edits.holes.get(section(x>>4,y>>4,z>>4));
            int i=cell(x,y,z);
            if(bits!=null&&(bits[i>>6]&(1L<<i))!=0)return 0;
        }
        if(!corridors.isEmpty()&&y>=-128&&y<=64){
            BitSet cuts=corridors.get(column(x,z));
            if(cuts!=null&&cuts.get(y+128))return 0;
        }
        if(max<=radius){
            double q=rock.density(x,y,z);
            if(q<=0&&!(rock.r()>32&&q<-.42&&Math.abs(y+Math.sin(z*.12)*5)<3&&Math.abs(x-z/3)<5)){
                long lens=mix(rock.key()^(Math.floorDiv(x,5)*75617L)^(Math.floorDiv(y,3)*104729L)^Math.floorDiv(z,4));
                boolean ore=(lens&127)<(rock.type()==BeltField.ANOMALY?1:3)&&q<-.04;
                return rock.type()+(ore?6:1);
            }
        }
        for(var p:debris){
            int dx=x-p.x,dy=y-p.y,dz=z-p.z;
            if(dx*dx+dz*dz+2*dy*dy<=p.radius*p.radius)return p.material;
        }
        return 0;
    }
    private static long mix(long x){
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return x^(x>>>31);
    }
    // Never transmit the generator key, which comes from a reversible mixing function.
    static Rock external(Rock r){
        var random=new SplittableRandom(r.key()^0xb79f0a81a845364dL);
        long k=random.nextLong()^random.nextLong();
        return new Rock(r.x(),r.y(),r.z(),r.r(),r.type(),r.shape(),r.site(),k,r.cos(),r.sin(),r.height(),r.width());
    }
    CompoundTag describe(){
        var r=rock;
        CompoundTag t=new CompoundTag();
        t.putLong("at",BlockPos.asLong(r.x(),r.y(),r.z()));
        t.putInt("r",r.r());t.putInt("type",r.type());t.putInt("shape",r.shape());t.putInt("site",r.site());
        t.putLong("k",r.key());t.putDouble("c",r.cos());t.putDouble("s",r.sin());
        t.putDouble("h",r.height());t.putDouble("w",r.width());return t;
    }
    static AsteroidShape from(CompoundTag t){
        var p=BlockPos.of(t.getLong("at"));
        var r=new Rock(p.getX(),p.getY(),p.getZ(),t.getInt("r"),t.getInt("type"),t.getInt("shape"),
            t.getInt("site"),t.getLong("k"),t.getDouble("c"),t.getDouble("s"),t.getDouble("h"),t.getDouble("w"));
        return new AsteroidShape(r,new Edits());
    }
}
