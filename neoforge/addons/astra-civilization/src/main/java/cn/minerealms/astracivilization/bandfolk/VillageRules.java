package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcFuse;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

@net.neoforged.fml.common.EventBusSubscriber(modid = Bandfolk.ID)
public final class VillageRules {
    static final int HIRING_FEE = 64;
    private static final int ALERT_TICKS = 1200;
    private static final double WITNESS_RANGE = 16;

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
        return withinPursuit(resident, suspect) && canSeeSuspect(resident, suspect);
    }

    static boolean withinPursuit(HandEntity resident, ServerPlayer suspect) {
        var village = home(resident);
        return !resident.wasHired() && village != null && village.contains(resident.blockPosition())
                && VillageTerritories.targetable((ServerLevel)resident.level(), village, suspect)
                && resident.distanceToSqr(suspect) <= WITNESS_RANGE * WITNESS_RANGE;
    }

    static boolean canRecruit(ServerPlayer player, HandEntity resident) {
        resident.identifyVillage();
        if (resident.isVillageLord()) return message(player, "lord_cannot_join");
        if (resident.wasHired()) return true;
        var village = home(resident);
        if (village == null) return message(player, "hire_in_village");
        if (village.permits(player.getUUID())) return true;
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
                player.removeEffect(Bandfolk.HIRING_RIGHT);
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
        if (village == null || !witnessed(level, village, pos, player)) return;
        report(level, village, player);
        message(player, "storage_alarm");
    }

    static void attacked(HandEntity resident, DamageSource source) {
        if (resident.wasHired() || !(source.getEntity() instanceof ServerPlayer player)
                || player.isCreative() || player.isSpectator() || source.is(DamageTypes.THORNS)) return;
        var village = home(resident);
        if (village == null || player.level() != resident.level() || !village.contains(resident.blockPosition())
                || !village.contains(player.blockPosition())) return;
        report(player.serverLevel(), village, player);
    }

    static void shareMeal(HandEntity donor, VillageTerritories.Territory village) {
        if (!donor.recovery.canShareMeal()) return;
        var neighbors = donor.level().getEntitiesOfClass(HandEntity.class, donor.getBoundingBox().inflate(3),
                resident -> resident != donor && resident.isAlive() && !resident.isSleeping()
                        && resident.commander() == null && !resident.wasHired()
                        && Objects.equals(resident.homeVillage(), village.id) && village.contains(resident.blockPosition())
                        && resident.distanceToSqr(donor) <= 9 && donor.hasLineOfSight(resident));
        for (HandEntity resident : neighbors) {
            if (donor.recovery.shareMealWith(resident.recovery)) {
                donor.getLookControl().setLookAt(resident, 30, 30);
                return;
            }
        }
    }

    private static void report(ServerLevel level, VillageTerritories.Territory village, ServerPlayer player) {
        village.wanted.merge(player.getUUID(), level.getGameTime() + ALERT_TICKS, Math::max);
        VillageTerritories.get(level).setDirty();
    }

    static boolean witnessed(ServerLevel level, VillageTerritories.Territory village, BlockPos pos, ServerPlayer player) {
        return !level.getEntitiesOfClass(HandEntity.class, new AABB(pos).inflate(WITNESS_RANGE),
                hand -> hand.commander() == null && !hand.wasHired()
                        && Objects.equals(hand.homeVillage(), village.id)
                        && village.contains(hand.blockPosition()) && canWitness(hand, player, pos)).isEmpty();
    }

    static boolean canSeeSuspect(HandEntity resident, ServerPlayer player) {
        return resident.isAlive() && !resident.isSleeping() && resident.distanceToSqr(player) <= WITNESS_RANGE * WITNESS_RANGE
                && resident.hasLineOfSight(player);
    }

    static boolean canWitness(HandEntity resident, ServerPlayer player, BlockPos pos) {
        if (!canSeeSuspect(resident, player) || !pos.closerToCenterThan(resident.getEyePosition(), WITNESS_RANGE)) return false;
        var hit = resident.level().clip(new ClipContext(resident.getEyePosition(), pos.getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, resident));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    @SubscribeEvent public static void playerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 40 == 0)
            refreshPermit(player);
    }

    @SubscribeEvent public static void hearFuse(EntityJoinLevelEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof PrimedTnt tnt)) return;
        for (var hand : NpcFuse.listeners(level, tnt, HandEntity.class)) hand.fuse.heard(tnt);
    }

    @SubscribeEvent public static void hearExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        var center = event.getExplosion().center();
        var area = new AABB(center, center).inflate(NpcFuse.RANGE);
        for (var hand : level.getEntitiesOfClass(HandEntity.class, area, HandEntity::isAlive)) {
            if (hand.distanceToSqr(center) > NpcFuse.RANGE * NpcFuse.RANGE) continue;
            if (hand.isSleeping()) hand.stopSleeping();
            hand.getLookControl().setLookAt(center.x, center.y, center.z, 30, 30);
        }
    }

    private static void refreshPermit(ServerPlayer player) {
        var region = VillageTerritories.at(player.serverLevel(), player.blockPosition());
        if (region != null && region.permits(player.getUUID()))
            player.addEffect(new MobEffectInstance(Bandfolk.HIRING_RIGHT, 100, 0, true, false, true));
        else if (player.hasEffect(Bandfolk.HIRING_RIGHT)) player.removeEffect(Bandfolk.HIRING_RIGHT);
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

    @SubscribeEvent public static void useBucket(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(event.getItemStack().getItem() instanceof net.minecraft.world.item.BucketItem)) return;
        var start = player.getEyePosition();
        var end = start.add(player.getLookAngle().scale(player.blockInteractionRange()));
        var fluids = event.getItemStack().is(Items.BUCKET) ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE;
        var hit = player.level().clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, fluids, player));
        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && denyBucket(player, hit)) event.setCanceled(true);
    }

    static boolean denyBucket(ServerPlayer player, BlockHitResult hit) {
        return protectedLand(player, hit.getBlockPos()) || protectedLand(player, hit.getBlockPos().relative(hit.getDirection()));
    }

    private static boolean protectedLand(ServerPlayer player, BlockPos pos) {
        if (bypass(player)) return false;
        var level = player.serverLevel();
        var village = VillageTerritories.at(level, pos);
        if (village == null || !witnessed(level, village, pos, player)) return false;
        report(level, village, player);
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
