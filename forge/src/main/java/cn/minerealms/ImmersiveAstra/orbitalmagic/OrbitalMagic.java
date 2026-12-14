package cn.minerealms.ImmersiveAstra.orbitalmagic;

import cn.minerealms.ImmersiveAstra.orbitalmagic.astral.OrbitalAstral;
import cn.minerealms.ImmersiveAstra.orbitalmagic.rift.OrbitalRift;
import cn.minerealms.ImmersiveAstra.orbitalmagic.thaum.OrbitalThaum;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class OrbitalMagic extends SavedData {
    private static final int SPECTRUM = 1;
    private static final int FURNACE = 2;
    private static final int LAB_RANGE = 32;
    private static final int SERVICE_RESERVE_EU = 100_000;

    private record Proof(UUID owner, int flags) {}

    private final Map<UUID, Proof> proofs = new HashMap<>();

    public static void register(IEventBus bus) {
        OrbitalAstral.register(bus);
        OrbitalThaum.register(bus);
        OrbitalRift.register(bus);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        OrbitalAstral.displayItems(output);
        OrbitalThaum.displayItems(output);
        OrbitalRift.displayItems(output);
    }

    public static void recipes(Consumer<FinishedRecipe> provider) {
        OrbitalAstral.recipes(provider);
        OrbitalThaum.recipes(provider);
        OrbitalRift.recipes(provider);
    }

    /** Extension blocks must stay near an existing commissioned station. */
    public static StationData.Station station(ServerLevel level, BlockPos pos) {
        if (!level.dimension().equals(StationService.host(level.getServer())) || !level.hasChunkAt(pos)) return null;
        var station = StationData.get(level.getServer()).at(pos.getX() + .5, pos.getZ() + .5);
        if (station == null || !operational(station) || !level.hasChunkAt(station.core())) return null;
        return withinLabRange(station, pos) ? station : null;
    }

    public static boolean withinLabRange(StationData.Station station, BlockPos pos) {
        return station.anchor().distSqr(pos) <= LAB_RANGE * LAB_RANGE;
    }

    private static boolean operational(StationData.Station station) {
        return !station.archived && !station.isElevator() && station.commissioned && station.status == StationData.Status.READY
                && station.travel == StationData.Travel.IDLE && station.energy >= SERVICE_RESERVE_EU
                && station.oxygen > 0 && station.absorber > 0;
    }

    public static boolean trySpend(ServerLevel level, StationData.Station station, long amount) {
        if (amount <= 0 || station == null || station(level, station.core()) != station
                || amount > station.energy - SERVICE_RESERVE_EU) return false;
        station.energy -= amount;
        StationData.get(level.getServer()).setDirty();
        return true;
    }

    public static void recordSpectrum(ServerLevel level, StationData.Station station, UUID owner) {
        record(level, station, owner, SPECTRUM);
    }

    public static void recordFurnace(ServerLevel level, StationData.Station station, UUID owner) {
        record(level, station, owner, FURNACE);
    }

    public static boolean hasSpectrum(ServerLevel level, StationData.Station station, UUID owner) {
        return has(level, station, owner, SPECTRUM);
    }

    public static boolean hasFurnace(ServerLevel level, StationData.Station station, UUID owner) {
        return has(level, station, owner, FURNACE);
    }

    private static void record(ServerLevel level, StationData.Station station, UUID owner, int flag) {
        if (station == null || !station.owns(owner) || station(level, station.core()) != station) return;
        var data = get(level);
        var existing = data.proofs.get(station.id);
        int flags = existing != null && existing.owner.equals(owner) ? existing.flags : 0;
        if ((flags & flag) != 0) return;
        data.proofs.put(station.id, new Proof(owner, flags | flag));
        data.setDirty();
    }

    private static boolean has(ServerLevel level, StationData.Station station, UUID owner, int flag) {
        if (station == null || !station.owns(owner)) return false;
        var proof = get(level).proofs.get(station.id);
        return proof != null && proof.owner.equals(owner) && (proof.flags & flag) != 0;
    }

    private static OrbitalMagic get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(OrbitalMagic::load, OrbitalMagic::new, "immersiveastra_orbital_magic");
    }

    private static OrbitalMagic load(CompoundTag root) {
        var data = new OrbitalMagic();
        for (Tag entry : root.getList("Proofs", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) entry;
            if (!tag.hasUUID("Station") || !tag.hasUUID("Owner")) continue;
            int flags = tag.getInt("Flags") & (SPECTRUM | FURNACE);
            if (flags != 0) data.proofs.put(tag.getUUID("Station"), new Proof(tag.getUUID("Owner"), flags));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag root) {
        var records = new ListTag();
        proofs.forEach((station, proof) -> {
            var tag = new CompoundTag();
            tag.putUUID("Station", station);
            tag.putUUID("Owner", proof.owner);
            tag.putInt("Flags", proof.flags);
            records.add(tag);
        });
        root.put("Proofs", records);
        return root;
    }
}
