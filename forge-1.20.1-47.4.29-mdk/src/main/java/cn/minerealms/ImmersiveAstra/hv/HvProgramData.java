package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Flight results and one-use analysis proofs are authoritative world data, never item claims. */
public final class HvProgramData extends SavedData {
    public static final class Progress {
        public UUID groundProof,vacuumProof,crewProof;
        public BlockPos alfheimOrigin;
        public boolean guidance,orbital;
        public int recoveredFlights;
    }
    public static final class Mission {
        public UUID id,owner,entity,station,proof=UUID.randomUUID();
        public HvVehicle vehicle;
        public HvMissionPurpose purpose;
        public HvPropulsion propulsion=HvPropulsion.CHEMICAL;
        public ResourceKey<Level> dimension,homeDimension;
        public BlockPos site;
        public double x,y,z,peak,used,jettisoned,energy,elapsed;
        public int transfers,separations;
        public String phase="PAD",failure="",lastFlightPhase="PAD";
        public boolean active=true,landed,flight,orbit,collected,analyzed,crewed,operationComplete,cargoPickedUp,cargoReceived;
        public boolean docked, dockedEver, leftDock, lifted;
    }
    private final Map<UUID,Progress> players=new LinkedHashMap<>();
    private final Map<UUID,Mission> missions=new LinkedHashMap<>();
    public static HvProgramData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(HvProgramData::load,HvProgramData::new,"immersiveastra_hv_program");}
    public Progress progress(UUID owner){return players.computeIfAbsent(owner,k->new Progress());}
    public UUID certifyGround(UUID owner){var p=progress(owner);if(p.groundProof==null)p.groundProof=UUID.randomUUID();setDirty();return p.groundProof;}
    public UUID certifyVacuum(UUID owner){var p=progress(owner);if(p.vacuumProof==null){p.vacuumProof=UUID.randomUUID();setDirty();}return p.vacuumProof;}
    public boolean canCertifyCrew(UUID owner) {
        var progress = progress(owner);
        return progress.crewProof != null || progress.vacuumProof != null && missions.values().stream().anyMatch(m ->
                owner.equals(m.owner) && m.vehicle == HvVehicle.C20 && m.purpose == HvMissionPurpose.UNCREWED_TEST
                        && !m.crewed && !m.active && m.collected && m.landed && m.flight && m.orbit
                        && Objects.equals(m.homeDimension, m.dimension));
    }
    public UUID certifyCrew(UUID owner){
        var p=progress(owner);if(p.crewProof!=null)return p.crewProof;
        if(!canCertifyCrew(owner))return null;
        p.crewProof=UUID.randomUUID();setDirty();return p.crewProof;
    }
    public boolean mayCrew(UUID owner){return progress(owner).crewProof!=null;}
    public boolean hasVacuum(UUID owner){return progress(owner).vacuumProof!=null;}
    public ItemStack vacuumCertificate(UUID owner){return certificate(owner,false);}
    public ItemStack crewCertificate(UUID owner){return certificate(owner,true);}
    private ItemStack certificate(UUID owner,boolean crew){
        UUID proof=crew?progress(owner).crewProof:progress(owner).vacuumProof;if(proof==null)return ItemStack.EMPTY;
        ItemStack stack=new ItemStack(crew?LunarContent.CREW_CERTIFICATE.get():LunarContent.VACUUM_CERTIFICATE.get());
        stack.getOrCreateTag().putUUID("AstraOwner",owner);stack.getOrCreateTag().putUUID("AstraProof",proof);return stack;
    }
    public boolean validCertificate(ItemStack stack,UUID owner,boolean crew){
        if(stack.isEmpty()||!stack.is(crew?LunarContent.CREW_CERTIFICATE.get():LunarContent.VACUUM_CERTIFICATE.get())||stack.getTag()==null)return false;
        var tag=stack.getTag();UUID proof=crew?progress(owner).crewProof:progress(owner).vacuumProof;
        return proof!=null&&tag.hasUUID("AstraOwner")&&owner.equals(tag.getUUID("AstraOwner"))&&tag.hasUUID("AstraProof")&&proof.equals(tag.getUUID("AstraProof"));
    }
    public boolean mayLaunch(UUID owner, HvVehicle vehicle) {
        var p = progress(owner);
        if (p.groundProof == null || vehicle != HvVehicle.P01 && !p.guidance
                || vehicle.orbitalDelivery() && !p.orbital) return false;
        return vehicle != HvVehicle.H40 || missions().stream().anyMatch(m -> m.owner.equals(owner)
                && m.vehicle == HvVehicle.C20 && m.purpose == HvMissionPurpose.FREIGHT
                && m.cargoReceived && m.landed && m.collected);
    }
    public Collection<Mission> missions(){return Collections.unmodifiableCollection(missions.values());}

    public void pickUpCargo(UUID id) {
        var mission = missions.get(id);
        if (mission == null || mission.cargoPickedUp) return;
        mission.cargoPickedUp = true;
        completeOperation(id);
        setDirty();
    }

    public void signCargo(UUID id) {
        var mission = missions.get(id);
        if (mission == null || mission.cargoReceived) return;
        mission.cargoReceived = true;
        setDirty();
    }
    public Mission mission(UUID id){return missions.get(id);}
    public boolean hasAlfheimFlight(UUID owner,HvPropulsion profile){
        return profile.qualifiesForAlfheim()&&missions.values().stream().anyMatch(m->owner.equals(m.owner)
                &&m.vehicle==HvVehicle.L10&&m.propulsion==profile&&!m.active&&!m.crewed&&m.landed&&m.flight&&m.orbit
                &&m.collected&&m.transfers==2&&Level.OVERWORLD.equals(m.homeDimension)&&m.homeDimension.equals(m.dimension));
    }
    public boolean capacity() {
        return missions.values().stream().filter(HvProgramData::usesFlightSlot).limit(16).count() < 16;
    }

    private static boolean usesFlightSlot(Mission mission) {
        boolean parkedConstruction = mission.purpose == HvMissionPurpose.CONSTRUCTION
                && mission.operationComplete && mission.docked && mission.phase.equals("ORBIT");
        return mission.active && !mission.phase.equals("PAD") && !parkedConstruction;
    }
    public Mission create(UUID owner,UUID entity,HvVehicle vehicle,ResourceKey<Level> home,BlockPos site){
        if(!capacity())throw new IllegalStateException("HV concurrent flight limit reached");
        Mission m=new Mission();m.id=UUID.randomUUID();m.owner=owner;m.entity=entity;m.vehicle=vehicle;m.homeDimension=home;m.dimension=home;m.site=site.immutable();missions.put(m.id,m);setDirty();return m;
    }
    public void completeOperation(UUID id) {
        var mission = missions.get(id);
        if (mission != null && !mission.operationComplete) {
            mission.operationComplete = true;
            setDirty();
        }
    }
    public void update(HvRocketEntity rocket){
        if(rocket.isRemoved())return;
        Mission m=missions.get(rocket.missionId());if(m==null)return;
        var s=rocket.computer().snapshot();m.entity=rocket.getUUID();m.dimension=rocket.level().dimension();m.x=rocket.getX();m.y=rocket.getY();m.z=rocket.getZ();
        m.station=rocket.stationId();m.purpose=rocket.missionPurpose();m.propulsion=rocket.computer().propulsion();
        boolean nowDocked = rocket.docked();
        m.leftDock |= m.docked && !nowDocked && s.phase() == HvFlightComputer.Phase.DEORBIT;
        m.docked = nowDocked;
        m.dockedEver |= nowDocked;
        m.lifted |= switch (s.phase()) {
            case ASCENT1, SEPARATION, ASCENT2, COAST, ORBIT, DEORBIT, REENTRY, PARACHUTE, LANDED -> true;
            default -> false;
        };
        m.crewed|=!rocket.getPassengers().isEmpty();
        m.phase=s.phase().name();if(!m.phase.equals("FAILED"))m.lastFlightPhase=m.phase;m.peak=s.peakAltitude();m.used=s.usedPropellant();m.jettisoned=s.jettisonedPropellant();m.energy=s.energyUsed();m.failure=s.failure();m.elapsed=s.elapsed();m.transfers=rocket.transfers();m.separations=s.separations();
        m.flight=s.flightVerified();m.orbit=s.orbitVerified();m.landed=s.phase()==HvFlightComputer.Phase.LANDED;m.active=s.phase()!=HvFlightComputer.Phase.PAD&&!rocket.computer().terminal();setDirty();
    }
    public ItemStack flightProof(Mission m){
        ItemStack stack=new ItemStack(m.vehicle==HvVehicle.P01?HvContent.FLIGHT_DATA.get():HvContent.ORBITAL_DATA.get());
        stack.getOrCreateTag().putUUID("AstraMission",m.id);stack.getOrCreateTag().putUUID("AstraProof",m.proof);return stack;
    }
    public Mission validProof(ItemStack stack){
        if(stack.isEmpty()||stack.getTag()==null||!stack.getTag().hasUUID("AstraMission")||!stack.getTag().hasUUID("AstraProof"))return null;
        Mission m=missions.get(stack.getTag().getUUID("AstraMission"));
        boolean item=m!=null&&(m.vehicle==HvVehicle.P01?stack.is(HvContent.FLIGHT_DATA.get()):stack.is(HvContent.ORBITAL_DATA.get()));
        return item&&m.collected&&m.landed&&m.flight&&m.proof.equals(stack.getTag().getUUID("AstraProof"))?m:null;
    }
    public boolean analyze(ItemStack proof,UUID analyst){
        Mission m=validProof(proof);if(m==null||m.analyzed)return false;
        m.analyzed=true;Progress p=progress(analyst);if(m.vehicle==HvVehicle.P01)p.guidance=true;else if(m.orbit)p.orbital=true;setDirty();return true;
    }
    public void collected(Mission m){if(!m.collected){m.collected=true;progress(m.owner).recoveredFlights++;setDirty();}}
    private static ResourceKey<Level> dimension(String name){return ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(name));}
    private static HvProgramData load(CompoundTag root){
        if(root.getInt("Schema")!=1)throw new IllegalStateException("Unsupported HV program schema");
        HvProgramData data=new HvProgramData();
        for(Tag tag:root.getList("Players",Tag.TAG_COMPOUND)){CompoundTag t=(CompoundTag)tag;Progress p=new Progress();p.groundProof=t.hasUUID("Ground")?t.getUUID("Ground"):null;p.guidance=t.getBoolean("Guidance");p.orbital=t.getBoolean("Orbital");p.recoveredFlights=t.getInt("Recovered");data.players.put(t.getUUID("Owner"),p);}
        for(Tag tag:root.getList("Missions",Tag.TAG_COMPOUND)){
            CompoundTag t=(CompoundTag)tag;Mission m=new Mission();m.id=t.getUUID("Id");m.owner=t.getUUID("Owner");m.entity=t.getUUID("Entity");m.proof=t.getUUID("Proof");m.vehicle=HvVehicle.valueOf(t.getString("Vehicle"));m.homeDimension=dimension(t.getString("Home"));m.dimension=dimension(t.getString("Dimension"));m.site=BlockPos.of(t.getLong("Site"));m.x=t.getDouble("X");m.y=t.getDouble("Y");m.z=t.getDouble("Z");m.peak=t.getDouble("Peak");m.used=t.getDouble("Used");m.jettisoned=t.getDouble("Jettisoned");m.energy=t.getDouble("Energy");m.phase=t.getString("Phase");m.failure=t.getString("Failure");m.active=t.getBoolean("Active");m.landed=t.getBoolean("Landed");m.flight=t.getBoolean("Flight");m.orbit=t.getBoolean("Orbit");m.collected=t.getBoolean("Collected");m.analyzed=t.getBoolean("Analyzed");data.missions.put(m.id,m);
        }
        for(Tag tag:root.getList("Missions",Tag.TAG_COMPOUND)){
            CompoundTag t=(CompoundTag)tag;Mission m=data.missions.get(t.getUUID("Id"));
            m.operationComplete=t.getBoolean("OperationComplete");m.cargoPickedUp=t.getBoolean("CargoPickedUp");m.cargoReceived=t.getBoolean("CargoReceived");
            m.docked = t.getBoolean("Docked");
            m.dockedEver = t.getBoolean("DockedEver");
            m.leftDock = t.getBoolean("LeftDock");
            m.lifted = t.getBoolean("Lifted") || m.orbit || m.landed;
            m.lastFlightPhase=t.contains("LastFlightPhase")?t.getString("LastFlightPhase"):m.phase;
            m.elapsed=t.getDouble("Elapsed");m.transfers=t.getInt("Transfers");m.separations=t.getInt("Separations");
            m.station=t.hasUUID("Station")?t.getUUID("Station"):null;
            if(t.contains("Purpose",Tag.TAG_STRING))m.purpose=HvMissionPurpose.valueOf(t.getString("Purpose"));
            if(t.contains("Propulsion",Tag.TAG_STRING))m.propulsion=HvPropulsion.valueOf(t.getString("Propulsion"));
            // Legacy missions did not record occupancy and cannot establish an uncrewed qualification.
            m.crewed=!t.contains("Crewed",Tag.TAG_BYTE)||t.getBoolean("Crewed");
        }
        for(Tag tag:root.getList("Players",Tag.TAG_COMPOUND)){
            CompoundTag t=(CompoundTag)tag;Progress p=data.players.get(t.getUUID("Owner"));
            p.vacuumProof=t.hasUUID("Vacuum")?t.getUUID("Vacuum"):null;p.crewProof=t.hasUUID("Crew")?t.getUUID("Crew"):null;
            if(t.contains("AlfheimOrigin",Tag.TAG_LONG))p.alfheimOrigin=BlockPos.of(t.getLong("AlfheimOrigin"));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root){
        root.putInt("Schema",1);ListTag ps=new ListTag(),ms=new ListTag();
        players.forEach((id,p)->{CompoundTag t=new CompoundTag();t.putUUID("Owner",id);if(p.groundProof!=null)t.putUUID("Ground",p.groundProof);t.putBoolean("Guidance",p.guidance);t.putBoolean("Orbital",p.orbital);t.putInt("Recovered",p.recoveredFlights);ps.add(t);});
        missions.values().forEach(m->{CompoundTag t=new CompoundTag();t.putUUID("Id",m.id);t.putUUID("Owner",m.owner);t.putUUID("Entity",m.entity);t.putUUID("Proof",m.proof);t.putString("Vehicle",m.vehicle.name());t.putString("Home",m.homeDimension.location().toString());t.putString("Dimension",m.dimension.location().toString());t.putLong("Site",m.site.asLong());t.putDouble("X",m.x);t.putDouble("Y",m.y);t.putDouble("Z",m.z);t.putDouble("Peak",m.peak);t.putDouble("Used",m.used);t.putDouble("Jettisoned",m.jettisoned);t.putDouble("Energy",m.energy);t.putString("Phase",m.phase);t.putString("Failure",m.failure);t.putBoolean("Active",m.active);t.putBoolean("Landed",m.landed);t.putBoolean("Flight",m.flight);t.putBoolean("Orbit",m.orbit);t.putBoolean("Collected",m.collected);t.putBoolean("Analyzed",m.analyzed);ms.add(t);});
        for(Tag tag:ms){
            CompoundTag t=(CompoundTag)tag;Mission m=missions.get(t.getUUID("Id"));
            t.putBoolean("OperationComplete",m.operationComplete);t.putBoolean("CargoPickedUp",m.cargoPickedUp);t.putBoolean("CargoReceived",m.cargoReceived);t.putString("LastFlightPhase",m.lastFlightPhase);t.putDouble("Elapsed",m.elapsed);t.putInt("Transfers",m.transfers);t.putInt("Separations",m.separations);t.putBoolean("Crewed",m.crewed);
            t.putBoolean("Docked", m.docked);t.putBoolean("DockedEver", m.dockedEver);
            t.putBoolean("LeftDock", m.leftDock);t.putBoolean("Lifted", m.lifted);
            if(m.station!=null)t.putUUID("Station",m.station);
            if(m.purpose!=null)t.putString("Purpose",m.purpose.name());
            if(m.propulsion.arcane())t.putString("Propulsion",m.propulsion.name());
        }
        for(Tag tag:ps){
            CompoundTag t=(CompoundTag)tag;Progress p=players.get(t.getUUID("Owner"));
            if(p.vacuumProof!=null)t.putUUID("Vacuum",p.vacuumProof);if(p.crewProof!=null)t.putUUID("Crew",p.crewProof);
            if(p.alfheimOrigin!=null)t.putLong("AlfheimOrigin",p.alfheimOrigin.asLong());
        }
        root.put("Players",ps);root.put("Missions",ms);return root;
    }
}
