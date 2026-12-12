package cn.minerealms.ImmersiveAstra.hv;

import com.mojang.logging.LogUtils;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Server-owned permits. Never trust player inventory, client NBT or team membership. */
final class AlfheimFlightData extends SavedData {
    private static final int THAUMIC = 1;
    private static final int STARLIGHT = 2;
    private static final int REQUIRED = THAUMIC | STARLIGHT;
    private static final String FILE = "immersiveastra_alfheim_flights";

    private static final class Progress {
        int permits;
        BlockPos origin;
    }

    private final Map<UUID, Progress> players = new LinkedHashMap<>();

    static AlfheimFlightData get(MinecraftServer server) {
        var storage = server.overworld().getDataStorage();
        return storage.computeIfAbsent(new Factory<>(() -> fromLegacy(storage), AlfheimFlightData::load), FILE);
    }

    static int engine(String id) {
        if (id == null) return 0;
        return switch (id) {
            case "thaumic_engine_iv", "immersiveastra:thaumic_engine_iv", "THAUMIC_IV_V1" -> THAUMIC;
            case "starlight_engine_iv", "immersiveastra:starlight_engine_iv", "STARLIGHT_IV_V1" -> STARLIGHT;
            default -> 0;
        };
    }

    void record(UUID owner, int engine) {
        if (engine != THAUMIC && engine != STARLIGHT) return;
        var progress = players.computeIfAbsent(owner, id -> new Progress());
        if ((progress.permits & engine) == 0) {
            progress.permits |= engine;
            setDirty();
        }
    }

    boolean qualified(UUID owner) {
        var progress = players.get(owner);
        return progress != null && progress.permits == REQUIRED;
    }

    BlockPos origin(UUID owner) {
        var progress = players.get(owner);
        return progress == null ? null : progress.origin;
    }

    void origin(UUID owner, BlockPos pos) {
        if (pos == null && origin(owner) == null) return;
        players.computeIfAbsent(owner, id -> new Progress()).origin = pos == null ? null : pos.immutable();
        setDirty();
    }

    private static AlfheimFlightData load(CompoundTag root, HolderLookup.Provider registries) {
        var data = new AlfheimFlightData();
        for (Tag entry : root.getList("Players", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) entry;
            if (!tag.hasUUID("Owner")) continue;
            var progress = new Progress();
            if (tag.getBoolean("ThaumicIV")) progress.permits |= THAUMIC;
            if (tag.getBoolean("StarlightIV")) progress.permits |= STARLIGHT;
            if (tag.contains("AlfheimOrigin", Tag.TAG_LONG)) progress.origin = BlockPos.of(tag.getLong("AlfheimOrigin"));
            data.players.put(tag.getUUID("Owner"), progress);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        var entries = new ListTag();
        players.forEach((owner, progress) -> {
            var tag = new CompoundTag();
            tag.putUUID("Owner", owner);
            tag.putBoolean("ThaumicIV", (progress.permits & THAUMIC) != 0);
            tag.putBoolean("StarlightIV", (progress.permits & STARLIGHT) != 0);
            if (progress.origin != null) tag.putLong("AlfheimOrigin", progress.origin.asLong());
            entries.add(tag);
        });
        root.put("Players", entries);
        return root;
    }

    // Import once, without taking ownership of the old mission archive or touching other progression.
    private static AlfheimFlightData fromLegacy(DimensionDataStorage storage) {
        var data = new AlfheimFlightData();
        try {
            var root = storage.readTagFromDisk("immersiveastra_hv_program", null,
                    SharedConstants.getCurrentVersion().getDataVersion().getVersion()).getCompound("data");
            for (Tag entry : root.getList("Missions", Tag.TAG_COMPOUND)) {
                var tag = (CompoundTag) entry;
                if (eligible(tag)) data.record(tag.getUUID("Owner"), engine(tag.getString("Propulsion")));
            }
            for (Tag entry : root.getList("Players", Tag.TAG_COMPOUND)) {
                var tag = (CompoundTag) entry;
                if (tag.hasUUID("Owner") && tag.contains("AlfheimOrigin", Tag.TAG_LONG)) {
                    data.origin(tag.getUUID("Owner"), BlockPos.of(tag.getLong("AlfheimOrigin")));
                }
            }
        } catch (FileNotFoundException ignored) {
            // New world.
        } catch (IOException ex) {
            LogUtils.getLogger().warn("Cannot import legacy HV flight archive", ex);
        }
        return data;
    }

    static boolean eligible(CompoundTag m) {
        return m.hasUUID("Owner") && "L10".equals(m.getString("Vehicle"))
                && m.contains("Active", Tag.TAG_BYTE) && !m.getBoolean("Active")
                && m.contains("Crewed", Tag.TAG_BYTE) && !m.getBoolean("Crewed")
                && m.getBoolean("Landed") && m.getBoolean("Flight") && m.getBoolean("Orbit")
                && m.getBoolean("Collected") && m.getInt("Transfers") == 2
                && "minecraft:overworld".equals(m.getString("Home"))
                && "minecraft:overworld".equals(m.getString("Dimension"));
    }
}
