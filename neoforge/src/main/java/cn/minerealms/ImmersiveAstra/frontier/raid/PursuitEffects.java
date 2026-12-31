package cn.minerealms.ImmersiveAstra.frontier.raid;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.server.level.ServerPlayer;

/** The two vanilla effects belong to this duel. Preserve independent sources across the overlay. */
final class PursuitEffects {
    private static final String KEY = "DuelEffects";

    private PursuitEffects() {}

    static boolean protectedEffect(CompoundTag hunt, net.minecraft.core.Holder<MobEffect> effect) {
        return hunt.contains(KEY) && (effect == MobEffects.BLINDNESS || effect == MobEffects.DIG_SLOWDOWN);
    }

    static void maintain(ServerPlayer player, CompoundTag hunt, Pursuer hunter) {
        if (!hunt.contains(KEY)) {
            hunt.put(KEY, new CompoundTag());
            for (var effect : java.util.List.of(MobEffects.BLINDNESS, MobEffects.DIG_SLOWDOWN)) {
                var old = player.getEffect(effect);
                if (old != null) remember(player, hunt, old);
            }
        }
        apply(player, hunter, MobEffects.BLINDNESS, 0);
        apply(player, hunter, MobEffects.DIG_SLOWDOWN, 1);
    }

    private static void apply(ServerPlayer player, Pursuer hunter, net.minecraft.core.Holder<MobEffect> effect, int minimum) {
        var current = player.getEffect(effect);
        if (current != null && (current.getAmplifier() > minimum
                || current.getAmplifier() == minimum && current.isInfiniteDuration())) return;
        player.addEffect(new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, minimum), hunter);
    }

    // Vanilla merges instances of the same type. Keep a separate timeline for other sources
    // so ending a pursuit does not cure an elder guardian's fatigue or another mob's blindness.
    static void remember(ServerPlayer player, CompoundTag hunt, MobEffectInstance incoming) {
        var effects = hunt.getCompound(KEY);
        var key = incoming.getEffect().value().getDescriptionId();
        long now = player.level().getGameTime();
        var previous = remaining(effects, key, now);
        if (previous == null) previous = incoming;
        else previous.update(incoming);
        var snapshot = (CompoundTag) previous.save();
        snapshot.putLong("Since", now);
        effects.put(key, snapshot);
    }

    private static MobEffectInstance remaining(CompoundTag effects, String key, long now) {
        if (!effects.contains(key)) return null;
        var saved = effects.getCompound(key).copy();
        var id = saved.get("id");
        long elapsed = Math.max(0, now - saved.getLong("Since"));
        while (true) {
            int duration = saved.getInt("duration");
            if (duration == MobEffectInstance.INFINITE_DURATION || duration > elapsed) {
                if (duration > 0) saved.putInt("duration", (int)(duration - elapsed));
                return MobEffectInstance.load(saved);
            }
            if (!saved.contains("hidden_effect")) return null;
            saved = saved.getCompound("hidden_effect");
            if (id != null) saved.put("id", id.copy());
        }
    }

    static void release(ServerPlayer player, CompoundTag hunt) {
        if (!hunt.contains(KEY)) return;
        var effects = hunt.getCompound(KEY);
        hunt.remove(KEY);
        for (var effect : java.util.List.of(MobEffects.BLINDNESS, MobEffects.DIG_SLOWDOWN)) {
            player.removeEffect(effect);
            var previous = remaining(effects, effect.value().getDescriptionId(), player.level().getGameTime());
            if (previous != null && player.isAlive()) player.addEffect(previous);
        }
    }
}
