package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

import java.util.LinkedHashMap;
import java.util.Map;

final class StationExpansion {
    private StationExpansion() {}

    static void order(ServerLevel level, StationData.Station station, Player player, int deck) {
        if (station.archived || !station.phased() || station.expansionJob != 0 || deck != station.completedDecks + 1
                || station.cabins.job!=null || station.status != StationData.Status.READY || station.travel != StationData.Travel.IDLE) {
            player.displayClientMessage(Component.translatable("immersiveastra.station.expansion.unavailable"), true);
            return;
        }
        var predecessor = deck == 1 ? StationModule.ASSEMBLY : StationModule.MATERIALS;
        if (!StationModules.processorConnected(level, station, predecessor, true)) {
            player.displayClientMessage(Component.translatable("immersiveastra.station.expansion.prerequisite", predecessor.name), true);
            return;
        }
        var items = new LinkedHashMap<>(StationTemplate.expansionBill(station, deck));
        items.put(deck == 1 ? StationEquipment.UPPER_DECK.get() : StationEquipment.LOWER_DECK.get(), 1);
        if (!pay(player, items)) return;
        station.expansionJob = deck;
        station.wake();
        station.expansionCursor = 0;
        station.revision++;
        StationData.get(level.getServer()).setDirty();
        player.displayClientMessage(Component.translatable("immersiveastra.station.expansion.started"), true);
    }

    static boolean canPay(Player player, Map<Item, Integer> bill) {
        if (player.isCreative()) return true;
        var inventory = player.getInventory().items;
        var missing = Component.translatable("immersiveastra.station.expansion.materials");
        boolean complete = true;
        for (var entry : bill.entrySet()) {
            int available = 0;
            for (var stack : inventory) if (stack.is(entry.getKey())) available += stack.getCount();
            if (available < entry.getValue()) {
                missing.append("  ").append(Component.translatable("immersiveastra.station.expansion.material",
                        entry.getKey().getDescription(), entry.getValue() - available));
                complete = false;
            }
        }
        if (!complete) {
            player.displayClientMessage(missing, false);
            return false;
        }
        return true;
    }

    static boolean pay(Player player, Map<Item, Integer> bill) {
        if (player.isCreative()) return true;
        if (!canPay(player, bill)) return false;
        var inventory = player.getInventory().items;
        for (var entry : bill.entrySet()) {
            int remaining = entry.getValue();
            for (var stack : inventory) {
                if (!stack.is(entry.getKey())) continue;
                int amount = Math.min(remaining, stack.getCount());
                stack.shrink(amount);
                remaining -= amount;
                if (remaining == 0) break;
            }
        }
        player.getInventory().setChanged();
        return true;
    }

    static void tick(ServerLevel level, StationData.Station station) {
        if (station.archived || station.expansionJob == 0 || station.status != StationData.Status.READY || station.travel != StationData.Travel.IDLE) return;
        var cells = StationTemplate.expansionCells(station, station.expansionJob);
        int limit = Math.min(cells.size(), station.expansionCursor + 8);
        for (; station.expansionCursor < limit; station.expansionCursor++) {
            var cell = cells.get(station.expansionCursor);
            var pos = station.anchor().offset(cell.local());
            if (!level.hasChunkAt(pos)) return;
            var old = level.getBlockState(pos);
            if (old.equals(cell.state())) continue;
            if (!old.isAir() || !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) {
                station.failure = "Expansion obstructed at " + pos.toShortString();
                return;
            }
            if (!level.setBlock(pos, cell.state(), Block.UPDATE_CLIENTS)) return;
            StationData.get(level.getServer()).setDirty();
        }
        if (station.expansionCursor == cells.size()) {
            station.completedDecks = station.expansionJob;
            if (station.openPassages) StationTopology.openDeckConnection(level, station, station.completedDecks);
            station.expansionJob = station.expansionCursor = 0;
            station.failure = "";
            station.revision++;
            StationPressure.invalidate(level, station);
            StationData.get(level.getServer()).setDirty();
        }
    }
}
