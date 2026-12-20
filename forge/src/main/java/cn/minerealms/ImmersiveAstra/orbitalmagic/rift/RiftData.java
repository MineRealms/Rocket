package cn.minerealms.ImmersiveAstra.orbitalmagic.rift;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Overworld ledger survives client login, dimension changes and replacement of a ritual block. */
public final class RiftData extends SavedData {
    public static boolean active(MinecraftServer server, UUID id) {
        long now = server.overworld().getGameTime();
        return get(server).passports.values().stream().anyMatch(p ->
                id.equals(p.station) && (p.inside || p.closesAt > now));
    }

    private static final int MAX_SITES = 4096;
    private final Map<UUID, Passport> passports = new HashMap<>();
    private int nextSlot;

    static RiftData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(RiftData::load,RiftData::new,"immersiveastra_orbital_rifts");
    }

    @Nullable Passport find(UUID player) { return passports.get(player); }
    boolean hasFreeSite() { return nextSlot<MAX_SITES; }

    @Nullable Passport reserve(UUID player) {
        Passport available=find(player);
        if(available!=null)return available;
        if(nextSlot>=MAX_SITES)return null;
        Passport passport=new Passport(nextSlot++);
        passports.put(player,passport);
        setDirty();
        return passport;
    }

    private static RiftData load(CompoundTag tag) {
        RiftData data=new RiftData();
        data.nextSlot=Math.max(0,Math.min(MAX_SITES,tag.getInt("NextSlot")));
        for(Tag entry:tag.getList("Visitors",Tag.TAG_COMPOUND)){
            CompoundTag record=(CompoundTag)entry;
            int slot=record.getInt("Slot");
            if(!record.hasUUID("Actor")||slot<0||slot>=data.nextSlot)continue;
            data.passports.put(record.getUUID("Actor"),Passport.load(slot,record));
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        tag.putInt("NextSlot",nextSlot);
        ListTag records=new ListTag();
        passports.forEach((actor,passport)->{
            CompoundTag record=passport.save();
            record.putUUID("Actor",actor);
            records.add(record);
        });
        tag.put("Visitors",records);
        return tag;
    }

    static final class Passport {
        final int slot;
        boolean built, inside, sampled, awarded;
        int seals;
        long closesAt;
        @Nullable UUID station;
        @Nullable UUID rewardStation;
        @Nullable ResourceLocation originLevel;
        BlockPos gate=BlockPos.ZERO;
        BlockPos origin=BlockPos.ZERO;

        Passport(int slot) { this.slot=slot; }

        void open(UUID station, ResourceLocation level, BlockPos gate, long deadline) {
            this.station=station;
            originLevel=level;
            this.gate=gate.immutable();
            closesAt=deadline;
        }

        boolean openAt(ResourceLocation level, BlockPos gate, UUID station, long tick) {
            return !inside&&closesAt>tick&&station.equals(this.station)&&level.equals(originLevel)&&gate.equals(this.gate);
        }

        void enter(BlockPos origin) {
            this.origin=origin.immutable();
            closesAt=0;
            inside=true;
            seals=0;
        }

        private static Passport load(int slot, CompoundTag tag) {
            Passport pass=new Passport(slot);
            pass.built=tag.getBoolean("Built");
            pass.inside=tag.getBoolean("Inside");
            pass.sampled=tag.getBoolean("Sampled");
            pass.awarded=tag.getBoolean("Awarded");
            pass.seals=Math.max(0,Math.min(RiftSite.SEALS.size(),tag.getInt("Seals")));
            pass.closesAt=tag.getLong("ClosesAt");
            pass.station=tag.hasUUID("Station")?tag.getUUID("Station"):null;
            pass.rewardStation=tag.hasUUID("RewardStation")?tag.getUUID("RewardStation"):pass.awarded?pass.station:null;
            pass.originLevel=ResourceLocation.tryParse(tag.getString("Dimension"));
            pass.gate=BlockPos.of(tag.getLong("Gate"));
            pass.origin=BlockPos.of(tag.getLong("Origin"));
            return pass;
        }

        private CompoundTag save() {
            CompoundTag tag=new CompoundTag();
            tag.putInt("Slot",slot);
            tag.putBoolean("Built",built);
            tag.putBoolean("Inside",inside);
            tag.putBoolean("Sampled",sampled);
            tag.putBoolean("Awarded",awarded);
            tag.putInt("Seals",seals);
            tag.putLong("ClosesAt",closesAt);
            if(station!=null)tag.putUUID("Station",station);
            if(rewardStation!=null)tag.putUUID("RewardStation",rewardStation);
            if(originLevel!=null)tag.putString("Dimension",originLevel.toString());
            tag.putLong("Gate",gate.asLong());
            tag.putLong("Origin",origin.asLong());
            return tag;
        }
    }
}
