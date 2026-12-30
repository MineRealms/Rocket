package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** One authority for physical stations and their virtual orbit. No provider classes enter saves. */
public final class StationData extends SavedData {
    public enum Role { VISITOR, CREW, ENGINEER, CARGO }
    public enum Status { RESERVED, BUILDING, READY, DAMAGED }
    public enum Travel { IDLE, DEPARTURE_BURN, TRANSFER_COAST, APPROACH, CAPTURE_BURN }
    public static final class Station {
        final CabinYard cabins = new CabinYard();
        public long constructionMetric(String key){return cabins.reading(key);}
        final StationRisk.State risk = new StationRisk.State();
        int capacity(){return cabins.capacity(8_000_000,annexes);}
        public UUID id,owner,mission,delivery,lander;
        public boolean archived, retired, teamOwned;
        private BlockPos retiredGround;
        boolean pristine;
        private StationData ledger;
        void wake() {
            if (ledger != null && !archived) ledger.active.add(this);
        }
        UUID offeredTo;
        long offerExpires;
        long offerRevision;
        public String specialization = "general";
        public String label() { return name + " [IA-" + (slot + 1) + "]"; }
        public Component displayLabel() {
            if (isElevator() && elevatorGround != null) {
                String coords = elevatorGround.getX() + " / " + elevatorGround.getZ();
                // Old saves kept the Chinese display name in the station record.
                if (name.equals("EL " + coords) || name.equals("太空电梯 " + coords))
                    return Component.translatable("ia.outreach.lift.name", coords).append(" [IA-" + (slot + 1) + "]");
            }
            return Component.literal(label());
        }
        void completeRefit(int decks) {
            layout = StationLayout.PHASED;
            openPassages = true;
            // StationRefit builds the current template and charges its current bill.
            compositeShell = true;
            solarPedestals = true;
            completedDecks = decks;
            cursor = StationTemplate.cells(this).size();
            revision++;
        }
        public String name,body="earth",destination="earth",failure="";
        public int slot,cursor;
        private StationLayout layout = StationLayout.PHASED;
        boolean openPassages = true;
        // A shipment already in flight retains the exact bill used when it was packed.
        boolean compositeShell = true;
        // Preserve installed hardware and the manifest of any shipment already in flight.
        boolean solarPedestals = true;
        int completedDecks, expansionJob, expansionCursor;
        int industrialHeat, radiatorCount, busCount, gravityMode, gravityRadius = 1;
        int busDraw;
        long gravityPowerTick = Long.MIN_VALUE;
        final java.util.List<StationAnnex> annexes = new ArrayList<>();
        public Status status=Status.RESERVED;
        public Travel travel=Travel.IDLE;
        public int driveTier;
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
        public boolean owns(UUID actor) {
            return owner.equals(actor) && (!teamOwned || actor.equals(StationParty.leader(sharedTeam)));
        }
        public UUID sharedTeam() { return sharedTeam; }
        public Set<Role> roles(UUID actor) { return grants.containsKey(actor) ? Set.copyOf(grants.get(actor)) : Set.of(); }
        private boolean granted(UUID actor, Role role) {
            var roles = grants.get(actor);
            return roles != null && roles.contains(role);
        }
        private boolean sharedCrew(UUID actor) {
            return StationParty.contains(sharedTeam,actor);
        }
        public boolean accessible(UUID actor) {
            if (archived) return false;
            return owns(actor) || (elevator ? elevatorGuests.contains(actor) : grants.containsKey(actor) || sharedCrew(actor));
        }
        public boolean canDock(UUID actor) {
            if (archived) return false;
            return owns(actor) || !elevator && (granted(actor, Role.CREW) || sharedCrew(actor));
        }
        public boolean canAdjustLighting(UUID actor) { return canBuild(actor) || canDock(actor); }
        public boolean canBuild(UUID actor) { if (archived) return false; return owns(actor) || !elevator && granted(actor, Role.ENGINEER); }
        public boolean canAccessCargo(UUID actor) { if (archived) return false; return owns(actor) || !elevator && granted(actor, Role.CARGO); }
        Set<UUID> visitors() {
            if (archived) return new HashSet<>();
            var visitors = new HashSet<>(elevator ? elevatorGuests : grants.keySet());
            if (owns(owner)) visitors.add(owner);
            return visitors;
        }
        public Set<UUID> elevatorGuests(){return Set.copyOf(elevatorGuests);}
        public boolean contains(double x,double z){return StationRegions.at(slot).contains(x,z);}
        public boolean orbiting(String b){return !archived&&body.equals(b)&&travel==Travel.IDLE;}
        public boolean isElevator(){return elevator;}
        public boolean isHeavyElevator(){return elevator&&heavyElevator;}
        public BlockPos elevatorGround(){return elevatorGround;}
        public boolean canVisit(){if(archived)return false;return elevator?elevatorGround!=null:status==Status.READY;}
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
            CompoundTag t=new CompoundTag();t.putUUID("Id",id);t.putUUID("Owner",owner);t.putString("Name",name);t.putInt("Slot",slot);t.putInt("Cursor",cursor);t.putString("Status",status.name());t.putString("Body",body);t.putString("Destination",destination);t.putString("Travel",travel.name());t.putInt("DriveTier",driveTier);t.putDouble("PhaseSeconds",phaseSeconds);t.putDouble("JourneySeconds",journeySeconds);t.putDouble("Used",propellantUsed);t.putDouble("Energy",energy);t.putDouble("Oxygen",oxygen);t.putDouble("Absorber",absorber);t.putBoolean("Commissioned",commissioned);t.putLong("Revision",revision);t.putString("Failure",failure);if(mission!=null)t.putUUID("Mission",mission);if(delivery!=null)t.putUUID("Delivery",delivery);
            t.putBoolean("Pristine", pristine);
            t.putBoolean("Archived", archived);
            t.putBoolean("Retired", retired);
            t.putBoolean("TeamOwned", teamOwned);
            t.putString("Specialization", specialization);
            t.putBoolean("CylindricalHull", cylindrical());
            t.putInt("HullLayout", layout.id);
            t.putBoolean("OpenPassages", openPassages);
            t.putBoolean("CompositeShell", compositeShell);
            t.putBoolean("SolarPedestals",solarPedestals);
            t.putInt("CompletedDecks", completedDecks);
            t.putDouble("Fuel",fuel);t.putDouble("Oxidizer",oxidizer);
            if(lander!=null)t.putUUID("Lander",lander);
            if(elevator)t.putBoolean("Elevator",true);
            if(heavyElevator)t.putBoolean("HeavyElevator",true);
            if(elevatorGround!=null)t.putLong("ElevatorGround",elevatorGround.asLong());
            if(retiredGround!=null)t.putLong("RetiredGround",retiredGround.asLong());
            return t;
        }
        public CompoundTag save(){
            CompoundTag t=clientSummary();
            t.put("OrbitalRisk", risk.save());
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
            cabins.save(t);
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
            Station s=new Station();s.id=t.getUUID("Id");s.owner=t.getUUID("Owner");s.name=t.getString("Name");s.slot=t.getInt("Slot");StationRegions.at(s.slot);s.cursor=t.getInt("Cursor");s.status=Status.valueOf(t.getString("Status"));s.body=t.getString("Body");s.destination=t.getString("Destination");s.travel=Travel.valueOf(t.getString("Travel"));s.phaseSeconds=t.getDouble("PhaseSeconds");s.journeySeconds=t.getDouble("JourneySeconds");s.driveTier=Math.max(0,Math.min(3,t.getInt("DriveTier")));
            if(!t.contains("DriveTier") && s.travel!=Travel.IDLE){
                if(s.travel==Travel.TRANSFER_COAST)s.phaseSeconds*=55d/180;
                if(s.travel==Travel.APPROACH)s.phaseSeconds*=.5;
                s.journeySeconds=s.phaseSeconds+switch(s.travel){
                    case TRANSFER_COAST -> 25; case APPROACH -> 80; case CAPTURE_BURN -> 100; default -> 0;
                };
            }
            s.propellantUsed=t.getDouble("Used");s.energy=t.getDouble("Energy");s.oxygen=t.getDouble("Oxygen");s.absorber=t.getDouble("Absorber");s.fuel=t.getInt("Fuel");s.oxidizer=t.getInt("Oxidizer");s.commissioned=t.getBoolean("Commissioned");s.revision=t.getLong("Revision");s.failure=t.getString("Failure");s.escrow=t.getCompound("Escrow");s.mission=t.hasUUID("Mission")?t.getUUID("Mission"):null;s.delivery=t.hasUUID("Delivery")?t.getUUID("Delivery"):null;
            boolean fromAlfheim = cn.minerealms.ImmersiveAstra.core.station.StationBodies.isAlfheim(s.body);
            if (fromAlfheim) s.body = "earth";
            if (fromAlfheim || cn.minerealms.ImmersiveAstra.core.station.StationBodies.isAlfheim(s.destination)) {
                s.destination = s.body;
                s.travel = Travel.IDLE;
                s.phaseSeconds = s.journeySeconds = 0;
            }
            s.risk.load(t.getCompound("OrbitalRisk"));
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
            s.openPassages = t.getBoolean("OpenPassages");
            s.solarPedestals = t.getBoolean("SolarPedestals");
            s.compositeShell = t.contains("CompositeShell") ? t.getBoolean("CompositeShell")
                    : s.status != Status.BUILDING && s.delivery == null && s.shipmentCraft == null
                    && s.escrow.getList("Items", Tag.TAG_COMPOUND).isEmpty()
                    && s.constructionShipment.getList("Items", Tag.TAG_COMPOUND).isEmpty();
            s.pristine = t.getBoolean("Pristine");
            s.retired = t.getBoolean("Retired");
            s.archived = s.retired || t.getBoolean("Archived");
            s.specialization = t.contains("Specialization", Tag.TAG_STRING) ? t.getString("Specialization") : "general";
            s.completedDecks = t.getInt("CompletedDecks");
            s.lunarCollar = t.getBoolean("LunarCollar");
            s.expansionJob = t.getInt("ExpansionJob");
            s.expansionCursor = t.getInt("ExpansionCursor");
            s.industrialHeat = t.getInt("IndustrialHeat");
            s.gravityMode = t.getInt("GravityMode");
            s.gravityRadius = t.contains("GravityRadius") ? t.getInt("GravityRadius") : 1;
            s.berthGuide = t.getBoolean("BerthGuide");
            s.cabins.load(t);
            for (Tag wing : t.getList("Annexes", Tag.TAG_COMPOUND)) s.annexes.add(StationAnnex.load((CompoundTag) wing));
            if (s.completedDecks < 0 || s.completedDecks > 2 || s.expansionJob < 0 || s.expansionJob > 2
                    || s.expansionCursor < 0 || s.industrialHeat < 0 || s.gravityMode < 0 || s.gravityMode > 3
                    || s.gravityRadius < 0 || s.gravityRadius > 2 || s.annexes.size() > 32) {
                throw new IllegalStateException("Invalid S-0 systems data");
            }
            if(s.status==Status.RESERVED&&!t.contains("ConstructionShipment",Tag.TAG_COMPOUND)){
                s.constructionShipment=s.escrow;s.escrow=new CompoundTag();s.shipmentCraft=s.delivery;
            }
            s.lander=t.hasUUID("Lander")?t.getUUID("Lander"):null;
            s.elevator=t.getBoolean("Elevator");
            if (!s.elevator) {
                s.sharedTeam = t.hasUUID("SharedParty") ? t.getUUID("SharedParty") : null;
                s.teamOwned = s.sharedTeam != null && t.getBoolean("TeamOwned");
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
            if (s.elevator && s.retired && t.contains("RetiredGround", Tag.TAG_LONG))
                s.retiredGround = BlockPos.of(t.getLong("RetiredGround"));
            if(s.elevator)for(Tag guest:t.getList("ElevatorGuests",Tag.TAG_INT_ARRAY))s.elevatorGuests.add(NbtUtils.loadUUID(guest));
            if(s.cursor<0||s.fuel<0||s.oxidizer<0||s.energy<0||s.oxygen<0||s.absorber<0||!Double.isFinite(s.fuel+s.oxidizer+s.energy+s.oxygen+s.absorber+s.phaseSeconds+s.journeySeconds+s.propellantUsed)||!cn.minerealms.ImmersiveAstra.core.station.StationBodies.valid(s.body)||!cn.minerealms.ImmersiveAstra.core.station.StationBodies.valid(s.destination))throw new IllegalStateException("Invalid station save");return s;
        }
    }
    private final Map<UUID,Station> stations=new LinkedHashMap<>();
    private final Map<Integer,Station> stationsBySlot=new HashMap<>();
    private final Map<UUID, Set<Station>> byOwner = new HashMap<>();
    private final Set<Station> active = new LinkedHashSet<>();
    Collection<Station> tickSet(boolean sweep) { return sweep ? all() : List.copyOf(active); }
    void sleep(Station s) { active.remove(s); }
    private final Set<Station> teamStations = new HashSet<>();
    private final Set<Station> elevators = new LinkedHashSet<>();
    // Only never-built, never-entered reservations may return to the allocator.
    private final NavigableSet<Integer> freeSlots = new TreeSet<>();
    private final Map<UUID, UUID> selected = new HashMap<>();
    private int nextSlot;
    private int reservationVersion;
    public Collection<Station> elevators() { return Collections.unmodifiableCollection(elevators); }
    private void index(Station s) {
        byOwner.computeIfAbsent(s.owner, id -> new LinkedHashSet<>()).add(s);
        s.ledger = this;
        if (s.industrialHeat > 0 || s.travel != Travel.IDLE || s.status == Status.BUILDING || s.expansionJob != 0) s.wake();
        if (s.teamOwned) teamStations.add(s);
        if (s.isElevator() && s.elevatorGround != null) elevators.add(s);
    }
    public UUID selected(UUID player) {
        var station = station(selected.get(player));
        return station != null && station.canDock(player) && station.canVisit() && station.orbiting("earth") ? station.id : null;
    }
    public boolean select(UUID player, Station station) {
        if (station == null || station.isElevator() || !station.canDock(player)
                || !station.canVisit() || !station.orbiting("earth")) return false;
        selected.put(player, station.id);
        setDirty();
        return true;
    }
    public UUID takeSelection(UUID player) {
        UUID result = selected(player);
        if (selected.remove(player) != null) setDirty();
        return result;
    }
    public long count(UUID player, boolean elevator) {
        return byOwner.getOrDefault(player, Set.of()).stream().filter(s -> s.isElevator() == elevator
                && !s.retired && (!elevator || s.elevatorGround != null)).count();
    }
    public boolean hasRoom(UUID player, boolean elevator) {
        int limit = elevator ? cn.minerealms.ImmersiveAstra.platform.forge.IntegrationConfig.elevatorLimit
                : cn.minerealms.ImmersiveAstra.platform.forge.IntegrationConfig.stationLimit;
        return count(player,elevator) < limit;
    }
    private MinecraftServer server;
    public static StationData get(MinecraftServer server) {
        var data = server.overworld().getDataStorage().computeIfAbsent(StationData::load,StationData::new,
                "immersiveastra_player_stations");
        data.server = server;
        return data;
    }
    public Collection<Station> all(){return Collections.unmodifiableCollection(stations.values());}
    public Station station(UUID id){return stations.get(id);}
    public Station at(double x,double z){return stationsBySlot.get(StationRegions.slotAt(x,z));}
    int reservationVersion(){return reservationVersion;}
    public List<Station> owned(UUID actor){return List.copyOf(byOwner.getOrDefault(actor, Set.of()));}
    public boolean hasFreeSlot() { return nextAvailable() >= 0; }

