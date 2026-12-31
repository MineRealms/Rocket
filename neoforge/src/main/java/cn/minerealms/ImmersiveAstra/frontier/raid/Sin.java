package cn.minerealms.ImmersiveAstra.frontier.raid;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeMerchant;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeSecurity;
import cn.minerealms.ImmersiveAstra.frontier.vehicle.MountControls;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import javax.annotation.Nullable;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class Sin {
    static final int INTERVAL = 10 * 60;
    private static final String KEY = "AstraSin";
    private static final String HUNT = "Pursuit";
    private static final String ABOARD = "Aboard";

    private Sin() {}

    // Forge copies PlayerPersisted when a player respawns. No offline time advances the clock.
    private static CompoundTag record(ServerPlayer player) {
        var root = player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND))
            root.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (!saved.contains(KEY, Tag.TAG_COMPOUND)) saved.put(KEY, new CompoundTag());
        return saved.getCompound(KEY);
    }

    static int points(ServerPlayer player) { return Mth.clamp(record(player).getInt("Points"), 0, 100); }

    static int chance(int points) {
        if (points < 30) return 0;
        return points >= 100 ? 100 : 10 + 8 * ((points - 30) / 10);
    }

    static boolean civilian(LivingEntity victim) {
        if (victim instanceof Enemy) return false;
        if (victim instanceof cn.minerealms.ImmersiveAstra.frontier.vehicle.StarPilot) return true;
        if (victim instanceof AbstractVillager || victim instanceof ExchangeMerchant
                || ExchangeSecurity.staff(victim)) return true;
        return victim instanceof ResidentBehavior.Resident resident && resident.residentBehavior() != null
                && resident.residentBehavior().civilian();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        var victim = event.getEntity();
        if (victim instanceof ServerPlayer player) {
            // End this encounter before Forge copies PlayerPersisted to the respawned player.
            // A paused or queued pursuit may have no live mob to discard.
            var data = record(player);
            if (data.contains(HUNT)) {
                withdraw(player);
                data.remove(HUNT);
                data.putInt("Seconds", 0);
            }
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer) || killer.isSpectator()) return;
        if (victim instanceof Pursuer hunter) {
            if (hunter.boundTo(killer)) {
                var data = record(killer);
                var hunt = data.getCompound(HUNT);
                PursuitEffects.release(killer, hunt);
                data.remove(HUNT);
                if (hunt.getBoolean("Judge")) {
                    data.putInt("Points", 0);
                    data.putInt("Seconds", 0);
                    report(killer);
                }
            }
        } else if (civilian(victim)) {
            increase(killer, killer.getRandom().nextInt(100));
        }
    }

    static void increase(ServerPlayer player, int roll) {
        int old = points(player);
        if (old >= 100) return;
        int value = Math.min(100, old + 10);
        var data = record(player);
        data.putInt("Points", value);
        report(player);
        if (value == 100) {
            // Replace an active or queued assassin without ever running two encounters.
            withdraw(player);
            data.remove(HUNT);
            request(player, false);
        } else if (value >= 30 && !ExchangeLaw.wanted(player) && roll < chance(value)) {
            request(player, false);
        }
    }

    static boolean suspended(ServerPlayer player) {
        return !player.isAlive() || player.isRemoved() || player.isSpectator() || ExchangeLaw.wanted(player)
                || player.level().getDifficulty() == Difficulty.PEACEFUL;
    }

    public static boolean blocksBoarding(ServerPlayer player, Entity mount) {
        var data = record(player);
        if (!data.contains(HUNT) || suspended(player)) return false;
        var hunt = data.getCompound(HUNT);
        // Restore the original seat on login, but do not permit swapping vehicles to evade a queued duel.
        return player.tickCount != 0 || !hunt.hasUUID(ABOARD) || !hunt.getUUID(ABOARD).equals(mount.getUUID());
    }

    static boolean request(ServerPlayer player, boolean potion) {
        int score = points(player);
        if (score < 30) {
            if (potion) player.displayClientMessage(Component.translatable("sin.immersiveastra.insufficient", score), true);
            return false;
        }
        var data = record(player);
        if (data.contains(HUNT) || (potion && suspended(player))) {
            if (potion) player.displayClientMessage(Component.translatable("sin.immersiveastra.unavailable"), false);
            return false;
        }
        var hunt = new CompoundTag();
        hunt.putBoolean("Judge", score == 100);
        data.put(HUNT, hunt);
        if (!suspended(player)) arrive(player, hunt);
        return true;
    }

    static boolean current(ServerPlayer player, Pursuer hunter) {
        var hunt = record(player).getCompound(HUNT);
        return hunt.hasUUID("Live") && hunt.getUUID("Live").equals(hunter.getUUID());
    }

    @Nullable static Pursuer active(ServerPlayer player) {
        var hunt = record(player).getCompound(HUNT);
        if (hunt.hasUUID("Live") && player.serverLevel().getEntity(hunt.getUUID("Live")) instanceof Pursuer live
                && live.isAlive() && live.boundTo(player)) return live;
        return null;
    }

    private static void withdraw(ServerPlayer player) {
        var live = active(player);
        if (live != null) live.discard();
        var hunt = record(player).getCompound(HUNT);
        hunt.remove("Live");
        PursuitEffects.release(player, hunt);
    }

    private static void arrive(ServerPlayer player, CompoundTag hunt) {
        // Keep the roll, not a live enemy. Apply no effects and reveal nothing until the player exits.
        if (MountControls.occupied(player)) {
            hunt.putUUID(ABOARD, player.getVehicle().getUUID());
            return;
        }
        hunt.remove(ABOARD);
        var hunter = Pursuer.place(player, hunt);
        if (hunter == null) return;
        hunt.putUUID("Live", hunter.getUUID());
        hunter.setTarget(player);
        PursuitEffects.maintain(player, hunt, hunter);
    }

    @SubscribeEvent public static void preventCure(MobEffectEvent.Remove event) {
        if (event.getEntity() instanceof ServerPlayer player
                && PursuitEffects.protectedEffect(record(player).getCompound(HUNT), event.getEffect()))
            event.setCanceled(true);
    }

    @SubscribeEvent public static void otherEffect(MobEffectEvent.Added event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getEffectSource() instanceof Pursuer) return;
        var added = event.getEffectInstance();
        if (added.getEffect() != MobEffects.BLINDNESS && added.getEffect() != MobEffects.DIG_SLOWDOWN) return;
        var hunt = record(player).getCompound(HUNT);
        if (PursuitEffects.protectedEffect(hunt, added.getEffect())) PursuitEffects.remember(player, hunt, added);
    }

    @SubscribeEvent public static void tick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.tickCount % 20 == 0) advance(player, 1);
        else if (!MountControls.occupied(player)) {
            // The dismount event precedes seat removal and safe repositioning. Check after both have completed.
            var data = record(player);
            if (data.contains(HUNT) && data.getCompound(HUNT).hasUUID(ABOARD) && !suspended(player))
                advance(player, 0);
        }
    }

    static void advance(ServerPlayer player, int seconds) {
        var data = record(player);
        if (suspended(player)) {
            if (data.contains(HUNT)) withdraw(player);
            return;
        }
        if (data.contains(HUNT)) {
            var hunt = data.getCompound(HUNT);
            if (MountControls.occupied(player)) {
                // Also covers a restored seat from an old save or a warrant that just expired.
                if (!hunt.hasUUID(ABOARD)) {
                    withdraw(player);
                    hunt.putUUID(ABOARD, player.getVehicle().getUUID());
                }
                return;
            }
            var hunter = active(player);
            if (hunter != null) {
                // A distant hunter may no longer be ticking. Keep its original health and equipment.
                if (hunter.distanceToSqr(player) > 32 * 32) hunter.catchUp();
                PursuitEffects.maintain(player, hunt, hunter);
                return;
            }
            withdraw(player);
            arrive(player, hunt);
            return;
        }
        int score = points(player);
        if (score < 30) return;
        int elapsed = data.getInt("Seconds") + seconds;
        if (elapsed < INTERVAL) {
            data.putInt("Seconds", elapsed);
            return;
        }
        data.putInt("Seconds", 0);
        if (player.getRandom().nextInt(100) < chance(score)) request(player, false);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) withdraw(player);
    }

    private static void report(ServerPlayer player) {
        int score = points(player);
        String meter = "■".repeat(score / 10) + "□".repeat(10 - score / 10);
        player.displayClientMessage(Component.translatable("sin.immersiveastra.status", meter, score, chance(score))
                .withStyle(score >= 30 ? ChatFormatting.RED : ChatFormatting.GOLD), true);
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        cn.minerealms.ImmersiveAstra.command.IaCommands.mount(event.getDispatcher(),Commands.literal("sin").executes(context -> {
            var player = context.getSource().getPlayerOrException();
            report(player);
            return points(player);
        }));
    }
}
