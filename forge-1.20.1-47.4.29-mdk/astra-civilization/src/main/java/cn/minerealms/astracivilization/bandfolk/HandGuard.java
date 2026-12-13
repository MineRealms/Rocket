package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import cn.minerealms.astracivilization.bandfolk.BandData.*;

@Mod.EventBusSubscriber(modid="bandfolk")
public final class HandGuard {
    private record Click(GlobalPos key, long tick) {}
    private static final Map<ServerPlayer, Click> LAST_CLICK = new WeakHashMap<>();

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void clicked(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.isSpectator()) {
            var level = player.serverLevel();
            LAST_CLICK.put(player, new Click(GlobalPos.of(level.dimension(), event.getPos().immutable()), level.getGameTime()));
        }
    }

    @SubscribeEvent public static void opened(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        var click = LAST_CLICK.remove(player);
        ServerLevel level = player.serverLevel();
        if (!(event.getContainer() instanceof ChestMenu menu)) {
            if (click != null && click.tick == level.getGameTime()
                    && click.key.dimension() == level.dimension() && level.hasChunkAt(click.key.pos())
                    && level.getBlockEntity(click.key.pos()) instanceof Container clicked
                    && event.getContainer().slots.stream().anyMatch(slot -> slot.container == clicked) && !exempt(player)) {
                VillageRules.opened(level, click.key.pos(), player);
                if (BandConfig.get().acceptUnknownContainers)
                    notifyAt(level, click.key.pos(), player, BandConfig.get().wardDurationTicks);
            }
            return;
        }
        Container opened = menu.getContainer();
        if (opened instanceof BlockEntity chest && chest.getLevel() == level) {
            ZombieChestOwnership.recordUse(level, chest.getBlockPos());
            if (exempt(player)) return;
            VillageRules.opened(level, chest.getBlockPos(), player);
            RebelEntity.archiveOpened(level, chest.getBlockPos(), player);
            notifyAt(level, chest.getBlockPos(), player, BandConfig.get().wardDurationTicks);
        } else if (opened instanceof CompoundContainer doubleChest && click != null
                && click.tick == level.getGameTime() && click.key.dimension() == level.dimension()
                && level.hasChunkAt(click.key.pos())
                && level.getBlockEntity(click.key.pos()) instanceof Container clicked && doubleChest.contains(clicked)) {
            ZombieChestOwnership.recordUse(level, click.key.pos());
            if (exempt(player)) return;
            VillageRules.opened(level, click.key.pos(), player);
            RebelEntity.archiveOpened(level, click.key.pos(), player);
            notifyAt(level, click.key.pos(), player, BandConfig.get().wardDurationTicks);
        }
    }

    static Runnable watchMining(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
        if (exempt(player) || !(level.getBlockEntity(pos) instanceof Container)) return null;
        return prepareAlert(level, pos, state, player, BandConfig.get().wardBreakDurationTicks);
    }

    static void notifyAt(ServerLevel level, BlockPos pos, ServerPlayer player, int duration) {
        if (exempt(player)) return;
        var alert = prepareAlert(level, pos, level.getBlockState(pos), player, duration);
        if (alert != null) alert.run();
    }

    private static Runnable prepareAlert(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player,
                                         int duration) {
        var data = BandData.get(level);
        var owners = new LinkedHashSet<>(data.wardAt(GlobalPos.of(level.dimension(), pos)));
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos half = pos.relative(ChestBlock.getConnectedDirection(state));
            owners.addAll(data.wardAt(GlobalPos.of(level.dimension(), half)));
        }
        if (owners.isEmpty()) return null;
        var village = VillageTerritories.at(level, pos);
        boolean witnessed = village == null || VillageRules.witnessed(level, village, pos, player);
        var origin = GlobalPos.of(level.dimension(), pos.immutable());
        var notifiedHands = new LinkedHashMap<Band, List<HandEntity>>();
        for (Band owner : owners) {
            if (BandfolkApi.isAlly(level, owner, player.getUUID())) continue;
            for (UUID id : owner.hands.keySet()) {
                if (level.getEntity(id) instanceof HandEntity hand && owner.commander.equals(hand.commander())
                        && hand.isAlive() && (witnessed || VillageRules.canWitness(hand, player, pos)))
                    notifiedHands.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(hand);
            }
        }
        return () -> notifiedHands.forEach((owner, hands) -> alert(level, owner, hands, player, origin, duration));
    }
    private static boolean exempt(ServerPlayer p) { return p.isSpectator() || p.isCreative() && BandConfig.get().wardCreative; }
    private static void alert(ServerLevel level, Band band, List<HandEntity> hands, ServerPlayer actor,
                              GlobalPos origin, int duration) {
        boolean notified=false;
        for (var hand : hands) {
            if (hand.isAlive() && !hand.isRemoved() && hand.level() == level && band.commander.equals(hand.commander()))
                notified |= hand.brain.markAngry(actor, duration, origin);
        }
        if(notified) {
            actor.displayClientMessage(Component.translatable("hand.bandfolk.guard_alert"),true);
            var owner=level.getServer().getPlayerList().getPlayer(band.commander);
            if(owner!=null) owner.displayClientMessage(Component.translatable("hand.bandfolk.guard_owner",actor.getDisplayName()),true);
        }
    }
    private HandGuard() {}
}
