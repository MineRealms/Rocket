package cn.minerealms.ImmersiveAstra.environment.industry;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Cleanup approval is local to one environmental cell. A new contributor invalidates every vote.
 * Neither these votes nor incoming water grant access to machinery or to a land claim. */
final class CleanupAgreement {
    private static final int LIMIT = 8;
    private final Set<UUID> contributors = new HashSet<>();
    private final Set<UUID> votes = new HashSet<>();
    private UUID revision = UUID.randomUUID();
    private boolean unknown;

    void include(UUID id) {
        if (unknown || contributors.contains(id)) return;
        if (id == null || id.equals(new UUID(0,0)) || contributors.size() == LIMIT) {
            unknown = true;
            contributors.clear();
        } else contributors.add(id);
        votes.clear();
        revision = UUID.randomUUID();
    }

    void accept(CleanupAgreement upstream) {
        if (upstream == null || upstream.unknown) include(null);
        else for (UUID id : upstream.contributors) include(id);
    }

    boolean allows(UUID owner) {
        return contributors.contains(owner) && votes.size() == contributors.size();
    }

    boolean consent(UUID owner, UUID expected, boolean allow) {
        if (!revision.equals(expected) || !contributors.contains(owner)) return false;
        return allow ? votes.add(owner) : votes.remove(owner);
    }

    void describe(CompoundTag out, UUID actor) {
        out.putInt("parties",unknown ? -1 : contributors.size());
        out.putInt("signatures",votes.size());
        if (contributors.contains(actor)) {
            out.putUUID("agreement",revision);
            out.putBoolean("signed",votes.contains(actor));
        }
    }

    void save(CompoundTag out) {
        if (unknown) return;
        ListTag list = new ListTag();
        for (UUID id : contributors) {
            CompoundTag record = new CompoundTag();
            record.putUUID("Id",id);
            record.putBoolean("Allow",votes.contains(id));
            list.add(record);
        }
        out.put("Parties",list);
    }

    static CleanupAgreement load(CompoundTag row) {
        var result = new CleanupAgreement();
        var list = row.getList("Parties",10);
        if (list.size() < 2 || list.size() > LIMIT) result.include(null);
        else {
            for (int i=0; i<list.size();i++) {
                var record = list.getCompound(i);
                if (!record.hasUUID("Id")) { result.include(null); break; }
                result.include(record.getUUID("Id"));
            }
            if (list.size()!=result.contributors.size()) result.include(null);
            if (!result.unknown) for(int i=0;i<list.size();i++){
                var record=list.getCompound(i);
                if(record.getBoolean("Allow"))result.votes.add(record.getUUID("Id"));
            }
        }
        return result;
    }
}
