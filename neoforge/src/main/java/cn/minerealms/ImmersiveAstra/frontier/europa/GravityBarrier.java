package cn.minerealms.ImmersiveAstra.frontier.europa;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import javax.annotation.Nullable;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class GravityBarrier extends Item {
    static final int DURATION = 160;
    static final int COOLDOWN = 1200;
    private static final double RADIUS = 2.5;
    private static final String ACTIVE_UNTIL = "AstraGravityBarrierUntil";
    private static final String READY_AT = "AstraGravityBarrierReady";

    GravityBarrier() { super(new Properties().stacksTo(1)); }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> text, TooltipFlag flags) {
        text.add(Component.translatable("europa.immersiveastra.barrier_hint"));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer owner) {
            long now = clock(owner);
            long remaining = owner.getPersistentData().getLong(READY_AT) - now;
            if (remaining > 0) {
                owner.getCooldowns().addCooldown(this, (int)remaining);
                return InteractionResultHolder.fail(stack);
            }
            owner.getPersistentData().putLong(ACTIVE_UNTIL, now + DURATION);
            owner.getPersistentData().putLong(READY_AT, now + COOLDOWN);
            owner.getCooldowns().addCooldown(this, COOLDOWN);
            owner.displayClientMessage(Component.translatable("europa.immersiveastra.barrier_active"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static long clock(ServerPlayer player) { return player.serverLevel().getServer().overworld().getGameTime(); }

    static boolean active(Entity entity) {
        return entity instanceof ServerPlayer owner && owner.isAlive()
                && owner.getPersistentData().getLong(ACTIVE_UNTIL) > clock(owner);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void protect(LivingIncomingDamageEvent event) {
        if (active(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void repelEffects(MobEffectEvent.Applicable event) {
        if (active(event.getEntity()) && event.getEffectInstance().getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void intercept(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit && active(hit.getEntity())) {
            event.getProjectile().discard();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !active(player)) return;
        repel(player);
    }

    static void repel(ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        var center = owner.getBoundingBox().getCenter();
        owner.clearFire();
        for (var entity : level.getEntities(owner, owner.getBoundingBox().inflate(6),
                other -> other.isAlive() && !other.isSpectator() && !other.isPassengerOfSameVehicle(owner))) {
            var offset = entity.getBoundingBox().getCenter().subtract(center);
            if (entity instanceof Projectile projectile) {
                if (projectile.getOwner() != owner && crossesBarrier(offset, projectile.getDeltaMovement()))
                    projectile.discard();
                continue;
            }
            double boundary = RADIUS + entity.getBbWidth() * .5;
            double distance = offset.length();
            if (distance >= boundary) continue;
            var away = distance > .001 ? offset.scale(1 / distance) : new Vec3(1, 0, 0);
            entity.move(MoverType.SELF, away.scale(boundary - distance));
            var velocity = entity.getDeltaMovement();
            double inward = Math.min(0, velocity.dot(away));
            entity.setDeltaMovement(velocity.subtract(away.scale(inward)).add(away.scale(.24)));
            entity.hurtMarked = true;
        }
    }

    private static boolean crossesBarrier(Vec3 offset, Vec3 velocity) {
        double speed = velocity.lengthSqr();
        double time = speed > 0 ? Math.max(0, Math.min(1, -offset.dot(velocity) / speed)) : 0;
        return offset.add(velocity.scale(time)).lengthSqr() <= RADIUS * RADIUS;
    }
}
