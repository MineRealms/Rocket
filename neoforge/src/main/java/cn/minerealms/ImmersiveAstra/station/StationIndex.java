package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Station ID is permanent. A pilot's home and temporary visit are independent of site ownership. */
final class StationIndex extends SavedData {
    static final int LIMIT = 16;
    private final Map<UUID,StationService> services = new LinkedHashMap<>();
    // Service credits and their ship identities are saved together.
    final Map<UUID, UUID> serviceReceipts = new LinkedHashMap<>();
    // A missing UUID is not evidence of decommissioning. Keep the final site
    // identity independently of the reusable allocation slot.
    private record Retirement(String body, BlockPos core) {}
    private final Map<UUID,Retirement> retired = new HashMap<>();
    private final Map<BlockPos,StationService> centers = new HashMap<>();
    private final Map<UUID,LinkedHashSet<UUID>> owners = new HashMap<>();
    private final Map<UUID,UUID> homes = new HashMap<>(), routes = new HashMap<>();
    // 256-block columns also index legacy 32-block cells without moving their structures.
    private final Map<Long,List<StationService>> nearby = new HashMap<>();
    private final BitSet slots = new BitSet();
    private final Map<Integer,StationService> regions = new HashMap<>();
    private static final net.minecraft.server.level.TicketType<UUID> ORBIT_TICKET =
            net.minecraft.server.level.TicketType.create("astra_station_orbit", Comparator.<UUID>naturalOrder(), 60);
    private int cursor;

