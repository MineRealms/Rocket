package cn.minerealms.ImmersiveAstra.platform.neo;

import cn.minerealms.ImmersiveAstra.core.body.BodyCatalog;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class IntegrationSavedData extends SavedData {
    private String backend = "";
    private BodyCatalog catalog;
    private net.minecraft.resources.ResourceLocation stationHost;

    private IntegrationSavedData() {}

    private IntegrationSavedData(CompoundTag tag) {
        if (tag.getInt("Schema") != 1) throw new IllegalStateException("Unsupported integration save schema");
        backend = tag.getString("Backend");
        if (!backend.equals("builtin") && !backend.equals("gcyr"))
            throw new IllegalStateException("Unknown saved planet backend: " + backend);
        catalog = BodyCatalog.load(tag.getCompound("Catalog"));
        if (tag.contains("StationHost")) stationHost = net.minecraft.resources.ResourceLocation.tryParse(tag.getString("StationHost"));
    }

    public static IntegrationSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(IntegrationSavedData::new, (tag, registries) -> new IntegrationSavedData(tag)), "immersiveastra_integration");
    }

    public String backend() { return backend; }

    net.minecraft.resources.ResourceLocation stationHost(MinecraftServer server, BodyCatalog next) {
        if (stationHost != null) return stationHost;
        var old = server.getLevel(cn.minerealms.ImmersiveAstra.space.SpaceRuntime.SPACE);
        var earth = next.binding(net.minecraft.world.level.Level.OVERWORLD, "gcyr");
        boolean oldInstallations = old != null
                && (cn.minerealms.ImmersiveAstra.station.StationSystems.hasStoredStations(old)
                || cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.hasStoredRoutes(old));
        stationHost = earth == null || oldInstallations || server.getLevel(earth.counterpart()) == null
                ? cn.minerealms.ImmersiveAstra.space.SpaceRuntime.SPACE.location() : earth.counterpart().location();
        setDirty();
        return stationHost;
    }

    public void bind(String selected, BodyCatalog next) {
        if (!backend.isEmpty() && !backend.equals(selected))
            throw new IllegalStateException("World provider is pinned to " + backend + "; migration required");
        if (catalog != null) next.checkExistingBindings(catalog);
        if (!selected.equals(backend) || catalog == null || !catalog.hash().equals(next.hash())) {
            backend = selected;
            catalog = next;
            setDirty();
        }
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        tag.putInt("Schema", 1);
        tag.putString("Backend", backend);
        if (catalog != null) tag.put("Catalog", catalog.save());
        if (stationHost != null) tag.putString("StationHost", stationHost.toString());
        return tag;
    }
}
