package cn.minerealms.ImmersiveAstra.frontier.raid;

import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One vanilla boss bar per assault. Only successful wave spawns enter this roster. */
final class RaidHealth {
    static final int RANGE = 80;
    private final Map<UUID, Member> living = new HashMap<>();
    private final ServerBossEvent bar = new ServerBossEvent(Component.empty(),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
    private int wave;
    private float maximum;
    private float lastHealth = -1;

    private record Member(long chunk, float health) {}

    ServerBossEvent bar() { return bar; }
    boolean empty() { return living.isEmpty(); }

    void add(int number, StarRaider raider) {
        // The scheduler prepares the next wave thirty seconds before it actually arrives.
        // Keep showing the previous wave until the first new attacker has really spawned.
        if (wave != number) {
            living.clear();
            maximum = 0;
            wave = number;
        }
        if (living.putIfAbsent(raider.getUUID(), new Member(raider.chunkPosition().toLong(), raider.getHealth())) == null) {
            maximum += raider.getMaxHealth();
            lastHealth = -1;
        }
    }

    static boolean inRange(ServerLevel level, BlockPos center, ServerPlayer player) {
        return player.level() == level && player.isAlive() && !player.isSpectator()
                && player.blockPosition().closerThan(center, RANGE)
                && !ExchangeLaw.protectedBlock(level, player.blockPosition());
    }

    void hide() {
        if (!bar.getPlayers().isEmpty()) bar.removeAllPlayers();
    }

    /** Returns whether the persisted health or membership changed. Never load chunks for the HUD. */
    boolean update(ServerLevel level, BlockPos center, List<ServerPlayer> players) {
        boolean changed = false;
        float total = 0;
        var it = living.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var member = entry.getValue();
            var entity = level.getEntity(entry.getKey());
            if (entity == null && !level.areEntitiesLoaded(member.chunk())) {
                // The last known health still counts while the member's chunk is unloaded.
                total += member.health();
                continue;
            }
            if (!(entity instanceof StarRaider mob) || !mob.isAlive()) {
                it.remove();
                changed = true;
                continue;
            }
            long chunk = mob.chunkPosition().toLong();
            float health = mob.getHealth();
            if (member.health() != health || member.chunk() != chunk) {
                entry.setValue(new Member(chunk, health));
                changed = true;
            }
            total += health;
        }
        if (total != lastHealth && maximum > 0) {
            bar.setProgress(Mth.clamp(total / maximum, 0, 1));
            bar.setName(Component.translatable("raid.immersiveastra.health", wave, Incursions.WAVES,
                    Mth.ceil(total), Mth.ceil(maximum)));
            lastHealth = total;
        }
        if (living.isEmpty() || players.isEmpty()) {
            hide();
            return changed;
        }
        for (var player : List.copyOf(bar.getPlayers()))
            if (!players.contains(player) || !inRange(level, center, player)) bar.removePlayer(player);
        for (var player : players)
            if (inRange(level, center, player)) bar.addPlayer(player);
        return changed;
    }

    CompoundTag save() {
        var data = new CompoundTag();
        data.putInt("Number", wave);
        data.putFloat("Maximum", maximum);
        var members = new ListTag();
        living.forEach((id, member) -> {
            var entry = new CompoundTag();
            entry.putUUID("Id", id);
            entry.putLong("Chunk", member.chunk());
            entry.putFloat("Health", member.health());
            members.add(entry);
        });
        data.put("Living", members);
        return data;
    }

    void load(CompoundTag data) {
        wave = data.getInt("Number");
        maximum = data.getFloat("Maximum");
        for (var raw : data.getList("Living", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag)raw;
            if (entry.hasUUID("Id"))
                living.put(entry.getUUID("Id"), new Member(entry.getLong("Chunk"), entry.getFloat("Health")));
        }
    }
}
