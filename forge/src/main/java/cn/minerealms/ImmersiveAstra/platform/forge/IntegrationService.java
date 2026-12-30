package cn.minerealms.ImmersiveAstra.platform.forge;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.compat.builtin.BuiltinPlanetProvider;
import cn.minerealms.ImmersiveAstra.core.body.*;
import cn.minerealms.ImmersiveAstra.core.feature.IntegrationProfile;
import cn.minerealms.ImmersiveAstra.core.feature.IntegrationSnapshot;
import cn.minerealms.ImmersiveAstra.network.IntegrationNetwork;
import cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = IA.MODID)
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

    public static void clearClient() { clientState = null; }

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
                if (!cn.minerealms.ImmersiveAstra.compat.GcyrCompatibility.flightAvailable())
                    throw new IllegalStateException("GCYR required mixin group failed preflight");
                if (IntegrationConfig.cabin && !cn.minerealms.ImmersiveAstra.compat.GcyrCompatibility.environmentAvailable())
                    throw new IllegalStateException("GCYR cabin mixin group failed preflight");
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
            boolean gcyr = requested.equals("gcyr");
            profile = new IntegrationProfile(requested, gcyr && IntegrationConfig.replaceRockets,
                    gcyr && IntegrationConfig.cabin, IntegrationConfig.visuals);
            diagnostic = "ready; provider=" + requested + "; bindings=" + entries.size();
            serverState = new IntegrationSnapshot(epoch, revision, Config.flightTransitionAltitude, profile, catalog, diagnostic);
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
                serverState = new IntegrationSnapshot(epoch, revision, Config.flightTransitionAltitude,
                        new IntegrationProfile("builtin", false, false, IntegrationConfig.visuals), BUILTIN, diagnostic);
                providers = List.of();
            }
        }
        integrationRevision = IntegrationConfig.revision;
        commonRevision = Config.loadRevision;
        DestinationResolver.install(serverState.catalog(), providers);
        ACKNOWLEDGED.clear();
        FlightTransferCoordinator.reset("integration snapshot changed");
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

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || serverState == null) return;
        if (integrationRevision != IntegrationConfig.revision || commonRevision != Config.loadRevision)
            rebuild(event.getServer());
        if (event.getServer().getTickCount() % 100 == 0)
            event.getServer().getPlayerList().getPlayers().stream().filter(player -> !ready(player)).forEach(IntegrationService::sync);
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        serverState = null;
        providers = List.of();
        ACKNOWLEDGED.clear();
        DestinationResolver.install(BUILTIN, List.of());
        integrationRevision = commonRevision = -1;
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        IaCommands.mount(event.getDispatcher(), IaCommands.admin()
                .then(Commands.literal("integration").executes(context -> {
                    IntegrationSnapshot snapshot = serverState;
                    context.getSource().sendSuccess(() -> snapshot == null ? Component.translatable("ia.outreach.systems.not_ready")
                            : Component.literal(snapshot.diagnostic() + "; epoch=" + snapshot.epoch() + "; revision=" + snapshot.revision()
                            + "; hash=" + snapshot.catalog().hash() + "; "
                            + "acknowledged=" + ACKNOWLEDGED.size() + "; "
                            + cn.minerealms.ImmersiveAstra.compat.GcyrCompatibility.status()), false);
                    return snapshot == null ? 0 : 1;
                })));
    }
}
