package cn.minerealms.ImmersiveAstra.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class OrbitalVessels extends SavedData {
    private static final String FILE = "immersiveastra_orbital_vessels";

    public enum Phase { DEPARTING, IN_SERVICE, DEPLOYED, BELT, CUSTOM }

    // Keep the route, escrow and ship lock in the same SavedData write.
    private final cn.minerealms.ImmersiveAstra.expedition.BeltFlights expeditions =
            new cn.minerealms.ImmersiveAstra.expedition.BeltFlights();
    public static cn.minerealms.ImmersiveAstra.expedition.BeltFlights expeditions(ServerLevel level) {
        return get(level).expeditions;
    }
    public static void changed(ServerLevel level) { get(level).setDirty(); }
    public static boolean charter(ServerLevel level, UUID ship, int debit) {
        var vessel=find(level,ship);
        if (vessel==null || vessel.hull()!=OrbitalShipyardTier.Hull.SHUTTLE || debit<=0 ||
                bank(level,ship)<debit || !transition(level,ship,Phase.IN_SERVICE,Phase.BELT))return false;
        return debit(level,ship,debit);
    }
    public static void recoverCharter(ServerLevel level, UUID ship, int refund) {
        if (!transition(level,ship,Phase.BELT,Phase.IN_SERVICE)) return;
        if (refund>0) get(level).banks.put(ship,Math.min(4000,bank(level,ship)+refund));
    }

    public record Vessel(UUID id, ResourceLocation dimension, BlockPos anchor, UUID station,
                         UUID owner, String body, OrbitalShipyardTier.Hull hull, Phase phase) {}

    private final Map<UUID, Vessel> vessels = new HashMap<>();
    private final Map<UUID, Integer> drives = new HashMap<>();
    private final Map<UUID, Integer> banks = new HashMap<>();
    private final Map<UUID, BlockPos[]> thrusters = new HashMap<>();

    public static int drive(ServerLevel level, UUID ship) { return get(level).drives.getOrDefault(ship,0); }
    public static int bank(ServerLevel level, UUID ship) { return get(level).banks.getOrDefault(ship,0); }
    static void fit(ServerLevel level, UUID ship, int engine) {
        var data=get(level);
        data.drives.put(ship,engine);
        data.banks.remove(ship);
        data.setDirty();
    }
    static boolean supply(ServerLevel level, UUID ship, int grade) {
        var data=get(level);
        if (grade==0 || drive(level,ship)!=grade || bank(level,ship)>3000) return false;
        data.banks.merge(ship,1000,Integer::sum);
        data.setDirty();
        return true;
    }
    public static boolean debit(ServerLevel level, UUID ship, int amount) {
        if (amount<0 || bank(level,ship)<amount) return false;
        if(amount==0)return true;
        var data=get(level);
        data.banks.put(ship,bank(level,ship)-amount);
        data.setDirty();
        return true;
    }
    static BlockPos[] nozzles(ServerLevel level,UUID station) {
        return get(level).thrusters.get(station);
    }
    static void nozzle(ServerLevel level, UUID station, int side, BlockPos pos) {
        var data=get(level);
        data.thrusters.computeIfAbsent(station,k->new BlockPos[4])[side]=pos.immutable();
        data.setDirty();
    }


    private static OrbitalVessels get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(OrbitalVessels::new, OrbitalVessels::load), FILE);
    }

    public static Vessel find(ServerLevel level, UUID id) {
        return get(level).vessels.get(id);
    }

    public static List<Vessel> at(ServerLevel level, BlockPos anchor) {
        var dimension = level.dimension().location();
        return get(level).vessels.values().stream()
                .filter(vessel -> vessel.dimension().equals(dimension) && vessel.anchor().equals(anchor)).toList();
    }

    public static List<Vessel> inService(ServerLevel level) {
        return get(level).vessels.values().stream().filter(vessel -> vessel.phase() == Phase.IN_SERVICE).toList();
    }

    public static Vessel available(ServerLevel level, UUID station, OrbitalShipyardTier.Hull hull) {
        return get(level).vessels.values().stream()
                .filter(vessel -> vessel.phase() == Phase.IN_SERVICE && vessel.station().equals(station)
                        && vessel.dimension().equals(level.dimension().location()) && vessel.hull() == hull)
                .min(java.util.Comparator.<Vessel>comparingInt(v->bank(level,v.id())>0?-drive(level,v.id()):drive(level,v.id())).thenComparing(Vessel::id)).orElse(null);
    }

    public static boolean shuttleNear(ServerLevel level, UUID station, BlockPos pos) {
        return get(level).vessels.values().stream().anyMatch(vessel ->
                vessel.phase() == Phase.IN_SERVICE && vessel.station().equals(station)
                        && vessel.dimension().equals(level.dimension().location())
                        && vessel.hull() == OrbitalShipyardTier.Hull.SHUTTLE && vessel.anchor().closerThan(pos, 24));
    }

    static void depart(ServerLevel level, UUID id, BlockPos anchor, UUID station, UUID owner, String body, OrbitalShipyardTier.Hull hull) {
        var data = get(level);
        var vessel = new Vessel(id, level.dimension().location(), anchor.immutable(), station, owner, body, hull, Phase.DEPARTING);
        if (data.vessels.putIfAbsent(id, vessel) == null) data.setDirty();
    }

    static void enterService(ServerLevel level, UUID id) {
        transition(level, id, Phase.DEPARTING, Phase.IN_SERVICE);
    }

    public static boolean deployLander(ServerLevel level, UUID id) {
        var vessel = find(level, id);
        return vessel != null && vessel.hull() == OrbitalShipyardTier.Hull.LANDER
                && transition(level, id, Phase.IN_SERVICE, Phase.DEPLOYED);
    }

    public static boolean attachHull(ServerLevel level,UUID id,UUID owner,UUID station){
        var v=find(level,id);
        return v!=null&&v.owner().equals(owner)&&v.station().equals(station)&&v.hull()==OrbitalShipyardTier.Hull.SHUTTLE
                &&drive(level,id)>0&&bank(level,id)>0&&transition(level,id,Phase.IN_SERVICE,Phase.CUSTOM);
    }
    public static void releaseHull(ServerLevel level,UUID id){transition(level,id,Phase.CUSTOM,Phase.IN_SERVICE);}
    private static boolean transition(ServerLevel level, UUID id, Phase from, Phase to) {
        var data = get(level);
        var vessel = data.vessels.get(id);
        if (vessel == null || vessel.phase() != from) return false;
        data.vessels.put(id, new Vessel(id, vessel.dimension(), vessel.anchor(), vessel.station(), vessel.owner(), vessel.body(),
                vessel.hull(), to));
        data.setDirty();
        return true;
    }

    private static OrbitalVessels load(CompoundTag root, HolderLookup.Provider registries) {
        var data = new OrbitalVessels();
        for(Tag entry:root.getList("Thrusters",Tag.TAG_COMPOUND)) {
            var row=(CompoundTag)entry;
            if(!row.hasUUID("Station"))continue;
            BlockPos[] sockets=new BlockPos[4];
            for(int i=0;i<4;i++)if(row.contains("P"+i))sockets[i]=BlockPos.of(row.getLong("P"+i));
            data.thrusters.put(row.getUUID("Station"),sockets);
        }
        for (Tag entry : root.getList("Vessels", Tag.TAG_COMPOUND)) {
            if (!(entry instanceof CompoundTag tag) || !tag.hasUUID("Id") || !tag.hasUUID("Station") || !tag.hasUUID("Owner")) continue;
            var dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
            if (dimension == null) continue;
            try {
                var vessel = new Vessel(tag.getUUID("Id"), dimension, BlockPos.of(tag.getLong("Anchor")),
                        tag.getUUID("Station"), tag.getUUID("Owner"),
                        tag.getString("Body"), OrbitalShipyardTier.Hull.valueOf(tag.getString("Hull")),
                        Phase.valueOf(tag.getString("Phase")));
                data.vessels.put(vessel.id(), vessel);
                int grade=tag.getInt("Drive");
                if(grade>0 && grade<=5){
                    data.drives.put(vessel.id(),grade);
                    data.banks.put(vessel.id(),Math.max(0,Math.min(4000,tag.getInt("Propulsion"))));
                }
            } catch (IllegalArgumentException ignored) {
                // An unknown hull or phase cannot be operated by this version.
            }
        }
        data.expeditions.read(root);
        return data;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        var list = new ListTag();
        var rcs = new ListTag();
        thrusters.forEach((id,ports)->{
            var row=new CompoundTag();
            row.putUUID("Station",id);
            for(int i=0;i<4;i++)if(ports[i]!=null)row.putLong("P"+i,ports[i].asLong());
            rcs.add(row);
        });
        root.put("Thrusters",rcs);
        for (var vessel : vessels.values()) {
            var tag = new CompoundTag();
            tag.putUUID("Id", vessel.id());
            tag.putInt("Drive",drives.getOrDefault(vessel.id(),0));
            tag.putInt("Propulsion",banks.getOrDefault(vessel.id(),0));
            tag.putString("Dimension", vessel.dimension().toString());
            tag.putLong("Anchor", vessel.anchor().asLong());
            tag.putUUID("Station", vessel.station());
            tag.putUUID("Owner", vessel.owner());
            tag.putString("Body", vessel.body());
            tag.putString("Hull", vessel.hull().name());
            tag.putString("Phase", vessel.phase().name());
            list.add(tag);
        }
        root.put("Vessels", list);
        expeditions.write(root);
        return root;
    }
}
