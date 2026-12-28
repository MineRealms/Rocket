package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior.Resident;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior.Species;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** Per-colony offices must survive chunk unloads, especially an unoccupied Medusan throne. */
@EventBusSubscriber(modid = Astra.MOD_ID)
final class ColonyLeadership extends SavedData {
    private record Colony(Species species, long min, long max) {}
    private record Office(UUID leader, int priority) {}
    private static final Office CLOSED = new Office(null, 0);
    private final Map<Colony, Office> offices = new HashMap<>();

    private static ColonyLeadership get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(ColonyLeadership::new, ColonyLeadership::load),
                "immersiveastra_colony_leaders");
    }

    private static ColonyLeadership load(CompoundTag data, HolderLookup.Provider registries) {
        var ledger = new ColonyLeadership();
        for (Tag tag : data.getList("Colonies", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag)tag;
            Species species;
            try {
                species = Species.valueOf(row.getString("Species"));
            } catch (IllegalArgumentException unknown) {
                continue;
            }
            var colony = new Colony(species, row.getLong("Min"), row.getLong("Max"));
            ledger.offices.put(colony, row.hasUUID("Leader")
                    ? new Office(row.getUUID("Leader"), row.getInt("Priority")) : CLOSED);
        }
        return ledger;
    }

    @Override public CompoundTag save(CompoundTag data, HolderLookup.Provider registries) {
        var list = new ListTag();
        offices.forEach((colony, office) -> {
            var row = new CompoundTag();
            row.putString("Species", colony.species.name());
            row.putLong("Min", colony.min);
            row.putLong("Max", colony.max);
            if (office.leader != null) row.putUUID("Leader", office.leader);
            row.putInt("Priority", office.priority);
            list.add(row);
        });
        data.put("Colonies", list);
        return data;
    }

    static void tick(ServerLevel level, PathfinderMob mob, ResidentBehavior behavior) {
        if (!(mob instanceof Resident resident) || resident.leadershipSpecies() == null || mob.isBaby()) return;
        var claim = behavior.claim(level);
        if (claim == null || !claim.contains(mob.blockPosition())) return;
        var colony = new Colony(resident.leadershipSpecies(), claim.min().asLong(), claim.max().asLong());
        var ledger = get(level);
        var office = ledger.offices.get(colony);
        if (office == null || office != CLOSED && resident.territoryLeaderPriority() > office.priority) {
            office = new Office(mob.getUUID(), resident.territoryLeaderPriority());
            ledger.offices.put(colony, office);
            ledger.setDirty();
        }
        boolean leader = mob.getUUID().equals(office.leader);
        if (leader == mob.hasCustomName()) return;
        var title = Component.translatableWithFallback("civilization.immersiveastra.leader", "♛ %s", mob.getType().getDescription());
        if (leader) mob.setCustomName(title);
        else if (title.equals(mob.getCustomName())) mob.setCustomName(null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void leaderDied(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof PathfinderMob mob) || !(mob.level() instanceof ServerLevel level)
                || !(mob instanceof Resident resident) || resident.leadershipSpecies() == null) return;
        var behavior = resident.residentBehavior();
        if (behavior == null) return;
        var claim = behavior.claim(level);
        if (claim == null) return;
        var colony = new Colony(resident.leadershipSpecies(), claim.min().asLong(), claim.max().asLong());
        var ledger = get(level);
        var office = ledger.offices.get(colony);
        if (office != null && !mob.getUUID().equals(office.leader)) return;
        if (colony.species == Species.EUROPA_MEDUSAN) ledger.offices.put(colony, CLOSED);
        else if (ledger.offices.remove(colony) == null) return;
        ledger.setDirty();
    }
}
