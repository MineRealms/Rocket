package cn.minerealms.ImmersiveAstra.bandfolk;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import cn.minerealms.ImmersiveAstra.bandfolk.BandData.Band;
import cn.minerealms.ImmersiveAstra.bandfolk.BandData.Order;

final class HandFollow {
    static final double WALK_SPEED = 1.45;
    static final double STOP_DISTANCE_SQUARED = 9;
    private static final double TELEPORT_DISTANCE_SQUARED = 12 * 12;
    private static final double ASSIST_RANGE = 16;
    private static final int ASSIST_WINDOW = 100;

    private final HandEntity hand;
    private int nextCatchUp;
    private Assistance assistance;

    private record Assistance(ServerPlayer leader, LivingEntity target, int expires) {}

    HandFollow(HandEntity hand) {
        this.hand = hand;
    }

    @Nullable Player leader(ServerLevel level, Band band) {
        if (band.effectiveOrder(hand.getUUID()) != Order.FOLLOW) return null;
        var selected = level.getPlayerByUUID(band.followTarget(hand.getUUID()));
        if (canFollow(selected)) return selected;
        var captain = level.getPlayerByUUID(band.commander);
        return canFollow(captain) ? captain : null;
    }

    private static boolean canFollow(@Nullable Player player) {
        return player != null && player.isAlive() && !player.isSpectator();
    }

    @Nullable Vec3 catchUpPosition(ServerLevel level, Player leader) {
        if (hand.distanceToSqr(leader) < TELEPORT_DISTANCE_SQUARED || hand.tickCount < nextCatchUp
                || hand.isPassenger() || hand.isLeashed() || hand.isSleeping()) return null;

        var random = hand.getRandom();
        nextCatchUp = hand.tickCount + 20 + random.nextInt(10);
        var center = leader.blockPosition();
        for (int attempt = 0; attempt < 10; attempt++) {
            int x = random.nextInt(7) - 3;
            int z = random.nextInt(7) - 3;
            if (Math.abs(x) < 2 && Math.abs(z) < 2) continue;
            var pos = center.offset(x, random.nextInt(3) - 1, z);
            if (safeLanding(level, pos)) return Vec3.atBottomCenterOf(pos);
        }
        return null;
    }

    private boolean safeLanding(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos.above()) || !level.getWorldBorder().isWithinBounds(pos)
                || !level.hasChunksAt(pos.offset(-1, -1, -1), pos.offset(1, 2, 1))) return false;
        var floor = level.getBlockState(pos.below());
        if (floor.is(BlockTags.LEAVES) || !floor.getFluidState().isEmpty()
                || !floor.isFaceSturdy(level, pos.below(), Direction.UP)
                || WalkNodeEvaluator.getBlockPathTypeStatic(level, pos.mutable()) != BlockPathTypes.WALKABLE) return false;
        var box = hand.getBoundingBox().move(Vec3.atBottomCenterOf(pos).subtract(hand.position()));
        return level.noCollision(hand, box) && !level.containsAnyLiquid(box);
    }

    static void onDamage(LivingDamageEvent event) {
        var victim = event.getEntity();
        if (event.getAmount() <= 0 || !(victim.level() instanceof ServerLevel level)
                || !(event.getSource().getEntity() instanceof LivingEntity attacker)) return;
        if (attacker instanceof ServerPlayer player) notifyFollowers(level, player, victim);
        if (victim instanceof ServerPlayer player) notifyFollowers(level, player, attacker);
    }

    private static void notifyFollowers(ServerLevel level, ServerPlayer player, LivingEntity target) {
        if (!canFollow(player) || (!(target instanceof Enemy) && !(target instanceof Player))) return;
        var hands = level.getEntitiesOfClass(HandEntity.class, player.getBoundingBox().inflate(ASSIST_RANGE),
                hand -> hand.commander() != null && hand.isAlive() && hand.distanceToSqr(player) <= ASSIST_RANGE * ASSIST_RANGE);
        if (hands.isEmpty()) return;
        var data = BandData.get(level);
        for (HandEntity hand : hands) {
            Band band = data.forHand(hand.getUUID());
            if (band != null) hand.brain.assist(band, player, target);
        }
    }

    boolean offer(Band band, ServerPlayer player, LivingEntity target, @Nullable LivingEntity locked) {
        if (!mayAssist(band, player, target)) return false;
        if (locked != null && target(band, locked) == locked) return false;
        assistance = new Assistance(player, target, hand.tickCount + ASSIST_WINDOW);
        return true;
    }

    @Nullable LivingEntity target(Band band, @Nullable LivingEntity locked) {
        if (assistance == null) return null;
        if ((hand.tickCount >= assistance.expires() && locked != assistance.target())
                || !mayAssist(band, assistance.leader(), assistance.target())) {
            clearAssistance();
            return null;
        }
        return assistance.target();
    }

    private boolean mayAssist(Band band, ServerPlayer player, LivingEntity target) {
        if (!canFollow(player) || player.level() != hand.level() || target == player || target.level() != hand.level()
                || !target.isAlive() || target.isAlliedTo(player) || hand.isAlliedTo(target)
                || band.effectiveOrder(hand.getUUID()) != Order.FOLLOW) return false;
        var selected = band.followTarget(hand.getUUID());
        if (!selected.equals(player.getUUID()) && (!band.commander.equals(player.getUUID())
                || canFollow(((ServerLevel)hand.level()).getPlayerByUUID(selected)))) return false;
        if (target instanceof Player other)
            return !band.ceaseCombat && !other.isCreative() && !other.isSpectator()
                    && !band.playerMembers.contains(other.getUUID()) && player.canHarmPlayer(other);
        return target instanceof Enemy;
    }

    void clearAssistance() {
        assistance = null;
    }
}
