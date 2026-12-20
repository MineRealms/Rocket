package cn.minerealms.ImmersiveAstra.rocket;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import cn.minerealms.ImmersiveAstra.storage.PlayerCheckpoint;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.function.Function;

final class S50SupplyStorage {
    private static final String CLAIM = "AstraS50AcceptedClaim";

    @FunctionalInterface
    interface Reader {
        CompoundTag read(Path path) throws IOException;
    }

    record Plan(ListTag inventory, ListTag remaining, int count) {}

    private S50SupplyStorage() {}

    static Plan plan(Inventory inventory, ListTag cargo, Function<CompoundTag, ItemStack> read, Function<ItemStack, Tag> write) {
        var staged = new Inventory(inventory.player);
        staged.load(inventory.save(new ListTag()));
        var main = new SimpleContainer(staged.items.stream().map(ItemStack::copy).toArray(ItemStack[]::new));
        var remaining = new ListTag();
        int accepted = 0;
        for (var row : cargo) {
            var stack = read.apply((CompoundTag) row);
            if (stack.isEmpty()) {
                remaining.add(row.copy());
                continue;
            }
            int perSlot = Math.min(stack.getMaxStackSize(), main.getMaxStackSize());
            if (perSlot <= 0) {
                remaining.add(row.copy());
                continue;
            }
            while (!stack.isEmpty()) {
                var piece = stack.split(perSlot);
                int leftover = main.addItem(piece).getCount();
                accepted += piece.getCount() - leftover;
                if (leftover == 0) continue;
                if (stack.isEmpty()) stack = piece.copyWithCount(leftover);
                else stack.grow(leftover);
                break;
            }
            if (!stack.isEmpty()) remaining.add(write.apply(stack));
        }
        for (int slot = 0; slot < main.getContainerSize(); slot++) staged.items.set(slot, main.getItem(slot));
        return new Plan(staged.save(new ListTag()), remaining, accepted);
    }

    static Path playerFile(ServerPlayer player) {
        return PlayerCheckpoint.file(player);
    }

    static boolean accepted(ServerPlayer player, UUID token) {
        var tag = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return tag.hasUUID(CLAIM) && token.equals(tag.getUUID(CLAIM));
    }

    static boolean savedAcceptance(ServerPlayer player, UUID token, Reader reader, String loaderData) throws IOException {
        var root = reader.read(playerFile(player));
        if (player.serverLevel().getServer().isSingleplayerOwner(player.getGameProfile()))
            root = root.getCompound("Data").getCompound("Player");
        if (!root.contains("Inventory", Tag.TAG_LIST)) throw new IOException("Missing saved inventory for " + player.getUUID());
        var tag = root.getCompound(loaderData).getCompound(Player.PERSISTED_NBT_TAG);
        return tag.hasUUID(CLAIM) && token.equals(tag.getUUID(CLAIM));
    }

    /** Verify the normal player save before publishing the inventory change to the client. */
    static boolean grant(ServerPlayer player, UUID token, Plan plan, Reader reader, String loaderData) throws IOException {
        var inventory = player.getInventory();
        var original = inventory.save(new ListTag());
        var data = player.getPersistentData();
        var previous = data.get(Player.PERSISTED_NBT_TAG);
        var updated = data.getCompound(Player.PERSISTED_NBT_TAG).copy();
        updated.putUUID(CLAIM, token);
        boolean verified = false;
        try {
            inventory.load(plan.inventory());
            data.put(Player.PERSISTED_NBT_TAG, updated);
            PlayerCheckpoint.save(player);
            verified = savedAcceptance(player, token, reader, loaderData);
            return verified;
        } finally {
            if (!verified) {
                inventory.load(original);
                if (previous == null) data.remove(Player.PERSISTED_NBT_TAG);
                else data.put(Player.PERSISTED_NBT_TAG, previous);
            }
            inventory.setChanged();
        }
    }

    static void write(Path file, CompoundTag root) throws IOException {
        Files.createDirectories(file.getParent());
        var temp = Files.createTempFile(file.getParent(), file.getFileName() + "-", ".tmp");
        try {
            try (var out = Files.newOutputStream(temp)) {
                NbtIo.writeCompressed(root, out);
            }
            try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException error) {
                com.mojang.logging.LogUtils.getLogger().warn("Could not remove temporary S-50 save {}", temp, error);
            }
        }
    }
}
