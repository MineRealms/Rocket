package cn.minerealms.ImmersiveAstra.hv;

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
        public UUID groundProof;
        public boolean guidance,orbital;
        public int recoveredFlights;
    }
    public static final class Mission {
        public UUID id,owner,entity,proof=UUID.randomUUID();
        public HvVehicle vehicle;
        public ResourceKey<Level> dimension,homeDimension;
        public BlockPos site;
        public double x,y,z,peak,used,jettisoned,energy,elapsed;
        public int transfers,separations;
        public String phase="PAD",failure="";
        public boolean active=true,landed,flight,orbit,collected,analyzed;
    }
    private final Map<UUID,Progress> players=new LinkedHashMap<>();
    private final Map<UUID,Mission> missions=new LinkedHashMap<>();
    public static HvProgramData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(HvProgramData::load,HvProgramData::new,"immersiveastra_hv_program");}
    public Progress progress(UUID owner){return players.computeIfAbsent(owner,k->new Progress());}
    public UUID certifyGround(UUID owner){var p=progress(owner);if(p.groundProof==null)p.groundProof=UUID.randomUUID();setDirty();return p.groundProof;}
    public boolean mayLaunch(UUID owner,HvVehicle vehicle){var p=progress(owner);return p.groundProof!=null&&(vehicle==HvVehicle.P01||p.guidance)&&(vehicle!=HvVehicle.C20||p.orbital);}
    public Collection<Mission> missions(){return Collections.unmodifiableCollection(missions.values());}
    public Mission mission(UUID id){return missions.get(id);}
    public boolean capacity(){return missions.size()<4096&&missions.values().stream().filter(m->m.active).count()<16;}
    public Mission create(UUID owner,UUID entity,HvVehicle vehicle,ResourceKey<Level> home,BlockPos site){
        if(!capacity())throw new IllegalStateException("HV flight archive or concurrent flight limit reached");
        Mission m=new Mission();m.id=UUID.randomUUID();m.owner=owner;m.entity=entity;m.vehicle=vehicle;m.homeDimension=home;m.dimension=home;m.site=site.immutable();missions.put(m.id,m);setDirty();return m;
    }
    public void update(HvRocketEntity rocket){
        if(rocket.isRemoved())return;
        Mission m=missions.get(rocket.missionId());if(m==null)return;
        var s=rocket.computer().snapshot();m.entity=rocket.getUUID();m.dimension=rocket.level().dimension();m.x=rocket.getX();m.y=rocket.getY();m.z=rocket.getZ();
        m.phase=s.phase().name();m.peak=s.peakAltitude();m.used=s.usedPropellant();m.jettisoned=s.jettisonedPropellant();m.energy=s.energyUsed();m.failure=s.failure();m.elapsed=s.elapsed();m.transfers=rocket.transfers();m.separations=s.separations();
        m.flight=s.flightVerified();m.orbit=s.orbitVerified();m.landed=s.phase()==HvFlightComputer.Phase.LANDED;m.active=!rocket.computer().terminal();setDirty();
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
            m.elapsed=t.getDouble("Elapsed");m.transfers=t.getInt("Transfers");m.separations=t.getInt("Separations");
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root){
        root.putInt("Schema",1);ListTag ps=new ListTag(),ms=new ListTag();
        players.forEach((id,p)->{CompoundTag t=new CompoundTag();t.putUUID("Owner",id);if(p.groundProof!=null)t.putUUID("Ground",p.groundProof);t.putBoolean("Guidance",p.guidance);t.putBoolean("Orbital",p.orbital);t.putInt("Recovered",p.recoveredFlights);ps.add(t);});
        missions.values().forEach(m->{CompoundTag t=new CompoundTag();t.putUUID("Id",m.id);t.putUUID("Owner",m.owner);t.putUUID("Entity",m.entity);t.putUUID("Proof",m.proof);t.putString("Vehicle",m.vehicle.name());t.putString("Home",m.homeDimension.location().toString());t.putString("Dimension",m.dimension.location().toString());t.putLong("Site",m.site.asLong());t.putDouble("X",m.x);t.putDouble("Y",m.y);t.putDouble("Z",m.z);t.putDouble("Peak",m.peak);t.putDouble("Used",m.used);t.putDouble("Jettisoned",m.jettisoned);t.putDouble("Energy",m.energy);t.putString("Phase",m.phase);t.putString("Failure",m.failure);t.putBoolean("Active",m.active);t.putBoolean("Landed",m.landed);t.putBoolean("Flight",m.flight);t.putBoolean("Orbit",m.orbit);t.putBoolean("Collected",m.collected);t.putBoolean("Analyzed",m.analyzed);ms.add(t);});
        for(Tag tag:ms){CompoundTag t=(CompoundTag)tag;Mission m=missions.get(t.getUUID("Id"));t.putDouble("Elapsed",m.elapsed);t.putInt("Transfers",m.transfers);t.putInt("Separations",m.separations);}
        root.put("Players",ps);root.put("Missions",ms);return root;
    }
}
