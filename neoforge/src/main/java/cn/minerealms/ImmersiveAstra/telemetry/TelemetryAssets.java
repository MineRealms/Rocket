package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

public final class TelemetryAssets extends SavedData {
    record Address(ResourceKey<Level> dimension, BlockPos pos) {
        static Address at(ServerLevel level, BlockPos pos) { return new Address(level.dimension(), pos.immutable()); }

        CompoundTag write() {
            var data = new CompoundTag();
            data.putString("Dimension", dimension.location().toString());
            data.putLong("Pos", pos.asLong());
            return data;
        }

        static Address read(CompoundTag data) {
            var dimension = ResourceLocation.tryParse(data.getString("Dimension"));
            return dimension == null || !data.contains("Pos", Tag.TAG_LONG) ? null
                    : new Address(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(data.getLong("Pos")));
        }
    }

    static final class Asset {
        final UUID id;
        final UUID owner;
        final ResourceLocation type;
        boolean team;
        UUID craft;
        UUID lastFlight;
        final java.util.Set<UUID> recoveredCraft = new java.util.HashSet<>();
        double lastElapsed;
        UUID focus;
        Asset(UUID id, UUID owner, ResourceLocation type) { this.id = id; this.owner = owner; this.type = type; }
    }

    private static final ResourceLocation CENTER = TelemetrySystems.id("telemetry_center");

    public record Registered(UUID id, UUID owner, ResourceLocation type, ResourceKey<Level> dimension, BlockPos pos) {}

    public static boolean centerType(ResourceLocation type) {
        return CENTER.equals(type) || TelemetrySystems.id("telemetry_core").equals(type);
    }

    public Registered registered(ServerLevel level, BlockPos pos) {
        var address = Address.at(level, pos);
        var asset = assets.get(address);
        return asset == null ? null : reference(address, asset);
    }

    public java.util.List<Registered> boardCenters(UUID viewer) {
        return assets.entrySet().stream().filter(e -> mayView(e.getValue(), viewer))
                .map(e -> reference(e.getKey(), e.getValue()))
                .sorted(java.util.Comparator.comparing(Registered::id)).toList();
    }

    public Registered registered(UUID id) {
        return assets.entrySet().stream().filter(entry -> entry.getValue().id.equals(id))
                .map(entry -> reference(entry.getKey(), entry.getValue())).findFirst().orElse(null);
    }

    public java.util.List<Registered> visible(UUID centerId, UUID viewer) {
        var center = assets.values().stream().filter(asset -> asset.id.equals(centerId)).findFirst().orElse(null);
        if (!mayView(center, viewer)) return java.util.List.of();
        return assets.entrySet().stream()
                .filter(entry -> entry.getValue().owner.equals(center.owner)
                        || center.team && TelemetryTeams.sameTeam(center.owner, entry.getValue().owner))
                .map(entry -> reference(entry.getKey(), entry.getValue())).toList();
    }

    public boolean canView(UUID center, UUID actor) {
        return assets.values().stream().anyMatch(asset -> asset.id.equals(center) && mayView(asset, actor));
    }

    public boolean shares(UUID center, UUID owner) {
        return assets.values().stream().anyMatch(asset -> asset.id.equals(center)
                && (asset.owner.equals(owner) || asset.team && TelemetryTeams.sameTeam(asset.owner, owner)));
    }

    private static Registered reference(Address address, Asset asset) {
        return new Registered(asset.id, asset.owner, asset.type, address.dimension, address.pos);
    }
    private final Map<Address, Asset> assets = new LinkedHashMap<>();
    // Last radio contact for unloaded or recovered vehicles. Never used for command authorization.
    private static final int HISTORY_LIMIT = 1024;
    private final LinkedHashMap<UUID,CompoundTag> history = new LinkedHashMap<>();

