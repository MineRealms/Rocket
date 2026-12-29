package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorTerminals;
import cn.minerealms.ImmersiveAstra.environment.industry.Industry;
import cn.minerealms.ImmersiveAstra.station.DirectoryBridge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;

import static cn.minerealms.ImmersiveAstra.freight.ColonyPlan.Phase;

/** One server-side view of the player's current aim. Rebuilt on every click and every command. */
public final class ColonyPanel {
    static final List<String> ACTIONS = List.of("status", "charter", "subscribe", "release", "drill", "second", "clear", "deploy");
    private final ServerPlayer player;
    private final UUID owner;
    private final FreightData data;
    final FreightAddress target;
    private final FreightPort port;
    private final InterplanetaryFreight.Endpoint endpoint;
    ColonyNetwork.Charter charter;

    // No references to the player or its world in the value. Never persist screens in FreightData.
    record Focus(FreightAddress address, UUID portId, long accessEpoch, InterplanetaryFreight.Endpoint site, Phase phase,
                         Set<UUID> receivers) {}
    private record View(long token, Focus focus, long expires) {}
    private static final Map<ServerPlayer, View> VIEWS = new WeakHashMap<>();

    ColonyPanel(ServerPlayer player) {
        this.player = player;
        owner = player.getUUID();
        var level = player.serverLevel();
        var server = level.getServer();
        data = FreightData.get(server);
        charter = data.colonies.owners.get(owner);
        target = player.pick(5, 1, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && level.hasChunkAt(hit.getBlockPos()) ? new FreightAddress(level, hit.getBlockPos()) : null;
        var candidate = target == null ? null : data.port(target);
        port = candidate != null && owner.equals(candidate.owner) && !candidate.sending
                && candidate.industrial.isEmpty() && FreightData.online(server, candidate) ? candidate : null;
        endpoint = port != null && port.publicAccess() ? InterplanetaryFreight.endpoint(server, target, owner) : null;
    }

    Focus focus() {
        // The freight ledger can reuse a bus UUID when its block is replaced at the same address.
        return new Focus(target, port == null ? null : port.id, port == null ? 0 : port.accessEpoch,
                endpoint, charter == null ? null : charter.plan.phase,
                charter == null ? Set.of() : Set.copyOf(charter.receivers));
    }

    private boolean registered() {
        return port != null && charter != null && charter.receivers.contains(port.id);
    }

    FreightPort relocationPort() {
        return player.isAlive() && !player.isSpectator() && player.mayBuild() && registered() && endpoint != null && station()
                && ElevatorTerminals.heavyRecipesEnabled() && player.serverLevel().mayInteract(player, target.pos())
                ? port : null;
    }

    private boolean live(UUID id) {
        var receiver = data.port(id);
        return receiver != null && receiver.present;
    }

    private boolean station() {
        return endpoint.station() != null
                && endpoint.equals(OrbitalFreight.industrialSite(player.serverLevel(), target.pos(), owner));
    }

    /** Both the button state and the mutation use this guard. A disabled control is never a permission check. */
    private String error(String action) {
        if (action.equals("status")) return null;
        if (!player.isAlive() || player.isSpectator()) return "inactive";
        if (charter == null && !action.equals("charter")) return "help";
        if (action.equals("clear")) return charter.receivers.isEmpty() ? "empty" : null;
        if (action.equals("deploy")) {
            if (charter.plan.phase != Phase.COMMISSION) return "stage";
            return target != null && charter.landing != null && ColonyNetwork.atLanding(charter, target)
                    && Industry.commissioned(player.serverLevel(), target.pos(), owner) ? null : "install";
        }
        if (action.equals("charter") && charter != null) return "started";
        if (port == null) return "port";
        if (action.equals("release")) return registered() ? null : "unregistered";
        if (!port.publicAccess()) return "port";
        if (endpoint == null) return "access";
        return switch (action) {
            case "charter" -> ColonyPlan.earth(endpoint.body()) && station() ? null : "home";
            case "subscribe" -> registered() ? "registered"
                    : charter.receivers.stream().filter(this::live).count() >= ColonyNetwork.MAX_BUSES ? "limit" : null;
            case "drill" -> charter.plan.phase == Phase.RESILIENCE && charter.plan.home.equals(endpoint.station())
                    ? (charter.plan.trial ? "running" : null) : "stage";
            case "second" -> !ElevatorTerminals.heavyRecipesEnabled() ? "tier"
                    : charter.plan.phase == Phase.AUTONOMOUS && station() && !charter.plan.home.equals(endpoint.station())
                    && !endpoint.body().isBlank() && !ColonyPlan.earth(endpoint.body()) ? null : "stage";
            default -> "stage";
        };
    }

    String apply(String action) {
        String problem = error(action);
        if (problem != null || action.equals("status")) return problem;
        switch (action) {
            case "clear" -> charter.receivers.clear();
            case "deploy" -> {
                if (!data.colonies.commission(player.serverLevel(), owner, target.pos())) return "install";
            }
            case "release" -> charter.receivers.remove(port.id);
            case "charter" -> {
                charter = new ColonyNetwork.Charter(new ColonyPlan(endpoint.station()));
                data.colonies.owners.put(owner, charter);
            }
            case "subscribe" -> {
                charter.receivers.removeIf(id -> !live(id));
                charter.receivers.add(port.id);
            }
            case "drill" -> charter.plan.trial = true;
            case "second" -> {
                if (!charter.plan.select(endpoint.station(), endpoint.body())) return "stage";
            }
            default -> { return "stage"; }
        }
        data.setDirty();
        return null;
    }

    public static void open(ServerPlayer player) {
        new ColonyPanel(player).send(false, "", false);
    }

    public static void request(ServerPlayer player, String action, long token) {
        if (action.equals("open") && token == 0) {
            open(player);
            return;
        }
        if (!ACTIONS.contains(action)) return;
        View view = VIEWS.get(player);
        if (view == null || view.token != token) return;
        var panel = new ColonyPanel(player);
        boolean stale = !action.equals("status") && (player.serverLevel().getGameTime() > view.expires
                || !Objects.equals(view.focus, panel.focus()));
        String problem = stale ? "changed" : panel.apply(action);
        panel.send(true, "ia.colony." + (problem == null ? "ok." + action : problem), problem != null);
    }

    private String name(UUID station) {
        if (station == null) return "";
        var entry = DirectoryBridge.lookup(player, station);
        return entry == null ? "" : entry.name();
    }

    private void send(boolean update, String message, boolean failed) {
        var tag = snapshot();
        long token = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        VIEWS.put(player, new View(token, focus(), player.serverLevel().getGameTime() + 1200));
        tag.putLong("Session", token);
        tag.putBoolean("Update", update);
        tag.putString("Message", message);
        tag.putBoolean("Failed", failed);
        DirectoryBridge.sendColony(player, tag);
    }

    CompoundTag snapshot() {
        var tag = new CompoundTag();
        var level = player.serverLevel();
        tag.putString("Target", target == null ? "" : target.pos().toShortString());
        tag.putBoolean("Registered", registered());
        tag.putInt("Stress", Industry.metric(level, player.blockPosition(), owner, "env_stress"));
        tag.putInt("Reserve", Industry.metric(level, player.blockPosition(), owner, "env_reserve"));
        tag.putLong("RequiredEU", ColonyPlan.REQUIRED_EU);
        var errors = new CompoundTag();
        for (String action : ACTIONS) {
            String problem = error(action);
            if (problem != null) errors.putString(action, "ia.colony." + problem);
        }
        tag.put("Errors", errors);
        if (charter == null) return tag;
        ColonyPlan plan = charter.plan;
        tag.putString("Home", name(plan.home));
        tag.putString("Second", name(plan.secondary));
        tag.putString("Body", plan.secondBody);
        tag.putString("Destination", plan.destination);
        if (charter.landing != null) tag.putString("Landing", charter.landing.pos().toShortString());
        tag.putString("Phase", plan.phase.name().toLowerCase(Locale.ROOT));
        tag.putInt("Receivers", charter.receivers.size());
        tag.putInt("Crew", plan.crew());
        tag.putLong("EU", plan.eu);
        tag.putBoolean("Trial", plan.trial);
        tag.putInt("Made", plan.production);
        var needs = new ListTag();
        for (var need : plan.phase.needs) {
            var row = new CompoundTag();
            row.putString("Item", need.item());
            row.putInt("Total", need.count());
            row.putInt("Paid", need.count() - plan.due(need.item()));
            needs.add(row);
        }
        tag.put("Needs", needs);
        return tag;
    }
}
