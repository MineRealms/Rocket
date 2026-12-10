package cn.minerealms.ImmersiveAstra.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Bandfolk.ID)
public final class VillageRules {
    static final int HIRING_FEE = 128;
    static final int CHEST_ALERT_TICKS = 1200;

    static void assignHome(HandEntity resident) {
        if (!(resident.level() instanceof ServerLevel level) || resident.homeVillage() != null || resident.wasHired()) return;
        var village = VillageTerritories.at(level, resident.blockPosition());
        if (village == null) return;
        resident.setHomeVillage(village.id);
        if (village.lord == null && !resident.isBaby()) appointLord(level, village, resident);
    }

    private static void appointLord(ServerLevel level, VillageTerritories.Territory village, HandEntity resident) {
        village.lord = resident.getUUID();
        resident.setVillageLord(true);
        VillageTerritories.get(level).setDirty();
    }

    static VillageTerritories.Territory home(HandEntity resident) {
        if (!(resident.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD
                || resident.homeVillage() == null) return null;
        return VillageTerritories.get(level).byId(resident.homeVillage());
    }

    static ServerPlayer enemy(HandEntity resident) {
        if (resident.wasHired()) return null;
        var village = home(resident);
        if (village == null) return null;
        var level = (ServerLevel)resident.level();
        if (village.lord == null && !resident.isBaby() && village.contains(resident.blockPosition()))
            appointLord(level, village, resident);
        return VillageTerritories.get(level).enemy(level, village, resident);
    }

    static boolean canPursue(HandEntity resident, ServerPlayer suspect) {
        var village = home(resident);
        return !resident.wasHired() && village != null && village.contains(resident.blockPosition())
                && VillageTerritories.targetable((ServerLevel)resident.level(), village, suspect);
    }

    static boolean canRecruit(ServerPlayer player, HandEntity resident) {
        assignHome(resident);
        if (resident.isVillageLord()) return message(player, "lord_cannot_join");
        if (resident.wasHired()) return true;
        var village = home(resident);
        if (village == null || village.permits(player.getUUID())) return true;
        return message(player, village.lordDead ? "no_lord" : "needs_permit");
    }

    static boolean buyPermit(ServerPlayer player, HandEntity lord) {
        var village = home(lord);
        if (!lord.isVillageLord() || village == null || village.lordDead || !lord.getUUID().equals(village.lord)
                || !player.isAlive() || player.isSpectator() || !lord.isAlive() || player.level() != lord.level()
                || player.distanceToSqr(lord) > 36 || !village.contains(lord.blockPosition())) return false;
        if (village.permits(player.getUUID())) return message(player, "already_permitted");
        var inventory = player.getInventory();
        if (inventory.countItem(Items.EMERALD) < HIRING_FEE) return message(player, "permit_price");
        int remaining = HIRING_FEE;
        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {
            if (inventory.getItem(slot).is(Items.EMERALD))
                remaining -= inventory.removeItem(slot, remaining).getCount();
        }
        inventory.setChanged();
        village.permits.add(player.getUUID());
        VillageTerritories.get(player.serverLevel()).setDirty();
        refreshPermit(player);
        player.displayClientMessage(Component.translatable("village.bandfolk.permit_granted"), true);
        return true;
    }

    static void lordDied(HandEntity lord, Entity killer) {
        var village = home(lord);
        if (village == null || village.lordDead || !lord.getUUID().equals(village.lord)) return;
        var level = (ServerLevel)lord.level();
        village.lordDead = true;
        for (var player : level.getServer().getPlayerList().getPlayers()) {
            if (village.permits.contains(player.getUUID())) {
                player.removeEffect(Bandfolk.HIRING_RIGHT.get());
                player.displayClientMessage(Component.translatable("village.bandfolk.permit_lost"), true);
            }
        }
        village.permits.clear();
        if (killer instanceof ServerPlayer player) {
            village.wanted.put(player.getUUID(), Long.MAX_VALUE);
            player.displayClientMessage(Component.translatable("village.bandfolk.lord_killed"), true);
        }
        VillageTerritories.get(level).setDirty();
    }

    static void opened(ServerLevel level, BlockPos pos, ServerPlayer player) {
        if (bypass(player) || !level.hasChunkAt(pos)) return;
        var storage = level.getBlockEntity(pos);
        if (!(storage instanceof ChestBlockEntity || storage instanceof BarrelBlockEntity || storage instanceof ShulkerBoxBlockEntity)) return;
        var village = VillageTerritories.at(level, pos);
        if (village == null) return;
        village.wanted.merge(player.getUUID(), level.getGameTime() + CHEST_ALERT_TICKS, Math::max);
        VillageTerritories.get(level).setDirty();
        message(player, "storage_alarm");
    }

    @SubscribeEvent public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player && player.tickCount % 40 == 0)
            refreshPermit(player);
    }

    private static void refreshPermit(ServerPlayer player) {
        var region = VillageTerritories.at(player.serverLevel(), player.blockPosition());
        if (region != null && region.permits(player.getUUID()))
            player.addEffect(new MobEffectInstance(Bandfolk.HIRING_RIGHT.get(), 100, 0, true, false, true));
        else if (player.hasEffect(Bandfolk.HIRING_RIGHT.get())) player.removeEffect(Bandfolk.HIRING_RIGHT.get());
    }

    @SubscribeEvent public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && protectedLand(player, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var block : multi.getReplacedBlockSnapshots()) {
                if (protectedLand(player, block.getPos())) { event.setCanceled(true); return; }
            }
        } else if (protectedLand(player, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent public static void useTool(BlockEvent.BlockToolModificationEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && protectedLand(player, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent public static void useBucket(FillBucketEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof BlockHitResult hit
                && (protectedLand(player, hit.getBlockPos())
                || protectedLand(player, hit.getBlockPos().relative(hit.getDirection())))) event.setCanceled(true);
    }

    private static boolean protectedLand(ServerPlayer player, BlockPos pos) {
        if (bypass(player) || VillageTerritories.at(player.serverLevel(), pos) == null) return false;
        message(player, "protected_land");
        return true;
    }

    private static boolean bypass(ServerPlayer player) {
        return player.isSpectator() || player.isCreative() && player.hasPermissions(2);
    }

    private static boolean message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("village.bandfolk." + key), true);
        return false;
    }

    private VillageRules() {}
}
