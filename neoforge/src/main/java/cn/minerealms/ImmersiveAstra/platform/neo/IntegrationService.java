package cn.minerealms.ImmersiveAstra.platform.neo;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.compat.builtin.BuiltinPlanetProvider;
import cn.minerealms.ImmersiveAstra.core.body.*;
import cn.minerealms.ImmersiveAstra.core.feature.IntegrationProfile;
import cn.minerealms.ImmersiveAstra.core.feature.IntegrationSnapshot;
import cn.minerealms.ImmersiveAstra.network.IntegrationNetwork;

import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class IntegrationService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final BodyCatalog BUILTIN = new BodyCatalog(new BuiltinPlanetProvider().discover());
    private static volatile IntegrationSnapshot serverState;
    private static volatile IntegrationSnapshot clientState;
    private static List<PlanetProvider> providers = List.of();
    private static long integrationRevision = -1, commonRevision = -1;
    private static UUID epoch = UUID.randomUUID();
    private static final Set<UUID> ACKNOWLEDGED = new HashSet<>();

    private IntegrationService() {}

    public static BodyCatalog serverCatalog() { return serverState == null ? BUILTIN : serverState.catalog(); }
    public static BodyCatalog clientCatalog() { return clientState == null ? BUILTIN : clientState.catalog(); }
    public static IntegrationSnapshot serverSnapshot() { return serverState; }
    public static IntegrationSnapshot clientSnapshot() { return clientState; }
    public static boolean replacesRockets() { return serverState != null && serverState.profile().replaceRockets(); }
    public static boolean adaptsCabin() { return serverState != null && serverState.profile().cabinEnvironment(); }
    public static boolean clientEarthVisuals() { return clientState == null || clientState.profile().earthVisuals(); }

    public static boolean acceptClient(IntegrationSnapshot snapshot) {
        IntegrationSnapshot old = clientState;
        if (old != null && old.epoch().equals(snapshot.epoch()) && snapshot.revision() < old.revision()) return false;
        clientState = snapshot;
        return true;
    }

    public static void clearClient() {
        clientState = null;
        SpaceRuntime.setClientHost(null);
    }

    public static boolean ready(ServerPlayer player) {
        return serverState != null && ACKNOWLEDGED.contains(player.getUUID());
    }

    public static void acknowledge(ServerPlayer player, UUID sessionEpoch, long revision, String hash) {
        IntegrationSnapshot current = serverState;
        if (current != null && current.epoch().equals(sessionEpoch) && current.revision() == revision
                && current.catalog().hash().equals(hash)) ACKNOWLEDGED.add(player.getUUID());
    }

    private static PlanetProvider loadGcyr() throws ReflectiveOperationException {
        return (PlanetProvider) Class.forName("cn.minerealms.ImmersiveAstra.compat.gcyr.GcyrPlanetProvider")
                .getConstructor().newInstance();
    }

    public static void rebuild(MinecraftServer server) {
        IntegrationSnapshot previous = serverState;
        long revision = serverState == null ? 1 : serverState.revision() + 1;
        String requested = "builtin";
        List<DimensionBinding> entries = new ArrayList<>(BUILTIN.bindings());
        List<PlanetProvider> nextProviders = new ArrayList<>();
        String diagnostic;
        IntegrationProfile profile;
        try {
            IntegrationSavedData saved = IntegrationSavedData.get(server);
            requested = switch (IntegrationConfig.backend) {
                case BUILTIN -> "builtin";
                case GCYR -> "gcyr";
                case AUTO -> !saved.backend().isEmpty() ? saved.backend()
                        : ModList.get().isLoaded("gcyr") ? "gcyr" : "builtin";
            };
            if (requested.equals("gcyr")) {
                if (!ModList.get().isLoaded("gcyr")) throw new IllegalStateException("Pinned GCYR backend is absent");
                PlanetProvider provider = loadGcyr();
                entries.addAll(provider.discover());
                nextProviders.add(provider);
            }
            BodyCatalog catalog = new BodyCatalog(entries);
            for (DimensionBinding entry : catalog.bindings()) {
                if (server.getLevel(entry.dimension()) == null)
                    throw new IllegalStateException("Missing provider dimension: " + entry.dimension().location());
            }
            saved.bind(requested, catalog);
            SpaceRuntime.setServerHost(saved.stationHost(server,catalog));
            boolean gcyr = requested.equals("gcyr");
            profile = new IntegrationProfile(requested, gcyr && IntegrationConfig.replaceRockets,
                    gcyr && IntegrationConfig.cabin, IntegrationConfig.visuals);
            diagnostic = "ready; provider=" + requested + "; bindings=" + entries.size();
            serverState = new IntegrationSnapshot(epoch, revision, SpaceRuntime.transitionAltitude(), profile, catalog, diagnostic);
            providers = List.copyOf(nextProviders);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            diagnostic = "blocked " + requested + ": " + error.getClass().getSimpleName() + ": " + error.getMessage();
            if (diagnostic.length() > 1800) diagnostic = diagnostic.substring(0, 1800);
            LOGGER.error("Integration unavailable: {}", diagnostic);
            if (previous != null) {
                serverState = new IntegrationSnapshot(epoch, revision, previous.threshold(), previous.profile(),
                        previous.catalog(), diagnostic + "; retained previous effective profile");
            } else {
                // Keep the builtin test route usable, but never expose a partially imported backend.
                serverState = new IntegrationSnapshot(epoch, revision, SpaceRuntime.transitionAltitude(),
                        new IntegrationProfile("builtin", false, false, IntegrationConfig.visuals), BUILTIN, diagnostic);
                providers = List.of();
            }
        }
        integrationRevision = IntegrationConfig.revision;
        commonRevision = Double.doubleToLongBits(SpaceRuntime.transitionAltitude());
        DestinationResolver.install(serverState.catalog(), providers);
        ACKNOWLEDGED.clear();

        server.getPlayerList().getPlayers().forEach(IntegrationService::sync);
        LOGGER.info("Immersive Astra integration epoch={} revision={} hash={} {}", epoch, revision,
                serverState.catalog().hash(), diagnostic);
    }

    public static void sync(ServerPlayer player) {
        if (serverState != null) IntegrationNetwork.send(player, serverState);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void started(ServerStartedEvent event) {
        epoch = UUID.randomUUID();
        serverState = null;
        rebuild(event.getServer());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void dataSync(OnDatapackSyncEvent event) {
        if (serverState == null) return;
        if (event.getPlayer() != null) sync(event.getPlayer());
        else rebuild(event.getPlayerList().getServer());
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ACKNOWLEDGED.remove(player.getUUID());
            sync(player);
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACKNOWLEDGED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Pre event) {
        if (serverState == null) return;
        if (integrationRevision != IntegrationConfig.revision || commonRevision != Double.doubleToLongBits(SpaceRuntime.transitionAltitude()))
            rebuild(event.getServer());
        if (event.getServer().getTickCount() % 20 == 0)
            event.getServer().getPlayerList().getPlayers().forEach(IntegrationNetwork::sendView);
        if (event.getServer().getTickCount() % 100 == 0)
            event.getServer().getPlayerList().getPlayers().stream().filter(player -> !ready(player)).forEach(IntegrationService::sync);
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        serverState = null;
        SpaceRuntime.setServerHost(null);
        providers = List.of();
        ACKNOWLEDGED.clear();
        DestinationResolver.install(BUILTIN, List.of());
        integrationRevision = commonRevision = -1;
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        IaCommands.mount(event.getDispatcher(), IaCommands.admin()
                .then(Commands.literal("integration").requires(source -> source.hasPermission(2)).executes(context -> {
                    IntegrationSnapshot snapshot = serverState;
                    context.getSource().sendSuccess(() -> snapshot == null ? Component.translatable("ia.outreach.systems.not_ready")
                            : Component.literal(snapshot.diagnostic() + "; epoch=" + snapshot.epoch() + "; revision=" + snapshot.revision()
                            + "; hash=" + snapshot.catalog().hash() + "; "
                            + "acknowledged=" + ACKNOWLEDGED.size() + "; "
                            + "GCYR=" + ModList.get().isLoaded("gcyr")), false);
                    return snapshot == null ? 0 : 1;
                })));
    }
}
