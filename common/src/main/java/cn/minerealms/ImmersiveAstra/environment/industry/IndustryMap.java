package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import java.util.*;
import java.util.function.Predicate;

/** Dimension-local, one ledger per owner and position. No chunk tickets, block scans or idle/offline catch-up. */
final class IndustryMap {
    private static final int MAX_TARGETS = 256;
    private final Map<Long,Map<UUID,Map<BlockPos,Site>>> sections = new HashMap<>();
    private final Map<Long,Map<UUID,Integer>> owners = new HashMap<>();
    final Map<Long,Long> harvest = new HashMap<>();
    final Set<Site> active = new LinkedHashSet<>();
    private final Map<Long,Set<Site>> suspended = new HashMap<>();
    final Map<BlockPos,UUID> terminals = new HashMap<>();

    static final class Site {
        final UUID owner;
        final long chunk;
        final BlockPos pos;
        final IndustrialLoad load = new IndustrialLoad();
        int working, drills, batches, extraction, heat, idle, acidBatches, wetBatches;
        long demand, generation, solar, storage;
        int net;
        boolean measured;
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
            working=drills=batches=extraction=heat=acidBatches=wetBatches=0;
        }
        void finishMeter() {
            measured |= working > 0 || solar > 0 || metered;
            net=(int)Math.min(Integer.MAX_VALUE,Math.max(Integer.MIN_VALUE+1L,generation-demand));
            predicted=generation-demand-solar+solar*sky.minimumLight()/Math.max(1,sky.light());
            reserveEU=metered?storage:-1;
        }
        boolean workingNow() { return working > 0 || batches > 0; }

        void record(boolean mining, boolean completion, long eut, int runs) {
            if (completion) {
                batches = addRuns(batches, runs);
                if (mining) extraction = addRuns(extraction, runs);
                return;
            }
            working = addRuns(working, runs);
            if (mining) drills = addRuns(drills, runs);
            long watts = Math.max(-2147483647L, Math.min(2147483647L, eut));
            if (watts > 0) demand += watts;
            else generation -= watts;
            heat += Math.max(1, (64 - Long.numberOfLeadingZeros(Math.abs(watts))) / 3);
        }