    @SubscribeEvent
    public static void lastContact(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof cn.minerealms.ImmersiveAstra.hv.FlightRocket ship)
                || !(event.getLevel() instanceof ServerLevel level) || ship.owner() == null || ship.staged()
                || ship.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION) return;
        var flight = ship.telemetry();
        if (flight == null) return;
        var data = get(level.getServer());
        var contact = Address.at(level,ship.blockPosition()).write();
        contact.putUUID("Owner",ship.owner());
        contact.putUUID("Mission",ship.missionId());
        contact.putString("Vehicle",ship instanceof RocketEntity ? "S-50" : ship.vehicle().display);
        contact.putString("Phase",flight.phase().name());
        contact.putDouble("Seconds",flight.elapsed());
        contact.putDouble("Altitude",flight.altitude());
        contact.putDouble("Peak",flight.peakAltitude());
        var procedure = FlightProcedure.live(ship,flight);
        if (ship.landed() && ship.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.DISCARDED) {
            contact.putBoolean("Recovered",true);
            procedure = procedure.recovered();
        }
        contact.put("Procedure",procedure.save());
        data.history.putLast(ship.missionId(),contact);
        if (data.history.size() > HISTORY_LIMIT) data.history.pollFirstEntry();
        data.setDirty();
    }

    void appendHistory(TelemetryCenterMachine center, java.util.List<TelemetryReport.Row> rows) {
        var present = new java.util.HashSet<UUID>();
        for (var row : rows) if (row.id() != null) present.add(row.id());
        int shown = 0;
        for (var entry : history.reversed().entrySet()) {
            var data = entry.getValue();
            if (present.contains(entry.getKey()) || !center.allows(data.getUUID("Owner"))) continue;
            var address = Address.read(data);
            if (address == null) continue;
            var title = TelemetryCenterMachine.message(data.getBoolean("Recovered") ? "stored" : "last_contact",
                    data.getString("Vehicle"),net.minecraft.network.chat.Component.translatableWithFallback(
                            "immersiveastra.lunar.flight.phase." + data.getString("Phase").toLowerCase(java.util.Locale.ROOT),
                            data.getString("Phase")));
            rows.add(new TelemetryReport.Row("flight",entry.getKey(),title,java.util.List.of(
                    TelemetryCenterMachine.message("flight",Math.round(data.getDouble("Seconds")),Math.round(data.getDouble("Altitude"))),
                    TelemetryCenterMachine.message("peak",Math.round(data.getDouble("Peak"))),
                    TelemetryCenterMachine.message("position",address.dimension.location().toString(),address.pos.toShortString())),
                    FlightProcedure.read(data.getCompound("Procedure"))));
            if (++shown == 24) break;
        }
    }

    public static TelemetryAssets get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(TelemetryAssets::new, TelemetryAssets::load),
                "immersiveastra_telemetry_assets");
    }

    static ResourceLocation trackable(ResourceLocation id) {
        if (!id.getNamespace().equals("immersiveastra")) return null;
        if (centerType(id) || id.getPath().endsWith("_launch_pad")) return id;
        return switch (id.getPath()) {
            case "mission_control", "launch_complex", "hv_photovoltaic_station",
                    "space_elevator_ground_terminal", "heavy_space_elevator_ground_terminal", "return_dock", "heavy_return_dock",
                    "workflow_flight", "workflow_logistics", "workflow_signals" -> id;
            default -> null;
        };
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer
                || !(event.getLevel() instanceof ServerLevel level)) return;
        var pos = event.getPos();
        var type = trackable(BuiltInRegistries.BLOCK.getKey(event.getPlacedBlock().getBlock()));
        if (type == null) return;
        var data = get(level.getServer());
        var address = Address.at(level, pos);
        var previous = data.assets.get(address);
        if (centerType(type) && previous != null && previous.type.equals(type) && previous.owner.equals(player.getUUID())) {
            // Rebuilding an owned core at its original address preserves the warehouse and workflow bindings.
            return;
        }
        data.assets.put(address, new Asset(UUID.randomUUID(), player.getUUID(), type));
        data.setDirty();
    }

    public static void heavyAssembled(ServerLevel level, BlockPos controller, UUID craft) {
        var data = get(level.getServer());
        var asset = data.assets.get(Address.at(level, controller));
        if (asset != null && TelemetrySystems.id("launch_complex").equals(asset.type)) {
            asset.craft = craft;
            data.setDirty();
        }
    }

    public static void heavyRecovered(ServerLevel level, BlockPos controller, RocketEntity rocket) {
        var data = get(level.getServer());
        var asset = data.assets.get(Address.at(level, controller));
        if (asset == null || !rocket.getUUID().equals(asset.craft)) return;
        asset.lastFlight = rocket.getUUID();
        asset.recoveredCraft.add(rocket.getUUID());
        asset.lastElapsed = rocket.telemetry().elapsed();
        data.setDirty();
    }

    public boolean heavyWasRecovered(Registered pad, UUID craft) {
        var asset = assets.get(new Address(pad.dimension(), pad.pos()));
        return asset != null && asset.id.equals(pad.id()) && asset.owner.equals(pad.owner())
                && asset.recoveredCraft.contains(craft);
    }

    public UUID trackedCraft(Registered pad) {
        var asset = assets.get(new Address(pad.dimension(), pad.pos()));
        return asset != null && asset.id.equals(pad.id()) ? asset.craft : null;
    }

    Asset at(Address address) { return assets.get(address); }
    public static boolean controls(ServerLevel level, BlockPos pos, UUID player) {
        var storage = get(level.getServer());
        var address = Address.at(level, pos);
        var asset = storage.assets.get(address);
        if (asset != null) return asset.owner.equals(player);
        var machine = level.hasChunkAt(pos) ? MetaMachine.getMachine(level, pos) : null;
        return machine != null
                && player.equals(machine.getOwnerUUID()) && trackable(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock())) != null;
    }

    // Upgrade earlier NeoForge saves in place. Never assign an existing record to a new operator on UI access.
    Asset ensure(TelemetryCenterMachine center) {
        if (center.solar || center.getOwnerUUID() == null) return null;
        var address = center.address();
        var asset = assets.get(address);
        var type = BuiltInRegistries.BLOCK.getKey(center.getDefinition().getBlock());
        if (asset == null) {
            UUID identity;
            try { identity = UUID.fromString(center.identity); }
            catch (IllegalArgumentException invalid) { identity = UUID.randomUUID(); }
            if (registered(identity) != null) identity = UUID.randomUUID();
            asset = new Asset(identity, center.getOwnerUUID(), type);
            assets.put(address, asset);
            asset.team = center.shared;
            setDirty();
        }
        if (!asset.type.equals(type) || !asset.owner.equals(center.getOwnerUUID())) return null;
        if (!asset.id.toString().equals(center.identity) || center.shared != asset.team) {
            center.identity = asset.id.toString();
            center.shared = asset.team;
            center.markDirty();
        }
        return asset;
    }

    public static boolean freightTeamsAvailable() { return TelemetryTeams.available(); }
    public static boolean freightTeam(UUID owner, UUID actor) { return TelemetryTeams.sameTeam(owner, actor); }
    static boolean mayView(Asset center, UUID viewer) {
        return center != null && centerType(center.type)
                && (center.owner.equals(viewer) || center.team && TelemetryTeams.sameTeam(viewer, center.owner));
    }

    private static TelemetryAssets load(CompoundTag root, net.minecraft.core.HolderLookup.Provider registries) {
        var storage = new TelemetryAssets();
        for (var stored : root.getList("Assets", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) stored;
            var address = Address.read(row);
            var type = ResourceLocation.tryParse(row.getString("Type"));
            if (address == null || type == null || !row.hasUUID("Id") || !row.hasUUID("Owner")) continue;
            var asset = new Asset(row.getUUID("Id"), row.getUUID("Owner"), type);
            asset.team = row.getBoolean("Team");
            asset.lastFlight = row.hasUUID("LastFlight") ? row.getUUID("LastFlight") : null;
            asset.lastElapsed = row.getDouble("LastElapsed");
            asset.craft = row.hasUUID("Craft") ? row.getUUID("Craft") : null;
            for (var recovered : row.getList("RecoveredCraft", Tag.TAG_INT_ARRAY)) asset.recoveredCraft.add(net.minecraft.nbt.NbtUtils.loadUUID(recovered));
            asset.focus = row.hasUUID("Focus") ? row.getUUID("Focus") : null;
            storage.assets.put(address, asset);
        }
        for (var record : root.getList("History",Tag.TAG_COMPOUND)) {
            if (record instanceof CompoundTag entry && entry.hasUUID("Mission") && entry.hasUUID("Owner"))
                storage.history.put(entry.getUUID("Mission"),entry);
            if (storage.history.size() >= HISTORY_LIMIT) break;
        }
        return storage;
    }

    @Override public CompoundTag save(CompoundTag root, net.minecraft.core.HolderLookup.Provider registries) {
        var rows = new ListTag();
        assets.forEach((address, asset) -> {
            var row = address.write();
            row.putString("Type", asset.type.toString());
            row.putUUID("Id", asset.id);
            row.putUUID("Owner", asset.owner);
            row.putBoolean("Team", asset.team);
            if (asset.craft != null) row.putUUID("Craft", asset.craft);
            if (asset.lastFlight != null) {
                row.putUUID("LastFlight", asset.lastFlight);
                row.putDouble("LastElapsed", asset.lastElapsed);
            }
            if (!asset.recoveredCraft.isEmpty()) {
                var recovered = new ListTag();
                asset.recoveredCraft.forEach(craft -> recovered.add(net.minecraft.nbt.NbtUtils.createUUID(craft)));
                row.put("RecoveredCraft", recovered);
            }
            if (asset.focus != null) row.putUUID("Focus", asset.focus);
            rows.add(row);
        });
        root.put("Assets", rows);
        var records = new ListTag();
        history.values().forEach(tag -> records.add(tag.copy()));
        root.put("History",records);
        return root;
    }
}
