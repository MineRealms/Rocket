package cn.minerealms.astracivilization.bandfolk;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

final class CrewRecall extends Item {
    private static final int LOAD_TIMEOUT = 120;
    private static final int LOAD_LIMIT = 4;
    private static final int TICKET_DISTANCE = 2;
    private static final TicketType<UUID> RECALL = TicketType.create("bandfolk_recall", UUID::compareTo, LOAD_TIMEOUT + 5);
    private static final Map<MinecraftServer, Map<UUID, WaitingHand>> REQUESTS = new WeakHashMap<>();

    private static final class WaitingHand {
        final ServerPlayer caller;
        final GlobalPos lastSeen;
        long expires;

        WaitingHand(ServerPlayer caller, GlobalPos lastSeen) {
            this.caller = caller;
            this.lastSeen = lastSeen;
        }
    }

    CrewRecall() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var staff = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer caller)) return InteractionResultHolder.success(staff);
        if (!caller.isAlive() || caller.isSpectator()) return InteractionResultHolder.fail(staff);

        var data = BandData.get(caller.serverLevel());
        int recalled = 0, waiting = 0;
        for (var band : data.manageable(caller.getUUID())) {
            for (var entry : band.hands.entrySet()) {
                var id = entry.getKey();
                if (!follows(caller, band, id)) continue;
                var nearby = BandService.loaded(caller.serverLevel(), id);
                if (nearby != null) {
                    if (recall(caller, nearby, entry.getValue())) recalled++;
                } else if (entry.getValue().lastSeen != null) {
                    REQUESTS.computeIfAbsent(caller.serverLevel().getServer(), server -> new LinkedHashMap<>())
                            .putIfAbsent(id, new WaitingHand(caller, entry.getValue().lastSeen));
                    waiting++;
                }
            }
        }
        if (recalled + waiting == 0) {
            caller.displayClientMessage(Component.translatable("recall.bandfolk.no_followers"), true);
            return InteractionResultHolder.fail(staff);
        }
        caller.displayClientMessage(Component.translatable("recall.bandfolk.summary", recalled, waiting), true);
        return InteractionResultHolder.consume(staff);
    }

    private static boolean follows(ServerPlayer player, @Nullable BandData.Band band, UUID hand) {
        if (band == null || !band.canManage(player.getUUID()) || band.effectiveOrder(hand) != BandData.Order.FOLLOW)
            return false;
        var assigned = band.followTarget(hand);
        if (assigned.equals(player.getUUID())) return true;
        var other = player.serverLevel().getServer().getPlayerList().getPlayer(assigned);
        return band.commander.equals(player.getUUID()) && (other == null || !other.isAlive() || other.isSpectator());
    }

    private static boolean recall(ServerPlayer caller, HandEntity hand, BandData.Member member) {
        var level = caller.serverLevel();
        if (!hand.isAlive() || hand.isLeashed() || !hand.canChangeDimensions() && hand.level() != level
                || hand.level() == level && hand.distanceToSqr(caller) <= HandFollow.STOP_DISTANCE_SQUARED) return false;
        boolean swim = caller.isInWater();
        for (var pos : BlockPos.withinManhattan(caller.blockPosition(), 6, 2, 6)) {
            if (!HandFollow.safeLanding(hand, level, pos, swim)) continue;
            var landing = Vec3.atBottomCenterOf(pos);
            var box = hand.getDimensions(Pose.STANDING).makeBoundingBox(landing);
            if (!level.getEntitiesOfClass(LivingEntity.class, box, entity -> entity != hand).isEmpty()
                    || box.intersects(caller.getBoundingBox())) continue;
            hand.stopRiding();
            if (hand.isSleeping()) hand.stopSleeping();
            hand.brain.prepareTeleport();
            HandEntity arrived = hand;
            if (hand.level() != level) {
                if (!(hand.changeDimension(level, new RecallTeleporter(landing)) instanceof HandEntity moved)) return false;
                arrived = moved;
            } else {
                hand.moveTo(landing.x, landing.y, landing.z, hand.getYRot(), hand.getXRot());
            }
            arrived.swimFollowing(false);
            arrived.setDeltaMovement(Vec3.ZERO);
            arrived.fallDistance = 0;
            BandData.get(level).remember(arrived, member);
            return true;
        }
        return false;
    }

    static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        var pending = REQUESTS.get(server);
        if (pending == null) return;
        int loading = (int)pending.values().stream().filter(request -> request.expires != 0).count();
        long now = server.overworld().getGameTime();
        var iterator = pending.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var id = entry.getKey();
            var request = entry.getValue();
            if (request.expires == 0 && loading >= LOAD_LIMIT) continue;
            var level = server.getLevel(request.lastSeen.dimension());
            var caller = request.caller;
            var band = BandData.get(server.overworld()).forHand(id);
            if (caller.isAlive() && !caller.isRemoved() && !caller.isSpectator() && follows(caller, band, id)) {
                var hand = BandService.loaded(caller.serverLevel(), id);
                if (hand != null) {
                    if (recall(caller, hand, band.hands.get(id)))
                        caller.displayClientMessage(Component.translatable("recall.bandfolk.arrived", hand.getDisplayName()), true);
                } else if (level != null && request.expires == 0) {
                    level.getChunkSource().addRegionTicket(RECALL, new ChunkPos(request.lastSeen.pos()), TICKET_DISTANCE, id);
                    request.expires = now + LOAD_TIMEOUT;
                    loading++;
                    continue;
                } else if (level != null && now < request.expires) continue;
                else caller.displayClientMessage(Component.translatable("recall.bandfolk.unavailable"), true);
            }
            if (request.expires != 0) {
                if (level != null)
                    level.getChunkSource().removeRegionTicket(RECALL, new ChunkPos(request.lastSeen.pos()), TICKET_DISTANCE, id);
                loading--;
            }
            iterator.remove();
        }
        if (pending.isEmpty()) REQUESTS.remove(server);
    }

    static void stopped(ServerStoppedEvent event) { REQUESTS.remove(event.getServer()); }

    @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> text, TooltipFlag flags) {
        text.add(Component.translatable("recall.bandfolk.hint"));
    }

    private record RecallTeleporter(Vec3 landing) implements ITeleporter {
        @Override public PortalInfo getPortalInfo(Entity entity, ServerLevel destination,
                                                  Function<ServerLevel, PortalInfo> vanilla) {
            return new PortalInfo(landing, Vec3.ZERO, entity.getYRot(), entity.getXRot());
        }

        @Override public Entity placeEntity(Entity entity, ServerLevel source, ServerLevel destination,
                                            float yaw, Function<Boolean, Entity> reposition) {
            return reposition.apply(false);
        }

        @Override public boolean isVanilla() { return false; }
    }
}