        private static int addRuns(int count, int runs) {
            return count + Math.min(Integer.MAX_VALUE - count, Math.max(1, runs));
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

    Site get(BlockPos pos, UUID owner) {
        var section = sections.get(SectionPos.asLong(pos));
        if (section == null) return null;
        var sites = section.get(owner);
        return sites == null ? null : sites.get(pos);
    }

    Site touch(BlockPos pos, UUID owner, long now) {
        var sites = bucket(sections, pos, owner);
        Site site = sites.get(pos);
        if (site == null) {
            site = new Site(owner, pos);
            sites.put(site.pos, site);
            owners.computeIfAbsent(site.chunk, k -> new HashMap<>()).merge(owner, 1, Integer::sum);
        }
        site.last = now;
        site.idle = 0;
        if (active.add(site)) {
            var sleeping = suspended.get(site.chunk);
            if (sleeping != null && sleeping.remove(site) && sleeping.isEmpty()) suspended.remove(site.chunk);
        }
        return site;
    }

    private static Map<BlockPos,Site> bucket(Map<Long,Map<UUID,Map<BlockPos,Site>>> index, BlockPos pos, UUID owner) {
        var section = index.computeIfAbsent(SectionPos.asLong(pos), k -> new HashMap<>());
        return section.computeIfAbsent(owner, k -> new HashMap<>());
    }

    boolean exclusive(long chunk, UUID owner) {
        var there = owners.get(chunk);
        return there == null || there.size() == 1 && there.containsKey(owner);
    }

    void forget(Site site) {
        long key = SectionPos.asLong(site.pos);
        var section = sections.get(key);
        var sites = section.get(site.owner);
        sites.remove(site.pos);
        if (sites.isEmpty()) section.remove(site.owner);
        if (section.isEmpty()) sections.remove(key);
        var there = owners.get(site.chunk);
        there.computeIfPresent(site.owner, (owner, count) -> count == 1 ? null : count - 1);
        if (there.isEmpty()) owners.remove(site.chunk);
    }

    interface Visitor { void visit(Site site); }

    /** At most five sections per axis. Reject unloaded columns before visiting any sites. */
    void around(ServerLevel level, BlockPos pos, UUID owner, int radius, Visitor visitor) {
        around(sections, level, pos, owner, radius, site -> {
            visitor.visit(site);
            return true;
        });
    }

    private static boolean around(Map<Long,Map<UUID,Map<BlockPos,Site>>> index, ServerLevel level,
                                  BlockPos pos, UUID owner, int radius, Predicate<Site> visitor) {
        for (int x = (pos.getX()-radius)>>4; x <= (pos.getX()+radius)>>4; x++)
            for (int z = (pos.getZ()-radius)>>4; z <= (pos.getZ()+radius)>>4; z++) {
                if (level != null && !level.hasChunk(x, z)) continue;
                for (int y = (pos.getY()-radius)>>4; y <= (pos.getY()+radius)>>4; y++) {
                    var section = index.get(SectionPos.asLong(x, y, z));
                    if (section == null) continue;
                    if (owner != null) {
                        var sites = section.get(owner);
                        if (sites != null && !visit(sites, pos, radius, visitor)) return false;
                    } else for (var sites : section.values())
                        if (!visit(sites, pos, radius, visitor)) return false;
                }
            }
        return true;
    }

    private static boolean visit(Map<BlockPos,Site> sites, BlockPos pos, int radius, Predicate<Site> visitor) {
        for (Site site : sites.values())
            if (site.pos.distSqr(pos) <= radius * radius && !visitor.test(site)) return false;
        return true;
    }

    // The load event wakes only this column. Resume with its saved wear and no replay of old samples.
    void resume(long chunk) {
        var sites = suspended.remove(chunk);
        if (sites != null) active.addAll(sites);
    }

    /** Only current work exchanges flux. A station, panel or stale entry cannot dilute the load. */
    Map<Site, IndustrialLoad.Flux> distribute(Predicate<BlockPos> loaded) {
        var working = new HashMap<Long,Map<UUID,Map<BlockPos,Site>>>();
        active.removeIf(site -> {
            if (!loaded.test(site.pos)) {
                site.clearSample();
                site.measured = false;
                suspended.computeIfAbsent(site.chunk, k -> new LinkedHashSet<>()).add(site);
                return true;
            }
            if (site.workingNow()) bucket(working, site.pos, site.owner).put(site.pos, site);
            return false;
        });
        var result = new HashMap<Site, IndustrialLoad.Flux>();
        var neighbors = new ArrayList<Site>();
        for (Site source : active) {
            if (!source.workingNow()) continue;
            // Dense plants use a smaller complete sphere, independent of section or insertion order.
            // At radius 2 there are only 33 possible positions for this owner.
            for (int radius = IndustrialLoad.RANGE; ; radius /= 2) {
                neighbors.clear();
                if (around(working, null, source.pos, source.owner, radius,
                        target -> neighbors.size() < MAX_TARGETS && neighbors.add(target))) break;
            }
            double total = 0;
            for (Site target : neighbors) total += IndustrialLoad.influence(source.pos.distSqr(target.pos));
            for (Site target : neighbors) {
                double weight = IndustrialLoad.influence(source.pos.distSqr(target.pos));
                result.computeIfAbsent(target, k -> new IndustrialLoad.Flux()).receive(weight, total,
                        source.working, source.drills, source.batches, source.extraction, source.heat);
            }
        }
        return result;
    }

    CompoundTag save(CompoundTag root) {
        ListTag sites=new ListTag();
        for (var section : sections.values())
            for (var owned : section.values())
                for (Site site : owned.values())
                    if (!site.load.idle() || site.nextPatrol > 0) sites.add(site.save());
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