    private int nextAvailable() {
        var level = server == null ? null : server.getLevel(StationService.host(server));
        if (server != null && level == null) return -1;
        var border = level == null ? null : level.getWorldBorder();
        for (int slot : freeSlots) if (fits(slot,border)) return slot;
        // An edge of the 128-column grid may be outside a custom border while the next row fits.
        for (int slot=nextSlot;slot<StationRegions.MAX_STATIONS;slot++) if (fits(slot,border)) return slot;
        return -1;
    }

    private static boolean fits(int slot, net.minecraft.world.level.border.WorldBorder border) {
        if (border == null) return true;
        var site = StationRegions.at(slot);
        return border.isWithinBounds(new BlockPos(site.x()-StationRegions.HALF_WIDTH,128,site.z()-StationRegions.HALF_WIDTH))
                && border.isWithinBounds(new BlockPos(site.x()+StationRegions.HALF_WIDTH-1,128,site.z()+StationRegions.HALF_WIDTH-1));
    }

    public Station reserve(UUID actor,String name){
        return reserve(actor, name, "earth");
    }

    public Station reserve(UUID actor, String name, String body) {
        if (!cn.minerealms.ImmersiveAstra.core.station.StationBodies.valid(body))
            throw new IllegalArgumentException("ia.outreach.station.body");
        return allocate(actor, name, null, false, body);
    }

