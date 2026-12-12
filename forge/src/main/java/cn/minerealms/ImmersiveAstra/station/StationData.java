package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** One authority for physical stations and their virtual orbit. No provider classes enter saves. */
public final class StationData extends SavedData {
    public enum Role { VISITOR, CREW, ENGINEER, CARGO }
    public enum Status { RESERVED, BUILDING, READY, DAMAGED }
    public enum Travel { IDLE, DEPARTURE_BURN, TRANSFER_COAST, APPROACH, CAPTURE_BURN }
    public static final class Station {
        public UUID id,owner,mission,delivery,lander;
        public String name,body="earth",destination="earth",failure="";
        public int slot,cursor;
        private StationLayout layout = StationLayout.PHASED;
        int completedDecks, expansionJob, expansionCursor;
        int industrialHeat, radiatorCount, busCount, gravityMode, gravityRadius = 1;
        int busDraw;
        long gravityPowerTick = Long.MIN_VALUE;
        final java.util.List<StationAnnex> annexes = new ArrayList<>();
        public Status status=Status.RESERVED;
        public Travel travel=Travel.IDLE;
        public double phaseSeconds,journeySeconds,propellantUsed,energy=0,oxygen=0,absorber=0;
        public double fuel,oxidizer;
        public boolean commissioned;
        public boolean berthGuide, lunarCollar;
        private boolean elevator;
        private boolean heavyElevator;
        private BlockPos elevatorGround;
        private final Set<UUID> elevatorGuests=new HashSet<>();
        private UUID sharedTeam;
        private final Map<UUID, EnumSet<Role>> grants = new HashMap<>();
        public long revision=1;
        public CompoundTag escrow=new CompoundTag();
        CompoundTag constructionShipment=new CompoundTag();
        UUID shipmentCraft;
        final Set<UUID> partialDeliveries=new HashSet<>();
        public final Set<UUID> docked=new HashSet<>();
        private final Map<UUID,Double> dockedMasses=new HashMap<>();
        public void dock(UUID ship,double mass){docked.add(ship);dockedMasses.put(ship,mass);}
        public void undock(UUID ship){docked.remove(ship);dockedMasses.remove(ship);}
        public double dockedMass(){return docked.stream().mapToDouble(ship->dockedMasses.getOrDefault(ship,HvVehicle.C20.payloadMass)).sum();}
        public BlockPos anchor(){var r=StationRegions.at(slot);return new BlockPos(r.x(),128,r.z());}
        public boolean owns(UUID actor){return owner.equals(actor);}
        public UUID sharedTeam() { return sharedTeam; }
        public Set<Role> roles(UUID actor) { return grants.containsKey(actor) ? Set.copyOf(grants.get(actor)) : Set.of(); }
        private boolean granted(UUID actor, Role role) {
            var roles = grants.get(actor);
            return roles != null && roles.contains(role);
        }
        private boolean sharedCrew(UUID actor) {
            return sharedTeam != null && StationParty.contains(owner, sharedTeam, actor);
        }
        public boolean accessible(UUID actor) {
            return owns(actor) || (elevator ? elevatorGuests.contains(actor) : grants.containsKey(actor) || sharedCrew(actor));
        }
        public boolean canDock(UUID actor) {
            return owns(actor) || !elevator && (granted(actor, Role.CREW) || sharedCrew(actor));
        }
        public boolean canAdjustLighting(UUID actor) { return canBuild(actor) || canDock(actor); }
        public boolean canBuild(UUID actor) { return owns(actor) || !elevator && granted(actor, Role.ENGINEER); }
        public boolean canAccessCargo(UUID actor) { return owns(actor) || !elevator && granted(actor, Role.CARGO); }
        Set<UUID> visitors() {
            var visitors = new HashSet<>(elevator ? elevatorGuests : grants.keySet());
            visitors.add(owner);
            return visitors;
        }
        public Set<UUID> elevatorGuests(){return Set.copyOf(elevatorGuests);}
        public boolean contains(double x,double z){return StationRegions.at(slot).contains(x,z);}
        public boolean orbiting(String b){return body.equals(b)&&travel==Travel.IDLE;}
        public boolean isElevator(){return elevator;}
        public boolean isHeavyElevator(){return elevator&&heavyElevator;}
        public BlockPos elevatorGround(){return elevatorGround;}
        public boolean canVisit(){return elevator?elevatorGround!=null:status==Status.READY;}
        public BlockPos core(){return anchor().offset(1,1,0);}
        StationLayout layout() { return layout; }
        public boolean cylindrical() { return layout.cylindrical(); }
        public boolean stacked() { return layout.stacked(); }
        boolean phased() { return layout == StationLayout.PHASED && !isElevator(); }
        boolean hasDeck(int deck) { return !phased() || completedDecks >= deck; }
        public net.minecraft.world.phys.Vec3 berth(){
            return net.minecraft.world.phys.Vec3.atBottomCenterOf(isHeavyElevator()
                    ? anchor().offset(0,26,-116) : elevator ? anchor().offset(0,1,-24) : anchor().offset(2,1,stacked() ? -7 : -4));
        }
        public net.minecraft.world.phys.Vec3 approach(){return berth().add(0,12,-180);}
        CompoundTag clientSummary(){
            CompoundTag t=new CompoundTag();t.putUUID("Id",id);t.putUUID("Owner",owner);t.putString("Name",name);t.putInt("Slot",slot);t.putInt("Cursor",cursor);t.putString("Status",status.name());t.putString("Body",body);t.putString("Destination",destination);t.putString("Travel",travel.name());t.putDouble("PhaseSeconds",phaseSeconds);t.putDouble("JourneySeconds",journeySeconds);t.putDouble("Used",propellantUsed);t.putDouble("Energy",energy);t.putDouble("Oxygen",oxygen);t.putDouble("Absorber",absorber);t.putBoolean("Commissioned",commissioned);t.putLong("Revision",revision);t.putString("Failure",failure);if(mission!=null)t.putUUID("Mission",mission);if(delivery!=null)t.putUUID("Delivery",delivery);
            t.putBoolean("CylindricalHull", cylindrical());
            t.putInt("HullLayout", layout.id);
            t.putInt("CompletedDecks", completedDecks);
            t.putDouble("Fuel",fuel);t.putDouble("Oxidizer",oxidizer);
            if(lander!=null)t.putUUID("Lander",lander);
            if(elevator)t.putBoolean("Elevator",true);
            if(heavyElevator)t.putBoolean("HeavyElevator",true);
            if(elevatorGround!=null)t.putLong("ElevatorGround",elevatorGround.asLong());
            return t;
        }
        public CompoundTag save(){
            CompoundTag t=clientSummary();
            t.putInt("ExpansionJob", expansionJob);
            t.putInt("ExpansionCursor", expansionCursor);
            t.putInt("IndustrialHeat", industrialHeat);
            t.putInt("GravityMode", gravityMode);
            t.putInt("GravityRadius", gravityRadius);
            t.putBoolean("BerthGuide", berthGuide);
            t.putBoolean("LunarCollar", lunarCollar);
            ListTag wings = new ListTag();
            for (var annex : annexes) wings.add(annex.save());
            t.put("Annexes", wings);
            if (sharedTeam != null) t.putUUID("SharedParty", sharedTeam);
            var permissions = new ListTag();
            grants.forEach((player, roles) -> {
                var entry = new CompoundTag();
                entry.putUUID("Player", player);
                for (Role role : roles) entry.putBoolean(role.name(), true);
                permissions.add(entry);
            });
            t.put("StationGrants", permissions);
            t.put("Escrow",escrow.copy());
            t.put("ConstructionShipment",constructionShipment.copy());
            if(shipmentCraft!=null)t.putUUID("ShipmentCraft",shipmentCraft);
            ListTag deliveries=new ListTag();for(UUID id:partialDeliveries){CompoundTag receipt=new CompoundTag();receipt.putUUID("Id",id);deliveries.add(receipt);}
            t.put("PartialDeliveries",deliveries);
            if(!elevatorGuests.isEmpty()){
                ListTag guests=new ListTag();
                for(UUID guest:elevatorGuests)guests.add(NbtUtils.createUUID(guest));
                t.put("ElevatorGuests",guests);
            }
            ListTag ships=new ListTag();for(UUID ship:docked){CompoundTag s=new CompoundTag();s.putUUID("Id",ship);if(dockedMasses.containsKey(ship))s.putDouble("Mass",dockedMasses.get(ship));ships.add(s);}t.put("Docked",ships);return t;
        }
        static Station load(CompoundTag t){
            Station s=new Station();s.id=t.getUUID("Id");s.owner=t.getUUID("Owner");s.name=t.getString("Name");s.slot=t.getInt("Slot");StationRegions.at(s.slot);s.cursor=t.getInt("Cursor");s.status=Status.valueOf(t.getString("Status"));s.body=t.getString("Body");s.destination=t.getString("Destination");s.travel=Travel.valueOf(t.getString("Travel"));s.phaseSeconds=t.getDouble("PhaseSeconds");s.journeySeconds=t.getDouble("JourneySeconds");s.propellantUsed=t.getDouble("Used");s.energy=t.getDouble("Energy");s.oxygen=t.getDouble("Oxygen");s.absorber=t.getDouble("Absorber");s.fuel=t.getInt("Fuel");s.oxidizer=t.getInt("Oxidizer");s.commissioned=t.getBoolean("Commissioned");s.revision=t.getLong("Revision");s.failure=t.getString("Failure");s.escrow=t.getCompound("Escrow");s.mission=t.hasUUID("Mission")?t.getUUID("Mission"):null;s.delivery=t.hasUUID("Delivery")?t.getUUID("Delivery"):null;
            for(Tag v:t.getList("Docked",Tag.TAG_COMPOUND)){
                CompoundTag ship=(CompoundTag)v;double mass=ship.getDouble("Mass");UUID id=ship.getUUID("Id");
                if(mass>0&&Double.isFinite(mass))s.dock(id,mass);else s.docked.add(id);
            }
            s.fuel=t.getDouble("Fuel");s.oxidizer=t.getDouble("Oxidizer");
            s.constructionShipment=t.getCompound("ConstructionShipment");
            s.shipmentCraft=t.hasUUID("ShipmentCraft")?t.getUUID("ShipmentCraft"):null;
            for(Tag receipt:t.getList("PartialDeliveries",Tag.TAG_COMPOUND))s.partialDeliveries.add(((CompoundTag)receipt).getUUID("Id"));
            // Old RESERVED stations stored prepared cargo in escrow before the first arrival.
            // A saved station's construction cursor and escrow are tied to its original block order.
            s.layout = t.contains("HullLayout", Tag.TAG_INT) ? StationLayout.byId(t.getInt("HullLayout"))
                    : t.getBoolean("CylindricalHull") ? StationLayout.CYLINDRICAL : StationLayout.LEGACY;
            s.completedDecks = t.getInt("CompletedDecks");
            s.lunarCollar = t.getBoolean("LunarCollar");
            s.expansionJob = t.getInt("ExpansionJob");
            s.expansionCursor = t.getInt("ExpansionCursor");
            s.industrialHeat = t.getInt("IndustrialHeat");
            s.gravityMode = t.getInt("GravityMode");
            s.gravityRadius = t.contains("GravityRadius") ? t.getInt("GravityRadius") : 1;
            s.berthGuide = t.getBoolean("BerthGuide");
            for (Tag wing : t.getList("Annexes", Tag.TAG_COMPOUND)) s.annexes.add(StationAnnex.load((CompoundTag) wing));
            if (s.completedDecks < 0 || s.completedDecks > 2 || s.expansionJob < 0 || s.expansionJob > 2
                    || s.expansionCursor < 0 || s.industrialHeat < 0 || s.gravityMode < 0 || s.gravityMode > 3
                    || s.gravityRadius < 0 || s.gravityRadius > 2 || s.annexes.size() > 8) {
                throw new IllegalStateException("Invalid S-0 systems data");
            }
            if(s.status==Status.RESERVED&&!t.contains("ConstructionShipment",Tag.TAG_COMPOUND)){
                s.constructionShipment=s.escrow;s.escrow=new CompoundTag();s.shipmentCraft=s.delivery;
            }
            s.lander=t.hasUUID("Lander")?t.getUUID("Lander"):null;
            s.elevator=t.getBoolean("Elevator");
            if (!s.elevator) {
                s.sharedTeam = t.hasUUID("SharedParty") ? t.getUUID("SharedParty") : null;
                for (Tag value : t.getList("StationGrants", Tag.TAG_COMPOUND)) {
                    var entry = (CompoundTag) value;
                    if (!entry.hasUUID("Player")) continue;
                    var roles = EnumSet.noneOf(Role.class);
                    for (Role role : Role.values()) if (entry.getBoolean(role.name())) roles.add(role);
                    if (!roles.isEmpty()) s.grants.put(entry.getUUID("Player"), roles);
                }
            }
            s.heavyElevator=s.elevator&&t.getBoolean("HeavyElevator");
            if(s.elevator&&t.contains("ElevatorGround",Tag.TAG_LONG))
                s.elevatorGround=BlockPos.of(t.getLong("ElevatorGround"));
            if(s.elevator)for(Tag guest:t.getList("ElevatorGuests",Tag.TAG_INT_ARRAY))s.elevatorGuests.add(NbtUtils.loadUUID(guest));
            if(s.cursor<0||s.fuel<0||s.oxidizer<0||s.energy<0||s.oxygen<0||s.absorber<0||!Double.isFinite(s.fuel+s.oxidizer+s.energy+s.oxygen+s.absorber+s.phaseSeconds+s.journeySeconds+s.propellantUsed)||!Set.of("earth","moon").contains(s.body)||!Set.of("earth","moon").contains(s.destination))throw new IllegalStateException("Invalid station save");return s;
        }
    }
    private final Map<UUID,Station> stations=new LinkedHashMap<>();
    private final Map<Integer,Station> stationsBySlot=new HashMap<>();
    private int nextSlot;
    private int reservationVersion;
    public static StationData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(StationData::load,StationData::new,"immersiveastra_player_stations");}
    public Collection<Station> all(){return Collections.unmodifiableCollection(stations.values());}
    public Station station(UUID id){return stations.get(id);}
    public Station at(double x,double z){return stationsBySlot.get(StationRegions.slotAt(x,z));}
    int reservationVersion(){return reservationVersion;}
    public List<Station> owned(UUID actor){return stations.values().stream().filter(s->s.owns(actor)).toList();}
    public Station reserve(UUID actor,String name){
        if(actor==null||name==null||name.isBlank()||name.length()>40
                ||owned(actor).stream().filter(s->!s.elevator||s.elevatorGround!=null).count()>=16)
            throw new IllegalArgumentException("站点数量或名称无效");
        StationRegions.at(nextSlot);Station s=new Station();s.id=UUID.randomUUID();s.owner=actor;s.name=name;s.slot=nextSlot++;stations.put(s.id,s);stationsBySlot.put(s.slot,s);reservationVersion++;setDirty();return s;
    }
    public Station elevatorAt(BlockPos ground){
        return stations.values().stream().filter(s->ground.equals(s.elevatorGround)).findFirst().orElse(null);
    }
    public Station reserveElevator(UUID actor,BlockPos ground){
        return reserveElevator(actor,ground,false);
    }
    public Station reserveElevator(UUID actor,BlockPos ground,boolean heavy){
        var existing=elevatorAt(ground);
        if(existing!=null){
            if(!existing.owns(actor))throw new IllegalArgumentException("该电梯已有所有者");
            if(existing.isHeavyElevator()!=heavy)throw new IllegalArgumentException("地面主控型号与已登记线路不符");
            return existing;
        }
        for(var station:stations.values()){
            if(station.elevatorGround==null)continue;
            long dx=(long)ground.getX()-station.elevatorGround.getX();
            long dz=(long)ground.getZ()-station.elevatorGround.getZ();
            if(dx*dx+dz*dz<=1024L*1024L)throw new IllegalArgumentException("太空电梯之间须相距 1024 格以上");
        }
        var station=reserve(actor,"太空电梯 "+ground.getX()+" / "+ground.getZ());
        station.elevator=true;
        station.heavyElevator=heavy;
        station.elevatorGround=ground.immutable();
        setDirty();
        return station;
    }
    public void retireElevator(Station station){
        if(station.elevatorGround==null)return;
        station.elevatorGround=null;
        station.status=Status.DAMAGED;
        station.revision++;
        setDirty();
    }

    public boolean setTeamSharing(Station station, UUID actor, boolean enabled) {
        if (station.isElevator() || !station.owns(actor)) return false;
        UUID team = enabled ? StationParty.id(actor) : null;
        if ((enabled && team == null) || Objects.equals(team, station.sharedTeam)) return false;
        station.sharedTeam = team;
        accessChanged(station);
        return true;
    }

    public boolean setRole(Station station, UUID actor, UUID guest, Role role, boolean enabled) {
        if (station.isElevator() || !station.owns(actor) || guest == null || station.owns(guest)) return false;
        var roles = station.grants.get(guest);
        if (enabled) {
            if (roles == null) roles = station.grants.computeIfAbsent(guest, id -> EnumSet.noneOf(Role.class));
            if (!roles.add(role)) return false;
        } else {
            if (roles == null || !roles.remove(role)) return false;
            if (roles.isEmpty()) station.grants.remove(guest);
        }
        accessChanged(station);
        return true;
    }

    private void accessChanged(Station station) {
        station.revision++;
        reservationVersion++;
        setDirty();
    }

    public boolean setElevatorAccess(Station station,UUID actor,UUID guest,boolean allowed){
        if(!station.isElevator()||!station.owns(actor)||station.owns(guest))return false;
        boolean changed=allowed?station.elevatorGuests.add(guest):station.elevatorGuests.remove(guest);
        if(changed){station.revision++;reservationVersion++;setDirty();}
        return changed;
    }
    private static StationData load(CompoundTag root){
        if(root.getInt("Schema")!=1||root.getInt("RegionChunks")!=StationRegions.REGION_CHUNKS)throw new IllegalStateException("Station allocation migration required");
        StationData data=new StationData();data.nextSlot=root.getInt("NextSlot");
        if(data.nextSlot<0||data.nextSlot>StationRegions.MAX_STATIONS)throw new IllegalStateException("Invalid next station slot");
        for(Tag v:root.getList("Stations",Tag.TAG_COMPOUND)){
            Station s=Station.load((CompoundTag)v);
            if(s.slot>=data.nextSlot||data.stationsBySlot.putIfAbsent(s.slot,s)!=null||data.stations.putIfAbsent(s.id,s)!=null)
                throw new IllegalStateException("Duplicate station allocation");
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root){root.putInt("Schema",1);root.putInt("RegionChunks",StationRegions.REGION_CHUNKS);root.putInt("NextSlot",nextSlot);ListTag list=new ListTag();for(Station s:stations.values())list.add(s.save());root.put("Stations",list);return root;}
}
