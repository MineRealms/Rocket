package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcFarm;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;

final class VillageFarming {
    private static final NpcFarm.Profile CROPS = new NpcFarm.Profile(List.of(Blocks.WHEAT, Blocks.CARROTS),
            Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7), state -> state.is(Blocks.FARMLAND));
    private final HandEntity hand;
    private final NpcFarm farm;

    VillageFarming(HandEntity hand) {
        this.hand = hand;
        farm = new NpcFarm(hand);
    }

    void stop(ServerLevel level) { farm.stop(level); }
    void pause() { farm.pause(); }
    boolean isWorking() { return farm.isWorking(); }

    boolean tick(ServerLevel level) {
        var town = VillageRules.home(hand);
        if (town == null || !town.canRespondFrom(hand.blockPosition()) || hand.wasHired()) {
            farm.stop(level);
            return false;
        }
        NpcFarm.census(level, town.id, () -> level.getEntitiesOfClass(HandEntity.class, town.bounds(level),
                        member -> member.isAlive() && !member.wasHired() && VillageRules.home(member) == town),
                member -> member.profession() == BandData.Profession.FARMHAND,
                member -> !member.isBaby() && !member.isVillageLord() && member.profession() == BandData.Profession.HAULER,
                member -> member.setProfession(BandData.Profession.FARMHAND),
                member -> !member.isVillageLord() && member.profession() == BandData.Profession.FARMHAND,
                member -> member.setProfession(BandData.Profession.HAULER));
        if (hand.isBaby() || hand.isSleeping() || hand.isTrading() || level.isNight()
                || hand.profession() != BandData.Profession.FARMHAND) {
            farm.stop(level);
            return false;
        }
        return farm.work(level, town.id, () -> town.cultivationCells().stream()
                .filter(pos -> NpcFarm.cultivable(level, pos, CROPS)).toList(), CROPS);
    }
}