    private Station allocate(UUID actor, String name, BlockPos ground, boolean heavy, String body) {
        int available = nextAvailable();
        if(actor==null||name==null||name.isBlank()||name.length()>40 || !hasRoom(actor, ground!=null)
                || available < 0)
            throw new IllegalArgumentException("ia.outreach.station.invalid");
        Station s = new Station();
        s.id = UUID.randomUUID();
        s.owner = actor;
        s.name = name;
        s.body = s.destination = body;
        s.pristine = ground == null;
        s.slot = available;
        if (available < nextSlot) freeSlots.remove(available);
        else {
            while (nextSlot < available) freeSlots.add(nextSlot++);
            nextSlot++;
        }
        if (ground != null) {
            s.elevator=true;
            s.heavyElevator=heavy;
            s.elevatorGround=ground.immutable();
        }
        index(s);
        stations.put(s.id,s);stationsBySlot.put(s.slot,s);reservationVersion++;setDirty();return s;
    }
    public Station elevatorAt(BlockPos ground){
        return elevators.stream().filter(s->ground.equals(s.elevatorGround)).findFirst().orElse(null);
    }
    public Station reserveElevator(UUID actor,BlockPos ground){
        return reserveElevator(actor,ground,false);
    }
    public Station reserveElevator(UUID actor,BlockPos ground,boolean heavy){
        var existing=elevatorAt(ground);
        if(existing!=null){
            if(!existing.owns(actor))throw new IllegalArgumentException("ia.outreach.lift.owner");
            if(existing.isHeavyElevator()!=heavy)throw new IllegalArgumentException("ia.outreach.lift.model");
            return existing;
        }
        for(var station:elevators){
            if(station.elevatorGround==null)continue;
            long dx=(long)ground.getX()-station.elevatorGround.getX();
            long dz=(long)ground.getZ()-station.elevatorGround.getZ();
            if(dx*dx+dz*dz<=1024L*1024L)throw new IllegalArgumentException("ia.outreach.lift.distance");
        }
        return allocate(actor, "EL "+ground.getX()+" / "+ground.getZ(), ground, heavy, "earth");
    }
    private void retireElevator(Station station){
        if(station.elevatorGround==null)return;
        elevators.remove(station);
        station.retiredGround=station.elevatorGround;
        station.elevatorGround=null;
    }

