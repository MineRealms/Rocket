package cn.minerealms.ImmersiveAstra.diplomacy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Overworld owns one waybill per sponsor, even while both terminals are unloaded. */
final class MissionBook {
    private final Runnable dirty;
    private final Map<UUID, CompoundTag> accounts = new HashMap<>();

    MissionBook(Runnable dirty) { this.dirty = dirty; }
    void remove(UUID id) { accounts.remove(id); dirty.run(); }
    CompoundTag find(UUID id) { return accounts.get(id); }
    CompoundTag edit(UUID id) {
        dirty.run();
        return accounts.computeIfAbsent(id, k -> new CompoundTag());
    }
    void read(CompoundTag tag) {
        accounts.clear();
        var entries = tag.getList("Delegations", Tag.TAG_COMPOUND);
        for (int i=0; i<entries.size(); i++) {
            var entry = entries.getCompound(i);
            if (entry.hasUUID("Sponsor")) accounts.put(entry.getUUID("Sponsor"), entry.getCompound("Account"));
        }
    }
    CompoundTag write(CompoundTag tag) {
        var entries = new ListTag();
        accounts.forEach((owner, account) -> {
            var entry = new CompoundTag();
            entry.putUUID("Sponsor", owner);
            entry.put("Account", account.copy());
            entries.add(entry);
        });
        tag.put("Delegations", entries);
        return tag;
    }
}
