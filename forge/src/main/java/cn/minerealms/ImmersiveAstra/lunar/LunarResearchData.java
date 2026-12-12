package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Sample issuance and spent proofs remain in the world archive after analysis. */
public final class LunarResearchData extends SavedData {
    private static final class Sample {
        UUID id,proof,owner,station,flight,dataProof;
        String dimension;
        boolean analyzed;
    }
    private UUID world=UUID.randomUUID();
    private final Map<UUID,Sample> samples=new LinkedHashMap<>();

    public static LunarResearchData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(LunarResearchData::load,LunarResearchData::new,"immersiveastra_lunar_research");}

    /** Caller reserves inventory space before issuance; only a real lunar landing may issue. */
    public ItemStack issue(LunarCraftEntity craft,UUID actor){
        if(!(craft.level() instanceof ServerLevel level)||craft.phase()!=LunarCraftEntity.Phase.LANDED||craft.sampled()||!actor.equals(craft.owner())||craft.transfers()<1||craft.propellantUsed()<=0)return ItemStack.EMPTY;
        var moon=StationService.moon(level.getServer());
        var station=StationData.get(level.getServer()).station(craft.stationId());
        if(moon==null||!level.dimension().equals(moon)||station==null||!station.owns(actor)||samples.values().stream().anyMatch(s->s.flight.equals(craft.getUUID())))return ItemStack.EMPTY;
        Sample sample=new Sample();sample.id=UUID.randomUUID();sample.proof=UUID.randomUUID();sample.owner=actor;sample.station=craft.stationId();sample.flight=craft.getUUID();sample.dimension=level.dimension().location().toString();
        samples.put(sample.id,sample);setDirty();return stack(sample,false);
    }

    public boolean validSample(ItemStack stack,UUID actor){Sample sample=record(stack,actor,false);return sample!=null&&!sample.analyzed;}
    public boolean validData(ItemStack stack,UUID actor){Sample sample=record(stack,actor,true);return sample!=null&&sample.analyzed;}
    public boolean hasResearch(UUID owner){return samples.values().stream().anyMatch(s->owner.equals(s.owner)&&s.analyzed);}

    /** Commits once. Caller must reserve output space and pay the complete analysis cost first. */
    public ItemStack analyze(ItemStack input,UUID actor){
        Sample sample=record(input,actor,false);if(sample==null||sample.analyzed)return ItemStack.EMPTY;
        sample.analyzed=true;sample.dataProof=UUID.randomUUID();setDirty();return stack(sample,true);
    }

    private ItemStack stack(Sample sample,boolean data){
        ItemStack stack=new ItemStack(data?LunarContent.LUNAR_DATA.get():LunarContent.LUNAR_SAMPLE.get());CompoundTag tag=stack.getOrCreateTag();
        tag.putUUID("AstraWorld",world);tag.putUUID("AstraSample",sample.id);tag.putUUID("AstraProof",data?sample.dataProof:sample.proof);tag.putUUID("AstraOwner",sample.owner);tag.putUUID("Station",sample.station);tag.putUUID("Flight",sample.flight);tag.putString("Dimension",sample.dimension);return stack;
    }
    private Sample record(ItemStack stack,UUID actor,boolean data){
        if(stack.isEmpty()||!stack.is(data?LunarContent.LUNAR_DATA.get():LunarContent.LUNAR_SAMPLE.get())||stack.getTag()==null)return null;
        CompoundTag tag=stack.getTag();
        for(String key:new String[]{"AstraWorld","AstraSample","AstraProof","AstraOwner","Station","Flight"})if(!tag.hasUUID(key))return null;
        Sample sample=samples.get(tag.getUUID("AstraSample"));
        if(sample==null||!world.equals(tag.getUUID("AstraWorld"))||!actor.equals(sample.owner)||!sample.owner.equals(tag.getUUID("AstraOwner"))||!sample.station.equals(tag.getUUID("Station"))||!sample.flight.equals(tag.getUUID("Flight"))||!sample.dimension.equals(tag.getString("Dimension")))return null;
        UUID proof=data?sample.dataProof:sample.proof;return proof!=null&&proof.equals(tag.getUUID("AstraProof"))?sample:null;
    }
    private static LunarResearchData load(CompoundTag root){
        if(root.getInt("Schema")!=1||!root.hasUUID("World"))throw new IllegalStateException("Unsupported lunar research schema");
        LunarResearchData ledger=new LunarResearchData();ledger.world=root.getUUID("World");
        for(Tag value:root.getList("Samples",Tag.TAG_COMPOUND)){
            CompoundTag tag=(CompoundTag)value;Sample sample=new Sample();sample.id=tag.getUUID("Id");sample.proof=tag.getUUID("Proof");sample.owner=tag.getUUID("Owner");sample.station=tag.getUUID("Station");sample.flight=tag.getUUID("Flight");sample.dimension=tag.getString("Dimension");sample.analyzed=tag.getBoolean("Analyzed");sample.dataProof=tag.hasUUID("DataProof")?tag.getUUID("DataProof"):null;
            if(sample.analyzed&&sample.dataProof==null||ledger.samples.values().stream().anyMatch(s->s.flight.equals(sample.flight))||ledger.samples.putIfAbsent(sample.id,sample)!=null)throw new IllegalStateException("Invalid lunar sample archive");
        }
        return ledger;
    }
    @Override public CompoundTag save(CompoundTag root){
        root.putInt("Schema",1);root.putUUID("World",world);ListTag list=new ListTag();
        for(Sample sample:samples.values()){CompoundTag tag=new CompoundTag();tag.putUUID("Id",sample.id);tag.putUUID("Proof",sample.proof);tag.putUUID("Owner",sample.owner);tag.putUUID("Station",sample.station);tag.putUUID("Flight",sample.flight);tag.putString("Dimension",sample.dimension);tag.putBoolean("Analyzed",sample.analyzed);if(sample.dataProof!=null)tag.putUUID("DataProof",sample.dataProof);list.add(tag);}
        root.put("Samples",list);return root;
    }
}