    static StationIndex get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(StationIndex::new, StationIndex::load),
                "immersiveastra_s0_stations");
    }

    int count(UUID owner) { return owners.containsKey(owner) ? owners.get(owner).size() : 0; }
    StationService byId(UUID id) { return services.get(id); }
    BlockPos retiredCore(UUID id, String body) {
        var entry = retired.get(id);
        return entry != null && !services.containsKey(id) && entry.body.equals(body) ? entry.core : null;
    }
    StationService local(BlockPos center) { return centers.get(center); }
    List<StationService> all() { return List.copyOf(services.values()); }
    BlockPos owned(UUID player) {
        var s = service(player);
        return s == null ? null : s.center;
    }

    StationService service(UUID owner) {
        var selected = byId(homes.get(owner));
        if (selected != null && !selected.sealed && selected.owns(owner)) return selected;
        var ids = owners.get(owner);
        if (ids != null) for (UUID id : ids) {
            var s = services.get(id);
            if (!s.sealed && s.owns(owner)) return s;
        }
        return null;
    }

    private static long column(int x, int z) {
        return net.minecraft.world.level.ChunkPos.asLong(x,z);
    }

    private void locate(StationService s, boolean add) {
        if (add) centers.put(s.center,s);
        else centers.remove(s.center);
        int cx = s.center.getX() >> 8, cz = s.center.getZ() >> 8;
        for (int x=cx-1;x<=cx+1;x++) for (int z=cz-1;z<=cz+1;z++) {
            long key = column(x,z);
            if (add) nearby.computeIfAbsent(key,k -> new ArrayList<>()).add(s);
            else {
                var values = nearby.get(key);
                values.remove(s);
                if (values.isEmpty()) nearby.remove(key);
            }
        }
        int slot = StationRegions.legacySlotAt(s.center.getX(),s.center.getZ());
        if (slot >= 0) {
            if (add) slots.set(slot);
            else if (centers.keySet().stream().noneMatch(p -> StationRegions.legacySlotAt(p.getX(),p.getZ()) == slot))
                slots.clear(slot);
            if (s.region && s.center.equals(anchor(slot))) {
                if (add) regions.put(slot,s);
                else regions.remove(slot,s);
            }
        }
    }

    private List<StationService> nearby(BlockPos pos) {
        return nearby.getOrDefault(column(pos.getX() >> 8,pos.getZ() >> 8),List.of());
    }

    StationService wing(BlockPos pos) {
        for (var s : nearby(pos)) if (s.deck >= 0 && StationWing.contains(s,pos)) return s;
        return null;
    }

    StationService protectedSite(double x, double z) {
        var station = regions.get(StationRegions.allocationSlotAt(x,z));
        return station != null && area(station.center).contains(x,z) ? station : null;
    }

    static StationRegions.Area area(BlockPos center) {
        return new StationRegions.Area(center.getX(),center.getZ());
    }

    boolean hasClearance(BlockPos center) {
        var candidate = area(center);
        return centers.keySet().stream().allMatch(p -> candidate.hasClearance(area(p)));
    }

    static boolean fits(ServerLevel level, BlockPos center) {
        int radius = StationRegions.HALF_WIDTH;
        return level.getWorldBorder().isWithinBounds(center.offset(-radius,0,-radius))
                && level.getWorldBorder().isWithinBounds(center.offset(radius-1,0,radius-1));
    }

    static BlockPos anchor(int slot) {
        var r = StationRegions.at(slot);
        return new BlockPos(r.x()+16,144,r.z()+16);
    }

    BlockPos allocate(ServerLevel level) {
        for (int i=0; i<StationRegions.MAX_STATIONS; i++) {
            int slot = (cursor+i) % StationRegions.MAX_STATIONS;
            if (slots.get(slot)) continue;
            var p = anchor(slot);
            if (!fits(level,p) || !hasClearance(p)
                    || !cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.hasClearance(level,p)) continue;
            cursor = (slot+1) % StationRegions.MAX_STATIONS;
            return p;
        }
        return null;
    }

    void clearRoute(UUID pilot, UUID station) {
        if (routes.remove(pilot,station)) setDirty();
    }

    void home(UUID pilot) { routes.remove(pilot); setDirty(); }

    boolean select(UUID pilot, StationService s) {
        if (s == null || !s.dock(pilot)) return false;
        if (s.owns(pilot)) {
            homes.put(pilot,s.id);
            routes.remove(pilot);
        } else routes.put(pilot,s.id);
        setDirty();
        return true;
    }

    BlockPos destination(UUID pilot) {
        if (routes.containsKey(pilot)) {
            var target = byId(routes.get(pilot));
            if (target != null && target.dock(pilot)) return target.center;
            home(pilot);
        }
        return owned(pilot);
    }

    void tick(ServerLevel level) {
        for (var s : services.values()) {
            if (s.sealed) {
                if (s.cabins.job != null) s.cabins.stopUnattended(new CabinPlatform(level,s));
                continue;
            }
            if (s.orbit.moving()) {
                for (int x : new int[]{-1,1}) for (int z : new int[]{-1,1,17,33}) {
                    var chunk = new net.minecraft.world.level.ChunkPos(s.center.offset(x,0,z));
                    level.getChunkSource().addRegionTicket(ORBIT_TICKET,chunk,2,s.id);
                }
            }
            if (level.hasChunkAt(s.center)) s.tick(level);
            else if (s.cabins.job != null) s.cabins.stopUnattended(new CabinPlatform(level,s));
        }
    }

    private void add(StationService s) {
        if (services.containsKey(s.id) || centers.containsKey(s.center))
            throw new IllegalStateException("Duplicate station " + s.id + " at " + s.center);
        services.put(s.id,s);
        owners.computeIfAbsent(s.owner,k -> new LinkedHashSet<>()).add(s.id);
        locate(s,true);
    }

    boolean claim(UUID owner, BlockPos center) {
        return claim(owner, center, "earth");
    }

    boolean claim(UUID owner, BlockPos center, String body) {
        if (!cn.minerealms.ImmersiveAstra.core.station.StationBodies.valid(body)) return false;
        int slot = StationRegions.slotAt(center.getX(),center.getZ());
        if (slot < 0 || !center.equals(anchor(slot)) || count(owner) >= LIMIT || slots.get(slot) || !hasClearance(center)) return false;
        var s = new StationService(this,owner,UUID.randomUUID(),center);
        s.region = true;
        s.orbit.body = s.orbit.destination = body;
        add(s);
        return select(owner,s);
    }

    void move(StationService s, BlockPos center) {
        locate(s,false);
        s.center = center;
        s.region = true;
        locate(s,true);
        setDirty();
    }

    void invalidate(StationService s) {
        routes.values().removeIf(s.id::equals);
        homes.values().removeIf(s.id::equals);
        s.offeredTo = null;
        setDirty();
    }

    void transfer(StationService s, UUID next) {
        invalidate(s);
        owners.get(s.owner).remove(s.id);
        s.owner = next;
        s.team = null;
        s.teamOwned = false;
        s.roles.clear();
        owners.computeIfAbsent(next,k -> new LinkedHashSet<>()).add(s.id);
    }

    void retire(StationService s) {
        if (services.get(s.id) != s) return;
        invalidate(s);
        locate(s,false);
        services.remove(s.id);
        owners.get(s.owner).remove(s.id);
        retired.put(s.id, new Retirement("immersiveastra:" + s.orbitalBody(), s.core()));
    }

    static StationIndex load(CompoundTag tag, HolderLookup.Provider registries) {
        var index = new StationIndex();
        for (Tag row : tag.getList("ServiceReceipts", Tag.TAG_COMPOUND)) {
            var receipt = (CompoundTag) row;
            if (receipt.hasUUID("Ship") && receipt.hasUUID("Owner"))
                index.serviceReceipts.putIfAbsent(receipt.getUUID("Ship"), receipt.getUUID("Owner"));
        }
        index.cursor = Math.floorMod(tag.getInt("NextSlot"),StationRegions.MAX_STATIONS);
        for (Tag row : tag.getList("Stations",Tag.TAG_COMPOUND)) {
            CompoundTag record = (CompoundTag) row;
            if (!record.hasUUID("Owner") || !record.contains("Center",Tag.TAG_LONG))
                throw new IllegalStateException("Missing station identity");
            UUID owner = record.getUUID("Owner");
            BlockPos center = BlockPos.of(record.getLong("Center"));
            UUID id = record.hasUUID("Id") ? record.getUUID("Id")
                    : UUID.nameUUIDFromBytes((owner + "/" + center.asLong()).getBytes(StandardCharsets.UTF_8));
            var s = new StationService(index,owner,id,center);
            s.load(record);
            s.region = record.getBoolean("Region");
            index.add(s);
        }
        for (Tag row : tag.getList("RetiredStations",Tag.TAG_COMPOUND)) {
            var record = (CompoundTag) row;
            if (!record.hasUUID("Id") || !record.contains("Core",Tag.TAG_LONG)
                    || !record.contains("Body",Tag.TAG_STRING) || record.getString("Body").isBlank()) continue;
            var id = record.getUUID("Id");
            if (!index.services.containsKey(id))
                index.retired.put(id, new Retirement(record.getString("Body"), BlockPos.of(record.getLong("Core"))));
        }
        for (Tag row : tag.getList("Routes",Tag.TAG_COMPOUND)) {
            var route = (CompoundTag) row;
            if (!route.hasUUID("Pilot")) continue;
            var pilot = route.getUUID("Pilot");
            if (route.hasUUID("Home")) index.homes.put(pilot,route.getUUID("Home"));
            if (route.hasUUID("Station")) index.routes.put(pilot,route.getUUID("Station"));
            else if (route.hasUUID("Target")) {
                // Old targets were owner UUIDs. Keep their original station ID.
                var previous = index.owners.get(route.getUUID("Target"));
                if (previous != null) index.routes.put(pilot,previous.getFirst());
            }
        }
        return index;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var receipts = new ListTag();
        serviceReceipts.forEach((ship, owner) -> {
            var row = new CompoundTag();
            row.putUUID("Ship", ship);
            row.putUUID("Owner", owner);
            receipts.add(row);
        });
        tag.put("ServiceReceipts", receipts);
        tag.putInt("NextSlot",cursor);
        var rows = new ListTag();
        for (var s : services.values()) {
            var row = new CompoundTag();
            row.putUUID("Id",s.id);
            row.putUUID("Owner",s.owner);
            row.putLong("Center",s.center.asLong());
            row.putBoolean("Region",s.region);
            s.save(row);
            rows.add(row);
        }
        tag.put("Stations",rows);
        var history = new ListTag();
        retired.forEach((id, site) -> {
            var row = new CompoundTag();
            row.putUUID("Id",id);
            row.putString("Body",site.body);
            row.putLong("Core",site.core.asLong());
            history.add(row);
        });
        tag.put("RetiredStations",history);
        var targets = new ListTag();
        var pilots = new HashSet<>(homes.keySet());
        pilots.addAll(routes.keySet());
        for (UUID pilot : pilots) {
            var row = new CompoundTag();
            row.putUUID("Pilot",pilot);
            if (homes.containsKey(pilot)) row.putUUID("Home",homes.get(pilot));
            if (routes.containsKey(pilot)) row.putUUID("Station",routes.get(pilot));
            targets.add(row);
        }
        tag.put("Routes",targets);
        return tag;
    }
}
