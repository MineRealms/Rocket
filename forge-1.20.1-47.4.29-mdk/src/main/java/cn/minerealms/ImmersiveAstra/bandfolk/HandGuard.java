package cn.minerealms.ImmersiveAstra.bandfolk;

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
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import cn.minerealms.ImmersiveAstra.bandfolk.BandData.*;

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

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void broken(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && event.getLevel() instanceof ServerLevel level
                && !exempt(player) && level.getBlockEntity(event.getPos()) instanceof Container)
            notifyAt(level, event.getPos(), player, BandConfig.get().wardBreakDurationTicks);
    }

    static void notifyAt(ServerLevel level, BlockPos pos, ServerPlayer player, int duration) {
        if (exempt(player)) return;
        var data = BandData.get(level);
        var owners = new LinkedHashSet<>(data.wardAt(GlobalPos.of(level.dimension(), pos)));
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos half = pos.relative(ChestBlock.getConnectedDirection(state));
            owners.addAll(data.wardAt(GlobalPos.of(level.dimension(), half)));
        }
        var village = owners.isEmpty() ? null : VillageTerritories.at(level, pos);
        boolean witnessed = village == null || VillageRules.witnessed(level, village, pos, player);
        for (Band owner : owners) {
            if (!owner.playerMembers.contains(player.getUUID())) alert(level, owner, player, pos, duration, witnessed);
        }
    }
    private static boolean exempt(ServerPlayer p) { return p.isSpectator() || p.isCreative() && BandConfig.get().wardCreative; }
    private static void alert(ServerLevel level,Band band,ServerPlayer actor,BlockPos pos,int duration,boolean witnessed) {
        if (band.ceaseCombat) return;
        boolean notified=false;
        for (UUID id:band.hands.keySet()) {
            if(level.getEntity(id) instanceof HandEntity h && band.commander.equals(h.commander()) && h.isAlive())
                if (witnessed || VillageRules.canWitness(h, actor, pos)) notified |= h.brain.markAngry(actor,duration);
        }
        if(notified) {
            actor.displayClientMessage(Component.translatable("hand.bandfolk.guard_alert"),true);
            var owner=level.getServer().getPlayerList().getPlayer(band.commander);
            if(owner!=null) owner.displayClientMessage(Component.translatable("hand.bandfolk.guard_owner",actor.getDisplayName()),true);
        }
    }
    private HandGuard() {}
}