    void transfer(Station station, UUID recipient) {
        byOwner.get(station.owner).remove(station);
        station.owner = recipient;
        station.grants.clear();
        station.offeredTo = null;
        if (!station.teamOwned) station.sharedTeam = null;
        selected.values().removeIf(station.id::equals);
        index(station);
        accessChanged(station);
    }

    void refreshTeams() {
        for (var station : teamStations) {
            UUID captain = StationParty.leader(station.sharedTeam);
            // Never orphan a piloted mission or a lander tied to the current custodian.
            if (captain != null && !station.owner.equals(captain) && server != null
                    && hasRoom(captain, false) && StationManagement.idle(server, station)) transfer(station, captain);
        }
    }

    boolean bindTeam(Station station, UUID player) {
        var id = StationParty.id(player);
        if (station.isElevator() || station.teamOwned || !station.owns(player)
                || id == null || !player.equals(StationParty.leader(id))) return false;
        station.sharedTeam = id;
        station.teamOwned = true;
        teamStations.add(station);
        accessChanged(station);
        return true;
    }

    boolean restore(Station station) {
        if (!station.archived || station.retired && !hasRoom(station.owner, station.isElevator())) return false;
        if (station.isElevator() && station.retired) {
            var ground = station.retiredGround;
            if (ground == null) return false;
            for (var other : elevators) {
                long dx=(long)ground.getX()-other.elevatorGround.getX();
                long dz=(long)ground.getZ()-other.elevatorGround.getZ();
                if (dx*dx+dz*dz<=1024L*1024L) return false;
            }
            station.elevatorGround = ground;
            station.retiredGround = null;
            elevators.add(station);
        }
        station.archived = station.retired = false;
        accessChanged(station);
        return true;
    }

