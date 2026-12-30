package cn.minerealms.ImmersiveAstra.rocket;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Part of the elevator construction save. The last shipment and its build ticket share one commit. */
public final class S50ConstructionLedger {
    public static final int PRICE = 128;
    public static final int BATCH = 32;
    private record Receipt(UUID route, UUID owner, CompoundTag before, CompoundTag remaining) {}
    private final Map<UUID, Integer> freight = new LinkedHashMap<>();
    private final Map<UUID, Receipt> receipts = new LinkedHashMap<>();

    public int delivered(UUID route) { return freight.getOrDefault(route, 0); }
    public int allowance(UUID route) { return Math.min(BATCH, PRICE - delivered(route)); }

    public void setBalance(UUID route, int count) {
        if (count < 0 || count > PRICE) throw new IllegalArgumentException("Invalid construction balance");
        if (count == 0) freight.remove(route);
        else freight.put(route, count);
    }

    public boolean signed(UUID ship, UUID route, UUID owner) {
        var receipt = receipts.get(ship);
        return receipt != null && receipt.route.equals(route) && receipt.owner.equals(owner);
    }

    public boolean signed(UUID ship, UUID owner) {
        var receipt = receipts.get(ship);
        return receipt != null && receipt.owner.equals(owner);
    }

    /** A stale ship can reappear with its pre-delivery inventory. Never refill an already unloaded ship. */
    public CompoundTag replay(UUID ship, UUID route, UUID owner, CompoundTag current) {
        var receipt = receipts.get(ship);
        if (!signed(ship, route, owner) || receipt.before == null || !receipt.before.equals(current)) return null;
        return receipt.remaining.copy();
    }

    public boolean receive(UUID ship, UUID route, UUID owner, int count, CompoundTag before, CompoundTag remaining) {
        if (ship == null || route == null || owner == null || count <= 0 || count > allowance(route)
                || before == null || remaining == null || before.equals(remaining) || receipts.containsKey(ship)) return false;
        receipts.put(ship, new Receipt(route, owner, before.copy(), remaining.copy()));
        setBalance(route, delivered(route) + count);
        return true;
    }

    public void rollback(UUID ship, UUID route, int previous) {
        var receipt = receipts.get(ship);
        if (receipt == null || !receipt.route.equals(route)) throw new IllegalStateException("Unknown construction receipt");
        receipts.remove(ship);
        setBalance(route, previous);
    }

    public void load(CompoundTag root) {
        for (var tag : root.getList("Freight", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) tag;
            setBalance(row.getUUID("Route"), Math.max(0, Math.min(PRICE - 1, row.getInt("Count"))));
        }
        for (var tag : root.getList("Receipts", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) tag;
            receipts.putIfAbsent(row.getUUID("Vehicle"), new Receipt(row.getUUID("Route"), row.getUUID("Owner"),
                    row.contains("Before", Tag.TAG_COMPOUND) ? row.getCompound("Before").copy() : null,
                    row.getCompound("Remaining").copy()));
        }
    }

    public CompoundTag save(CompoundTag root) {
        var balances = new ListTag();
        freight.forEach((route, count) -> {
            var row = new CompoundTag();
            row.putUUID("Route", route);
            row.putInt("Count", count);
            balances.add(row);
        });
        var received = new ListTag();
        receipts.forEach((vehicle, receipt) -> {
            var row = new CompoundTag();
            row.putUUID("Vehicle", vehicle);
            row.putUUID("Route", receipt.route);
            row.putUUID("Owner", receipt.owner);
            if (receipt.before != null) row.put("Before", receipt.before.copy());
            row.put("Remaining", receipt.remaining.copy());
            received.add(row);
        });
        root.put("Freight", balances);
        root.put("Receipts", received);
        return root;
    }

    /** Persist before mutating the live ship, including the final shipment's construction cursor. */
    public static boolean commit(ServerLevel level, String name, CompoundTag snapshot) {
        var folder = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT));
        var root = new CompoundTag();
        root.put("data", snapshot);
        NbtUtils.addCurrentDataVersion(root);
        try {
            S50SupplyStorage.write(folder.resolve("data").resolve(name + ".dat"), root);
            return true;
        } catch (IOException failure) {
            com.mojang.logging.LogUtils.getLogger().error("Could not commit S-50 construction receipts", failure);
            return false;
        }
    }
}
