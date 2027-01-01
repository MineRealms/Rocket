package cn.minerealms.astracivilization.bandfolk;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** Read one loaded actor on demand. No subscriptions, chunk tickets or actor data survive the request. */
final class DecisionWatch {
    static final int RANGE = 32;
    static final int INTERVAL = 10;
    private static final Map<ServerPlayer, Long> LAST_REQUEST = new WeakHashMap<>();
    private static final List<String> GROUPS = List.of("Observations", "Plans", "Reasons", "Results",
            "History", "Skills", "Relations", "Teaching");
    static final int ROUTE_NODES = 32;

    private DecisionWatch() {}

    // null drops requests arriving too fast. An empty reply clears a previously visible report.
    static CompoundTag poll(ServerPlayer player, UUID id, boolean route) {
        long now = player.serverLevel().getGameTime();
        Long last = LAST_REQUEST.get(player);
        if (last != null && now >= last && now - last < INTERVAL / 2) return null;
        LAST_REQUEST.put(player, now);
        return inspect(player, id, route);
    }

    static CompoundTag inspect(ServerPlayer player, UUID id) {
        return inspect(player, id, false);
    }

    static CompoundTag inspect(ServerPlayer player, UUID id, boolean route) {
        var denied = new CompoundTag();
        if (!player.isAlive() || player.isSpectator() || !BandLedger.held(player)) return denied;
        var level = player.serverLevel();
        if (!(level.getEntity(id) instanceof Mob mob) || !mob.isAlive()
                || player.distanceToSqr(mob) > RANGE * RANGE || mob.isInvisibleTo(player)) return denied;

        // An open roster grants access only to the selected member of the currently managed crew.
        // A field inspection always needs direct sight, even for the player's own hands.
        var roster = player.containerMenu instanceof BandMenu menu ? menu : null;
        if (roster != null && roster.commander() != null && !roster.selected().isEmpty()) {
            if (!roster.stillValid(player) || roster.page() != BandMenu.Page.HANDS
                    || !id.equals(roster.selected().getUUID("id")) || !(mob instanceof HandEntity hand)
                    || !roster.commander().equals(hand.commander())) return denied;
        } else if (!player.hasLineOfSight(mob)) return denied;

        // The hand provider rechecks membership and administrator status on every sample.
        var report = mob instanceof HandEntity hand ? HandDecision.snapshot(player, hand) : Alien.read(player, mob);
        if (report == null || report.isEmpty()) return denied;
        var result = displayFields(report);
        result.putInt("Actor", mob.getId());
        result.putString("Name", line(mob.getName().getString()));
        result.putInt("Distance", Math.round(player.distanceTo(mob)));
        // A provider cannot grant map access. The server alone derives it from current crew ownership.
        if (mob instanceof HandEntity hand && hand.commander() != null) {
            var crew = BandData.get(level).forHand(id);
            if (crew != null && crew.commander.equals(hand.commander()) && crew.canManage(player.getUUID())) {
                result.putBoolean("CanRoute", true);
                if (route) path(result, hand);
            }
        }
        return result;
    }

    // Read the remaining path only. Never search, advance a node, fetch blocks, or send an absolute target.
    private static void path(CompoundTag out, HandEntity hand) {
        var path = hand.getNavigation().getPath();
        if (path == null || path.isDone()) {
            out.putByteArray("Route", new byte[0]);
            return;
        }
        int start = path.getNextNodeIndex(), end = Math.min(path.getNodeCount(), start + ROUTE_NODES);
        var origin = hand.blockPosition();
        var points = new byte[3 * (end - start)];
        int size = 0;
        for (int i = start; i < end; i++) {
            var p = path.getNodePos(i).subtract(origin);
            if (Math.abs(p.getX()) > 64 || Math.abs(p.getY()) > 64 || Math.abs(p.getZ()) > 64) break;
            points[size++] = (byte) p.getX();
            points[size++] = (byte) p.getY();
            points[size++] = (byte) p.getZ();
        }
        out.putByteArray("Route", size == points.length ? points : Arrays.copyOf(points, size));
        out.putBoolean("Partial", !path.canReach() || size / 3 < path.getNodeCount() - start);
    }

    // Never forward a provider's entire tag, including any supplied route or access flag.
    static CompoundTag displayFields(CompoundTag report) {
        var out = new CompoundTag();
        out.putString("Task", line(report.getString("Task")));
        out.putString("Mood", line(report.getString("Mood")));
        out.putString("Next", line(report.getString("Next")));
        if (report.contains("Progress", Tag.TAG_INT) && report.getInt("Progress") >= 0 && report.getInt("Progress") <= 100)
            out.putInt("Progress", report.getInt("Progress"));
        if (report.contains("Elapsed", Tag.TAG_LONG) && report.getLong("Elapsed") >= 0)
            out.putLong("Elapsed", report.getLong("Elapsed"));
        if (report.contains("Duration", Tag.TAG_LONG) && report.getLong("Duration") > 0)
            out.putLong("Duration", report.getLong("Duration"));
        if (!report.getString("Scope").isBlank()) out.putString("Scope", line(report.getString("Scope")));
        for (var key : GROUPS) {
            var rows = report.getList(key, Tag.TAG_STRING);
            var visible = new ListTag();
            for (int i = 0; i < Math.min(8, rows.size()); i++) {
                var text = line(rows.getString(i));
                if (!text.isBlank()) visible.add(StringTag.valueOf(text));
            }
            out.put(key, visible);
        }
        return out;
    }

    private static String line(String s) {
        if (s.length() > 160) s = s.substring(0, Character.isHighSurrogate(s.charAt(158)) ? 158 : 159) + "…";
        return s.replace('\n', ' ').replace('\r', ' ').replace('\u00a7', ' ').strip();
    }

    /** Main-mod classes are optional and never resolved for Earth residents. */
    private static final class Alien {
        private static final Method SNAPSHOT = find();

        private static Method find() {
            try {
                return Class.forName("cn.minerealms.ImmersiveAstra.storage.NpcLifeMap")
                        .getMethod("snapshot", ServerPlayer.class, Mob.class);
            } catch (ReflectiveOperationException | LinkageError absent) {
                return null;
            }
        }

        static CompoundTag read(ServerPlayer player, Mob mob) {
            if (SNAPSHOT == null) return null;
            try {
                return (CompoundTag) SNAPSHOT.invoke(null, player, mob);
            } catch (ReflectiveOperationException | LinkageError incompatible) {
                return null;
            }
        }
    }
}
