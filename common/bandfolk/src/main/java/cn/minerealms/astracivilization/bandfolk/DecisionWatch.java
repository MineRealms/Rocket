package cn.minerealms.astracivilization.bandfolk;

import java.lang.reflect.Method;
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
    private static final List<String> GROUPS = List.of("Observations", "Plans", "Reasons", "Results");

    private DecisionWatch() {}

    // null drops requests arriving too fast. An empty reply clears a previously visible report.
    static CompoundTag poll(ServerPlayer player, UUID id) {
        long now = player.serverLevel().getGameTime();
        Long last = LAST_REQUEST.get(player);
        if (last != null && now >= last && now - last < INTERVAL / 2) return null;
        LAST_REQUEST.put(player, now);
        return inspect(player, id);
    }

    static CompoundTag inspect(ServerPlayer player, UUID id) {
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
        return result;
    }

    // Never forward a provider's entire tag. Only small, plain display strings can cross the network.
    static CompoundTag displayFields(CompoundTag report) {
        var out = new CompoundTag();
        out.putString("Task", line(report.getString("Task")));
        out.putString("Mood", line(report.getString("Mood")));
        out.putString("Next", line(report.getString("Next")));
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
