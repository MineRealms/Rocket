package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcFarm;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;

/** Local farming only; employer orders and provisions never enter autonomous cultivation. */
final class VillageFarming {
    private static final NpcFarm.Profile CROPS = new NpcFarm.Profile(List.of(Blocks.WHEAT, Blocks.CARROTS),
            Blocks.FARMLAND.defaultBlockState(), state -> state.getBlock() instanceof FarmBlock);
    private final HandEntity hand;
    private final NpcFarm farm;

    VillageFarming(HandEntity hand) { this.hand = hand; farm = new NpcFarm(hand, hand::getInventory); }
    void pause() { farm.pause(); }

    boolean tick(ServerLevel level) {
        var town = VillageRules.home(hand);
        if (town == null || !town.contains(hand.blockPosition()) || hand.wasHired() || hand.commander() != null
                || hand.isBaby() || hand.isSleeping() || hand.isTrading() || level.isNight()) {
            farm.stop(level);
            return false;
        }
        NpcFarm.census(level, town.id,
                () -> level.getEntitiesOfClass(HandEntity.class, hand.getBoundingBox().inflate(32, 8, 32),
                        peer -> peer.isAlive() && !peer.wasHired() && VillageRules.home(peer) == town),
                peer -> peer.profession() == BandData.Profession.FARMHAND,
                peer -> !peer.isBaby() && !peer.isVillageLord() && !peer.isTrading()
                        && peer.profession() == BandData.Profession.HAULER,
                peer -> peer.setProfession(BandData.Profession.FARMHAND),
                peer -> !peer.isBaby() && !peer.isVillageLord() && !peer.isTrading()
                        && peer.profession() == BandData.Profession.FARMHAND,
                peer -> peer.setProfession(BandData.Profession.HAULER));
        if (hand.profession() != BandData.Profession.FARMHAND) { farm.stop(level); return false; }
        return farm.work(level, town.id, () -> {
            var cells = new ArrayList<BlockPos>();
            for (var pos : BlockPos.withinManhattan(hand.blockPosition(), 16, 3, 16))
                if (town.contains(pos) && level.hasChunkAt(pos) && NpcFarm.cultivable(level, pos, CROPS)) cells.add(pos.immutable());
            return cells;
        }, CROPS);
    }
}
