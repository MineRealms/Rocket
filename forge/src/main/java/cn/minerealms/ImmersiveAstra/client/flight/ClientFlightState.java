package cn.minerealms.ImmersiveAstra.client.flight;

import cn.minerealms.ImmersiveAstra.dimension.EntityGravityState;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.dimension.FlightRoute;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import cn.minerealms.ImmersiveAstra.flight.AscentProfile;
import cn.minerealms.ImmersiveAstra.flight.FlightPhase;
import cn.minerealms.ImmersiveAstra.network.FlightNetwork;
import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import cn.minerealms.ImmersiveAstra.transition.FlightVehicle;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;


@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientFlightState {
    private static boolean configured;
    private static boolean enabled;
    private static double threshold = AscentProfile.DEFAULT_TRANSITION_ALTITUDE;
    private static long revision;
    private static FlightNetwork.ServerMessage preparation;
    private static long latestPreparationSequence;
    private static long replySequence;
    private static boolean armed;
    private static boolean locallyReady;
    private static boolean lastReportedReady;
    private static boolean sentReadiness;
    private static int lastReadinessReportTick;
    private static int ticks;
    private static int preparedAt;
    private static int debugReadyDelayTicks;
    private static String readiness = "no session";
    private static String serverStatus = "no server configuration";
    private static double serverAltitude;
    private static FlightPhase serverPhase = FlightPhase.GROUND;
    private static Vec3 heldPosition;
    private static Entity heldEntity;
    private static Vec3 heldVelocity = Vec3.ZERO;
    private static boolean oldNoGravity;

    private ClientFlightState() {}

    @Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            FlightNetwork.setClientHandlers(message -> FlightPacketBarrier.dispatchControl(() -> receive(message)), ClientFlightState::canCross);
            FlightNetwork.setArrivalHandlers(message -> FlightPacketBarrier.dispatchControl(() -> ClientFlightHandoff.receiveChunk(message)),
                    message -> FlightPacketBarrier.dispatchControl(() -> ClientFlightHandoff.receiveCommit(message)));
            FlightNetwork.setSceneHandler(message -> FlightPacketBarrier.dispatchControl(() -> PreparedFlightScene.receiveDescription(message)));
        }
    }

    public static boolean hasServerConfig() { return configured; }
    public static boolean enabled() { return configured && enabled; }
    public static double transitionAltitude() { return threshold; }
    public static double serverAltitude() { return serverAltitude; }
    public static FlightPhase serverPhase() { return serverPhase; }
    public static String readinessStatus() { return readiness; }
    public static String serverStatus() { return serverStatus; }
    public static boolean isArmed() { return armed && locallyReady; }

    public static double altitude(float partialTick) {
        Player player = Minecraft.getInstance().player;
        if (player == null) return 0;
        return altitude(Mth.lerp(partialTick, player.yo, player.getY()), player.level().dimension());
    }

    private static double altitude(double physicalY, ResourceKey<Level> dimension) {
        FlightRoute route = PlanetRegistry.clientRoute(dimension, threshold);
        if (route == null) return physicalY;
        if (route.legacy()) return FlightMath.altitude(physicalY,
                dimension.equals(SpaceDimension.SPACE_DIMENSION), threshold);
        return route.altitude(physicalY, dimension.equals(route.target()));
    }

    public static FlightPhase phase(float partialTick) {
        Player player = Minecraft.getInstance().player;
        if (player == null) return FlightPhase.GROUND;
        ResourceKey<Level> dimension = player.level().dimension();
        FlightRoute route = PlanetRegistry.clientRoute(dimension, threshold);
        boolean spaceSide = route == null || route.legacy()
                ? dimension.equals(SpaceDimension.SPACE_DIMENSION)
                : dimension.equals(route.target());
        return FlightMath.phase(altitude(partialTick), flightEntity(player).getDeltaMovement().y,
                spaceSide, flightEligible(player), threshold);
    }

    /** Debug injection delays real readiness checks; it never authorizes a crossing. */
    public static void setDebugReadyDelayTicks(int delay) { debugReadyDelayTicks = Math.max(0, Math.min(1200, delay)); }

    private static void receive(FlightNetwork.ServerMessage message) {
        if (message.revision() < revision) return;
        if (!configured || message.revision() > revision) {
            clearPreparation();
            ShaderpackBridge.resetContinuity();
            latestPreparationSequence = 0;
            revision = message.revision();
            configured = true;
            enabled = message.enabled();
            threshold = message.threshold();
        }
        serverAltitude = message.altitude();
        if (message.phase() >= 0 && message.phase() < FlightPhase.values().length) serverPhase = FlightPhase.values()[message.phase()];
        switch (message.kind()) {
            case CONFIG -> {
                enabled = message.enabled();
                threshold = message.threshold();
                if (!enabled) clearPreparation();
            }
            case CARRIER -> {
                Player pilot = Minecraft.getInstance().player;
                if (pilot==null || !pilot.isAlive() || message.sequence() <= latestPreparationSequence
                        || !pilot.level().dimension().equals(message.source()) || message.target().equals(message.source())
                        || !ClientFlightHandoff.validEnvelope(message)) return;
                clearPreparation();
                preparation=message;
                latestPreparationSequence=message.sequence();
                preparedAt=ticks;
                FlightPacketBarrier.setPreparing(true);
            }
            case PREPARE -> {
                if (message.sequence() < latestPreparationSequence) return;
                if (!ClientFlightHandoff.validEnvelope(message)) return;
                boolean fresh = preparation == null || !ClientFlightHandoff.sameEnvelope(preparation, message);
                if (fresh) {
                    clearPreparation();
                    preparedAt = ticks;
                    latestPreparationSequence = message.sequence();
                }
                preparation = message;
                FlightPacketBarrier.setPreparing(true);
                armed = false;
            }
            case ARMED -> {
                if (preparation != null && preparation.id().equals(message.id())) armed = true;
            }
            case CONFIRM -> {
                Player player = Minecraft.getInstance().player;
                if (preparation != null && preparation.id().equals(message.id()) && player != null
                        && player.level().dimension().equals(preparation.target())) {
                    FlightNetwork.reply(new FlightNetwork.ClientReply(message.id(), ++replySequence, revision, locallyReady, true, "client arrived"));
                    armed = false;
                    readiness = "destination confirmed";
                    preparation = null;
                    FlightPacketBarrier.setPreparing(false);
                }
            }
            case ABORT -> {
                if (preparation != null && preparation.id().equals(message.id())) clearPreparation();
                readiness = "aborted: " + message.detail();
            }
            case SNAPSHOT -> {
                serverStatus = message.detail();
                if (!carrierView() && message.id().equals(FlightNetwork.NONE) && preparation != null
                        && message.sequence() >= latestPreparationSequence) clearPreparation();
            }
        }
    }

    private static boolean canCross(Player player, ResourceKey<Level> destination) {
        return enabled() && armed && locallyReady && preparation != null
                && preparation.source().equals(player.level().dimension()) && preparation.target().equals(destination)
                && inArrivalRegion(player);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            Player player = Minecraft.getInstance().player;
            if (player != null && heldPosition != null) {
                if (preparation == null || !player.level().dimension().equals(preparation.source())
                        || !flightEligible(player) || flightEntity(player) != heldEntity) {
                    releaseHold(false);
                } else {
                    heldEntity.setPos(heldPosition.x, heldPosition.y, heldPosition.z);
                    heldEntity.setDeltaMovement(Vec3.ZERO);
                }
            }
            return;
        }
        ticks++;
        ClientFlightHandoff.tick();
        if (preparation != null && ticks - preparedAt > (carrierView()?320:1200)) clearPreparation();
        if (carrierView()) return;
        Player player = Minecraft.getInstance().player;
        if (!enabled() || player == null || preparation == null) return;
        if (player.level().dimension().equals(preparation.target())) return;
        if (!player.level().dimension().equals(preparation.source())
                || !flightEligible(player)) return;
        if (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity) return;
        if (!canCross(player, preparation.target())) {
            boolean upward = preparation.ascending();
            double sourceBoundary = preparation.sourceY();
            double eye = player.getEyeY();
            double distance = upward ? sourceBoundary - eye : eye - sourceBoundary;
            Entity subject = flightEntity(player);
            double toward = Math.max(0, subject.getDeltaMovement().y * (upward ? 1 : -1));
            if (heldPosition != null || distance <= Math.max(12, toward * toward / 0.3 + toward * 6)) {
                if (heldPosition == null) {
                    heldEntity = subject;
                    heldVelocity = subject.getDeltaMovement();
                    oldNoGravity = EntityGravityState.explicitNoGravity(subject);
                    double safeY = (upward ? sourceBoundary - 12 : sourceBoundary + 12) - player.getEyeHeight();
                    heldPosition = new Vec3(subject.getX(), subject.getY() + safeY - player.getY(), subject.getZ());
                }
                subject.setNoGravity(true);
                subject.setDeltaMovement(Vec3.ZERO);
                subject.setPos(heldPosition.x, heldPosition.y, heldPosition.z);
            }
        } else releaseHold(true);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            PreparedFlightScene.prepareFrame();
            FlightPacketBarrier.beforeRender();
            return;
        }
        if (event.phase != TickEvent.Phase.END || preparation == null || !enabled() || carrierView()) return;
        Player player = Minecraft.getInstance().player;
        if (player == null || !player.level().dimension().equals(preparation.source())) return;
        String result = checkReadiness(player);
        boolean ready = result.startsWith("ready:");
        readiness = result;
        locallyReady = ready;
        if ((!sentReadiness || ticks != lastReadinessReportTick)
                && replySequence < FlightNetwork.MAX_REPLY_SEQUENCE - 1
                && (!sentReadiness || ready != lastReportedReady || ticks - lastReadinessReportTick >= 20)) {
            FlightNetwork.reply(new FlightNetwork.ClientReply(preparation.id(), ++replySequence, revision, ready, false, result));
            sentReadiness = true;
            lastReportedReady = ready;
            lastReadinessReportTick = ticks;
        }
    }

    private static boolean inArrivalRegion(Player player) {
        var chunk = player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity cabin
                ? new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(
                        player.position().add(cabin.handoffTranslation()))) : player.chunkPosition();
        return preparation != null && Math.abs(chunk.x - preparation.chunkX()) < preparation.radius()
                && Math.abs(chunk.z - preparation.chunkZ()) < preparation.radius();
    }

    private static String checkReadiness(Player player) {
        if (ticks - preparedAt < debugReadyDelayTicks) return "debug readiness delay";
        if (!inArrivalRegion(player)) return "outside arrival region";
        if (!ClientFlightHandoff.hasAllChunks()) return PreparedFlightScene.status();
        if (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity car
                && !cn.minerealms.ImmersiveAstra.client.rocket.ElevatorClientMeshes.destinationReady(car))
            return "preparing elevator models";
        return "ready: prepared destination chunks=25";
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearPreparation();
        ShaderpackBridge.resetContinuity();
        configured = false;
        enabled = false;
        revision = 0;
        latestPreparationSequence = 0;
        debugReadyDelayTicks = 0;
    }

    static boolean carrierView() { return preparation!=null && preparation.kind()==FlightNetwork.Kind.CARRIER; }
    static void finishCarrier() {
        if (!carrierView()) return;
        preparation=null;
        FlightPacketBarrier.setPreparing(false);
    }
    private static void clearPreparation() {
        ClientFlightHandoff.clear();
        FlightPacketBarrier.setPreparing(false);
        releaseHold(false);
        preparation = null;
        armed = false;
        locallyReady = false;
        lastReportedReady = false;
        sentReadiness = false;
        replySequence = 0;
        readiness = "no session";
    }

    private static void releaseHold(boolean resume) {
        if (heldPosition == null) return;
        if (heldEntity != null) {
            heldEntity.setNoGravity(oldNoGravity);
            if (resume) heldEntity.setDeltaMovement(heldVelocity);
        }
        heldPosition = null;
        heldEntity = null;
        heldVelocity = Vec3.ZERO;
    }

    private static Entity flightEntity(Player player) {
        return player.getVehicle() instanceof FlightVehicle ? player.getVehicle() : player;
    }

    private static boolean flightEligible(Player player) {
        if (player.getVehicle() instanceof FlightVehicle vehicle) return vehicle.canCrossBoundary();
        FlightRoute route = PlanetRegistry.clientRoute(player.level().dimension(), threshold);
        if (route == null) return false;
        return !player.isPassenger() && (player.level().dimension().equals(route.target()) || player.isFallFlying());
    }

    static FlightNetwork.ServerMessage preparation() { return preparation; }
    static long revision() { return revision; }
    static int ticks() { return ticks; }
    static void releaseForTransfer() { releaseHold(false); }
}
