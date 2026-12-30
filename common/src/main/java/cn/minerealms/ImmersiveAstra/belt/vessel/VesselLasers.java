package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;

import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.Ship;

/** Only the optional module's server tick writes samples. No chunk tickets, work calls or saved history. */
public final class VesselLasers {
    private VesselLasers() {}
    private static final int TTL=40;
    record Sample(UUID id,WeakReference<BlockEntity> source,long tick,int modes,int state,int last,long lastTick) {}

    public record Reading(UUID id,UUID ship,BlockPos local,int modes,int state,long available,int last,int age) {
        public String label() { return ship.toString().substring(0,8)+" · "+local.toShortString(); }
        public Component summary() {
            return Component.translatable("ia.docking.laser.summary",stateName(state),available);
        }
        public Component line() {
            return Component.translatable("immersiveastra.telemetry.laser").append(" "+label()+"  ").append(summary());
        }
        public String status() {
            return switch(state) {
                case 0 -> "off"; case 1 -> "idle"; case 2 -> "busy"; case 3 -> "power";
                case 4 -> "paused"; case 5 -> "cleared"; case 6 -> "defended"; case 8 -> "blocked";
                default -> "unknown";
            };
        }
        public Long metric(String key) {
            return switch(key) {
                case "laser_state" -> (long)state;
                case "laser_route" -> (long)(modes&1);
                case "laser_area" -> (long)(modes>>1&1);
                case "laser_guard" -> (long)(modes>>2&1);
                case "laser_eu" -> available;
                case "laser_last" -> (long)last;
                case "laser_age" -> (long)age;
                default -> null;
            };
        }
    }

    static Component stateName(int state) { return Component.translatable("ia.docking.laser.state."+state); }

    static UUID identity(UUID ship,BlockPos local) {
        return UUID.nameUUIDFromBytes(("ia:laser:"+ship+":"+local.asLong()).getBytes(StandardCharsets.UTF_8));
    }

    static void record(ServerLevel inner,Ship s,BlockEntity module,int modes,int state) {
        var local=module.getBlockPos().subtract(s.plot);
        if (!s.paired() || module.isRemoved() || !module.getBlockState().equals(s.cells.get(local))) return;
        long now=inner.getGameTime();
        var old=s.systems.laserSamples.get(local);
        boolean same=old!=null && old.source.get()==module && now>=old.tick && now-old.tick<=TTL;
        boolean worked=state==5 || state==6;
        s.systems.laserSamples.put(local,new Sample(same?old.id:identity(s.id,local),
                same?old.source:new WeakReference<>(module),now,modes&7,state,
                worked?state:same?old.last:0,worked?now:same?old.lastTick:0));
    }

    static Reading read(ServerLevel inner,Ship s,BlockPos local,UUID viewer) {
        var sample=s.systems.laserSamples.get(local);
        if (sample==null || !s.member(viewer) || !s.pinned || !s.paired() || s.checkSource) return null;
        long now=inner.getGameTime();
        var mount=s.plot.offset(local);
        var book=Vessels.log(inner.getServer());
        if (now<sample.tick || now-sample.tick>TTL || book.ships.get(s.id)!=s || book.at(mount)!=s
                || !s.contains(mount) || !inner.hasChunkAt(mount)) return null;
        var tile=sample.source.get();
        if (tile==null || tile.isRemoved() || tile!=inner.getBlockEntity(mount)
                || !tile.getBlockState().equals(s.cells.get(local)) || !VesselWork.isModule(tile.getBlockState())) return null;
        long available=Math.max(0,s.energy-VesselNavigation.reserve(s)-VesselWork.RESERVE);
        int age=sample.last==0?-1:(int)Math.min(Integer.MAX_VALUE,(now-sample.lastTick)/20);
        return new Reading(sample.id,s.id,local,sample.modes,sample.state,available,sample.last,age);
    }

    /** Per-viewer only. Shared wall frames are cached by center and cannot carry a ship ACL. */
    public static List<Reading> dashboard(MinecraftServer server,UUID center,UUID viewer) {
        var ledger=TelemetryAssets.get(server);
        if (!ledger.canView(center,viewer)) return List.of();
        return readings(server,owner -> ledger.shares(center,owner),viewer,viewer);
    }

    public static List<Reading> readings(MinecraftServer server,Predicate<UUID> allowed,UUID author,UUID viewer) {
        if (!server.isSameThread() || author==null || viewer==null) return List.of();
        var inner=Vessels.interior(server);
        if (inner==null) return List.of();
        var found=new ArrayList<Reading>();
        for (var ship:Vessels.log(server).ships.values()) {
            if (!ship.pinned || ship.systems.laserSamples.isEmpty() || !ship.member(author)
                    || !ship.member(viewer) || !allowed.test(ship.owner)) continue;
            for (var local:ship.systems.modules) {
                var reading=read(inner,ship,local,viewer);
                if (reading!=null) found.add(reading);
                if (found.size()==32) return List.copyOf(found);
            }
        }
        return List.copyOf(found);
    }
}
