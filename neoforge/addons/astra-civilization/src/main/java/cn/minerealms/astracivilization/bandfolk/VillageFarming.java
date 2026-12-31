package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.bandfolk.BandData.Profession;
import cn.minerealms.astracivilization.storage.NpcFarm;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;

final class VillageFarming {
    private static final NpcFarm.Profile CROPS = new NpcFarm.Profile(List.of(Blocks.WHEAT, Blocks.CARROTS),
            Blocks.FARMLAND.defaultBlockState(), state -> state.getBlock() instanceof FarmBlock);
    private final HandEntity hand;
    private final NpcFarm farm;

    VillageFarming(HandEntity hand) {
        this.hand = hand;
        farm = new NpcFarm(hand, hand::getInventory, new NpcFarm.Learning() {
            @Override public void result(String action, boolean success, int effort) {
                hand.mind.social.practiced(action, success);
            }
            @Override public double storeCost(net.minecraft.core.BlockPos pos) {
                return pos.distToCenterSqr(hand.position());
            }
        });
    }

    void stop(ServerLevel level) { farm.stop(level); }
    void pause() { farm.pause(); }
    boolean isWorking() { return farm.isWorking(); }

    // Farming retains its population quota. For larger villages give every
    // other trade a minimum share, without pulling guards away from fixed posts.
    static @Nullable HandEntity balance(List<HandEntity> residents) {
        var workers = residents.stream().filter(h -> !h.isBaby() && !h.wasHired()
                && !h.isVillageLord() && h.commander() == null).toList();
        var counts = new EnumMap<Profession, Integer>(Profession.class);
        for (var role : Profession.values()) counts.put(role, 0);
        for (var member : workers) counts.merge(member.profession(), 1, Integer::sum);
        if (workers.isEmpty()) return null;
        int farmers = Math.min(workers.size(), (residents.size() + 5) / 6);
        int share = (workers.size() - farmers) / 3;
        var others = List.of(Profession.HAULER, Profession.WARDEN, Profession.TRADER);
        var needed = others.stream().min(Comparator.comparingInt(counts::get)).orElseThrow();
        int largest = others.stream().mapToInt(counts::get).max().orElse(0);
        if (counts.get(Profession.FARMHAND) < farmers) {
            if (workers.size() < 4 && counts.get(Profession.HAULER) == 0) return null;
            needed = Profession.FARMHAND;
        } else if (counts.get(needed) >= share && counts.get(Profession.FARMHAND) <= farmers + 1
                && (workers.size() < 4 || largest <= counts.get(needed) + 1)) return null;
        // Never just move an imbalance from one trade to the next when the
        // most numerous trade is busy or tied to a permanent post.
        int minimum = needed == Profession.FARMHAND || counts.get(needed) < share
                ? share : counts.get(needed) + 1;
        String field = switch (needed) {
            case FARMHAND -> "FARM";
            case TRADER -> "TRADE";
            case WARDEN -> "GUARD";
            case HAULER -> "DELIVER";
        };
        var volunteer = workers.stream().filter(HandEntity::availableForRetraining)
                .filter(h -> workers.size() >= 4 || h.profession() == Profession.HAULER || h.profession() == Profession.FARMHAND)
                .filter(h -> counts.get(h.profession()) > (h.profession() == Profession.FARMHAND ? farmers : minimum))
                .min(Comparator.<HandEntity>comparingInt(h -> -counts.get(h.profession()))
                        .thenComparingDouble(h -> h.mind.social.goalCost(field))
                        .thenComparing(HandEntity::getUUID)).orElse(null);
        if (volunteer == null || volunteer.profession() == needed) return null;
        volunteer.setProfession(needed);
        return volunteer;
    }

    boolean tick(ServerLevel level) {
        var town = VillageRules.home(hand);
        if (town == null || !town.canRespondFrom(hand.blockPosition()) || hand.wasHired()) {
            farm.stop(level);
            return false;
        }
        NpcFarm.census(level, town.id, () -> level.getEntitiesOfClass(HandEntity.class, town.bounds(level),
                        member -> member.isAlive() && !member.wasHired() && VillageRules.home(member) == town),
                VillageFarming::balance);
        if (hand.isBaby() || hand.isSleeping() || hand.isTrading() || level.isNight()
                || hand.profession() != BandData.Profession.FARMHAND) {
            farm.stop(level);
            return false;
        }
        return farm.work(level, town.id, () -> town.cultivationCells().stream()
                .filter(pos -> NpcFarm.cultivable(level, pos, CROPS)).toList(), CROPS);
    }
}
