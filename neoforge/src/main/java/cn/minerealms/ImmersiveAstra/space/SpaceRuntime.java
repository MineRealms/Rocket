package cn.minerealms.ImmersiveAstra.space;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Objects;
import java.util.function.Predicate;

/** Server-owned altitude handoff. No route is inferred for GCYR planets or their orbit dimensions. */
public final class SpaceRuntime {
    public static final ResourceKey<Level> SPACE = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("immersiveastra", "space"));
    private static volatile ResourceKey<Level> serverHost = SPACE;
    private static volatile ResourceKey<Level> clientHost = SPACE;
    public static final double SPACE_ENTRY_HEIGHT = 64.0;
    private static final String GRACE = "immersiveastra:transferGraceUntil";
    private static final String LANDING = "immersiveastra:returnLandingUntil";
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.DoubleValue ALTITUDE = BUILDER.defineInRange(
            "flightTransitionAltitude", 8000.0, 384.0, 16384.0);
    private static final ModConfigSpec.BooleanValue ROCKETS = BUILDER.define("rocketSpaceFlight", true);
    private static final ModConfigSpec.BooleanValue GLIDERS = BUILDER
            .comment("Development route inherited from Forge. Disable for spacecraft-only progression.")
            .define("debugElytraSpaceFlight", true);
    public static final ModConfigSpec.BooleanValue TERRAIN = BUILDER
            .comment("Enable the orbital terrain atlas. Reads loaded chunks and estimates distant terrain without generating chunks.",
                    "Older versions could add about 16 GiB of Overworld region files per atlas. Existing regions are not deleted.")
            .define("generateOrbitalTerrain", false);
    private static final ModConfigSpec CONFIG = BUILDER.build();
    private static volatile Predicate<LivingEntity> gravityField = entity -> false;

    private SpaceRuntime() {}

    /** Implement on the pilot's actual vehicle. The craft verifies launch state, fuel and authorization. */
    public interface Vehicle {
        boolean isPrimaryCraft();
        boolean canCrossBoundary(ServerPlayer pilot, boolean ascending);
    }

    public static void init(IEventBus bus) {
        ModList.get().getModContainerById("immersiveastra").orElseThrow()
                .registerConfig(ModConfig.Type.SERVER, CONFIG, "immersiveastra-flight.toml");
        SpaceDevices.register(bus);
        cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic.register(bus);
        NeoForge.EVENT_BUS.addListener(SpaceRuntime::tick);
        NeoForge.EVENT_BUS.addListener(SpaceRuntime::preventVoidDamage);
        NeoForge.EVENT_BUS.addListener(SpaceRuntime::protectLanding);
        NeoForge.EVENT_BUS.addListener(SpaceRuntime::changedDimension);
        NeoForge.EVENT_BUS.addListener(SpaceRuntime::logout);
    }

    public static ResourceKey<Level> host() { return serverHost; }

    public static void setServerHost(ResourceLocation dimension) {
        serverHost = dimension == null ? SPACE : ResourceKey.create(Registries.DIMENSION, dimension);
    }

    public static void setClientHost(ResourceLocation dimension) {
        clientHost = dimension == null ? SPACE : ResourceKey.create(Registries.DIMENSION, dimension);
    }

    public static boolean inSpace(Level level) {
        return level != null && (level.isClientSide ? clientHost : serverHost).equals(level.dimension());
    }

    public static boolean rocketTravelEnabled() { return ROCKETS.get(); }

    public static double transitionAltitude() {
        return ALTITUDE.get();
    }

    public static void setGravityField(Predicate<LivingEntity> field) {
        gravityField = Objects.requireNonNull(field);
    }

    public static boolean stationField(LivingEntity entity) { return gravityField.test(entity); }

    public static boolean hasGravityField(LivingEntity entity) {
        return gravityField.test(entity) || SpaceFields.gravity(entity.level(),entity.blockPosition());
    }

    private static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        var space = server.getLevel(host());
        if (space == null) return;
        for (ServerPlayer player : java.util.List.copyOf(server.getPlayerList().getPlayers())) {
            if (!player.isAlive() || player.isRemoved() || player.isSpectator() || player.isSleeping()) continue;
            boolean up = player.level().dimension() == Level.OVERWORLD;
            if (!up && !inSpace(player.level())) continue;
            long now = server.overworld().getGameTime();
            var data = player.getPersistentData();
            if (data.contains(LANDING) && (player.onGround() || player.isInWater() || player.isPassenger()
                    || player.isFallFlying() || now > data.getLong(LANDING))) data.remove(LANDING);
            if (!up && !hasGravityField(player)) player.fallDistance = 0;
            double eye = player.getEyeY();
            double threshold = transitionAltitude();
            if (up ? eye < threshold : eye >= SPACE_ENTRY_HEIGHT) continue;
            if (!up && cn.minerealms.ImmersiveAstra.station.StationSystems.protectedFromFreeFall(space,player)) continue;
            if (now < data.getLong(GRACE) && eye > 0) continue;

            Entity subject = player;
            if (player.isPassenger()) {
                subject = player.getVehicle();
                if (!(subject instanceof Vehicle craft) || subject.isPassenger() || !craft.isPrimaryCraft()
                        || subject.getFirstPassenger() != player || (up && !ROCKETS.get())
                        || !craft.canCrossBoundary(player, up)) continue;
            } else if (up && (!GLIDERS.get() || !player.isFallFlying())) continue;
            if (up && subject.getDeltaMovement().y <= 0.05) continue;
            transfer(player, subject, up ? space : server.overworld(), up, threshold);
        }
    }

    private static void transfer(ServerPlayer pilot, Entity subject, ServerLevel target, boolean up, double threshold) {
        Vec3 speed = subject.getDeltaMovement();
        double offset = up ? SPACE_ENTRY_HEIGHT - threshold : threshold - SPACE_ENTRY_HEIGHT;
        double y = subject.getY() + offset;
        // A rescue from far below the return plane must still arrive above all terrain.
        if (!up) y = Math.max(y, target.getMaxBuildHeight() + 16.0);
        if (up && y > target.getMaxBuildHeight() - 16.0) y = target.getMaxBuildHeight() - 16.0;
        Vec3 arrival = safeArrival(subject, target, y, up);
        if (arrival == null) {
            pilot.getPersistentData().putLong(GRACE, target.getServer().overworld().getGameTime() + 20);
            return;
        }
        float yaw = pilot.getYRot(), pitch = pilot.getXRot();
        Entity moved = cn.minerealms.ImmersiveAstra.network.FlightBoundary.cross(subject, new DimensionTransition(target, arrival, speed,
                subject.getYRot(), subject.getXRot(), DimensionTransition.PLACE_PORTAL_TICKET));
        if (moved == null || moved.isRemoved()) return;
        moved.fallDistance = 0;
        moved.setDeltaMovement(speed);
        if (pilot.serverLevel() != target) return;
        pilot.setYRot(yaw);
        pilot.setXRot(pitch);
        pilot.connection.send(new ClientboundSetEntityMotionPacket(moved));
        if (pilot.isPassenger()) pilot.getPersistentData().remove(LANDING);
    }

    private static Vec3 safeArrival(Entity entity, ServerLevel target, double y, boolean up) {
        var border = target.getWorldBorder();
        double radius = Math.max(1, entity.getBbWidth() / 2.0 + 0.25);
        if (border.getSize() <= radius * 2) return null;
        double x = Math.clamp(entity.getX(), border.getMinX() + radius, border.getMaxX() - radius);
        double z = Math.clamp(entity.getZ(), border.getMinZ() + radius, border.getMaxZ() - radius);
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
        // The portal ticket retains the destination after the native player/passenger transfer.
        target.getChunkAt(BlockPos.containing(x, y, z));
        for (int i = 0; i < 32; i++) {
            Vec3 point = new Vec3(x, y + i * 2.0, z);
            AABB box = entity.getBoundingBox().move(point.subtract(entity.position()));
            if (entity.isVehicle()) box = box.expandTowards(0, 2, 0);
            if (up && box.maxY >= target.getMaxBuildHeight()) break;
            if (target.noCollision(null, box) && !target.containsAnyLiquid(box)) return point;
        }
        return null;
    }

    private static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = player.getPersistentData();
        data.remove(LANDING);
        data.remove(GRACE);
        if (!host().equals(event.getFrom()) && !host().equals(event.getTo())) return;
        player.fallDistance = 0;
        long now = player.server.overworld().getGameTime();
        data.putLong(GRACE, now + 20);
        if (host().equals(event.getFrom()) && event.getTo() == Level.OVERWORLD
                && !player.isPassenger() && !player.isFallFlying()) data.putLong(LANDING, now + 1200);
    }

    private static void protectLanding(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().dimension() != Level.OVERWORLD
                || event.getDistance() <= 0) return;
        var data = player.getPersistentData();
        if (!data.contains(LANDING)) return;
        if (player.server.overworld().getGameTime() <= data.getLong(LANDING)) {
            event.setDistance(0);
            event.setDamageMultiplier(0);
        }
        data.remove(LANDING);
    }

    private static void preventVoidDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && inSpace(player.level())
                && event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD)) event.setCanceled(true);
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        event.getEntity().getPersistentData().remove(GRACE);
    }
}
