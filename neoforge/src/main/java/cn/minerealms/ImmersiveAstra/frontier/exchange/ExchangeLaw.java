package cn.minerealms.ImmersiveAstra.frontier.exchange;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import cn.minerealms.ImmersiveAstra.storage.NpcGunfire;
import cn.minerealms.ImmersiveAstra.storage.NpcSight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.lang.ref.WeakReference;
import java.util.Comparator;
import java.util.Map;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class ExchangeLaw {
    static final int DURATION = 40 * 60 * 20;
    private static final String EXPIRY = "AstraExchangeWarrant";
    private static final Map<ServerPlayer, Integer> ARMED = new WeakHashMap<>();
    private static final Map<ServerPlayer, WeakReference<ExchangeMerchant>> BROKERS = new WeakHashMap<>();

    public static boolean wanted(Player player) {
        return player.hasEffect(Exchange.WANTED)
                || player.getPersistentData().getLong(EXPIRY) > player.level().getGameTime();
    }

    public static boolean hostile(Player player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator() && wanted(player);
    }

    public static ServerPlayer nearbyWanted(Mob mob, ServerLevel level) {
        boolean security = ExchangeSecurity.staff(mob);
        int range = security ? 44 : NpcSight.VIEW_RANGE;
        return level.players().stream().filter(p -> hostile(p) && mob.distanceToSqr(p) <= range * range
                        && (!(mob instanceof ExchangeGuard guard) || guard.canRespond(p))
                        && (security || NpcCombat.canNotice(mob, p)))
                .min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
    }

    static void alarm(ServerLevel level, ExchangeSite site, ServerPlayer cause) {
        if (cause != null) mark(cause);
        if (site == null) return;
        for (var player : level.players()) {
            if (player != cause && site.contains(player.blockPosition())) mark(player);
        }
    }

    private static void mark(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) return;
        player.getPersistentData().putLong(EXPIRY, player.level().getGameTime() + DURATION);
        player.addEffect(new MobEffectInstance(Exchange.WANTED, DURATION, 0, false, false, true));
        if (player.containerMenu instanceof MerchantMenu) player.closeContainer();
        ExchangeTerminal.message(player, "wanted");
    }

    private static void clearDeath(ServerPlayer player) {
        player.getPersistentData().remove(EXPIRY);
        player.removeEffect(Exchange.WANTED);
        ARMED.remove(player);
        BROKERS.remove(player);
        ExchangeTerminal.clear(player);
        // Also honour the vault curse in keepInventory worlds, without touching ordinary emeralds.
        var carried = player.containerMenu.getCarried();
        if (carried.is(Items.EMERALD) && cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeEnchantments.vanishing(carried))
            player.containerMenu.setCarried(ItemStack.EMPTY);
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); ++i) {
            var stack = inv.getItem(i);
            if (stack.is(Items.EMERALD) && cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeEnchantments.vanishing(stack)) inv.removeItemNoUpdate(i);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clearDeath(player);
    }

    @SubscribeEvent public static void clone(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (event.isWasDeath()) clearDeath(player);
        else if (event.getOriginal().getPersistentData().contains(EXPIRY))
            player.getPersistentData().putLong(EXPIRY, event.getOriginal().getPersistentData().getLong(EXPIRY));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void projectileFired(EntityJoinLevelEvent event) {
        onShot(NpcGunfire.discharge(event));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void rayFired(VanillaGameEvent event) {
        onShot(NpcGunfire.discharge(event));
    }

    private static void onShot(NpcGunfire.Discharge shot) {
        if (shot == null) return;
        var level = shot.player().serverLevel();
        var site = ExchangeSite.at(level, shot.origin(), shot.bombing());
        if (site != null) alarm(level, site, shot.player());
    }

    static boolean weapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof ProjectileWeaponItem
                || stack.is(cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear.LASER.get())) return true;
        return stack.getAttributeModifiers().modifiers().stream().filter(entry -> entry.attribute().equals(Attributes.ATTACK_DAMAGE) && entry.slot().test(EquipmentSlot.MAINHAND)).map(net.minecraft.world.item.component.ItemAttributeModifiers.Entry::modifier)
                .filter(m -> m.operation() == AttributeModifier.Operation.ADD_VALUE)
                .mapToDouble(AttributeModifier::amount).sum() >= 1;
    }

    @SubscribeEvent public static void tick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.isAlive())
            check(player);
    }

    static void check(ServerPlayer player) {
        var level = player.serverLevel();
        var data = player.getPersistentData();
        if (data.contains(EXPIRY)) {
            long left = data.getLong(EXPIRY) - level.getGameTime();
            if (left <= 0) {
                data.remove(EXPIRY);
                player.removeEffect(Exchange.WANTED);
            } else if (!player.hasEffect(Exchange.WANTED)) {
                player.addEffect(new MobEffectInstance(Exchange.WANTED, (int)left, 0, false, false, true));
            }
        }
        if (player.containerMenu instanceof MerchantMenu && wanted(player) && !brokerSession(player))
            player.closeContainer();
        var site = ExchangeSite.at(level, player.blockPosition());
        if (site != null) site.reinforce(level);
        ExchangeTerminal.tick(player, site);
        if (site == null || player.isSpectator() || !player.isHolding(ExchangeLaw::weapon)) {
            ARMED.remove(player);
            return;
        }
        int ticks = ARMED.getOrDefault(player, 0);
        if (ticks >= 60 && wanted(player)) return;
        if (ticks >= 60) ticks = 0;
        ARMED.put(player, ++ticks);
        if (ticks == 1) ExchangeTerminal.message(player, "warning");
        if (ticks == 60) alarm(level, site, player);
    }

    static void allowBroker(ServerPlayer player, ExchangeMerchant broker) {
        BROKERS.put(player, new WeakReference<>(broker));
    }

    private static boolean brokerSession(ServerPlayer player) {
        var ref = BROKERS.get(player);
        var mob = ref == null ? null : ref.get();
        return mob != null && mob.isAlive() && mob.getTradingPlayer() == player && mob.distanceToSqr(player) < 36;
    }

    @SubscribeEvent public static void tradeMenu(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer user && event.getContainer() instanceof MerchantMenu
                && wanted(user) && !brokerSession(user)) user.closeContainer();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void interact(PlayerInteractEvent.EntityInteract event) { checkTrade(event, event.getTarget()); }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void interactAt(PlayerInteractEvent.EntityInteractSpecific event) { checkTrade(event, event.getTarget()); }

    private static void checkTrade(PlayerInteractEvent event, Entity target) {
        // Hired-hand orders and equipment share the villager interaction. Their trade path checks separately.
        if (!(event.getEntity() instanceof ServerPlayer player) || !wanted(player)
                || target instanceof ExchangeMerchant trader && trader.broker()
                || target instanceof Villager && target.getClass() != Villager.class) return;
        if (target instanceof Merchant || target instanceof ResidentBehavior.Resident) {
            if (event instanceof PlayerInteractEvent.EntityInteract interaction) {
                interaction.setCancellationResult(InteractionResult.FAIL);
                interaction.setCanceled(true);
            } else if (event instanceof PlayerInteractEvent.EntityInteractSpecific interaction) {
                interaction.setCancellationResult(InteractionResult.FAIL);
                interaction.setCanceled(true);
            }
            ExchangeTerminal.message(player, "banned");
        }
    }

    @SubscribeEvent public static void loadBooths(ChunkEvent.Load event) {
        if (!event.isNewChunk() && event.getLevel() instanceof ServerLevel level && ExchangeSite.onMars(level)
                && event.getChunk() instanceof LevelChunk chunk)
            ExchangeSite.index(level).scheduleBooths(chunk.getPos());
    }

    @SubscribeEvent public static void finishBooths(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && ExchangeSite.onMars(level))
            ExchangeSite.index(level).finishBooths(level);
    }

    public static boolean protectedBlock(Level world, BlockPos pos) {
        return world instanceof ServerLevel level && ExchangeSite.onMars(level) && level.getServer().isSameThread()
                && ExchangeSite.at(level, pos) != null;
    }

    // Gun kits place entities, so Forge's block placement event cannot protect the hall.
    public static boolean blockGunDeployment(ServerLevel level, Player user, BlockPos base, AABB footprint) {
        if (!ExchangeSite.onMars(level)) return false;
        var site = ExchangeSite.at(level, user.blockPosition());
        if (site == null) site = ExchangeSite.at(level, base);
        if (site == null) {
            var from = BlockPos.containing(footprint.minX, footprint.minY, footprint.minZ);
            var to = BlockPos.containing(Math.nextDown(footprint.maxX), Math.nextDown(footprint.maxY),
                    Math.nextDown(footprint.maxZ));
            for (var pos : BlockPos.betweenClosed(from, to)) {
                site = ExchangeSite.at(level, pos);
                if (site != null) break;
            }
        }
        if (site == null) return false;
        if (user instanceof ServerPlayer player) alarm(level, site, player);
        return true;
    }

    private static boolean violation(ServerPlayer player, BlockPos pos) {
        var site = ExchangeSite.at(player.serverLevel(), pos);
        if (site == null) return false;
        alarm(player.serverLevel(), site, player);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && violation(player, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void place(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (ExchangeSite.at(level, event.getPos()) != null || event instanceof BlockEvent.EntityMultiPlaceEvent multi
                && multi.getReplacedBlockSnapshots().stream().anyMatch(s -> protectedBlock(level, s.getPos()))) {
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer user) violation(user, event.getPos());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var level = player.serverLevel();
        if (!ExchangeSite.onMars(level)) return;
        var pos = event.getPos();
        var dest = pos.relative(event.getHitVec().getDirection());
        var stack = event.getItemStack();
        var block = level.getBlockState(pos).getBlock();
        if (block instanceof ExchangeTerminal && !player.isShiftKeyDown()) return;
        if (stack.getItem() instanceof BlockItem || stack.getItem() instanceof BucketItem
                || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)) {
            if (violation(player, dest) || violation(player, pos)) {
                event.setCancellationResult(InteractionResult.FAIL);
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void bucket(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getItemStack().getItem() instanceof BucketItem)) return;
        var from = player.getEyePosition();
        var hit = player.serverLevel().clip(new net.minecraft.world.level.ClipContext(from, from.add(player.getLookAngle().scale(player.blockInteractionRange())),
                net.minecraft.world.level.ClipContext.Block.OUTLINE, event.getItemStack().is(Items.BUCKET)
                ? net.minecraft.world.level.ClipContext.Fluid.SOURCE_ONLY : net.minecraft.world.level.ClipContext.Fluid.NONE, player));
        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && (violation(player, hit.getBlockPos()) || violation(player, hit.getBlockPos().relative(hit.getDirection())))) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void blast(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && ExchangeSite.onMars(level))
            event.getAffectedBlocks().removeIf(pos -> protectedBlock(level, pos));
    }

    @SubscribeEvent public static void drink(LivingEntityUseItemEvent.Start event) {
        if (forbiddenDrink(event)) event.setCanceled(true);
    }

    @SubscribeEvent public static void drinking(LivingEntityUseItemEvent.Tick event) {
        if (forbiddenDrink(event)) {
            event.getEntity().stopUsingItem();
            event.setCanceled(true);
        }
    }

    private static boolean forbiddenDrink(LivingEntityUseItemEvent event) {
        return event.getEntity() instanceof ServerPlayer player && event.getItem().getItem() instanceof PotionItem
                && violation(player, player.blockPosition());
    }
}
