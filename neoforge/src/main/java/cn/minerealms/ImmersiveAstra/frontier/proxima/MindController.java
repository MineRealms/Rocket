package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class MindController extends Item {
    private static final int CONTROL_TICKS = 160;
    static final int COOLDOWN = 300;
    static final String CONTROL_UNTIL = "immersiveastra:mind_control_until";
    private static final String CONTROL_OWNER = "immersiveastra:mind_control_owner";
    private static final String CONTROL_NO_AI = "immersiveastra:mind_control_no_ai";
    private static final WeakHashMap<Mob, Control> CONTROLS = new WeakHashMap<>();

    private static final class Control {
        final UUID owner;
        final long expires;
        final boolean hadNoAi;
        UUID chosen;

        Control(UUID owner, long expires, boolean hadNoAi) {
            this.owner = owner;
            this.expires = expires;
            this.hadNoAi = hadNoAi;
        }
    }

    MindController() { super(new Properties().stacksTo(1)); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("proxima.immersiveastra.control_hint"));
    }

    public static boolean controlled(Mob mob) { return !mob.level().isClientSide && CONTROLS.containsKey(mob); }

    /** Preserve protection across a reload until the original command expires. */
    public static boolean protectedByControl(Mob mob) {
        return controlled(mob) || mob.getPersistentData().getLong(CONTROL_UNTIL) > mob.level().getGameTime();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!event.getItemStack().is(ProximaFrontier.CONTROLLER.get())) return;
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        event.setCanceled(true);
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || player.getCooldowns().isOnCooldown(ProximaFrontier.CONTROLLER.get())) return;
        if (!(event.getTarget() instanceof Mob mob) || !command(player, mob)) {
            player.displayClientMessage(Component.translatable("proxima.immersiveastra.control_immune"), true);
        } else {
            player.getCooldowns().addCooldown(ProximaFrontier.CONTROLLER.get(), COOLDOWN);
            player.swing(event.getHand(), true);
        }
    }

    static boolean command(ServerPlayer player, Mob mob) {
        if (mob instanceof cn.minerealms.ImmersiveAstra.frontier.raid.Pursuer) return false;
        if (!mob.isAlive() || mob.level() != player.level() || !player.hasLineOfSight(mob)
                || mob.distanceToSqr(player) > 36 || hired(mob) || CONTROLS.containsKey(mob)) return false;
        var control = new Control(player.getUUID(), mob.level().getGameTime() + CONTROL_TICKS, mob.isNoAi());
        var data = mob.getPersistentData();
        data.putLong(CONTROL_UNTIL, control.expires);
        data.putUUID(CONTROL_OWNER, control.owner);
        data.putBoolean(CONTROL_NO_AI, control.hadNoAi);
        install(mob, control);
        var server = player.serverLevel();
        server.sendParticles(ParticleTypes.ENCHANT, mob.getX(), mob.getY(.6), mob.getZ(), 18, .35, .5, .35, .15);
        return true;
    }

    private static void install(Mob mob, Control control) {
        CONTROLS.put(mob, control);
        mob.setNoAi(false);
        if (mob.getTarget() != null) mob.setTarget(null);
        mob.getNavigation().stop();
        mob.goalSelector.addGoal(-1, new Compulsion(mob, control));
    }

    @SubscribeEvent
    public static void rejoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof Mob mob)) return;
        var data = mob.getPersistentData();
        if (!data.contains(CONTROL_UNTIL)) return;
        long expires = data.getLong(CONTROL_UNTIL);
        // Older saves only recorded a deadline. Never guess an unknown original AI state.
        boolean noAi = data.contains(CONTROL_NO_AI) ? data.getBoolean(CONTROL_NO_AI) : mob.isNoAi();
        if (expires <= event.getLevel().getGameTime() || !data.hasUUID(CONTROL_OWNER) || !mob.isAlive()
                || mob instanceof cn.minerealms.ImmersiveAstra.frontier.raid.Pursuer || hired(mob)) {
            release(mob, noAi);
        } else if (!controlled(mob)) {
            // A reloaded entity has a new identity and no runtime goals from the previous chunk.
            install(mob, new Control(data.getUUID(CONTROL_OWNER), expires, noAi));
        }
    }

    private static boolean hired(Mob mob) {
        if (mob.getType() != EntityType.VILLAGER || !ModList.get().isLoaded("bandfolk")) return false;
        try {
            var api = Class.forName("cn.minerealms.astracivilization.bandfolk.BandfolkApi");
            return ((java.util.Optional<?>)api.getMethod("crewOwner", Entity.class).invoke(null, mob)).isPresent();
        } catch (ReflectiveOperationException | LinkageError incompatible) {
            return true;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void keepTarget(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !controlled(mob)) return;
        var target = event.getNewAboutToBeSetTarget();
        var control = CONTROLS.get(mob);
        if (!java.util.Objects.equals(control.chosen, target == null ? null : target.getUUID())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void protectController(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof Mob mob) || !controlled(mob)) return;
        if (CONTROLS.get(mob).owner.equals(event.getEntity().getUUID())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void expire(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || !controlled(mob)) return;
        var control = CONTROLS.get(mob);
        if (mob.isAlive() && mob.level().getGameTime() < control.expires) return;
        release(mob, control.hadNoAi);
    }

    private static void release(Mob mob, boolean noAi) {
        CONTROLS.remove(mob);
        var data = mob.getPersistentData();
        data.remove(CONTROL_UNTIL);
        data.remove(CONTROL_OWNER);
        data.remove(CONTROL_NO_AI);
        mob.goalSelector.removeAllGoals(goal -> goal instanceof Compulsion);
        mob.setTarget(null);
        mob.getNavigation().stop();
        mob.setNoAi(noAi);
    }

    private static final class Compulsion extends Goal {
        private final Mob mob;
        private final Control control;
        private LivingEntity victim;
        private int nextSearch, nextMove, nextHit;

        Compulsion(Mob mob, Control control) {
            this.mob = mob;
            this.control = control;
            setFlags(EnumSet.allOf(Flag.class));
        }

        @Override public boolean canUse() { return controlled(mob); }

        @Override public void tick() {
            if (!(mob.level() instanceof ServerLevel level)) return;
            if (victim != null && (!eligible(victim) || mob.distanceToSqr(victim) > 196)) victim = null;
            if (mob.tickCount >= nextSearch && victim == null) {
                nextSearch = mob.tickCount + 8;
                victim = level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(12, 6, 12),
                                target -> eligible(target) && mob.hasLineOfSight(target))
                        .stream().min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
            }
            control.chosen = victim == null ? null : victim.getUUID();
            if (mob.getTarget() != victim) mob.setTarget(victim);
            if (victim == null) {
                mob.getNavigation().stop();
                return;
            }
            mob.getLookControl().setLookAt(victim, 45, 45);
            if (mob.distanceToSqr(victim) <= 4 && mob.hasLineOfSight(victim)) {
                mob.getNavigation().stop();
                if (mob.tickCount >= nextHit) {
                    mob.swing(InteractionHand.MAIN_HAND);
                    if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) mob.doHurtTarget(victim);
                    else victim.hurt(mob.damageSources().mobAttack(mob), 2);
                    nextHit = mob.tickCount + 16;
                }
            } else if (mob.tickCount >= nextMove) {
                nextMove = mob.tickCount + 8;
                mob.getNavigation().moveTo(victim, 1.25);
            }
        }

        private boolean eligible(LivingEntity target) {
            return target != mob && target.isAlive() && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target)
                    && !control.owner.equals(target.getUUID());
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }
    }
}
