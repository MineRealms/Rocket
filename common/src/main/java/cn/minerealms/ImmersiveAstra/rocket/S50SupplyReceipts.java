package cn.minerealms.ImmersiveAstra.rocket;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Receipts preserve the original stacks and remain queryable after the recipient collects them. */
final class S50SupplyReceipts {
    private static final int MAX_WAITING_PER_STATION = 16;
    private static final int MAX_EMPTY_HISTORY = 2048;
    private final LinkedHashMap<UUID, Receipt> entries = new LinkedHashMap<>();

    private final LinkedHashMap<UUID, Claim> claims = new LinkedHashMap<>();

    record Receipt(UUID ship, UUID station, UUID actor, ListTag stacks) {}
    record Claim(UUID player, UUID token, UUID ship, boolean hadSave, ListTag remaining) {}

    S50SupplyReceipts copy() {
        var result = new S50SupplyReceipts();
        result.entries.putAll(entries);
        result.claims.putAll(claims);
        return result;
    }

    boolean canReceive(UUID station) {
        return entries.values().stream().filter(receipt -> station.equals(receipt.station())
                && !receipt.stacks().isEmpty()).limit(MAX_WAITING_PER_STATION).count() < MAX_WAITING_PER_STATION;
    }

    boolean signed(UUID ship, UUID actor) {
        var receipt = entries.get(ship);
        return receipt != null && actor.equals(receipt.actor());
    }

    boolean receive(UUID ship, UUID station, UUID actor, ListTag stacks) {
        var previous = entries.get(ship);
        if (previous != null) return station.equals(previous.station()) && actor.equals(previous.actor());
        if (stacks.isEmpty() || !canReceive(station)) return false;
        entries.put(ship, new Receipt(ship, station, actor, stacks.copy()));
        return true;
    }

    Receipt next(UUID station) {
        return entries.values().stream().filter(receipt -> station.equals(receipt.station()) && !receipt.stacks().isEmpty() && !claims.containsKey(receipt.ship()))
                .findFirst().orElse(null);
    }

    Claim pending(UUID player) {
        return claims.values().stream().filter(claim -> player.equals(claim.player())).findFirst().orElse(null);
    }

    Claim reserve(Receipt receipt, UUID player, boolean hadSave, ListTag remaining) {
        if (entries.get(receipt.ship()) != receipt || claims.containsKey(receipt.ship()) || pending(player) != null)
            throw new IllegalStateException("S-50 collection already reserved");
        var claim = new Claim(player, UUID.randomUUID(), receipt.ship(), hadSave, remaining.copy());
        claims.put(receipt.ship(), claim);
        return claim;
    }

    void resolve(Claim claim, boolean paid) {
        if (!claims.remove(claim.ship(), claim)) return;
        if (paid) {
            var receipt = entries.get(claim.ship());
            entries.put(receipt.ship(), new Receipt(receipt.ship(), receipt.station(), receipt.actor(), claim.remaining().copy()));
        }
        prune();
    }

    private void prune() {
        long excess = entries.values().stream().filter(receipt -> receipt.stacks().isEmpty()).count() - MAX_EMPTY_HISTORY;
        var iterator = entries.values().iterator();
        while (excess > 0 && iterator.hasNext()) {
            if (iterator.next().stacks().isEmpty()) {
                iterator.remove();
                excess--;
            }
        }
    }

    void load(CompoundTag root) {
        for (var tag : root.getList("Receipts", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) tag;
            if (row.hasUUID("Ship") && row.hasUUID("Station") && row.hasUUID("Actor")) {
                entries.put(row.getUUID("Ship"), new Receipt(row.getUUID("Ship"), row.getUUID("Station"), row.getUUID("Actor"),
                        row.getList("Stacks", Tag.TAG_COMPOUND)));
            }
        }
        for (var tag : root.getList("Claims", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) tag;
            if (!row.hasUUID("Ship") || !row.hasUUID("Player") || !row.hasUUID("Token")) continue;
            UUID ship = row.getUUID("Ship");
            if (entries.containsKey(ship)) claims.put(ship, new Claim(row.getUUID("Player"), row.getUUID("Token"), ship,
                    row.getBoolean("HadSave"), row.getList("Remaining", Tag.TAG_COMPOUND)));
        }
    }

    CompoundTag save(CompoundTag root) {
        var rows = new ListTag();
        entries.forEach((ship, receipt) -> {
            var row = new CompoundTag();
            row.putUUID("Ship", ship);
            row.putUUID("Station", receipt.station());
            row.putUUID("Actor", receipt.actor());
            row.put("Stacks", receipt.stacks().copy());
            rows.add(row);
        });
        root.put("Receipts", rows);
        var pending = new ListTag();
        claims.values().forEach(claim -> {
            var row = new CompoundTag();
            row.putUUID("Player", claim.player());
            row.putUUID("Token", claim.token());
            row.putUUID("Ship", claim.ship());
            row.putBoolean("HadSave", claim.hadSave());
            row.put("Remaining", claim.remaining().copy());
            pending.add(row);
        });
        root.put("Claims", pending);
        return root;
    }
}
