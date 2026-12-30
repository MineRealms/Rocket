package cn.minerealms.ImmersiveAstra.environment.industry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;

/** Sparse, per-level inventory. Exported scores are capped, the inventory is not. */
public final class EcoGrid {
    static final List<String> CHANNELS = List.of("dust","heat","acid","water","soil","stress");
    static final int SURFACE = 524287;
    private static final int DUST=0, HEAT=1, ACID=2, WATER=3, SOIL=4, STRESS=5;
    private static final int[][] FACES={{1,0},{0,1},{-1,0},{0,-1}};
    private static final UUID MIXED = new UUID(0,0);
    private static final int PERIOD=200;
    private static final class Cell {
        final double[] stock = new double[6];
        UUID owner;
        long due;
        CleanupAgreement shared;
        void attribute(UUID id,CleanupAgreement contributors) {
            if (owner==null && id!=null && !MIXED.equals(id)) {owner=id;return;}
            if (shared==null && owner!=null && owner.equals(id))return;
            if (shared==null) {
                shared=new CleanupAgreement();
                if(owner!=null)shared.include(owner);
                owner=MIXED;
            }
            if (MIXED.equals(id)) shared.accept(contributors);
            else shared.include(id);
        }
        int read(int channel) { return channel < 0 ? 0 : (int)Math.min(100,stock[channel]); }
        boolean empty() {
            for (var v:stock) if (v>0) return false;
            return true;
        }
    }

    private final Map<Long,Cell> cells=new HashMap<>();
    private final ArrayDeque<Long> queue=new ArrayDeque<>();
    private final Map<Long,List<Long>> sleeping=new HashMap<>();