    void close(Station station, boolean retire, boolean reclaim) {
        sleep(station);
        station.archived = true;
        station.retired = retire;
        selected.values().removeIf(station.id::equals);
        if (retire && station.isElevator()) retireElevator(station);
        if (retire && reclaim && station.pristine && !station.isElevator() && station.status == Status.RESERVED) {
            station.ledger = null;
            stations.remove(station.id);
            stationsBySlot.remove(station.slot);
            byOwner.get(station.owner).remove(station);
            teamStations.remove(station);
            freeSlots.add(station.slot);
        }
        accessChanged(station);
    }

    public boolean setTeamSharing(Station station, UUID actor, boolean enabled) {
        if (station.isElevator() || !station.owns(actor)) return false;
        if (station.teamOwned) {
            if (enabled) return false;
            station.teamOwned = false;
            teamStations.remove(station);
        }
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

    void accessChanged(Station station) {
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
    static StationData load(CompoundTag root){
        if(root.getInt("Schema")!=1||root.getInt("RegionChunks")!=StationRegions.REGION_CHUNKS)throw new IllegalStateException("Station allocation migration required");
        StationData data=new StationData();data.nextSlot=root.getInt("NextSlot");
        if(data.nextSlot<0||data.nextSlot>StationRegions.MAX_STATIONS)throw new IllegalStateException("Invalid next station slot");
        for(Tag v:root.getList("Stations",Tag.TAG_COMPOUND)){
            Station s=Station.load((CompoundTag)v);
            if(s.slot>=data.nextSlot||data.stationsBySlot.putIfAbsent(s.slot,s)!=null||data.stations.putIfAbsent(s.id,s)!=null)
                throw new IllegalStateException("Duplicate station allocation");
            data.index(s);
        }
        for (int slot : root.getIntArray("FreeSlots"))
            if (slot >= 0 && slot < data.nextSlot && !data.stationsBySlot.containsKey(slot)) data.freeSlots.add(slot);
        for (Tag value : root.getList("Selected", Tag.TAG_COMPOUND)) {
            var choice = (CompoundTag)value;
            if (choice.hasUUID("Pilot") && choice.hasUUID("Target") && data.station(choice.getUUID("Target")) != null)
                data.selected.put(choice.getUUID("Pilot"), choice.getUUID("Target"));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root){root.putInt("Schema",1);root.putInt("RegionChunks",StationRegions.REGION_CHUNKS);root.putInt("NextSlot",nextSlot);ListTag list=new ListTag();for(Station s:stations.values())list.add(s.save());root.put("Stations",list);
        root.putIntArray("FreeSlots", freeSlots.stream().mapToInt(Integer::intValue).toArray());
        var choices = new ListTag();
        selected.forEach((pilot, target) -> {
            var choice = new CompoundTag();
            choice.putUUID("Pilot", pilot);
            choice.putUUID("Target", target);
            choices.add(choice);
        });
        root.put("Selected", choices);
        return root;}
}
