package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Segregated light fuel and LOX, moved only as complete paired batches. */
public final class TankerDepot {
    public static final String FUEL = "gtceu:light_fuel";
    public static final int FUEL_MB = 1000, LOX_MB = 1800, POWER = 100_000;
    public static final double MASS = HvCargo.payload(0, FUEL_MB, LOX_MB) - HvCargo.BUS_MASS;
    private static final int CAPACITY = 200;
    private final Map<UUID, Integer> batches = new HashMap<>();
    private final Map<UUID, UUID> deliveries = new HashMap<>();
    private final Map<UUID, UUID> refills = new HashMap<>();

    public int available(UUID station) { return batches.getOrDefault(station, 0); }

    public boolean delivered(UUID station, UUID ship) {
        return station != null && station.equals(deliveries.get(ship));
    }

    /** A signed refill can outlive the ship snapshot or the pilot's station grant. */
    public boolean replayRefill(UUID station, UUID ship, HvFlightComputer flight) {
        return station != null && station.equals(refills.get(ship)) && flight.refuel();
    }

    public boolean accept(UUID station, UUID ship) {
        if (deliveries.containsKey(ship)) return delivered(station, ship);
        if (available(station) >= CAPACITY) return false;
        deliveries.put(ship, station);
        batches.put(station, available(station) + 1);
        return true;
    }

    public boolean refuel(UUID station, UUID ship, HvFlightComputer flight) {
        if (refills.containsKey(ship)) return replayRefill(station, ship, flight);
        if (available(station) == 0 || !flight.refuel()) return false;
        refills.put(ship, station);
        batches.put(station, available(station) - 1);
        return true;
    }

    public void load(CompoundTag root) {
        for (Tag value : root.getList("TankerStock", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag)value;
            int count = row.getInt("Batches");
            if (count < 0 || count > CAPACITY || batches.putIfAbsent(row.getUUID("Station"), count) != null)
                throw new IllegalStateException("Invalid tanker stock");
        }
        readReceipts(root, "TankerDeliveries", deliveries);
        readReceipts(root, "TankerRefills", refills);
    }

    private static void readReceipts(CompoundTag root, String key, Map<UUID, UUID> receipts) {
        for (Tag value : root.getList(key, Tag.TAG_COMPOUND)) {
            var row = (CompoundTag)value;
            if (receipts.putIfAbsent(row.getUUID("Ship"), row.getUUID("Station")) != null)
                throw new IllegalStateException("Duplicate tanker receipt");
        }
    }

    public void save(CompoundTag root) {
        var stock = new ListTag();
        batches.forEach((station, count) -> {
            var row = new CompoundTag();
            row.putUUID("Station", station);
            row.putInt("Batches", count);
            stock.add(row);
        });
        root.put("TankerStock", stock);
        saveReceipts(root, "TankerDeliveries", deliveries);
        saveReceipts(root, "TankerRefills", refills);
    }

    private static void saveReceipts(CompoundTag root, String key, Map<UUID, UUID> receipts) {
        var rows = new ListTag();
        receipts.forEach((ship, station) -> {
            var row = new CompoundTag();
            row.putUUID("Ship", ship);
            row.putUUID("Station", station);
            rows.add(row);
        });
        root.put(key, rows);
    }
}
