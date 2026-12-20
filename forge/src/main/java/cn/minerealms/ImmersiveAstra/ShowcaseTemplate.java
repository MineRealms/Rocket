package cn.minerealms.ImmersiveAstra;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Resolve placeholder owners before the integrated server creates its levels and caches SavedData. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class ShowcaseTemplate {
    private static final UUID PLACEHOLDER = UUID.fromString("06bed701-63e1-474a-b280-d1a45a5901aa");
    private static final Set<String> OWNER_FIELDS = Set.of("Owner", "owner", "Pilot");
    private static final List<String> TABLES = List.of(
            "immersiveastra_player_stations", "immersiveastra_orbital_vessels",
            "immersiveastra_telemetry_assets", "immersiveastra_workflows",
            "ia_whiteboards", "immersiveastra_freight", "immersiveastra_hv_program");

    private ShowcaseTemplate() {}

    @SubscribeEvent
    public static void prepare(ServerAboutToStartEvent event) {
        var server = event.getServer();
        if (server.isDedicatedServer()) return;
        Path data = server.getWorldPath(LevelResource.ROOT).resolve("data");
        Path marker = data.resolve("ia-template-v1");
        if (!Files.isDirectory(data, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) return;
        var profile = server.getSingleplayerProfile();
        if (profile == null || profile.getId() == null) return;
        try {
            if (Files.size(marker) != 36 || !PLACEHOLDER.toString().equals(Files.readString(marker))) return;
            for (String name : TABLES) {
                Path file = data.resolve(name + ".dat");
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                CompoundTag root = NbtIo.readCompressed(file.toFile());
                if (!bind(root.getCompound("data"), profile.getId())) continue;
                Path temp = Files.createTempFile(data, "ia-template-", ".tmp");
                try {
                    NbtIo.writeCompressed(root, temp.toFile());
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(temp);
                }
            }
            Files.delete(marker);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot bind the Immersive Astra demo save to its local player", ex);
        }
    }

    // Freight controls live in chunks, which can load long after the first launch.
    public static UUID resolveControlOwner(net.minecraft.server.MinecraftServer server, UUID owner) {
        if (!PLACEHOLDER.equals(owner) || server.isDedicatedServer()) return owner;
        var profile = server.getSingleplayerProfile();
        return profile == null || profile.getId() == null ? owner : profile.getId();
    }

    static boolean bind(Tag value, UUID owner) {
        boolean changed = false;
        if (value instanceof CompoundTag compound) {
            for (String key : compound.getAllKeys()) {
                if (OWNER_FIELDS.contains(key) && compound.hasUUID(key) && PLACEHOLDER.equals(compound.getUUID(key))) {
                    compound.putUUID(key, owner);
                    changed = true;
                } else {
                    changed |= bind(compound.get(key), owner);
                }
            }
        } else if (value instanceof ListTag list) {
            for (Tag item : list) changed |= bind(item, owner);
        }
        return changed;
    }
}
