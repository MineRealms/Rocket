package cn.minerealms.ImmersiveAstra.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import cn.minerealms.ImmersiveAstra.bandfolk.BandData.*;

@Mod.EventBusSubscriber(modid="bandfolk")
public final class HandGuard {
    private static final Map<ServerLevel, Set<HandEntity>> LOADED = new WeakHashMap<>();

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void joined(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof HandEntity hand) || !(event.getLevel() instanceof ServerLevel level)) return;
        var members=LOADED.computeIfAbsent(level, key->new HashSet<>());
        boolean natural=hand.getSpawnType()==MobSpawnType.NATURAL || hand.getSpawnType()==MobSpawnType.CHUNK_GENERATION;
        if (!event.loadedFromDisk() && natural && (level.dimension()!=Level.OVERWORLD ||
                members.stream().filter(h->h.isAlive() && h.commander()==null).count()>=BandConfig.get().wandererCap)) {
            event.setCanceled(true); return;
        }
        members.add(hand);
    }
    @SubscribeEvent public static void left(EntityLeaveLevelEvent e) {
        if(e.getLevel() instanceof ServerLevel level && e.getEntity() instanceof HandEntity h) {
            var loaded=LOADED.get(level); if(loaded!=null) loaded.remove(h);
        }
    }
    @SubscribeEvent public static void unloaded(LevelEvent.Unload e) { if(e.getLevel() instanceof ServerLevel l) LOADED.remove(l); }

    private record Click(GlobalPos key, long tick) {}
    private static final Map<ServerPlayer, Click> LAST_CLICK = new WeakHashMap<>();

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void clicked(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && !exempt(player)) {
            var level = player.serverLevel();
            LAST_CLICK.put(player, new Click(GlobalPos.of(level.dimension(), event.getPos().immutable()), level.getGameTime()));
        }
    }

    @SubscribeEvent public static void opened(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || exempt(player)) return;
        var click = LAST_CLICK.remove(player);
        ServerLevel level = player.serverLevel();
        if (!(event.getContainer() instanceof ChestMenu menu)) {
            if (BandConfig.get().acceptUnknownContainers && click != null && click.tick == level.getGameTime()
                    && click.key.dimension() == level.dimension() && level.hasChunkAt(click.key.pos())
                    && level.getBlockEntity(click.key.pos()) instanceof Container clicked
                    && event.getContainer().slots.stream().anyMatch(slot -> slot.container == clicked))
                notifyAt(level, click.key.pos(), player, BandConfig.get().wardDurationTicks);
            return;
        }
        Container opened = menu.getContainer();
        if (opened instanceof BlockEntity chest && chest.getLevel() == level) {
            notifyAt(level, chest.getBlockPos(), player, BandConfig.get().wardDurationTicks);
        } else if (opened instanceof CompoundContainer doubleChest && click != null
                && click.tick == level.getGameTime() && click.key.dimension() == level.dimension()
                && level.hasChunkAt(click.key.pos())
                && level.getBlockEntity(click.key.pos()) instanceof Container clicked && doubleChest.contains(clicked)) {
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
        for (Band owner : owners) {
            if (!owner.playerMembers.contains(player.getUUID())) alert(level, owner, player, duration);
        }
    }
    private static boolean exempt(ServerPlayer p) { return p.isSpectator() || p.isCreative() && BandConfig.get().wardCreative; }
    private static void alert(ServerLevel level,Band band,ServerPlayer actor,int duration) {
        boolean notified=false;
        for (UUID id:band.hands.keySet()) {
            if(level.getEntity(id) instanceof HandEntity h && band.commander.equals(h.commander()) && h.isAlive())
                notified |= h.brain.markAngry(actor,duration);
        }
        if(notified) {
            actor.displayClientMessage(Component.translatable("hand.bandfolk.guard_alert"),true);
            var owner=level.getServer().getPlayerList().getPlayer(band.commander);
            if(owner!=null) owner.displayClientMessage(Component.translatable("hand.bandfolk.guard_owner",actor.getDisplayName()),true);
        }
    }
    private HandGuard() {}
}
