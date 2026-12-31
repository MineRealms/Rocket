package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior.Species;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import cn.minerealms.ImmersiveAstra.storage.NpcSight;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class AlienSettlementLaw extends SavedData {
    private static final int ALARM_TICKS = 1200;
    private static final String HAND_WARRANT = "immersiveastra:local_hand_warrant";
    private static final ResourceLocation ANT_NEST = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "proxima_ant_nest");

    private enum Vacancy { FOUNDING, SAME_SPECIES, CLOSED }

    record District(ResidentBehavior.Community community, AlienTerritory.Claim claim) {
        boolean contains(BlockPos pos) { return claim.contains(pos); }

        boolean coversTarget(PathfinderMob resident, LivingEntity suspect) {
            var pos = suspect.blockPosition();
            return contains(pos) || pos.getY() > claim.max().getY() && NpcCombat.isRaised(resident, suspect)
                    && contains(pos.atY(claim.max().getY()));
        }
    }

    private static final class Record {
        private UUID leader;
        private int leaderPriority;
        private Vacancy vacancy = Vacancy.FOUNDING;
        private Species species;
        private final Map<UUID, Long> wanted = new HashMap<>();
    }

    private final Map<District, Record> districts = new HashMap<>();

    static AlienSettlementLaw get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(AlienSettlementLaw::new,
                        (tag, provider) -> load(tag)),
                "immersiveastra_alien_law");
    }

    static AlienSettlementLaw load(CompoundTag data) {
        var law = new AlienSettlementLaw();
        for (Tag tag : data.getList("Districts", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) tag;
            ResidentBehavior.Community community;
            try {
                community = ResidentBehavior.Community.valueOf(entry.getString("Community"));
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            var structure = entry.contains("Structure", Tag.TAG_STRING) ? ResourceLocation.tryParse(entry.getString("Structure")) : null;
            var claim = new AlienTerritory.Claim(structure,
                    BlockPos.of(entry.getLong("Min")), BlockPos.of(entry.getLong("Max")));
            var district = new District(community, claim);
            var record = new Record();
            if (entry.hasUUID("Leader")) record.leader = entry.getUUID("Leader");
            record.leaderPriority = entry.getInt("LeaderPriority");
            for (Tag wanted : entry.getList("Wanted", Tag.TAG_COMPOUND)) {
                var suspect = (CompoundTag) wanted;
                if (suspect.hasUUID("Player")) record.wanted.put(suspect.getUUID("Player"), suspect.getLong("Until"));
            }
            loadSuccession(entry, district, record);
            law.districts.put(district, record);
        }
        return law;
    }

    private static void loadSuccession(CompoundTag entry, District district, Record record) {
        if (entry.contains("LeaderSpecies", Tag.TAG_STRING)) {
            try {
                record.species = Species.valueOf(entry.getString("LeaderSpecies"));
            } catch (IllegalArgumentException ignored) {
            }
        }
        String vacancy = entry.getString("Vacancy");
        if (district.community() == ResidentBehavior.Community.EUROPA && !vacancy.isEmpty()) {
            record.vacancy = Vacancy.CLOSED;
        } else if (vacancy.equals("ANTS_ONLY")) {
            record.vacancy = Vacancy.SAME_SPECIES;
            record.species = Species.PROXIMA_ANT;
        } else if (vacancy.equals("SAME_SPECIES")) {
            record.vacancy = record.species == null ? Vacancy.CLOSED : Vacancy.SAME_SPECIES;
        } else if (vacancy.equals("CLOSED") || record.leader == null && record.wanted.containsValue(Long.MAX_VALUE)) {
            // Older saves did not store the deceased leader's identity group for all societies.
            if (!entry.contains("LeaderSpecies") && !entry.getBoolean("SuccessionRecorded"))
                record.species = legacySpecies(district);
            record.vacancy = record.species == null ? Vacancy.CLOSED : Vacancy.SAME_SPECIES;
        }
    }

    @Nullable private static Species legacySpecies(District district) {
        var colony = colonySpecies(district);
        if (colony != null) return colony;
        if (district.community() == ResidentBehavior.Community.PROXIMA && district.claim().structure() == null) return null;
        return district.community().species;
    }

    @Override public CompoundTag save(CompoundTag data, net.minecraft.core.HolderLookup.Provider provider) {
        var entries = new ListTag();
        districts.forEach((district, record) -> {
            var entry = new CompoundTag();
            entry.putString("Community", district.community().name());
            var claim = district.claim();
            if (claim.structure() != null) entry.putString("Structure", claim.structure().toString());
            entry.putLong("Min", claim.min().asLong());
            entry.putLong("Max", claim.max().asLong());
            if (record.leader != null) entry.putUUID("Leader", record.leader);
            if (record.leaderPriority != 0) entry.putInt("LeaderPriority", record.leaderPriority);
            if (record.vacancy != Vacancy.FOUNDING) {
                entry.putString("Vacancy", record.vacancy.name());
                entry.putBoolean("SuccessionRecorded", true);
            }
            if (record.species != null) entry.putString("LeaderSpecies", record.species.name());
            var wanted = new ListTag();
            record.wanted.forEach((player, until) -> {
                var suspect = new CompoundTag();
                suspect.putUUID("Player", player);
                suspect.putLong("Until", until);
                wanted.add(suspect);
            });
            entry.put("Wanted", wanted);
            entries.add(entry);
        });
        data.put("Districts", entries);
        return data;
    }

    private void report(ServerLevel level, District district, ServerPlayer player, long until) {
        report(level, district, player, until, null);
    }

    private void report(ServerLevel level, District district, ServerPlayer player, long until, @Nullable Villager hand) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()) return;
        var record = districts.computeIfAbsent(district, ignored -> new Record());
        expire(record, level.getGameTime());
        record.wanted.merge(player.getUUID(), until, Math::max);
        if (hand != null && hand.isAlive()) {
            boolean first = !record.wanted.containsKey(hand.getUUID());
            record.wanted.merge(hand.getUUID(), until, Math::max);
            // Only affected hands need cross-dimensional cleanup on death.
            hand.getPersistentData().putBoolean(HAND_WARRANT, true);
            if (first) player.sendSystemMessage(Component.translatable("village.bandfolk.directed_alarm", hand.getName()));
        }
        setDirty();
    }

    static void report(District district, ServerPlayer player) {
        var level = player.serverLevel();
        get(level).report(level, district, player, level.getGameTime() + ALARM_TICKS);
    }

    private void expire(Record record, long now) {
        if (record.wanted.values().removeIf(until -> until <= now)) setDirty();
    }

    long wantedUntil(District district, UUID player) {
        var record = districts.get(district);
        return record == null ? 0 : record.wanted.getOrDefault(player, 0L);
    }

    @Nullable LivingEntity target(ServerLevel level, District district, PathfinderMob mob) {
        var record = districts.get(district);
        if (record == null || record.wanted.isEmpty()) return null;
        expire(record, level.getGameTime());
        LivingEntity best = null;
        double nearest = Double.MAX_VALUE;
        boolean avenge = false;
        for (var suspect : record.wanted.entrySet()) {
            if (!(level.getEntity(suspect.getKey()) instanceof LivingEntity actor)) continue;
            boolean killedLeader = suspect.getValue() == Long.MAX_VALUE;
            double distance = mob.distanceToSqr(actor);
            if (!eligible(district, mob, actor, killedLeader) || avenge && !killedLeader
                    || killedLeader == avenge && distance >= nearest || !NpcCombat.canNotice(mob, actor)) continue;
            best = actor;
            nearest = distance;
            avenge = killedLeader;
        }
        return best;
    }

    static boolean eligible(District district, PathfinderMob mob, LivingEntity suspect, boolean avenging) {
        // The optional Bandfolk mod uses Villager subclasses. The only villager UUIDs
        // admitted to the district ledger are actual shooters of validated orders.
        return mob != suspect && mob.level() == suspect.level() && suspect.isAlive() && !suspect.isSpectator()
                && (suspect instanceof Villager || suspect instanceof ServerPlayer player && !player.isCreative())
                && !mob.isAlliedTo(suspect) && district.claim().canRespondFrom(mob.blockPosition())
                && (!(mob instanceof ResidentBehavior.Resident resident) || resident.mayPursueInTerritory(suspect))
                && district.coversTarget(mob, suspect) && (avenging || NpcCombat.inReachOfPursuit(mob, suspect, NpcSight.VIEW_RANGE));
    }

    void tickResident(District district, PathfinderMob mob) {
        var record = districts.computeIfAbsent(district, ignored -> new Record());
        var species = speciesOf(mob);
        var nativeSpecies = colonySpecies(district);
        if (mob.getUUID().equals(record.leader)) {
            if (nativeSpecies != null && nativeSpecies != species) {
                record.leader = null;
                record.leaderPriority = 0;
                record.species = null;
                setDirty();
            } else if (record.species == null && species != null) {
                record.species = species;
                setDirty();
            }
        }
        var requiredSpecies = record.species == null ? nativeSpecies : record.species;
        if ((record.leader == null || leaderPriority(mob) > record.leaderPriority)
                && record.vacancy != Vacancy.CLOSED && species != null
                && (requiredSpecies == null || requiredSpecies == species)
                && mob.isAlive() && !mob.isBaby() && district.claim().canRespondFrom(mob.blockPosition())) {
            appoint(record, mob, species);
        }
        updateTitle(mob, mob.getUUID().equals(record.leader));
    }

    @Nullable private static Species colonySpecies(District district) {
        if (ANT_NEST.equals(district.claim().structure())) return Species.PROXIMA_ANT;
        if (district.community() == ResidentBehavior.Community.PROXIMA_FUNGI) return Species.PROXIMA_FUNGI;
        return null;
    }

    private static int leaderPriority(PathfinderMob mob) {
        return mob instanceof ResidentBehavior.Resident resident ? resident.territoryLeaderPriority() : 0;
    }

    @Nullable private static Species speciesOf(PathfinderMob mob) {
        return mob instanceof ResidentBehavior.Resident resident ? resident.leadershipSpecies() : null;
    }

    private void appoint(Record record, PathfinderMob leader, Species species) {
        record.leader = leader.getUUID();
        record.leaderPriority = leaderPriority(leader);
        record.species = species;
        updateTitle(leader, true);
        setDirty();
    }

    static void updateTitle(PathfinderMob mob, boolean leader) {
        if (leader == mob.hasCustomName()) return;
        var title = Component.translatable("civilization.immersiveastra.leader", mob.getType().getDescription());
        if (leader) mob.setCustomName(title);
        else if (title.equals(mob.getCustomName())) mob.setCustomName(null);
    }

    private void leaderDied(ServerLevel level, District district, PathfinderMob fallen, @Nullable ServerPlayer killer) {
        var record = districts.get(district);
        boolean closedSuccession = district.community() == ResidentBehavior.Community.EUROPA;
        if (closedSuccession && leaderPriority(fallen) > 0) {
            record = districts.computeIfAbsent(district, ignored -> new Record());
        }
        if (record == null || !fallen.getUUID().equals(record.leader)
                && !(closedSuccession && leaderPriority(fallen) > 0 && record.vacancy == Vacancy.FOUNDING)) return;
        record.leader = null;
        record.leaderPriority = 0;
        var species = speciesOf(fallen);
        record.species = species;
        record.vacancy = closedSuccession || species == null ? Vacancy.CLOSED : Vacancy.SAME_SPECIES;
        if (!closedSuccession && species != null) electSuccessor(level, district, record, fallen, species);
        if (killer != null) {
            report(level, district, killer, Long.MAX_VALUE);
            if (wantedUntil(district, killer.getUUID()) == Long.MAX_VALUE)
                killer.displayClientMessage(Component.translatable("civilization.immersiveastra.leader_killed"), true);
        }
        setDirty();
    }

    private void electSuccessor(ServerLevel level, District district, Record record, PathfinderMob fallen, Species species) {
        var bounds = AABB.encapsulatingFullBlocks(district.claim().min(), district.claim().max());
        var candidates = level.getEntitiesOfClass(PathfinderMob.class, bounds, mob -> {
            var behavior = ResidentBehavior.of(mob);
            return mob != fallen && species == speciesOf(mob) && mob.isAlive() && !mob.isBaby() && behavior != null
                    && district.equals(behavior.district(level)) && district.claim().canRespondFrom(mob.blockPosition());
        });
        if (!candidates.isEmpty()) {
            var successor = candidates.get(level.getRandom().nextInt(candidates.size()));
            appoint(record, successor, species);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damaged(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || !(event.getEntity() instanceof PathfinderMob mob)
                || !(mob.level() instanceof ServerLevel level) || !(event.getSource().getEntity() instanceof LivingEntity attacker)
                || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.THORNS)) return;
        var behavior = ResidentBehavior.of(mob);
        if (behavior == null || mob.level() != attacker.level() || mob.isAlliedTo(attacker)) return;
        if (mob.isSleeping()) mob.stopSleeping();
        mob.getLookControl().setLookAt(attacker, 30, 30);
        var player = attacker instanceof ServerPlayer direct ? direct
                : behavior.civilian() ? NpcCombat.orderIssuer(event.getSource(), mob) : null;
        if (player == null || player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        var district = behavior.district(level);
        if (district != null && district.claim().canRespondFrom(mob.blockPosition())
                && (attacker == player ? district.coversTarget(mob, player) : district.contains(mob.blockPosition()))
                && !mob.isAlliedTo(player)) {
            get(level).report(level, district, player, level.getGameTime() + ALARM_TICKS,
                    attacker instanceof Villager hand ? hand : null);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            for (var level : player.serverLevel().getServer().getAllLevels()) get(level).clear(player.getUUID());
        } else if (event.getEntity() instanceof PathfinderMob mob && mob.level() instanceof ServerLevel level) {
            if (mob instanceof Villager && mob.getPersistentData().getBoolean(HAND_WARRANT)) {
                for (var world : level.getServer().getAllLevels()) get(world).clear(mob.getUUID());
            }
            var behavior = ResidentBehavior.of(mob);
            if (behavior == null) return;
            var district = behavior.district(level);
            if (district != null) get(level).leaderDied(level, district, mob,
                    event.getSource().getEntity() instanceof ServerPlayer player ? player
                            : behavior.civilian() ? NpcCombat.orderIssuer(event.getSource(), mob) : null);
        }
    }

    private void clear(UUID player) {
        boolean changed = false;
        for (var record : districts.values()) changed |= record.wanted.remove(player) != null;
        if (changed) setDirty();
    }
}
