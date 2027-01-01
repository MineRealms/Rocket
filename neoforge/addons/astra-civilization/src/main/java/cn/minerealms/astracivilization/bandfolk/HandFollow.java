package cn.minerealms.astracivilization.bandfolk;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post;
import cn.minerealms.astracivilization.bandfolk.BandData.Band;
import cn.minerealms.astracivilization.bandfolk.BandData.Order;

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
            if (safeLanding(hand, level, pos, false)) return Vec3.atBottomCenterOf(pos);
        }
        return null;
    }

    static boolean safeLanding(HandEntity hand, ServerLevel level, BlockPos pos, boolean swim) {
        if (!level.isInWorldBounds(pos.above()) || !level.getWorldBorder().isWithinBounds(pos)
                || !level.hasChunksAt(pos.offset(-1, -1, -1), pos.offset(1, 2, 1))) return false;
        var box = hand.getDimensions(Pose.STANDING).makeBoundingBox(Vec3.atBottomCenterOf(pos));
        if (swim) return level.getFluidState(pos).is(FluidTags.WATER)
                && level.getFluidState(pos.above()).is(FluidTags.WATER) && level.noCollision(hand, box);
        var floor = level.getBlockState(pos.below());
        // A recalled hand still belongs to its source dimension while this landing is checked.
        var context = new net.minecraft.world.level.pathfinder.PathfindingContext(level, hand) {
            @Override public PathType getPathTypeFromState(int x, int y, int z) {
                return level.getPathTypeCache().getOrCompute(level, new BlockPos(x, y, z));
            }
        };
        if (floor.is(BlockTags.LEAVES) || !floor.getFluidState().isEmpty()
                || !floor.isFaceSturdy(level, pos.below(), Direction.UP)
                || WalkNodeEvaluator.getPathTypeStatic(context, pos.mutable()) != PathType.WALKABLE) return false;
        return level.noCollision(hand, box) && !level.containsAnyLiquid(box);
    }

    static void onDamage(Post event) {
        var victim = event.getEntity();
        if (event.getNewDamage() <= 0 || !(victim.level() instanceof ServerLevel level)
                || event.getSource().is(DamageTypes.THORNS)
                || !(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        notifyFollowers(level, player, victim);
    }

    private static void notifyFollowers(ServerLevel level, ServerPlayer player, LivingEntity target) {
        if (!canFollow(player)) return;
        var hands = level.getEntitiesOfClass(HandEntity.class, player.getBoundingBox().inflate(ASSIST_RANGE),
                hand -> hand.commander() != null && hand.isAlive() && hand.distanceToSqr(player) <= ASSIST_RANGE * ASSIST_RANGE);
        if (hands.isEmpty()) return;
        var data = BandData.get(level);
        for (HandEntity hand : hands) {
            Band band = data.forHand(hand.getUUID());
            if (band != null) hand.brain.assist(band, player, target);
        }
    }

    boolean offer(Band band, ServerPlayer player, LivingEntity target) {
        if (!mayAssist(band, player, target)) return false;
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
        if (!band.followCombat || !canFollow(player) || !band.canManage(player.getUUID()) || player.level() != hand.level()
                || target == player || target == hand || target.level() != hand.level()
                || !target.isAlive() || target.isAlliedTo(player) || hand.isAlliedTo(target)
                || target instanceof HandEntity otherHand && otherHand.commander() != null
                || band.effectiveOrder(hand.getUUID()) != Order.FOLLOW) return false;
        if (target instanceof Player other)
            return !other.isCreative() && !other.isSpectator()
                    && !BandfolkApi.isAlly(player.serverLevel(), band, other.getUUID())
                    && !FtbTeamsCompat.sameParty(player.serverLevel().getServer(), player.getUUID(), other.getUUID())
                    && player.canHarmPlayer(other);
        return target instanceof Mob;
    }

    @Nullable ServerPlayer issuer(LivingEntity target) {
        return assistance != null && assistance.target() == target ? assistance.leader() : null;
    }

    void clearAssistance() {
        assistance = null;
    }
}
