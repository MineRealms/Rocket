package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import java.util.*;

/** Dimension-local, one ledger per owner and chunk. No chunk tickets, block scans or idle/offline catch-up. */
final class IndustryMap {
    final Map<Long,Map<UUID,Site>> cells = new HashMap<>();
    final Map<Long,Long> harvest = new HashMap<>();
    final Set<Site> active = new LinkedHashSet<>();
    final Map<BlockPos,UUID> terminals = new HashMap<>();

    static final class Site {
        final UUID owner;
        final long chunk;
        BlockPos pos;
        final IndustrialLoad load = new IndustrialLoad();
        int working, drills, batches, extraction, heat, idle;
        long demand, generation, solar, storage;
        int net;
        long predicted, reserveEU;
        boolean metered;
        long last, lastMessage, nextPatrol;
        PlanetWeather.Forecast sky = Industry.EMPTY;
        Site(UUID owner,BlockPos pos) {
            this.owner=owner;
            this.pos=pos.immutable();
            chunk=ChunkPos.asLong(pos);
            load.recovery=100;
        }
        void clearSample() {
            demand=generation=solar=storage=0;
            metered=false;
            working=drills=batches=extraction=heat=0;
        }
        void finishMeter() {
            net=(int)Math.min(Integer.MAX_VALUE,Math.max(Integer.MIN_VALUE+1L,generation-demand));
            predicted=generation-demand-solar+solar*sky.minimumLight()/Math.max(1,sky.light());
            reserveEU=metered?storage:-1;
        }
        CompoundTag save() {
            var t=new CompoundTag();
            t.putUUID("Owner",owner); t.putLong("At",pos.asLong()); t.putLong("Last",last);
            if (nextPatrol > 0) t.putLong("NextPatrol", nextPatrol);
            t.putDouble("Dust",load.dust); t.putDouble("Heat",load.heat); t.putDouble("Air",load.exhaust);
            t.putDouble("Wear",load.damage); t.putDouble("Rock",load.instability); t.putDouble("Risk",load.threat);
            t.putDouble("Restored",load.recovery); t.putDouble("Filter",load.controls); t.putDouble("Cooling",load.cooling);
            return t;
        }
        void read(CompoundTag t) {
            last=t.getLong("Last");
            nextPatrol=t.getLong("NextPatrol");
            load.dust=read(t,"Dust"); load.heat=read(t,"Heat"); load.exhaust=read(t,"Air");
            load.damage=read(t,"Wear"); load.instability=read(t,"Rock"); load.threat=read(t,"Risk");
            load.recovery=read(t,"Restored"); load.controls=read(t,"Filter"); load.cooling=read(t,"Cooling");
        }
        private double read(CompoundTag t,String key) {return IndustrialLoad.clamp(t.getDouble(key));}
    }

    Site get(BlockPos p, UUID owner) {
        var bucket=cells.get(ChunkPos.asLong(p));
        return bucket==null?null:bucket.get(owner);
    }

    Site touch(BlockPos p, UUID owner, long now) {
        var bucket=cells.computeIfAbsent(ChunkPos.asLong(p),k->new HashMap<>());
        var site=bucket.computeIfAbsent(owner,k->new Site(k,p));
        site.last=now; site.idle=0;
        active.add(site);
        return site;
    }
    void forget(Site site) {
        var bucket=cells.get(site.chunk);
        bucket.remove(site.owner);
        if (bucket.isEmpty()) cells.remove(site.chunk);
    }

    interface Visitor { void visit(Site site); }
    void around(ServerLevel level,BlockPos p,UUID owner,int radius,Visitor visitor) {
        for(int x=(p.getX()-radius)>>4;x<=(p.getX()+radius)>>4;x++)
            for(int z=(p.getZ()-radius)>>4;z<=(p.getZ()+radius)>>4;z++) {
                var bucket=cells.get(ChunkPos.asLong(x,z));
                if (bucket==null) continue;
                if (owner!=null) {
                    Site s=bucket.get(owner);
                    if(s!=null && s.pos.distSqr(p)<=radius*radius && level.hasChunkAt(s.pos)) visitor.visit(s);
                } else for(Site s:bucket.values())
                    if(s.pos.distSqr(p)<=radius*radius && level.hasChunkAt(s.pos)) visitor.visit(s);
            }
    }
    CompoundTag save(CompoundTag root) {
        ListTag sites=new ListTag();
        for(var bucket:cells.values())for(Site site:bucket.values())if(!site.load.idle() || site.nextPatrol>0)sites.add(site.save());
        root.put("Sites",sites);
        var claims=new ListTag();
        harvest.forEach((key,time)->{
            var t=new CompoundTag(); t.putLong("Key",key);t.putLong("Time",time);claims.add(t);
        });
        root.put("Collection",claims);
        return root;
    }
    void load(CompoundTag root) {
        for (var entry:root.getList("Sites",10)) {
            var t=(CompoundTag)entry;
            if(t.hasUUID("Owner") && t.contains("At"))touch(BlockPos.of(t.getLong("At")),t.getUUID("Owner"),t.getLong("Last")).read(t);
        }
        for(var entry:root.getList("Collection",10)) {
            var t=(CompoundTag)entry;
            harvest.put(t.getLong("Key"),t.getLong("Time"));
        }
    }
}