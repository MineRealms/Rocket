package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.docking.gt.DockMachines;
import cn.minerealms.ImmersiveAstra.storage.PlayerCheckpoint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.zip.GZIPInputStream;

/** Commissioning may draw from two independent stores: a GT bus and a player's save.
 * Keep the exact debit plan in the transfer journal until both have been checkpointed. */
final class VesselPayment {
    private static final String RECEIPT = "AstraVesselKit";
    private final UUID ship;
    private final ListTag backpack = new ListTag();

    private VesselPayment(UUID ship) {
        this.ship = ship;
    }

    static VesselPayment take(ServerPlayer player, BlockPos port, int tier, UUID ship, Predicate<ListTag> journal) {
        var payment = new VesselPayment(ship);
        boolean paid = DockMachines.consumeKit(player.serverLevel(), port, tier, player, false, entries -> {
            for (var entry : entries) if (!((CompoundTag)entry).getBoolean("Bus")) payment.backpack.add(entry);
            return journal.test(entries);
        });
        if (!paid) throw new IllegalStateException("Input changed or kit journal unavailable");
        return payment;
    }

    void persist(ServerPlayer player) throws IOException {
        if (backpack.isEmpty()) return;
        // A stale but also empty player file is not proof that this debit was saved.
        var expected = player.getInventory().save(new ListTag());
        checkLive(player);
        checkpoint(player,ship,expected);
        checkLive(player);
    }

    static void checkpoint(ServerPlayer player, UUID ship, ListTag expected) throws IOException {
        player.getPersistentData().putUUID(RECEIPT, ship);
        PlayerCheckpoint.save(player);
        var root = read(PlayerCheckpoint.file(player), player.server.isSingleplayerOwner(player.getGameProfile()));
        if (!verified(root, ship, expected)) throw new IOException("Unconfirmed player debit for vessel " + ship);
    }

    private void checkLive(ServerPlayer player) throws IOException {
        for (var entry : backpack) {
            var debit = (CompoundTag)entry;
            var stack = player.getInventory().getItem(debit.getInt("Slot"));
            if (stack.getCount() != debit.getInt("Before") - debit.getInt("Debit")
                    || !stack.isEmpty() && !BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(debit.getString("Item")))
                throw new IOException("Kit slot changed during vessel commissioning");
        }
    }

    static CompoundTag read(Path path, boolean host) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(path))))) {
            var root = NbtIo.read(in);
            if (root == null) throw new IOException("Missing player save");
            return host ? root.getCompound("Data").getCompound("Player") : root;
        }
    }

    static boolean verified(CompoundTag root, UUID ship, ListTag expected) {
        if (!root.contains("Inventory", Tag.TAG_LIST) || !root.getList("Inventory", Tag.TAG_COMPOUND).equals(expected))
            return false;
        for (var key : new String[]{"ForgeData", "NeoForgeData"}) {
            var data = root.getCompound(key);
            if (data.hasUUID(RECEIPT) && data.getUUID(RECEIPT).equals(ship)) return true;
        }
        return false;
    }
}