    static long key(ServerLevel level,BlockPos pos) {
        // Do not create a load ticket to resolve an underground sample.
        var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if (chunk==null) return SectionPos.asLong(pos);
        int surface=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX()&15,pos.getZ()&15);
        return pos.getY()>=surface-3 ? top(pos) : SectionPos.asLong(pos);
    }
    static long top(BlockPos p) { return SectionPos.asLong(p.getX()>>4,SURFACE,p.getZ()>>4); }
    static EcoGrid of(ServerLevel level) { return Industry.data(level).grid; }
    int read(long pos,int index) {
        Cell c=cells.get(pos);
        return c==null ? 0 : c.read(index);
    }
    /** Price pressure at a resident's location. Sharing a filter never transfers liability.
     * Unknown and mixed plumes are deliberately excluded rather than charging a bystander. */
    int relations(long cell,UUID sponsor,int ordinary) {
        var local=cells.get(cell);
        if(ordinary<0 || local==null || !sponsor.equals(local.owner) || MIXED.equals(sponsor))return ordinary;
        int pollution=Math.max(Math.max(local.read(DUST),local.read(ACID)),
                Math.max(local.read(WATER),local.read(SOIL)));
        return Math.min(ordinary,100-pollution);
    }

    public static int value(ServerLevel level,BlockPos pos,String channel) {
        return of(level).read(key(level,pos),CHANNELS.indexOf(channel));
    }
    public static int surface(ServerLevel level,BlockPos pos,String channel) {
        return of(level).read(top(pos),CHANNELS.indexOf(channel));
    }
    public static boolean authorized(ServerLevel level,BlockPos pos,UUID owner) {
        Cell cell=of(level).cells.get(key(level,pos));
        return owner!=null && !MIXED.equals(owner) && (cell==null || cell.empty() || owner.equals(cell.owner) || cell.shared!=null && cell.shared.allows(owner));
    }
    void agreement(long key,UUID actor,CompoundTag tag) {
        Cell c=cells.get(key);
        if(c!=null && c.shared!=null)c.shared.describe(tag,actor);
    }

    boolean consent(ServerLevel level,BlockPos at,UUID actor,UUID revision,boolean allow) {
        if (!level.hasChunkAt(at) || revision==null)return false;
        Cell c=cells.get(key(level,at));
        if(c==null || c.shared==null || !c.shared.consent(actor,revision,allow))return false;
        Industry.dirty(level);
        return true;
    }

    public static void emit(ServerLevel level,BlockPos pos,UUID owner,String channel,int units) {
        deposit(level,pos,owner,channel,units,false);
    }
    public static void emitSurface(ServerLevel level,BlockPos pos,UUID owner,String channel,int units) {
        deposit(level,pos,owner,channel,units,true);
    }
    private static void deposit(ServerLevel level,BlockPos pos,UUID owner,String channel,int units,boolean surface) {
        int i=CHANNELS.indexOf(channel);
        if(i<0 || units<=0 || !level.getServer().isSameThread() || !level.hasChunkAt(pos))return;
        of(level).add(surface?top(pos):key(level,pos),owner,null,i,units,level.getGameTime());
        Industry.dirty(level);
    }
    private void add(long key,UUID id,CleanupAgreement shared,int channel,double amount,long now) {
        Cell c=cells.get(key);
        if(c==null) {
            c=new Cell();
            c.due=now+PERIOD;
            cells.put(key,c);
            queue.addLast(key);
        }
        c.attribute(id,shared);
        c.stock[channel]+=amount;
    }
    public static int remove(ServerLevel level,BlockPos pos,String channel,int units,boolean simulate) {
        int i=CHANNELS.indexOf(channel);
        if(i<0 || units<=0 || !level.getServer().isSameThread() || !level.hasChunkAt(pos))return 0;
        var c=of(level).cells.get(key(level,pos));
        if(c==null)return 0;
        int actual=Math.min(units,(int)c.stock[i]);
        if (!simulate && actual>0) {
            c.stock[i]-=actual;
            if(c.empty()){c.owner=null;c.shared=null;}
            Industry.dirty(level);
        }
        return actual;
    }

    /** Called once per working sample BEFORE IndustryMap clears actual recipe counters. */
    static void source(ServerLevel l,IndustryMap.Site s,boolean external) {
        if (!s.workingNow())return;
        int particulate= Math.min(40,s.drills)+Math.min(30,s.extraction)*3;
        if (s.drills==0 && s.batches>0) particulate+=Math.min(8,s.batches);
        if (particulate>0) route(l,s,"dust",s.load.controls>0 ? particulate/4 : particulate);
        if (s.heat>0) route(l,s,"heat",s.load.cooling>0 ? Math.min(16,s.heat)/4 : Math.min(16,s.heat));
        if (s.extraction>0)route(l,s,"stress",Math.min(s.extraction,20)*3);
        // A linked external exhaust meter is read-only. Never mint reclaimable sludge from it.
        if(!external && s.acidBatches>0)route(l,s,"acid",Math.min(s.acidBatches,20)*2);
        if(s.wetBatches>0)route(l,s,"water",Math.min(s.wetBatches,20)*2);
    }
    public static void process(ServerLevel level,BlockPos p,UUID id,ResourceLocation recipe,int runs) {
        if (id==null || recipe==null || runs<=0) return;
        String path=recipe.getPath();
        if(path.contains("abatement/") || path.contains("environment/")) return;
        boolean acid=path.contains("sulfur")||path.contains("sulph")||path.contains("acid")||path.contains("roast");
        boolean wet=path.contains("wash")||path.contains("electroly")||path.contains("leach");
        if (!acid && !wet) return;
        var site=Industry.map(level).get(p,id);
        if(site==null)return;
        if(acid) site.acidBatches=Math.min(20,site.acidBatches+Math.min(runs,20));
        if(wet) site.wetBatches=Math.min(20,site.wetBatches+Math.min(runs,20));
    }
    private static void route(ServerLevel level,IndustryMap.Site s,String channel,int units) {
        if(units<=0)return;
        int rest=Abatement.intercept(level,s.pos,s.owner,channel,units);
        if(rest<=0)return;
        if((channel.equals("dust")||channel.equals("heat")||channel.equals("acid"))
                && RoomClimate.intercept(level,s.pos,channel,rest))return;
        emit(level,s.pos,s.owner,channel,rest);
    }

    void resume(long column,long now) {
        var suspended=sleeping.remove(column);
        if(suspended!=null)for(long id:suspended) {
            cells.get(id).due=now+PERIOD;
            queue.addLast(id);
        }
    }

    // Each source only spends its own stock. Stage receipts until the end of this scheduling slice.
    private record Transfer(long key,UUID owner,CleanupAgreement shared,int channel,double amount) {}
    static int wind(ServerLevel level) {
        return (int)((level.getSeed() ^ (level.getGameTime()/2400)) & 3);
    }
    private static boolean airless(ServerLevel level) {
        return switch(level.dimension().location().getPath()) {
            case "luna","mercury","ceres","europa","ganymede","enceladus","pluto","asteroid_belt","saturn_rings" -> true;
            default -> level.dimension().location().getPath().contains("orbit");
        };
    }
    private void evolve(ServerLevel level,long id,Cell cell,List<Transfer> receipts) {
        var a=cell.stock;
        int x=SectionPos.x(id),z=SectionPos.z(id);
        boolean open=SectionPos.y(id)==SURFACE;
        boolean breeze=open&&!airless(level);
        if(breeze)for(int channel:new int[]{DUST,ACID}) {
            double mass=a[channel];
            if(mass<0.35)continue;
            int wind=wind(level);
            for(int side=0;side<4;side++) {
                int nx=x+FACES[side][0],nz=z+FACES[side][1];
                if(!level.hasChunk(nx,nz))continue;
                double amount=mass*(side==wind?.04:side==(wind+2)%4?.01:.025);
                a[channel]-=amount;
                receipts.add(new Transfer(SectionPos.asLong(nx,SURFACE,nz),cell.owner,cell.shared,channel,amount));
            }
        }
        if (open && a[WATER] >= .35) {
            // A connected water surface can carry a dissolved load across a border. Only probe
            // four fixed transects, never ask the level for an absent chunk or a block entity.
            var chunk=level.getChunkSource().getChunkNow(x,z);
            double mass=a[WATER];
            if (chunk!=null) for(int side=0;side<4;side++) {
                int nx=x+FACES[side][0],nz=z+FACES[side][1];
                var next=level.getChunkSource().getChunkNow(nx,nz);
                if(next==null)continue;
                for(int offset=2;offset<16;offset+=4) {
                    int u=(x<<4)+(side==0?15:side==2?0:offset);
                    int v=(z<<4)+(side==1?15:side==3?0:offset);
                    int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,u&15,v&15);
                    if(y<level.getMinBuildHeight() || !chunk.getFluidState(new BlockPos(u,y,v)).is(net.minecraft.tags.FluidTags.WATER))continue;
                    int du=u+FACES[side][0],dv=v+FACES[side][1];
                    int ny=next.getHeight(Heightmap.Types.WORLD_SURFACE,du&15,dv&15);
                    if(ny>y || ny<level.getMinBuildHeight() || !next.getFluidState(new BlockPos(du,ny,dv)).is(net.minecraft.tags.FluidTags.WATER))continue;
                    long destination=SectionPos.asLong(nx,SURFACE,nz);
                    double move=mass*(ny<y?.06:.02);
                    a[WATER]-=move;
                    receipts.add(new Transfer(destination,cell.owner,cell.shared,WATER,move));
                    break;
                }
            }
        }
        boolean rain=breeze && level.isRaining();
        settle(a,DUST,SOIL,rain?.13:breeze?.02:.06);
        settle(a,ACID,WATER,rain?.18:.04);
        // Heat dissipates faster outdoors. Dissolved load slowly contaminates the sediment.
        settle(a,WATER,SOIL,.007);
        a[HEAT]*=open?.69:.88;
        a[STRESS]*=.962;
        if(a[HEAT]<.05)a[HEAT]=0;
        if(a[STRESS]<.05)a[STRESS]=0;
        // Natural attenuation is deliberately slow; never turn it into a recoverable output.
        a[SOIL]=Math.max(0,a[SOIL]-.025);
    }
    private static void settle(double[] a,int from,int to,double ratio) {
        double move=a[from]<.01?a[from]:a[from]*ratio;
        a[from]-=move;
        a[to]+=move;
    }
    int advance(ServerLevel level,int budget) {
        int work=0,limit=Math.min(queue.size(),budget);
        long now=level.getGameTime();
        if(limit==0 || cells.get(queue.getFirst()).due>now)return 0;
        var receipts=new ArrayList<Transfer>();
        while(work<limit) {
            long id=queue.getFirst();
            var c=cells.get(id);
            if(c.due>now)break;
            queue.removeFirst();
            work++;
            int x=SectionPos.x(id),z=SectionPos.z(id);
            if(!level.hasChunk(x,z)) {
                sleeping.computeIfAbsent(ChunkPos.asLong(x,z),ignored->new ArrayList<>()).add(id);
                continue;
            }
            evolve(level,id,c,receipts);
            if(c.empty())cells.remove(id);
            else {
                c.due=now+PERIOD;
                queue.addLast(id);
            }
        }
        for(var t:receipts)add(t.key,t.owner,t.shared,t.channel,t.amount,now);
        if(work>0)Industry.dirty(level);
        return work;
    }

    static void tick(MinecraftServer server) {
        // Rotate the first dimension when multiple worlds compete for the 32-cell budget.
        var active=new ArrayList<ServerLevel>();
        for(var level:server.getAllLevels()) {
            var data=Industry.cached(level);
            if(data!=null && !data.grid.queue.isEmpty())active.add(level);
        }
        int budget=32;
        for(int i=0;i<active.size() && budget>0;i++) {
            var level=active.get(Math.floorMod(server.getTickCount()+i,active.size()));
            budget-=of(level).advance(level,budget);
        }
    }
    void save(CompoundTag tag) {
        if(cells.isEmpty())return;
        var list=new ListTag();
        cells.forEach((id,c)->{
            if(c.empty())return;
            CompoundTag row=new CompoundTag();
            row.putLong("Section",id);
            if(c.shared!=null)c.shared.save(row);
            if(c.owner!=null)row.putUUID("Owner",c.owner);
            for(int i=0;i<c.stock.length;i++)if(c.stock[i]>0)row.putDouble(CHANNELS.get(i),c.stock[i]);
            list.add(row);
        });
        tag.put("EcoCells",list);
    }
    void load(CompoundTag tag) {
        var list=tag.getList("EcoCells",10);
        for(int i=0;i<list.size();i++) {
            var row=list.getCompound(i);
            long id=row.getLong("Section");
            if(cells.containsKey(id))continue;
            Cell c=new Cell();
            for(int k=0;k<c.stock.length;k++) {
                double v=row.getDouble(CHANNELS.get(k));
                if(Double.isFinite(v) && v>0)c.stock[k]=v;
            }
            if(c.empty())continue;
            c.owner=row.hasUUID("Owner")?row.getUUID("Owner"):MIXED;
            if(MIXED.equals(c.owner))c.shared=CleanupAgreement.load(row);
            cells.put(id,c);
            queue.addLast(id);
        }
    }
}
