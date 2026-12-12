package cn.minerealms.ImmersiveAstra.lunar;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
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
        boolean analyzed, returned;
    }
    // Keyed by the flight, not the pilot. Guest missions also pin the actual host station.
    private final Map<UUID, BlockPos> excursions = new LinkedHashMap<>();

    void depart(UUID craft, BlockPos center) {
        excursions.put(craft, center.immutable());
        setDirty();
    }

    boolean active(BlockPos center) { return excursions.containsValue(center); }
    BlockPos origin(UUID craft) { return excursions.get(craft); }

    void clear(UUID craft) {
        if (excursions.remove(craft) != null) setDirty();
    }

    private UUID world=UUID.randomUUID();
    private final Map<UUID,Sample> samples=new LinkedHashMap<>();

    public static LunarResearchData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(LunarResearchData::new,LunarResearchData::load),"immersiveastra_lunar_research");}

    /** Caller reserves inventory space before issuance; only a real lunar landing may issue. */
    public ItemStack issue(LunarCraftEntity craft,UUID actor){
        if(!(craft.level() instanceof ServerLevel level)||craft.phase()!=LunarCraftEntity.Phase.LANDED||craft.sampled()||!actor.equals(craft.owner())||craft.transfers()<1||craft.propellantUsed()<=0)return ItemStack.EMPTY;
        if (!level.dimension().equals(LunarSystems.MOON) || craft.stationId() == null
                || samples.values().stream().anyMatch(s -> s.flight.equals(craft.getUUID()))) return ItemStack.EMPTY;
        Sample sample=new Sample();sample.id=UUID.randomUUID();sample.proof=UUID.randomUUID();sample.owner=actor;sample.station=craft.stationId();sample.flight=craft.getUUID();sample.dimension=level.dimension().location().toString();
        samples.put(sample.id,sample);setDirty();return stack(sample,false);
    }

    void returned(UUID flight, UUID actor) {
        for (var sample : samples.values()) {
            if (sample.flight.equals(flight) && sample.owner.equals(actor)) {
                sample.returned = true;
                setDirty();
                break;
            }
        }
    }

    public boolean validSample(ItemStack stack,UUID actor){Sample sample=record(stack,actor,false);return sample!=null&&sample.returned&&!sample.analyzed;}
    public boolean validData(ItemStack stack,UUID actor){Sample sample=record(stack,actor,true);return sample!=null&&sample.analyzed;}
    public boolean hasResearch(UUID owner){return samples.values().stream().anyMatch(s->owner.equals(s.owner)&&s.analyzed);}

    /** Commits once. Caller must reserve output space and pay the complete analysis cost first. */
    public ItemStack analyze(ItemStack input,UUID actor){
        Sample sample=record(input,actor,false);if(sample==null||!sample.returned||sample.analyzed)return ItemStack.EMPTY;
        sample.analyzed=true;sample.dataProof=UUID.randomUUID();setDirty();return stack(sample,true);
    }

    private ItemStack stack(Sample sample,boolean data){
        ItemStack stack=new ItemStack(data?LunarSystems.LUNAR_DATA.get():LunarSystems.LUNAR_SAMPLE.get());CompoundTag tag=new CompoundTag();
        tag.putUUID("AstraWorld",world);tag.putUUID("AstraSample",sample.id);tag.putUUID("AstraProof",data?sample.dataProof:sample.proof);tag.putUUID("AstraOwner",sample.owner);tag.putUUID("Station",sample.station);tag.putUUID("Flight",sample.flight);tag.putString("Dimension",sample.dimension);stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));return stack;
    }
    private Sample record(ItemStack stack,UUID actor,boolean data){
        if(stack.isEmpty()||!stack.is(data?LunarSystems.LUNAR_DATA.get():LunarSystems.LUNAR_SAMPLE.get()))return null;
        CompoundTag tag=stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        for(String key:new String[]{"AstraWorld","AstraSample","AstraProof","AstraOwner","Station","Flight"})if(!tag.hasUUID(key))return null;
        Sample sample=samples.get(tag.getUUID("AstraSample"));
        if(sample==null||!world.equals(tag.getUUID("AstraWorld"))||!actor.equals(sample.owner)||!sample.owner.equals(tag.getUUID("AstraOwner"))||!sample.station.equals(tag.getUUID("Station"))||!sample.flight.equals(tag.getUUID("Flight"))||!sample.dimension.equals(tag.getString("Dimension")))return null;
        UUID proof=data?sample.dataProof:sample.proof;return proof!=null&&proof.equals(tag.getUUID("AstraProof"))?sample:null;
    }
    private static LunarResearchData load(CompoundTag root, HolderLookup.Provider registries){
        if(root.getInt("Schema")!=1||!root.hasUUID("World"))throw new IllegalStateException("Unsupported lunar research schema");
        LunarResearchData ledger=new LunarResearchData();ledger.world=root.getUUID("World");
        for(Tag value:root.getList("Samples",Tag.TAG_COMPOUND)){
            CompoundTag tag=(CompoundTag)value;Sample sample=new Sample();sample.id=tag.getUUID("Id");sample.proof=tag.getUUID("Proof");sample.owner=tag.getUUID("Owner");sample.station=tag.getUUID("Station");sample.flight=tag.getUUID("Flight");sample.dimension=tag.getString("Dimension");sample.analyzed=tag.getBoolean("Analyzed");sample.returned=!tag.contains("Returned")||tag.getBoolean("Returned");sample.dataProof=tag.hasUUID("DataProof")?tag.getUUID("DataProof"):null;
            if(sample.analyzed&&sample.dataProof==null||ledger.samples.values().stream().anyMatch(s->s.flight.equals(sample.flight))||ledger.samples.putIfAbsent(sample.id,sample)!=null)throw new IllegalStateException("Invalid lunar sample archive");
        }
        for (Tag value : root.getList("Excursions", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) value;
            if (entry.hasUUID("Craft") && entry.contains("Center", Tag.TAG_LONG))
                ledger.excursions.put(entry.getUUID("Craft"), BlockPos.of(entry.getLong("Center")));
        }
        return ledger;
    }
    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries){
        root.putInt("Schema",1);root.putUUID("World",world);ListTag list=new ListTag();
        for(Sample sample:samples.values()){CompoundTag tag=new CompoundTag();tag.putUUID("Id",sample.id);tag.putUUID("Proof",sample.proof);tag.putUUID("Owner",sample.owner);tag.putUUID("Station",sample.station);tag.putUUID("Flight",sample.flight);tag.putString("Dimension",sample.dimension);tag.putBoolean("Analyzed",sample.analyzed);tag.putBoolean("Returned",sample.returned);if(sample.dataProof!=null)tag.putUUID("DataProof",sample.dataProof);list.add(tag);}
        root.put("Samples", list);
        var active = new ListTag();
        excursions.forEach((craft, center) -> {
            var entry = new CompoundTag();
            entry.putUUID("Craft", craft);
            entry.putLong("Center", center.asLong());
            active.add(entry);
        });
        root.put("Excursions", active);
        return root;
    }
}
